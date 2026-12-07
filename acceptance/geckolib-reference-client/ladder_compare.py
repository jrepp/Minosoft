#!/usr/bin/env python3
"""Compare retained Minecraft and native diagnostic ladder screenshots."""
import argparse
import html
import json
from pathlib import Path
import tempfile

import capture

ROOT = capture.ROOT
FIXTURES = {'rotation-ladder': 'rotation', 'bone-rotation-ladder': 'bone-rotation', 'per-face': 'per-face'}


def compare(game, native_root, output):
    game = game.resolve(strict=True)
    native_root = native_root.resolve(strict=True)
    manifest_path = game / 'manifest.json'
    game_manifest = json.loads(manifest_path.read_bytes())
    if game_manifest.get('geckoSha512') != capture.GECKO_SHA512:
        raise ValueError('Unexpected game GeckoLib reference')
    camera_hash = game_manifest['matchedView']['nativeManifestSha256']
    if capture.digest(game / 'native-manifest.json') != camera_hash:
        raise ValueError('Game camera manifest differs')
    if set(game_manifest['ladderFrames']) != set(FIXTURES):
        raise ValueError('Incomplete game ladder')
    output.mkdir(parents=False, exist_ok=False)
    entries = {}
    with tempfile.TemporaryDirectory() as temp:
        for name, suffix in FIXTURES.items():
            fixture = capture.LADDERS[name]
            native = native_root / name
            metadata = json.loads((native / 'manifest.json').read_bytes())
            capture.validate_capture_source_hashes(metadata)
            if (metadata.get('schema') != 1 or metadata.get('experimentalLadderCamera') != camera_hash
                or metadata.get('experimentalGameDepth') is not None
                or metadata.get('candidateManifestSha256') != capture.digest(fixture / 'manifest.json')):
                raise ValueError(f'Native fixture or diagnostic camera differs: {name}')
            for part in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
                file = fixture / part
                if metadata['inputs'].get(part) != capture.digest(file):
                    raise ValueError(f'Native input differs: {name}/{part}')
                key = str(file.relative_to(ROOT))
                if game_manifest['inputsSha256'].get(key) != capture.digest(file):
                    raise ValueError(f'Game input differs: {name}/{part}')
            if metadata['referenceVerticesSha256'] != capture.digest(native_root / f'{name}-vertices.json'):
                raise ValueError(f'Native reference vertex fingerprint differs: {name}')
            native_image = native / 'unshaded-yaw-0.png'
            if metadata['images'].get(native_image.name) != capture.digest(native_image):
                raise ValueError(f'Native image fingerprint differs: {name}')
            record = game_manifest['ladderFrames'][name]
            full = game / f'minecraft-ladder-{suffix}.png'
            repeat = game / f'minecraft-ladder-{suffix}-repeat.png'
            cropped = game / f'minecraft-ladder-{suffix}-crop.png'
            if (record['image'] != full.name or record['displayImage'] != cropped.name
                or capture.digest(full) != record['imageSha256'] or capture.digest(repeat) != record['repeatSha256']
                or capture.digest(full) != capture.digest(repeat) or capture.digest(cropped) != record['displaySha256']):
                raise ValueError(f'Game image fingerprint differs: {name}')
            rebuilt = Path(temp) / 'crop.png'
            capture.crop_center(full, rebuilt)
            if capture.digest(rebuilt) != capture.digest(cropped):
                raise ValueError(f'Game crop differs: {name}')
            capture.validate(cropped)
            comparison = capture.compare_renderers(cropped, native_image)
            shifted = Path(temp) / 'shifted.png'
            capture.crop_center(full, shifted, offset=(1, 1))
            negative = capture.compare_renderers(shifted, native_image)
            differences = sum(comparison[key] for key in ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb'))
            shifted_differences = sum(negative[key] for key in ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb'))
            if not shifted_differences:
                raise ValueError(f'Shifted control was insensitive: {name}')
            game_copy, native_copy = output / f'{name}-minecraft.png', output / f'{name}-minosoft.png'
            game_copy.write_bytes(cropped.read_bytes()); native_copy.write_bytes(native_image.read_bytes())
            entries[name] = {'gameSha256': capture.digest(game_copy), 'nativeSha256': capture.digest(native_copy),
                             'nativeManifestSha256': capture.digest(native / 'manifest.json'),
                             'comparison': comparison, 'shiftedControl': negative,
                             'status': 'failed' if differences else 'passed'}
            animation = {}
            samples = game_manifest['ladderAnimationFrames'][name]
            expected = (('0', 0.0), ('05', 0.5), ('10', 1.0), ('15', 1.5))
            if set(samples) != {suffix for suffix, _ in expected}:
                raise ValueError(f'Incomplete game animation samples: {name}')
            for index, (sample_suffix, seconds) in enumerate(expected, 1):
                sample = samples[sample_suffix]
                full = game / f'minecraft-ladder-{suffix}-wave-{sample_suffix}.png'
                repeat = game / f'minecraft-ladder-{suffix}-wave-{sample_suffix}-repeat.png'
                cropped = game / f'minecraft-ladder-{suffix}-wave-{sample_suffix}-crop.png'
                image_name = f'unshaded-clip-2-sample-{index}.png'
                native_image = native / image_name
                views = [view for view in metadata['views'] if view['image'] == f'clip-2-sample-{index}.png']
                if (len(views) != 1 or views[0].get('clip') != 'animation.fixture.wave' or views[0].get('seconds') != seconds
                    or views[0].get('yawDegrees') != 0 or sample['seconds'] != seconds
                    or capture.digest(full) != sample['imageSha256'] or capture.digest(repeat) != sample['repeatSha256']
                    or capture.digest(full) != capture.digest(repeat) or capture.digest(cropped) != sample['cropSha256']
                    or capture.digest(native_image) != metadata['images'][image_name]):
                    raise ValueError(f'Invalid game or native animation sample: {name}/{sample_suffix}')
                rebuilt = Path(temp) / 'crop.png'
                capture.crop_center(full, rebuilt)
                if capture.digest(rebuilt) != capture.digest(cropped):
                    raise ValueError(f'Animation crop differs: {name}/{sample_suffix}')
                capture.validate(cropped)
                comparison = capture.compare_renderers(cropped, native_image)
                shifted = Path(temp) / 'shifted.png'
                capture.crop_center(full, shifted, offset=(1, 1))
                negative = capture.compare_renderers(shifted, native_image)
                differences = sum(comparison[key] for key in ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb'))
                if not sum(negative[key] for key in ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb')):
                    raise ValueError(f'Animation shifted control was insensitive: {name}/{sample_suffix}')
                game_copy = output / f'{name}-wave-{sample_suffix}-minecraft.png'
                native_copy = output / f'{name}-wave-{sample_suffix}-minosoft.png'
                game_copy.write_bytes(cropped.read_bytes()); native_copy.write_bytes(native_image.read_bytes())
                animation[sample_suffix] = {'seconds': seconds, 'gameSha256': capture.digest(game_copy),
                                            'nativeSha256': capture.digest(native_copy), 'comparison': comparison,
                                            'shiftedControl': negative, 'status': 'failed' if differences else 'passed'}
            if samples['0']['cropSha256'] == samples['05']['cropSha256']:
                raise ValueError(f'Game animation did not move: {name}')
            entries[name]['animation'] = animation
            animation = {}
            samples = game_manifest['ladderTriggerFrames'][name]
            expected = (('0', 0.0), ('025', 0.25), ('05', 0.5), ('075', 0.75))
            if set(samples) != {suffix for suffix, _ in expected}:
                raise ValueError(f'Incomplete game animation samples: {name}')
            for index, (sample_suffix, seconds) in enumerate(expected, 1):
                sample = samples[sample_suffix]
                full = game / f'minecraft-ladder-{suffix}-trigger-{sample_suffix}.png'
                repeat = game / f'minecraft-ladder-{suffix}-trigger-{sample_suffix}-repeat.png'
                cropped = game / f'minecraft-ladder-{suffix}-trigger-{sample_suffix}-crop.png'
                image_name = f'unshaded-clip-1-sample-{index}.png'
                native_image = native / image_name
                views = [view for view in metadata['views'] if view['image'] == f'clip-1-sample-{index}.png']
                if (len(views) != 1 or views[0].get('clip') != 'animation.fixture.trigger' or views[0].get('seconds') != seconds
                    or views[0].get('yawDegrees') != 0 or sample['seconds'] != seconds
                    or capture.digest(full) != sample['imageSha256'] or capture.digest(repeat) != sample['repeatSha256']
                    or capture.digest(full) != capture.digest(repeat) or capture.digest(cropped) != sample['cropSha256']
                    or capture.digest(native_image) != metadata['images'][image_name]):
                    raise ValueError(f'Invalid game or native animation sample: {name}/{sample_suffix}')
                rebuilt = Path(temp) / 'crop.png'
                capture.crop_center(full, rebuilt)
                if capture.digest(rebuilt) != capture.digest(cropped):
                    raise ValueError(f'Animation crop differs: {name}/{sample_suffix}')
                capture.validate(cropped)
                comparison = capture.compare_renderers(cropped, native_image)
                shifted = Path(temp) / 'shifted.png'
                capture.crop_center(full, shifted, offset=(1, 1))
                negative = capture.compare_renderers(shifted, native_image)
                differences = sum(comparison[key] for key in ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb'))
                if not sum(negative[key] for key in ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb')):
                    raise ValueError(f'Animation shifted control was insensitive: {name}/{sample_suffix}')
                game_copy = output / f'{name}-trigger-{sample_suffix}-minecraft.png'
                native_copy = output / f'{name}-trigger-{sample_suffix}-minosoft.png'
                game_copy.write_bytes(cropped.read_bytes()); native_copy.write_bytes(native_image.read_bytes())
                animation[sample_suffix] = {'seconds': seconds, 'gameSha256': capture.digest(game_copy),
                                            'nativeSha256': capture.digest(native_copy), 'comparison': comparison,
                                            'shiftedControl': negative, 'status': 'failed' if differences else 'passed'}
            if samples['0']['cropSha256'] == samples['025']['cropSha256']:
                raise ValueError(f'Game animation did not move: {name}')
            entries[name]['triggerAnimation'] = animation
    report = {'status': 'failed' if any(item['status'] == 'failed' or any(sample['status'] == 'failed' for sample in item['animation'].values()) or any(sample['status'] == 'failed' for sample in item['triggerAnimation'].values()) for item in entries.values()) else 'passed',
              'scope': 'Unshaded neutral and injected-clock wave and forced-loop trigger GUI screenshots, common diagnostic camera; no world or production lighting',
              'gameManifestSha256': capture.digest(manifest_path), 'cameraManifestSha256': camera_hash, 'fixtures': entries}
    (output / 'manifest.json').write_text(json.dumps(report, indent=2) + '\n')
    cards = ''.join(f'<h2>{html.escape(name)}: {item["status"]}</h2><main><figure><img src="{name}-minecraft.png" alt="Minecraft"><figcaption>Minecraft</figcaption></figure><figure><img src="{name}-minosoft.png" alt="Minosoft"><figcaption>Minosoft</figcaption></figure></main><p>Foreground RGB differences: {item["comparison"]["overlapDifferentRgb"]}; game-only: {item["comparison"]["gameOnlyForeground"]}; Minosoft-only: {item["comparison"]["nativeOnlyForeground"]}.</p>' for name, item in entries.items())
    cards += ''.join(f'<h2>{html.escape(name)} · wave {sample["seconds"]} s: {sample["status"]}</h2><main><figure><img src="{name}-wave-{suffix}-minecraft.png" alt="Minecraft"><figcaption>Minecraft</figcaption></figure><figure><img src="{name}-wave-{suffix}-minosoft.png" alt="Minosoft"><figcaption>Minosoft</figcaption></figure></main><p>Foreground RGB differences: {sample["comparison"]["overlapDifferentRgb"]}; game-only: {sample["comparison"]["gameOnlyForeground"]}; Minosoft-only: {sample["comparison"]["nativeOnlyForeground"]}.</p>' for name, item in entries.items() for suffix, sample in item['animation'].items())
    cards += ''.join(f'<h2>{html.escape(name)} · trigger clip {sample["seconds"]} s: {sample["status"]}</h2><main><figure><img src="{name}-trigger-{suffix}-minecraft.png" alt="Minecraft"><figcaption>Minecraft</figcaption></figure><figure><img src="{name}-trigger-{suffix}-minosoft.png" alt="Minosoft"><figcaption>Minosoft</figcaption></figure></main><p>Foreground RGB differences: {sample["comparison"]["overlapDifferentRgb"]}; game-only: {sample["comparison"]["gameOnlyForeground"]}; Minosoft-only: {sample["comparison"]["nativeOnlyForeground"]}.</p>' for name, item in entries.items() for suffix, sample in item['triggerAnimation'].items())
    (output / 'index.html').write_text('<!doctype html><html lang="en"><meta charset="utf-8"><title>Gecko game ladder comparisons</title><style>body{font:16px system-ui;background:#1b2028;color:white}main{display:flex;flex-wrap:wrap}img{width:384px;image-rendering:pixelated}figure{margin:1rem}a{color:#a8d4ff}</style><h1>Gecko game ladder: ' + report['status'] + '</h1><p>Neutral and injected-clock wave and forced-loop trigger GUI captures using a shared diagnostic camera. The trigger clip is sampled as a loop; this does not test the trigger API. This is not a world, production material, real-time controller, or artistic approval.</p><p><a href="manifest.json">Machine report</a></p>' + cards + '</html>')
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--game-report', type=Path, required=True)
    parser.add_argument('--native-ladders', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    report = compare(args.game_report, args.native_ladders, args.output)
    print(f"Ladder comparison: {report['status']} — {args.output / 'index.html'}")
    return 2 if report['status'] == 'failed' else 0


if __name__ == '__main__':
    raise SystemExit(main())
