#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful, but WITHOUT
# ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
# FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
#
# You should have received a copy of the GNU General Public License along with
# this program. If not, see <https://www.gnu.org/licenses/>.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.
"""Compare two full-viewport native controls with retained game crops."""
import argparse
import json
import math
from pathlib import Path
import shutil

import capture

SAMPLES = [('trigger', '0', 1, 1), ('trigger', '025', 1, 2), ('trigger', '05', 1, 3), ('trigger', '075', 1, 4),
           ('wave', '0', 2, 1), ('wave', '05', 2, 2), ('wave', '10', 2, 3), ('wave', '15', 2, 4)]


def nearest_color_boundary(hits, texture, game_rgb, native_rgb):
    width, height, channels, rows = capture.pixels(texture)
    candidates = []
    for hit in hits:
        if not isinstance(hit.get('texel'), str) or hit['texel'][:6] != native_rgb:
            continue
        u, v = hit['uv']; x, y = hit['texelCoordinate']
        for axis, coordinate, size in (('u', u, width), ('v', v, height)):
            scaled = coordinate * size
            for step in (-1, 1):
                nx, ny = (x + step, y) if axis == 'u' else (x, y + step)
                if not (0 <= nx < width and 0 <= ny < height):
                    continue
                rgb = bytes(rows[ny][nx * channels:nx * channels + 3]).hex()
                if rgb != game_rgb:
                    continue
                edge = math.floor(scaled) + (1 if step > 0 else 0)
                candidates.append({'quad': hit['quad'], 'triangle': hit['triangle'], 'axis': axis,
                                   'distanceTexels': abs(scaled - edge), 'nativeTexel': [x, y],
                                   'neighborTexel': [nx, ny], 'nativeRgb': native_rgb, 'neighborRgb': rgb,
                                   'scope': 'CPU projection and interpolation of captured reference vertices; not GPU fragment attribution.'})
    return min(candidates, key=lambda c: c['distanceTexels']) if candidates else None


