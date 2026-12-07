#!/usr/bin/env python3
# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
"""Retain an experimental depth reconstruction beside a real client capture."""
import argparse
import importlib.util
import json
import math
import struct
from pathlib import Path
import shutil
import sys

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('capture', HERE / 'capture.py')
capture = importlib.util.module_from_spec(spec)
spec.loader.exec_module(capture)

SAMPLES = [('trigger', '0', 1, 1), ('trigger', '025', 1, 2),
           ('trigger', '05', 1, 3), ('trigger', '075', 1, 4),
           ('wave', '0', 2, 1), ('wave', '05', 2, 2),
           ('wave', '10', 2, 3), ('wave', '15', 2, 4)]


def validate_native(manifest):
    if 'experimentalFullViewport' in manifest:
        raise ValueError('full-viewport capture requires its dedicated comparison')
    raster_source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoRasterStateProbe.kt'
    if manifest.get('rasterProbeSourceSha256') != capture.digest(raster_source):
        raise ValueError('experimental raster probe source differs')
    capture.validate_raster_state(manifest.get('quadIsolationRasterState'))
    experiment = manifest.get('experimentalGameDepth')
    if manifest.get('schema') != 1 or not isinstance(experiment, dict):
        raise ValueError('native capture is not marked as an experimental depth shader')
    if (manifest.get('quadIsolationDepthBits'), manifest.get('quadIsolationDepthComponentType'),
        manifest.get('quadIsolationDepthFunction')) != (32, 5126, 515):
        raise ValueError('native experiment did not use the expected float-depth/LEQUAL state')
    capture.validate_capture_source_hashes(manifest)
    probe_source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoVertexPrecisionProbe.kt'
    if experiment.get('vertexProbeSourceSha256') != capture.digest(probe_source):
        raise ValueError('experimental vertex probe source no longer matches')
    probes = experiment.get('vertexProbes')
    if not isinstance(probes, list) or len(probes) != 8:
        raise ValueError('experimental vertex probes missing')
    keys = set()
    for probe in probes:
        if not isinstance(probe, dict) or type(probe.get('referenceQuad')) is not int or type(probe.get('referenceVertex')) is not int:
            raise ValueError('invalid experimental vertex identity')
        key = (probe['referenceQuad'], probe['referenceVertex'])
        values = probe.get('worldZGuiZClipZW')
        clip = probe.get('nativeClip')
        if key in keys or key[0] not in (7, 9) or key[1] not in range(4) or not isinstance(values, list) or len(values) != 4 or any(type(v) not in (int, float) or not math.isfinite(v) for v in values):
            raise ValueError('invalid experimental vertex values')
        if not isinstance(clip, list) or len(clip) != 4 or any(type(v) not in (int, float) or not math.isfinite(v) for v in clip) or abs(clip[3]) < 1e-9:
            raise ValueError('invalid native clip observation')
        keys.add(key)
    if len(keys) != 8:
        raise ValueError('experimental vertex mapping incomplete')
    for name in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
        if manifest.get('inputs', {}).get(name) != capture.digest(capture.EXPLICIT / name):
            raise ValueError(f'experimental fixture differs: {name}')
    return experiment




def validate_control_pair(experiment, control):
    for key in ('guiScale', 'guiModelScale', 'scope', 'vertexProbeSourceSha256'):
        if experiment.get(key) != control.get(key):
            raise ValueError(f'experimental control differs in {key}')
    if experiment.get('guiUlpBias') != -1 or control.get('guiUlpBias') != 0:
        raise ValueError('expected -1 ULP experiment and unbiased control')


