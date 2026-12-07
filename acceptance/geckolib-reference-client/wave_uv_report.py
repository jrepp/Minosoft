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
"""Verify a native GPU UV probe against the retained wave reference image."""
import argparse
import json
import math
from pathlib import Path
import shutil

import capture
import full_viewport_report


def fixture_uv(sample, origin, end):
    if (not isinstance(sample, list) or len(sample) != 4
        or any(type(v) not in (int, float) or not math.isfinite(v) for v in sample)
        or sample[2] <= 0 or sample[3] != 1):
        raise ValueError('Invalid or uncovered GPU UV sample')
    if (len(origin) != 2 or len(end) != 2
        or any(type(v) not in (int, float) or not math.isfinite(v) for v in origin + end)
        or any(end[i] <= origin[i] for i in range(2))):
        raise ValueError('Invalid texture coordinate mapping')
    return [(sample[i] - origin[i]) / (end[i] - origin[i]) for i in range(2)]


def rgb_at(path, x, y):
    width, height, channels, rows = capture.pixels(path)
    if not 0 <= x < width or not 0 <= y < height:
        raise ValueError('Pixel outside image')
    return bytes(rows[y][x * channels:x * channels + 3]).hex()


def compare_projected_edges(game_clips, native_clips, width, height, subpixel_bits=None):
    def project(clips):
        if not isinstance(clips, list) or len(clips) != 4:
            raise ValueError('Expected four clip vertices')
        result = []
        for c in clips:
            if not isinstance(c, list) or len(c) != 4 or any(type(v) not in (int, float) or not math.isfinite(v) for v in c) or abs(c[3]) < 1e-9:
                raise ValueError('Invalid wave clip vertex')
            result.append([(c[0] / c[3] + 1) * width / 2 - (width - 256) / 2,
                           (1 - c[1] / c[3]) * height / 2 - (height - 256) / 2])
        return result
    game, native = project(game_clips), project(native_clips)
    def distance(points, edge):
        (ax, ay), (bx, by) = points[edge], points[(edge + 1) % 4]
        length = math.hypot(bx - ax, by - ay)
        if length < 1e-9:
            raise ValueError('Degenerate wave edge')
        return ((bx - ax) * (187.5 - ay) - (by - ay) * (95.5 - ax)) / length
    game_distances = [distance(game, i) for i in range(4)]
    edge = min(range(4), key=lambda i: abs(game_distances[i]))
    native_distance = distance(native, edge)
    result = {'nearestEdge': [edge, (edge + 1) % 4], 'gameCropVertices': game, 'nativeCropVertices': native,
            'gameSignedDistancePixels': game_distances[edge], 'nativeSignedDistancePixels': native_distance,
            'sameSide': game_distances[edge] * native_distance > 0,
            'scope': 'Separate GPU transform-feedback probes; projected edge distance does not prove original draw coverage.'}
    if subpixel_bits is not None:
        if type(subpixel_bits) is not int or not 0 <= subpixel_bits <= 16:
            raise ValueError('Invalid subpixel precision for grid model')
        scale = 1 << subpixel_bits
        indices = (edge, (edge + 1) % 4)
        def grid(points):
            return [[round(points[i][axis] * scale) / scale for axis in (0, 1)] for i in indices]
        def closest_half(points):
            candidates = []
            for i in indices:
                for axis in (0, 1):
                    value = points[i][axis] * scale
                    candidates.append({'vertex': i, 'axis': ('x', 'y')[axis],
                                       'distancePixels': abs(value - math.floor(value) - .5) / scale})
            return min(candidates, key=lambda item: item['distancePixels'])
        result['nearestGridModel'] = {'subpixelBits': subpixel_bits, 'gameEndpoints': grid(game), 'nativeEndpoints': grid(native),
                                      'sameEndpoints': grid(game) == grid(native), 'gameNearestHalfStep': closest_half(game),
                                      'nativeNearestHalfStep': closest_half(native),
                                      'scope': 'Hypothetical nearest-grid rounding; not a measurement of driver rasterization.'}
    return result


def compare_replayed_coverage(replay, game_samples, native_samples):
    if replay.get('negativeControlPassed') is not True or replay.get('pixels') != [94, 95, 96]:
        raise ValueError('Invalid wave coverage replay controls')
    capture.validate_raster_state(replay.get('raster'))
    expected_game = [game_samples[str(x)]['covered'] for x in (94, 95, 96)]
    by_pixel = {s['x']: s for s in native_samples}
    expected_native = [by_pixel[x]['native'][3] == 1 for x in (94, 95, 96)]
    for name in ('gameCoverage', 'nativeCoverage'):
        if not isinstance(replay.get(name), list) or len(replay[name]) != 3 or any(type(v) is not bool for v in replay[name]):
            raise ValueError('Invalid wave coverage replay samples')
    return {'gameProbeCoverage': expected_game, 'nativeProbeCoverage': expected_native,
            'gameReplayMatches': replay['gameCoverage'] == expected_game,
            'nativeReplayMatches': replay['nativeCoverage'] == expected_native}


