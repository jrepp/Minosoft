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
"""Verify and present the isolated clip-space rasterization control."""
import argparse
import html
import json
import math
from pathlib import Path
import shutil
import struct

import capture
import depth_experiment

CASES = ('quad7', 'quad9', 'forwardLequal', 'reverseLequal', 'forwardLess', 'reverseLess')
VARIANTS = ('game', 'native', 'gameXYNativeDepth', 'nativeXYGameDepth', 'gameCropGameDepth', 'gameCropNativeDepth', 'nativeFullNativeDepth', 'nativeFullGameDepth')


def validate_samples(rows):
    if not isinstance(rows, dict) or set(rows) != set(CASES) | {'raster'}:
        raise ValueError('Invalid clip replay sample inventory')
    capture.validate_raster_state(rows['raster'])
    for key in CASES:
        value = rows[key]
        if (not isinstance(value, dict) or value.get('rgba') not in ('ff0000ff', '00ff00ff', '000000ff')
            or type(value.get('depth')) not in (int, float) or not math.isfinite(value['depth'])
            or type(value.get('depthBits')) is not int
            or struct.unpack('>i', struct.pack('>f', value['depth']))[0] != value['depthBits']):
            raise ValueError('Invalid clip replay sample')
    return rows


def verify(replay_path, game_path, native_path):
    replay = json.loads(replay_path.read_bytes())
    game = json.loads(game_path.read_bytes())
    native = json.loads(native_path.read_bytes())
    source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko'
    if (replay.get('gameManifestSha256') != capture.digest(game_path)
        or replay.get('nativeManifestSha256') != capture.digest(native_path)
        or replay.get('replaySourceSha256') != capture.digest(source / 'GeckoClipReplayTest.kt')
        or replay.get('rasterSourceSha256') != capture.digest(source / 'GeckoRasterStateProbe.kt')
        or replay.get('negativeControlsPassed') is not True
        or (replay.get('depthBits'), replay.get('depthType')) != (32, 5126)):
        raise ValueError('Clip replay inputs or controls differ')
    depth_experiment.validate_native(native)
    if game.get('geckoSha512') != capture.GECKO_SHA512 or game.get('status') != 'experimental-failed':
        raise ValueError('Unexpected game reference')
    sample_game = validate_samples(replay.get('game'))
    sample_native = validate_samples(replay.get('native'))
    hybrids = {name: validate_samples(replay.get(name)) for name in VARIANTS[2:]}
    original_game = game['matchedView']['quadIsolation']['gameDepthState']['samples']
    original_native = native['quadIsolationDepthSamples']
    matches = {name: {'game': sample_game[name]['depthBits'] == original_game[str(227 + i)]['floatBits'],
                      'native': sample_native[name]['depthBits'] == original_native[name]['floatBits']}
               for i, name in enumerate(('quad7', 'quad9'))}
    return {'status': 'experimental-control', 'scope': replay['scope'], 'replaySha256': capture.digest(replay_path),
            'gameManifestSha256': capture.digest(game_path), 'nativeManifestSha256': capture.digest(native_path),
            'sourceSha256': replay['replaySourceSha256'], 'renderer': replay['renderer'], 'version': replay['version'],
            'depthBits': replay['depthBits'], 'depthType': replay['depthType'], 'originalDepthMatches': matches,
            'game': sample_game, 'native': sample_native, **hybrids,
            'limitations': ['Captured clip coordinates come from separate transform-feedback probes.',
                            'Replay uses solid colors and triangle fans, not the original shaders or vertex submission.',
                            'A matching control does not prove the production mismatch has a single cause.']}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--replay', type=Path, required=True)
    parser.add_argument('--game-report', type=Path, required=True)
    parser.add_argument('--native-report', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    game_path = args.game_report.resolve(strict=True) / 'manifest.json'
    native_path = args.native_report.resolve(strict=True) / 'manifest.json'
    evidence = verify(args.replay.resolve(strict=True), game_path, native_path)
    game = json.loads(game_path.read_bytes())
    images = [('minecraft-trigger-025-crop.png', game['triggerClipSamples']['025']['cropSha256']),
              ('minosoft-trigger-025.png', game['matchedView']['triggerClipComparisons']['025']['nativeSha256'])]
    for name, expected in images:
        if capture.digest(game_path.parent / name) != expected:
            raise ValueError('Reference image differs from manifest')
    out = args.output.absolute(); out.mkdir(parents=False, exist_ok=False)
    for name, _ in images:
        shutil.copyfile(game_path.parent / name, out / name)
    (out / 'report.json').write_text(json.dumps(evidence, indent=2) + '\n')
    rows = ''.join('<tr><td>' + name + '</td>' + ''.join(
        '<td>' + evidence[side][name]['rgba'] + ' / ' + str(evidence[side][name]['depthBits']) + '</td>'
        for side in VARIANTS) + '</tr>' for name in CASES)
    (out / 'index.html').write_text('''<!doctype html><html lang="en"><meta charset="utf-8"><title>Gecko clip replay</title>
<style>body{font:16px system-ui;background:#20242a;color:#eee;margin:2rem}table{border-collapse:collapse}td,th{padding:.5rem;border:1px solid #69717a}main{display:flex;gap:1rem}img{width:256px;image-rendering:pixelated}a{color:#a5d2ff}</style>
<h1>Isolated clip-space replay</h1><p>Solid red represents quad 7 and green represents quad 9. These are point samples from a separate replay using captured clip positions and a float-depth framebuffer. They are not original game or production draws.</p>
<table><thead><tr><th>Draw</th><th>Game XY + game depth</th><th>Native XY + native depth</th><th>Game XY + native depth</th><th>Native XY + game depth</th><th>Game crop XY + game depth</th><th>Game crop XY + native depth</th><th>Native full XY + native depth</th><th>Native full XY + game depth</th></tr></thead><tbody>''' + rows + '''</tbody></table>
<p>Cells show solid-color RGBA and float depth bits. Hybrid controls swap only the clip-space Z values; the probe requires identical clip W. Game-crop and native-full variants rescale X/Y between centered viewports and may introduce rounding.</p>
<p>Isolated replay depth matches original diagnostic depth: ''' + html.escape(str(evidence['originalDepthMatches'])) + '''. Negative controls passed. Clip positions came from separate transform-feedback probes.</p>
<main><figure><img src="minecraft-trigger-025-crop.png" alt="Minecraft capture"><figcaption>Minecraft reference</figcaption></figure><figure><img src="minosoft-trigger-025.png" alt="Minosoft capture"><figcaption>Minosoft native</figcaption></figure></main>
<p><a href="report.json">Evidence and limitations</a></p></html>''')
    print(json.dumps({'status': evidence['status'], 'report': str(out / 'index.html')}))


if __name__ == '__main__':
    main()