def compare_vertex_observations(game_state, experiment):
    if (abs(game_state['guiScale'] - experiment['guiScale']) > 1e-6 or
        abs(game_state['guiModelScale'] - experiment['guiModelScale']) > 1e-6):
        raise ValueError('game and experimental GUI scales differ')
    projection, model_view = game_state['projection'], game_state['modelView']
    if (len(projection) != 16 or len(model_view) != 16 or
        abs(projection[10] - (-0.0001)) > 1e-10 or abs(projection[14] - (-1.1)) > 1e-6 or
        abs(model_view[14] - (-11000)) > 1e-6):
        raise ValueError('game projection differs from experimental reconstruction')
    native = {(p['referenceQuad'], p['referenceVertex']): p for p in experiment['vertexProbes']}
    rows = []
    for item in game_state['vertices']:
        key = (item['referenceQuad'], item['referenceVertex'])
        if key not in native:
            raise ValueError('game/native vertex mapping differs')
        values = native[key]['worldZGuiZClipZW']
        game_z, native_z = item['guiPosition'][2], values[1]
        game_clip = item.get('gameGpuClip')
        if not isinstance(game_clip, list) or len(game_clip) != 4 or any(type(v) not in (int, float) or not math.isfinite(v) for v in game_clip):
            raise ValueError('game GPU clip observation missing or invalid')
        if game_clip[2] * values[2] < 0:
            raise ValueError('game and experimental clip Z signs differ')
        game_clip_bits = struct.unpack('>I', struct.pack('>f', game_clip[2]))[0]
        native_clip_bits = struct.unpack('>I', struct.pack('>f', values[2]))[0]
        if game_z <= 0 or native_z <= 0:
            raise ValueError('vertex ULP comparison expects positive GUI Z')
        game_bits = struct.unpack('>I', struct.pack('>f', game_z))[0]
        native_bits = struct.unpack('>I', struct.pack('>f', native_z))[0]
        rows.append({'referenceQuad': key[0], 'referenceVertex': key[1], 'uv': item['uv'],
                     'gameGuiZ': game_z, 'experimentalGuiZ': native_z, 'guiZFloatUlpDelta': int(native_bits) - int(game_bits),
                     'experimentalWorldZ': values[0], 'gameGpuClipZ': game_clip[2], 'experimentalClipZ': values[2],
                     'clipZFloatUlpDistance': abs(int(native_clip_bits) - int(game_clip_bits)), 'experimentalClipW': values[3]})
    if len(rows) != 8 or len({(r['referenceQuad'], r['referenceVertex']) for r in rows}) != 8:
        raise ValueError('game vertex observations are incomplete')
    return rows


def compare_edge_positions(game_state, experiment, width, height, game_raster, native_raster):
    game = capture.shared_edge_diagnostic(game_state, width, height)
    capture.validate_raster_state(game_raster)
    capture.validate_raster_state(native_raster)
    by_emission = {(v['referenceQuad'], v['gameEmissionVertex']): v['referenceVertex'] for v in game_state['vertices']}
    native = {(v['referenceQuad'], v['referenceVertex']): v['nativeClip'] for v in experiment['vertexProbes']}
    endpoints = []
    for game_key in ((7, 1), (7, 2)):
        clip = native[(game_key[0], by_emission[game_key])]
        endpoints.append([(clip[0] / clip[3] + 1) * 128, (1 - clip[1] / clip[3]) * 128])
    (ax, ay), (bx, by) = endpoints
    length = math.hypot(bx - ax, by - ay)
    if not math.isfinite(length) or length < 1e-9:
        raise ValueError('Invalid native projected edge')
    px, py = 121.5, 55.5
    native_distance = ((bx - ax) * (py - ay) - (by - ay) * (px - ax)) / length
    game_distance = game['signedDistancePixels']
    def nearest_grid(points, bits):
        if bits > 16:
            return None
        scale = 1 << bits
        return [[round(value * scale) / scale for value in point] for point in points]
    game_crop = [[p[0] - (width - 256) / 2, p[1] - (height - 256) / 2] for p in game['edgeEndpoints']]
    game_grid = nearest_grid(game_crop, game_raster['subpixelBits'])
    native_grid = nearest_grid(endpoints, native_raster['subpixelBits'])
    return {'game': game, 'nativeCropEndpoints': endpoints, 'nativeSignedDistancePixels': native_distance,
            'sameSide': native_distance * game_distance > 0,
            'signedDistanceDifferencePixels': native_distance - game_distance,
            'rasterState': {'game': game_raster, 'native': native_raster},
            'nearestGridModel': {'gameEndpoints': game_grid, 'nativeEndpoints': native_grid,
                                 'sameEndpoints': game_grid == native_grid if game_grid is not None and native_grid is not None else None,
                                 'scope': 'Hypothetical nearest-grid rounding at reported subpixel precision; not a measurement of driver rasterization.'},
            'scope': 'Native clip positions are from a separate transform-feedback shader, not the original draw program.'}