def validate_viewport(manifest, width, height, game_depth):
    viewport = manifest.get('experimentalFullViewport')
    if (not isinstance(viewport, dict) or (viewport.get('width'), viewport.get('height'), viewport.get('cropSize')) != (width, height, 256)
        or ('experimentalGameDepth' in manifest) != game_depth):
        raise ValueError('Unexpected full-viewport control configuration')
    source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko'
    capture.validate_capture_source_hashes(manifest)
    if (viewport.get('sourceSha256') != capture.digest(source / 'GeckoViewportControl.kt')
        or manifest.get('rasterProbeSourceSha256') != capture.digest(source / 'GeckoRasterStateProbe.kt')):
        raise ValueError('Full-viewport control source differs')
    raster = capture.validate_raster_state(manifest.get('quadIsolationRasterState'))
    if (raster['viewport'] != [0, 0, width, height]
        or (manifest.get('quadIsolationDepthBits'), manifest.get('quadIsolationDepthComponentType'), manifest.get('quadIsolationDepthFunction')) != (32, 5126, 515)):
        raise ValueError('Full-viewport framebuffer state differs')
    for name in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
        if manifest.get('inputs', {}).get(name) != capture.digest(capture.EXPLICIT / name):
            raise ValueError('Full-viewport fixture differs')
    return viewport


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--game-report', type=Path, required=True)
    parser.add_argument('--native', type=Path, required=True)
    parser.add_argument('--game-depth-native', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    game, native, reconstructed = (p.resolve(strict=True) for p in (args.game_report, args.native, args.game_depth_native))
    paths = [p / 'manifest.json' for p in (game, native, reconstructed)]
    before = [capture.digest(p) for p in paths]
    source_hashes = {'report': capture.digest(Path(__file__)), 'captureHelper': capture.digest(Path(capture.__file__))}
    gm, nm, dm = [json.loads(p.read_bytes()) for p in paths]
    if gm.get('geckoSha512') != capture.GECKO_SHA512 or gm.get('status') != 'experimental-failed':
        raise ValueError('Unexpected game reference')
    for name in ('ReferenceClient.java', 'GameClipProbe.java', 'GameWaveUvProbe.java'):
        source = capture.PROJECT / 'src/main/java/de/bixilon/geckoreference' / name
        if gm.get('inputsSha256', {}).get(str(source.relative_to(capture.ROOT))) != capture.digest(source):
            raise ValueError('Game capture source differs')
    width, height = gm['pixels']['width'], gm['pixels']['height']
    validate_viewport(nm, width, height, False)
    validate_viewport(dm, width, height, True)
    vertex_path = native / 'reference-vertices.json'
    vertex_hash = capture.digest(vertex_path)
    if (vertex_hash != gm['matchedView']['referenceVerticesSha256'] or vertex_hash != nm.get('referenceVerticesSha256')
        or vertex_hash != dm.get('referenceVerticesSha256') or vertex_hash != capture.digest(reconstructed / 'reference-vertices.json')):
        raise ValueError('Reference vertex capture differs')
    vertices = json.loads(vertex_path.read_bytes())['frames']
    center, scale = gm['matchedView']['center'], gm['matchedView']['scale']
    for name in ('fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
        key = str((capture.EXPLICIT / name).relative_to(capture.ROOT))
        if gm.get('inputsSha256', {}).get(key) != capture.digest(capture.EXPLICIT / name):
            raise ValueError('Game fixture differs')
    rows = []
    for clip, suffix, clip_index, sample_index in SAMPLES:
        game_name = f'minecraft-{clip}-{suffix}-crop.png'
        native_name = f'unshaded-clip-{clip_index}-sample-{sample_index}.png'
        record = gm['triggerClipSamples' if clip == 'trigger' else 'waveSamples'][suffix]
        seconds = (sample_index - 1) * (.25 if clip == 'trigger' else .5)
        for manifest in (nm, dm):
            views = [v for v in manifest.get('views', []) if v.get('image') == f'clip-{clip_index}-sample-{sample_index}.png']
            if len(views) != 1 or views[0].get('clip') != 'animation.fixture.' + clip or views[0].get('seconds') != seconds or views[0].get('yawDegrees') != 0:
                raise ValueError('Full-viewport sample metadata differs')
        game_image, native_image, depth_image = game / game_name, native / native_name, reconstructed / native_name
        if (capture.digest(game_image) != record['cropSha256'] or capture.digest(native_image) != nm['images'][native_name]
            or capture.digest(depth_image) != dm['images'][native_name]):
            raise ValueError('Full-viewport sample hash differs')
        if any(capture.pixels(p)[:2] != (256, 256) for p in (game_image, native_image, depth_image)):
            raise ValueError('Full-viewport crop dimensions differ')
        differences = capture.foreground_color_differences(game_image, depth_image)
        traces = []
        for difference in differences:
            hits = capture.trace_projected_quads(vertices[f'clip-{clip_index}-sample-{sample_index}.png'], center, scale,
                                                 difference['x'], difference['y'], capture.EXPLICIT / 'textures/texture-01.png')
            traces.append({'pixel': [difference['x'], difference['y']], 'approximateHits': hits,
                           'nearestColorBoundary': nearest_color_boundary(hits, capture.EXPLICIT / 'textures/texture-01.png',
                                                                          difference['gameRgb'], difference['nativeRgb'])})
        rows.append({'sample': f'{clip}-{suffix}', 'gameSha256': capture.digest(game_image),
                     'nativeSha256': capture.digest(native_image), 'gameDepthSha256': capture.digest(depth_image),
                     'nativeComparison': capture.compare_renderers(game_image, native_image),
                     'gameDepthComparison': capture.compare_renderers(game_image, depth_image),
                     'nativeDifferences': capture.foreground_color_differences(game_image, native_image),
                     'gameDepthDifferences': differences, 'approximatePixelTraces': traces})
    if (before != [capture.digest(p) for p in paths]
        or source_hashes != {'report': capture.digest(Path(__file__)), 'captureHelper': capture.digest(Path(capture.__file__))}):
        raise ValueError('Input manifests changed during comparison')
    out = args.output.absolute(); out.mkdir(parents=False, exist_ok=False)
    for source, name in ((game / 'minecraft-trigger-025-crop.png', 'game.png'),
                         (native / 'unshaded-clip-1-sample-2.png', 'native.png'),
                         (reconstructed / 'unshaded-clip-1-sample-2.png', 'game-depth.png')):
        shutil.copyfile(source, out / name)
    original = game / 'minecraft-trigger-025.png'
    if capture.digest(original) != gm['triggerClipSamples']['025']['imageSha256']:
        raise ValueError('Game full-frame negative-control input differs')
    shifted = out / 'shifted-control.png'
    capture.crop_center(original, shifted, offset=(1, 1))
    shifted_difference = capture.image_difference(game / 'minecraft-trigger-025-crop.png', shifted)
    if shifted_difference['differentPixels'] == 0:
        raise ValueError('Shifted crop negative control is insensitive')
    evidence = {'status': 'experimental-control', 'scope': 'Full-size float-depth viewport and centered crop; fixed-clock unshaded GUI, not production parity',
                'gameManifestSha256': before[0], 'nativeManifestSha256': before[1], 'gameDepthManifestSha256': before[2],
                'viewport': [width, height], 'samples': rows, 'shiftedControl': shifted_difference,
                'referenceVerticesSha256': vertex_hash, 'sourceSha256': source_hashes, 'pixelTraceLimitPerSample': 32,
                'waveHalfAndOneHalfVerticesEqual': vertices['clip-2-sample-2.png'] == vertices['clip-2-sample-4.png'],
                'limitations': ['Both native controls use a test-only float-depth framebuffer and LEQUAL.',
                                'One native control replaces shader depth with an approximate game projection.',
                                'No live world, production lighting, or general GeckoLib compatibility claim.']}
    (out / 'manifest.json').write_text(json.dumps(evidence, indent=2) + '\n')
    table = ''.join('<tr><td>' + row['sample'] + '</td><td>' + str(row['nativeComparison']['overlapDifferentRgb']) + '</td><td>' + str(row['gameDepthComparison']['overlapDifferentRgb']) + '</td><td>' + str(row['gameDepthComparison']['gameOnlyForeground'] + row['gameDepthComparison']['nativeOnlyForeground']) + '</td></tr>' for row in rows)
    boundary_rows = ''.join('<li>' + row['sample'] + ' pixel ' + str(trace['pixel']) + ': ' +
                            (('quad ' + str(trace['nearestColorBoundary']['quad']) + ', ' + trace['nearestColorBoundary']['axis'] +
                              ' boundary at distance ' + format(trace['nearestColorBoundary']['distanceTexels'], '.8f') + ' texels')
                             if trace['nearestColorBoundary'] else 'no matching neighboring texel') + '</li>'
                            for row in rows for trace in row['approximatePixelTraces'])
    (out / 'index.html').write_text('''<!doctype html><html lang="en"><meta charset="utf-8"><title>Full viewport control</title>
<style>body{font:16px system-ui;background:#20242a;color:#eee;margin:2rem}td,th{border:1px solid #69717a;padding:.5rem}table{border-collapse:collapse}main{display:flex;gap:1rem}img{width:256px;image-rendering:pixelated}a{color:#a5d2ff}</style>
<h1>Full viewport control</h1><p>Fixed-clock, unshaded GUI diagnostic. Both native variants use a full-size test framebuffer and a centered crop. The reconstructed-depth shader is experimental; neither variant is a production parity pass.</p>
<table><tr><th>Sample</th><th>Native shader RGB differences</th><th>Reconstructed depth RGB differences</th><th>Reconstructed depth silhouette differences</th></tr>''' + table + '''</table>
<p>CPU-projected reference-vertex traces for reconstructed-depth differences; these are approximate and do not establish GPU fragment ownership:</p><ul>''' + boundary_rows + '''</ul>
<main><figure><img src="game.png" alt="Minecraft"><figcaption>Minecraft</figcaption></figure><figure><img src="native.png" alt="Native"><figcaption>Native shader</figcaption></figure><figure><img src="game-depth.png" alt="Reconstructed depth"><figcaption>Reconstructed depth</figcaption></figure></main><p><a href="manifest.json">Evidence and limitations</a></p></html>''')
    print(json.dumps({'status': evidence['status'], 'report': str(out / 'index.html')}))


if __name__ == '__main__':
    main()