def verify(game, native):
    game_path, native_path = game / 'manifest.json', native / 'manifest.json'
    before = [capture.digest(game_path), capture.digest(native_path)]
    sources = {'report': capture.digest(Path(__file__)), 'captureHelper': capture.digest(Path(capture.__file__)),
               'viewportReport': capture.digest(Path(full_viewport_report.__file__))}
    gm, nm = [json.loads(p.read_bytes()) for p in (game_path, native_path)]
    if gm.get('geckoSha512') != capture.GECKO_SHA512 or gm.get('status') != 'experimental-failed':
        raise ValueError('Unexpected game reference')
    for name in ('ReferenceClient.java', 'GameClipProbe.java', 'GameWaveUvProbe.java'):
        source = capture.PROJECT / 'src/main/java/de/bixilon/geckoreference' / name
        if gm.get('inputsSha256', {}).get(str(source.relative_to(capture.ROOT))) != capture.digest(source):
            raise ValueError('Game capture source differs')
    width, height = gm['pixels']['width'], gm['pixels']['height']
    full_viewport_report.validate_viewport(nm, width, height, False)
    if nm.get('experimentalWaveUvProbe') is not True or nm.get('isolatedProbeView') != 'clip-2-sample-2.png':
        raise ValueError('Expected experimental wave UV probe')
    views = [v for v in nm.get('views', []) if v.get('image') == 'clip-2-sample-2.png']
    if len(views) != 1 or views[0].get('clip') != 'animation.fixture.wave' or views[0].get('seconds') != .5 or views[0].get('yawDegrees') != 0:
        raise ValueError('Wave UV probe sample metadata differs')
    vertex_hash = capture.digest(native / 'reference-vertices.json')
    if vertex_hash != nm.get('referenceVerticesSha256') or vertex_hash != gm['matchedView']['referenceVerticesSha256']:
        raise ValueError('Reference vertex capture differs')
    for name in ('fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
        key = str((capture.EXPLICIT / name).relative_to(capture.ROOT))
        if gm.get('inputsSha256', {}).get(key) != capture.digest(capture.EXPLICIT / name):
            raise ValueError('Game fixture differs')
    game_image = game / 'minecraft-wave-05-crop.png'
    native_image = native / 'unshaded-clip-2-sample-2.png'
    if (capture.digest(game_image) != gm['waveSamples']['05']['cropSha256']
        or capture.digest(native_image) != nm['images'][native_image.name]
        or capture.pixels(game_image)[:2] != (256, 256) or capture.pixels(native_image)[:2] != (256, 256)):
        raise ValueError('Wave image evidence differs')
    comparison = capture.compare_renderers(game_image, native_image)
    differences = capture.foreground_color_differences(game_image, native_image)
    if len(differences) != 1 or (differences[0]['x'], differences[0]['y']) != (95, 187):
        raise ValueError('Expected one wave color difference at the probed pixel')
    face = [f for f in nm.get('isolatedQuadDifferences', []) if f.get('upstreamQuad') == 1]
    if len(face) != 1:
        raise ValueError('Missing isolated wave face')
    samples = [s for s in nm.get('isolatedSampleProbes', []) if s.get('nativeQuad') == face[0]['nativeQuad'] and s.get('y') == 187 and s.get('x') in (94, 95, 96)]
    if len(samples) != 3 or {s['x'] for s in samples} != {94, 95, 96}:
        raise ValueError('Missing target or neighboring UV samples')
    origin, end = nm['probeTextureOrigin'], nm['probeTextureEnd']
    target = next(s for s in samples if s['x'] == 95)
    native_uv, upstream_uv = (fixture_uv(target[key], origin, end) for key in ('native', 'upstream'))
    game_uv = gm['matchedView']['gameWaveUv']
    parsed_game_uv = capture.parse_game_wave_uv_log((game / 'client.log').read_text(errors='replace'),
                                                     gm['matchedView']['quadIsolation']['gameVertexState']['gameVertexShaderSha256'])
    if game_uv != json.loads(json.dumps(parsed_game_uv)):
        raise ValueError('Game wave UV manifest differs from log')
    reference_rows = json.loads((native / 'reference-vertices.json').read_bytes())['frames']['clip-2-sample-2.png'][4:8]
    game_pairs = sorted((v[3], v[4]) for v in game_uv['vertices'])
    reference_pairs = sorted((v[3], v[4]) for v in reference_rows)
    if len(reference_pairs) != 4 or any(abs(a - b) > 1e-7 for left, right in zip(game_pairs, reference_pairs) for a, b in zip(left, right)):
        raise ValueError('Game wave probe UVs do not match the selected reference quad')
    native_vertices = [v for v in nm.get('isolatedVertexProbes', []) if v.get('nativeQuad') == face[0]['nativeQuad']]
    if len(native_vertices) != 4 or {v.get('upstreamVertex') for v in native_vertices} != set(range(4)):
        raise ValueError('Missing native wave clip vertices')
    by_reference = {v['upstreamVertex']: v['gpuWorldAndClip'][4:] for v in native_vertices}
    mapped_native = []
    for vertex in game_uv['vertices']:
        matches = [i for i, ref in enumerate(reference_rows) if abs(vertex[3] - ref[3]) <= 1e-7 and abs(vertex[4] - ref[4]) <= 1e-7]
        if len(matches) != 1:
            raise ValueError('Ambiguous game wave vertex correspondence')
        mapped_native.append(by_reference[matches[0]])
    game_raster = capture.validate_raster_state(gm['matchedView']['quadIsolation']['gameDepthState']['raster'])
    native_raster = capture.validate_raster_state(nm['quadIsolationRasterState'])
    bits = game_raster['subpixelBits'] if game_raster['subpixelBits'] == native_raster['subpixelBits'] and game_raster['subpixelBits'] <= 16 else None
    edges = compare_projected_edges(game_uv['clips'], mapped_native, width, height, bits)
    control = next(s for s in samples if s['x'] == 94)
    control_uv = fixture_uv(control['native'], origin, end)
    fixture_uv(control['upstream'], origin, end)
    tw, th, channels, texture = capture.pixels(capture.EXPLICIT / 'textures/texture-01.png')
    tx, ty = math.floor(native_uv[0] * tw), math.floor(native_uv[1] * th)
    if not (0 <= tx < tw - 1 and 0 <= ty < th):
        raise ValueError('GPU UV outside expected texture boundary')
    texel = bytes(texture[ty][tx * channels:tx * channels + 3]).hex()
    neighbor = bytes(texture[ty][(tx + 1) * channels:(tx + 1) * channels + 3]).hex()
    if texel != differences[0]['nativeRgb'] or neighbor != differences[0]['gameRgb']:
        raise ValueError('GPU UV neighboring texels do not explain observed colors')
    game_target = game_uv['samples']['95']
    game_control = game_uv['samples']['94']
    if not game_control['covered']:
        raise ValueError('Game neighboring-pixel UV control is not covered')
    game_texel, game_texel_rgb = None, None
    if game_target['covered']:
        gx, gy = math.floor(game_target['u'] * tw), math.floor(game_target['v'] * th)
        if not (0 <= gx < tw and 0 <= gy < th):
            raise ValueError('Game GPU UV outside fixture texture')
        game_texel = [gx, gy]
        game_texel_rgb = bytes(texture[gy][gx * channels:gx * channels + 3]).hex()
    boundary_distance = tx + 1 - native_uv[0] * tw
    control_distance = abs(tx + 1 - control_uv[0] * tw)
    if boundary_distance < 0 or control_distance <= max(.001, boundary_distance * 10):
        raise ValueError('Neighboring-pixel UV control is not sensitive')
    if (before != [capture.digest(game_path), capture.digest(native_path)]
        or sources != {'report': capture.digest(Path(__file__)), 'captureHelper': capture.digest(Path(capture.__file__)),
                       'viewportReport': capture.digest(Path(full_viewport_report.__file__))}):
        raise ValueError('Probe inputs changed during verification')
    return {'status': 'experimental-control', 'scope': 'Isolated native GPU UV fragment probe using native and captured upstream vertices; not Minecraft fragment attribution',
            'gameManifestSha256': before[0], 'nativeManifestSha256': before[1], 'referenceVerticesSha256': vertex_hash,
            'gameImageSha256': capture.digest(game_image), 'nativeImageSha256': capture.digest(native_image),
            'pixel': differences[0], 'comparison': comparison, 'isolatedFace': face[0], 'samples': samples,
            'textureOrigin': origin, 'textureEnd': end, 'nativeFixtureUv': native_uv, 'upstreamFixtureUv': upstream_uv,
            'gameProbe': game_uv, 'gameTexel': game_texel, 'gameTexelRgb': game_texel_rgb,
            'projectedEdges': edges,
            'gameProbeColorMatchesImage': game_texel_rgb == differences[0]['gameRgb'] if game_texel_rgb is not None else None,
            'nativeTexel': [tx, ty], 'neighborTexel': [tx + 1, ty], 'distanceToUBoundaryTexels': boundary_distance,
            'neighborControl': {'pixel': [94, 187], 'fixtureUv': control_uv, 'distanceToSameBoundaryTexels': control_distance},
            'gameNeighborUv': [game_control['u'], game_control['v']],
            'neighborUvDelta': [control_uv[i] - game_control[key] for i, key in enumerate(('u', 'v'))],
            'sourceSha256': sources,
            'limitations': ['GPU probe uses a separate fragment shader and an isolated face.',
                            'Upstream vertices are drawn through the native shader, not Minecraft.',
                            'The game probe re-links its vertex shader with a diagnostic fragment shader and isolates one face.',
                            'Neither probe proves original-fragment ownership.']}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--game-report', type=Path, required=True)
    parser.add_argument('--native-probe', type=Path, required=True)
    parser.add_argument('--coverage-replay', type=Path, help='optional controlled clip-space coverage replay')
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    game, native = args.game_report.resolve(strict=True), args.native_probe.resolve(strict=True)
    evidence = verify(game, native)
    if args.coverage_replay:
        replay_path = args.coverage_replay.resolve(strict=True)
        replay = json.loads(replay_path.read_bytes())
        source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko'
        if (replay.get('gameManifestSha256') != evidence['gameManifestSha256']
            or replay.get('nativeManifestSha256') != evidence['nativeManifestSha256']
            or replay.get('referenceVerticesSha256') != evidence['referenceVerticesSha256']
            or replay.get('sourceSha256') != capture.digest(source / 'GeckoWaveCoverageReplayTest.kt')
            or replay.get('rasterSourceSha256') != capture.digest(source / 'GeckoRasterStateProbe.kt')):
            raise ValueError('Wave coverage replay inputs differ')
        evidence['coverageReplay'] = {'sha256': capture.digest(replay_path), 'samples': replay,
                                      'comparison': compare_replayed_coverage(replay, evidence['gameProbe']['samples'], evidence['samples'])}
    out = args.output.absolute(); out.mkdir(parents=False, exist_ok=False)
    shutil.copyfile(game / 'minecraft-wave-05-crop.png', out / 'game.png')
    shutil.copyfile(native / 'unshaded-clip-2-sample-2.png', out / 'native.png')
    (out / 'manifest.json').write_text(json.dumps(evidence, indent=2) + '\n')
    (out / 'index.html').write_text('''<!doctype html><html lang="en"><meta charset="utf-8"><title>Wave UV GPU probe</title>
<style>body{font:16px system-ui;background:#20242a;color:#eee;margin:2rem}main{display:flex;gap:1rem}img{width:256px;image-rendering:pixelated}a{color:#a5d2ff}</style>
<h1>Wave UV GPU probe</h1><p>The native isolated-face fragment probe samples fixture U = ''' + format(evidence['nativeFixtureUv'][0], '.9f') + ''' at pixel (95, 187), ''' + format(evidence['distanceToUBoundaryTexels'], '.8f') + ''' texels below the next U boundary. The adjacent fixture texels match the native and Minecraft image colors.</p>
<p>A neighboring covered pixel is ''' + format(evidence['neighborControl']['distanceToSameBoundaryTexels'], '.8f') + ''' texels from the same boundary.</p>
<p>Game isolated-face UV sample: ''' + str(evidence['gameProbe']['samples']['95']) + '''. Game texel: ''' + str(evidence['gameTexel']) + ''', RGB ''' + str(evidence['gameTexelRgb']) + '''; matches game image: ''' + str(evidence['gameProbeColorMatchesImage']) + '''. The game probe re-links its vertex shader and uses a diagnostic fragment shader; neither probe establishes original fragment ownership.</p>
<p>At covered neighboring pixel (94, 187), the fixture UV difference (native minus game) is ''' + str(evidence['neighborUvDelta']) + '''.</p>
<p>Nearest projected wave-face edge: game signed distance ''' + format(evidence['projectedEdges']['gameSignedDistancePixels'], '.8f') + ''' pixels; native ''' + format(evidence['projectedEdges']['nativeSignedDistancePixels'], '.8f') + ''' pixels. These are separate transform-feedback probes, not original draw coverage.</p>
<p>Hypothetical nearest-grid model: ''' + str(evidence['projectedEdges'].get('nearestGridModel', 'unavailable')) + '''.</p>
<p>Clip-space coverage replay: ''' + str(evidence.get('coverageReplay', {}).get('comparison', 'not supplied')) + '''. The replay is a separate solid-color triangle-fan draw.</p>
<main><figure><img src="game.png" alt="Minecraft wave"><figcaption>Minecraft reference</figcaption></figure><figure><img src="native.png" alt="Native wave"><figcaption>Native full-viewport control</figcaption></figure></main>
<p><a href="manifest.json">Samples, controls and limitations</a></p></html>''')
    print(json.dumps({'status': evidence['status'], 'report': str(out / 'index.html')}))


if __name__ == '__main__':
    main()