def checked_copy(source, destination, expected):
    if not source.is_file() or capture.digest(source) != expected:
        raise ValueError(f'missing or changed image: {source}')
    shutil.copyfile(source, destination)
    if capture.digest(destination) != expected:
        raise ValueError(f'image changed while copying: {source}')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--game-report', type=Path, required=True)
    parser.add_argument('--experimental-native', type=Path, required=True)
    parser.add_argument('--control-native', type=Path, help='matching unbiased experimental native capture')
    parser.add_argument('--output', type=Path, required=True, help='new directory')
    args = parser.parse_args()
    game = args.game_report.resolve(strict=True)
    native = args.experimental_native.resolve(strict=True)
    game_manifest_path, native_manifest_path = game / 'manifest.json', native / 'manifest.json'
    game_before, native_before = capture.digest(game_manifest_path), capture.digest(native_manifest_path)
    runner_before, helper_before = capture.digest(Path(__file__)), capture.digest(HERE / 'capture.py')
    gm = json.loads(game_manifest_path.read_bytes())
    nm = json.loads(native_manifest_path.read_bytes())
    experiment = validate_native(nm)
    control = args.control_native.resolve(strict=True) if args.control_native else None
    control_manifest_path = control / 'manifest.json' if control else None
    control_before = capture.digest(control_manifest_path) if control else None
    cm = json.loads(control_manifest_path.read_bytes()) if control else None
    control_experiment = validate_native(cm) if control else None
    if control:
        validate_control_pair(experiment, control_experiment)
    if gm.get('geckoSha512') != capture.GECKO_SHA512 or gm.get('status') != 'experimental-failed':
        raise ValueError('game reference has unexpected library or status')
    for name in ('ReferenceClient.java', 'GameClipProbe.java', 'GameWaveUvProbe.java'):
        game_source = capture.PROJECT / 'src/main/java/de/bixilon/geckoreference' / name
        if gm.get('inputsSha256', {}).get(str(game_source.relative_to(capture.ROOT))) != capture.digest(game_source):
            raise ValueError('game capture source differs from current source')
    vertex_rows = compare_vertex_observations(gm['matchedView']['quadIsolation']['gameVertexState'], experiment)
    edge = compare_edge_positions(gm['matchedView']['quadIsolation']['gameVertexState'], experiment,
                                  gm['pixels']['width'], gm['pixels']['height'],
                                  gm['matchedView']['quadIsolation']['gameDepthState']['raster'], nm['quadIsolationRasterState'])
    control_vertex_rows = compare_vertex_observations(gm['matchedView']['quadIsolation']['gameVertexState'], control_experiment) if control else None
    game_state = gm['matchedView']['quadIsolation']['gameDepthState']
    if (game_state['bits'], game_state['componentType'], game_state['function']) != (32, 5126, 515):
        raise ValueError('game reference depth state differs')
    for name in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
        key = str((capture.EXPLICIT / name).relative_to(capture.ROOT))
        if gm.get('inputsSha256', {}).get(key) != capture.digest(capture.EXPLICIT / name):
            raise ValueError(f'game fixture differs: {name}')
    out = args.output.absolute()
    out.mkdir(parents=False, exist_ok=False)
    results = []
    for clip, suffix, clip_index, sample_index in SAMPLES:
        sample_key = f'{clip}-{suffix}'
        game_crop = game / f'minecraft-{clip}-{suffix}-crop.png'
        game_full = game / f'minecraft-{clip}-{suffix}.png'
        source = gm['waveSamples' if clip == 'wave' else 'triggerClipSamples'][suffix]
        expected_crop, expected_full = source['cropSha256'], source['imageSha256']
        if capture.digest(game_full) != expected_full:
            raise ValueError(f'game full screenshot changed: {sample_key}')
        regenerated = out / f'game-{sample_key}.png'
        capture.crop_center(game_full, regenerated)
        if capture.digest(regenerated) != expected_crop or capture.digest(game_crop) != expected_crop:
            raise ValueError(f'game crop differs from framebuffer: {sample_key}')
        expected_native = gm['matchedView']['waveComparisons' if clip == 'wave' else 'triggerClipComparisons'][suffix]['nativeSha256']
        base_out = out / f'native-{sample_key}.png'
        checked_copy(game / f'minosoft-{clip}-{suffix}.png', base_out, expected_native)
        exp_name = f'unshaded-clip-{clip_index}-sample-{sample_index}.png'
        exp_out = out / f'experiment-{sample_key}.png'
        checked_copy(native / exp_name, exp_out, nm['images'][exp_name])
        entry = {'sample': sample_key, 'seconds': gm['matchedView']['waveComparisons' if clip == 'wave' else 'triggerClipComparisons'][suffix]['seconds'],
                 'gameSha256': expected_crop, 'nativeSha256': expected_native, 'experimentalSha256': nm['images'][exp_name],
                 'nativeComparison': capture.compare_renderers(regenerated, base_out),
                 'experimentalComparison': capture.compare_renderers(regenerated, exp_out)}
        if control:
            control_out = out / f'control-{sample_key}.png'
            checked_copy(control / exp_name, control_out, cm['images'][exp_name])
            entry['controlSha256'] = cm['images'][exp_name]
            entry['controlComparison'] = capture.compare_renderers(regenerated, control_out)
            entry['biasVersusControl'] = capture.image_difference(exp_out, control_out)
        results.append(entry)
    if (capture.digest(game_manifest_path) != game_before or capture.digest(native_manifest_path) != native_before or
        capture.digest(Path(__file__)) != runner_before or capture.digest(HERE / 'capture.py') != helper_before or
        (control and capture.digest(control_manifest_path) != control_before)):
        raise ValueError('input manifests changed during comparison')
    checked_copy(game_manifest_path, out / 'game-manifest.json', game_before)
    checked_copy(native_manifest_path, out / 'experimental-native-manifest.json', native_before)
    if control:
        checked_copy(control_manifest_path, out / 'control-native-manifest.json', control_before)
    report = {'status': 'experimental-control', 'scope': 'Two fixed-clock GUI clips, opaque unshaded control; not a production parity gate',
              'gameManifestSha256': game_before, 'experimentalNativeManifestSha256': native_before,
              'runnerSha256': runner_before, 'captureHelperSha256': helper_before,
              'experimentalGameDepth': experiment, 'vertexObservations': vertex_rows, 'edgeComparison': edge,
              'controlNativeManifestSha256': control_before, 'controlGameDepth': control_experiment,
              'controlVertexObservations': control_vertex_rows, 'results': results,
              'limitations': ['experimental native shader replaces depth calculation', 'game projection reconstruction is approximate',
                              'source hash is not a full worktree provenance record', 'not full GeckoLib compatibility']}
    (out / 'manifest.json').write_text(json.dumps(report, indent=2) + '\n')
    rows = ''.join('<tr><td>' + x['sample'] + '</td><td>' + str(x['nativeComparison']['overlapDifferentRgb']) +
                   '</td><td>' + str(x['experimentalComparison']['overlapDifferentRgb']) + '</td><td>' +
                   str(x['experimentalComparison']['gameOnlyForeground'] + x['experimentalComparison']['nativeOnlyForeground']) + '</td><td>' +
                   (str(x['biasVersusControl']['differentPixels']) if control else 'not supplied') + '</td></tr>' for x in results)
    bias_note = ('The experimental shader applies a one-ULP GUI Z bias; the separate control uses zero bias. Both remain nonproduction diagnostics.' if control else 'No unbiased perturbation control supplied.')
    vertex_table = ''.join('<tr><td>' + str(v['referenceQuad']) + '</td><td>' + str(v['referenceVertex']) +
                           '</td><td>' + str(v['gameGuiZ']) + '</td><td>' + str(v['experimentalGuiZ']) +
                           '</td><td>' + str(v['guiZFloatUlpDelta']) + '</td><td>' + str(v['gameGpuClipZ']) + '</td><td>' + str(v['experimentalClipZ']) + '</td><td>' + str(v['clipZFloatUlpDistance']) + '</td></tr>'
                           for v in vertex_rows)
    (out / 'index.html').write_text('''<!doctype html><html lang="en"><meta charset="utf-8"><title>Experimental depth reconstruction</title>
<style>body{font:16px system-ui;background:#20242a;color:#eee;margin:2rem}table{border-collapse:collapse}td,th{padding:.5rem;border:1px solid #69717a}main{display:flex;gap:1rem}figure{margin:0;max-width:32%}img{width:100%;image-rendering:pixelated}a{color:#a5d2ff}</style>
<h1>Experimental depth reconstruction</h1><p>''' + bias_note + '''</p><p>The game reference is a real Minecraft framebuffer. The experiment changes the Minosoft diagnostic shader and framebuffer to approximate game GUI depth; it is not the production renderer or an acceptance pass. Background pixels and alpha are excluded.</p>
<p>Shared-edge signed distance from the sampled pixel center: game ''' + format(edge['game']['signedDistancePixels'], '.8f') + ''' pixels; native ''' + format(edge['nativeSignedDistancePixels'], '.8f') + ''' pixels. Same side: ''' + str(edge['sameSide']) + '''; signed-distance difference: ''' + format(edge['signedDistanceDifferencePixels'], '.8f') + ''' pixels. Both positions come from separate transform-feedback probes, not the original draw programs.</p>
<p>Game raster state: ''' + str(edge['rasterState']['game']) + '''. Native raster state: ''' + str(edge['rasterState']['native']) + '''. Hypothetical nearest-grid rounding yields identical endpoints: ''' + str(edge['nearestGridModel']['sameEndpoints']) + '''. This model is not a measurement of driver rasterization.</p>
<table><thead><tr><th>Sample</th><th>Production native RGB differences</th><th>Experimental RGB differences</th><th>Experimental silhouette differences</th><th>Biased vs unbiased pixel differences</th></tr></thead><tbody>''' + rows + '''</tbody></table>
<h2>Disputed 0.25-second sample</h2><main><figure><img src="game-trigger-025.png"><figcaption>Minecraft</figcaption></figure><figure><img src="native-trigger-025.png"><figcaption>Native diagnostic</figcaption></figure><figure><img src="experiment-trigger-025.png"><figcaption>Experimental depth reconstruction</figcaption></figure></main>
<h2>Vertex depth inputs</h2><p>Game values come from the real GeckoLib renderer and its compiled vertex shader re-linked for GPU transform feedback. Experimental values use a separate test-only Minosoft shader; neither probe captures the original draw program's vertex outputs.</p><table><thead><tr><th>Quad</th><th>Reference vertex</th><th>Game GUI Z</th><th>Experimental GUI Z</th><th>GUI float ULP delta</th><th>Game probe clip Z</th><th>Experimental clip Z</th><th>Clip float ULP distance</th></tr></thead><tbody>''' + vertex_table + '''</tbody></table><p><a href="manifest.json">Manifest</a> · <a href="game-manifest.json">Game input manifest</a> · <a href="experimental-native-manifest.json">Experimental input manifest</a></p></html>''')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, KeyError, TypeError) as e:
        print(f'depth experiment failed: {e}', file=sys.stderr)
        sys.exit(1)
