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
"""Verify a captured exploratory live client session and build a static review."""
import argparse
import json
import math
import re
from pathlib import Path
import capture
import world_capture
import live_inputs

PHASE_TOLERANCE_SECONDS = .15
BONE_RESIDUAL_TOLERANCES = {'rootY': .05, 'armX': .05, 'armY': .065, 'armScaleX': .035}


def reference_phase(camera):
    pose = camera['renderCamera']['fixturePose']
    return ((pose['animationTick'] - pose['tickOffset']) / 20) % 2


def capture_controller(data, entity):
    scene = data.get('scene')
    entries = [e for e in scene.get('entities', []) if e.get('id') == entity['id'] and e.get('uuid') == entity['uuid']] if isinstance(scene, dict) else []
    if not isinstance(scene, dict) or scene.get('frame') != data.get('frame') or len(entries) != 1 or entries[0].get('contentControllersTruncated'):
        raise ValueError('Missing screenshot fixture controller observation')
    controllers = [c for c in entries[0].get('contentControllers', []) if c.get('currentClip') == 'animation.fixture.wave']
    if len(controllers) != 1 or type(controllers[0].get('elapsedSeconds')) not in (int, float) or not math.isfinite(controllers[0]['elapsedSeconds']) or controllers[0]['elapsedSeconds'] < 0:
        raise ValueError('Invalid screenshot fixture controller observation')
    return controllers[0]


def capture_entity_route(data, entity):
    scene = data.get('scene')
    entries = [e for e in scene.get('entities', []) if e.get('id') == entity['id'] and e.get('uuid') == entity['uuid']] if isinstance(scene, dict) else []
    if not isinstance(scene, dict) or scene.get('frame') != data.get('frame') or len(entries) != 1:
        raise ValueError('Missing screenshot fixture render route')
    draws = entries[0].get('contentLocalPositionDrawCalls')
    fallback = entries[0].get('contentLocalPositionFallbackCalls')
    if type(draws) is not int or draws < 1 or type(fallback) is not int or fallback != 0:
        raise ValueError('Fixture entity did not use the local-position render route')
    return {'localPositionDrawCalls': draws, 'localPositionFallbackCalls': fallback}


def validate_live_entity_phase(root, game, log, entity, client_camera, controller, bones):
    dimensions = (client_camera['width'], client_camera['height'])
    reference = world_capture.validate_entity_phase_frame(root, log, dimensions)
    if game.get('phaseMatchedEntity') != reference:
        raise ValueError('Matched entity reference evidence differs')
    target = reference['target']
    if (target['imageSha256'] != capture.digest(root/'minosoft-live.png')
        or target['metadataSha256'] != capture.digest(root/'minosoft-capture.json')
        or phase_difference(target['targetPhaseSeconds'], controller['elapsedSeconds']) > 1e-9):
        raise ValueError('Matched entity target does not identify the native frame')
    camera = reference['camera']; pose = camera['fixturePose']
    if pose['entityId'] != entity['id']:
        raise ValueError('Matched entity identity differs')
    native_capture = json.loads((root/'minosoft-capture.json').read_text())
    entries = [entry for entry in native_capture['scene']['entities'] if entry.get('id') == entity['id'] and entry.get('uuid') == entity['uuid']]
    native_yaw = entries[0].get('contentBodyYaw') if len(entries) == 1 else None
    expected_yaw = game.get('loopbackConfiguration', {}).get('entityYaw')
    if (type(native_yaw) not in (int,float) or not math.isfinite(native_yaw) or type(expected_yaw) is not int
        or expected_yaw not in (0,90,180,270)
        or abs((native_yaw - expected_yaw + 180) % 360 - 180) > .02
        or abs((pose['entityYaw'] - expected_yaw + 180) % 360 - 180) > .02):
        raise ValueError('Matched entity facing differs')
    eye_delta = {axis: client_camera['eye'][axis] - camera['eye'][axis] for axis in ('x','y','z')}
    projection_delta = [client_camera['projectionRowMajor'][i] - camera['projectionRowMajor'][i] for i in (0,5)]
    if any(abs(v) > .02 for v in eye_delta.values()) or any(abs(v) > .0001 for v in projection_delta):
        raise ValueError('Matched entity camera differs')
    ref_phase = ((pose['animationTick'] - pose['tickOffset']) / 20) % 2
    native_phase = controller['elapsedSeconds'] % 2
    channels = converted_bone_channels(bones)
    delta = {key: channels[key] - pose[key] for key in BONE_RESIDUAL_TOLERANCES}
    _, residual = bone_residuals(ref_phase, native_phase, delta)
    if any(abs(residual[k]) > tolerance for k,tolerance in BONE_RESIDUAL_TOLERANCES.items()):
        raise ValueError('Matched entity pose residual differs')
    comparison = compare_block_diagnostic_masks(root/'minecraft-world-entity-phase-matched.png', root/'minosoft-live.png')
    return {'phaseDifferenceSeconds': reference['phaseDifferenceSeconds'], 'toleranceSeconds': .012,
            'entityYawDegrees': expected_yaw, 'minosoftBodyYawDegrees': native_yaw, 'minecraftRendererYawDegrees': pose['entityYaw'],
            'eyeDelta': eye_delta, 'projectionScaleDelta': projection_delta, 'boneChannelResidual': residual,
            'minecraftImageSha256': reference['imageSha256'], 'visualComparison': comparison,
            'scope': 'Asynchronous phase-targeted frames; diagnostic color masks, not pixel parity'}


def capture_bones(data, entity):
    entries = [e for e in data['scene']['entities'] if e.get('id') == entity['id'] and e.get('uuid') == entity['uuid']]
    pose = entries[0].get('contentPose') if len(entries) == 1 else None
    if not isinstance(pose, dict) or pose.get('truncated') is not False or not isinstance(pose.get('bones'), list):
        raise ValueError('Missing or truncated screenshot fixture pose')
    bones = {b.get('path'): b for b in pose['bones'] if isinstance(b, dict)}
    if len(bones) != len(pose['bones']) or not {'root', 'root/arm'} <= bones.keys():
        raise ValueError('Missing screenshot fixture bones')
    for name in ('root', 'root/arm'):
        bone = bones[name]
        part, pivot = bone.get('part'), bone.get('pivot')
        if (not isinstance(part, dict) or not isinstance(pivot, dict)
            or any(type(part.get(k)) not in (int, float) or not math.isfinite(part[k]) for k in ('rx', 'ry', 'ty', 'sx'))
            or type(pivot.get('y')) not in (int, float) or not math.isfinite(pivot['y'])):
            raise ValueError('Invalid screenshot fixture bone properties')
    return {name: bones[name] for name in ('root', 'root/arm')}


def phase_difference(reference, client):
    distance = abs(reference % 2 - client % 2)
    return min(distance, 2 - distance)


def validate_wave_fixture():
    wave = json.loads((capture.EXPLICIT / 'fixture.animation.json').read_text())['animations']['animation.fixture.wave']
    expected = {
        'root': {'rotation': {'0.0': [0, 0, 0], '1.0': [0, -90, 0], '2.0': [0, 0, 0]}},
        'arm': {'rotation': {'0.0': [0, 0, 0], '1.0': [-90, 0, 0], '2.0': [0, 0, 0]},
                'position': {'0.0': [0, 0, 0], '1.0': [0, 2, 0], '2.0': [0, 0, 0]},
                'scale': {'0.0': [1, 1, 1], '1.0': [2, 1, 1], '2.0': [1, 1, 1]}},
    }
    if wave.get('loop') is not True or wave.get('animation_length') != 2 or wave.get('bones') != expected:
        raise ValueError('Diagnostic wave fixture no longer matches bone comparison contract')


def converted_bone_channels(bones):
    root = bones['root']['part']
    arm = bones['root/arm']
    part = arm['part']
    return {'rootY': root['ry'], 'armX': -part['rx'],
            'armY': part['ty'] - arm['pivot']['y'] * 16, 'armScaleX': part['sx']}


def captured_draw_matrices(bones):
    """Retain bounded native draw inputs; these alone do not prove GPU output."""
    result = {}; ids = set()
    for path in ('root', 'root/arm'):
        bone = bones[path]; index = bone.get('transformId'); matrix = bone.get('renderMatrixColumnMajor')
        if (type(index) is not int or index not in range(128) or index in ids
            or not isinstance(matrix, list) or len(matrix) != 16
            or any(type(v) not in (int, float) or not math.isfinite(v) for v in matrix)
            or any(abs(matrix[i] - target) > 1e-6 for i, target in ((3,0), (7,0), (11,0), (15,1)))):
            raise ValueError('Invalid captured native draw matrix')
        ids.add(index); result[path] = {'transformId': index, 'columnMajor': matrix}
    return result


def bone_residuals(reference, client, observed):
    # The pinned fixture uses linear 0→1→0 channels over its two-second loop.
    value = lambda phase: min(phase % 2, 2 - phase % 2)
    delta = value(client) - value(reference)
    expected = {'rootY': delta * math.pi / 2, 'armX': delta * math.pi / 2,
                'armY': delta * 2, 'armScaleX': delta}
    return expected, {key: observed[key] - expected[key] for key in expected}


def magenta(path):
    width, height, channels, rows = capture.pixels(path)
    count = sum(row[i] > 120 and row[i + 1] < 80 and row[i + 2] > 120
                for row in rows for i in range(0, len(row), channels))
    return {'width': width, 'height': height, 'magentaPixels': count}


def diagnostic_hue(red, green, blue):
    if red > 120 and green < 80 and blue > 120:
        return 'magenta'
    if red > 180 and green < 70 and blue < 70:
        return 'red'
    if red > 170 and green > 150 and blue < 55:
        return 'yellow'
    if red < 55 and green < 80 and blue > 150:
        return 'blue'
    return None


def diagnostic_counts(path):
    width, height, channels, rows = capture.pixels(path)
    counts = {name: 0 for name in ('magenta', 'red', 'yellow', 'blue')}
    for row in rows[int(height * .35):int(height * .85)]:
        for x in range(int(width * .35), int(width * .65)):
            i = x * channels
            hue = diagnostic_hue(*row[i:i + 3])
            if hue is not None:
                counts[hue] += 1
    return counts


def diagnostic_overlap(before, after, hue):
    width, height, channels, first = capture.pixels(before)
    width2, height2, channels2, second = capture.pixels(after)
    if (width, height, channels) != (width2, height2, channels2):
        raise ValueError('Before and after frame dimensions differ')
    visible = overlap = 0
    for row, other in zip(first[int(height * .35):int(height * .85)], second[int(height * .35):int(height * .85)]):
        for x in range(int(width * .35), int(width * .65)):
            i = x * channels
            if diagnostic_hue(*row[i:i + 3]) == hue:
                visible += 1
                if diagnostic_hue(*other[i:i + 3]) == hue:
                    overlap += 1
    return {'hue': hue, 'beforePixels': visible, 'remainingPixels': overlap}


def compare_block_diagnostic_masks(reference, client):
    width, height, channels, game = capture.pixels(reference)
    width2, height2, channels2, native = capture.pixels(client)
    if (width, height, channels) != (width2, height2, channels2):
        raise ValueError('Block comparison frame dimensions differ')
    a = b = both = same = 0
    for y in range(int(height * .35), int(height * .85)):
        for x in range(int(width * .35), int(width * .65)):
            i = x * channels
            first = diagnostic_hue(*game[y][i:i + 3])
            second = diagnostic_hue(*native[y][i:i + 3])
            a += first is not None
            b += second is not None
            both += first is not None and second is not None
            same += first is not None and first == second
    if not a or not b:
        raise ValueError('Block visual comparison has an empty diagnostic mask')
    return {'minecraftPixels': a, 'minosoftPixels': b, 'intersectionPixels': both,
            'sameHuePixels': same, 'unionPixels': a + b - both,
            'intersectionOverUnion': both / (a + b - both),
            'scope': 'diagnostic color masks in asynchronous phase-matched frames; not exact pixel parity'}


def validate_live_visual_facings(root, game, log):
    reference = world_capture.validate_visual_facing_ladder(log, root)
    if game.get('visualFacingLadder') != reference:
        raise ValueError('Minecraft visual facing ladder differs')
    position = dict(zip(('x', 'y', 'z'), reference['position']))
    views = []
    for view in reference['views']:
        facing = view['facing']
        image = root/f'minosoft-block-view-{facing}.png'
        metadata_path = root/f'minosoft-block-view-{facing}-capture.json'
        metadata = json.loads(metadata_path.read_text())
        state_path = root/f'minosoft-facing-{facing}.json'
        renderer_path = root/f'minosoft-facing-renderer-{facing}.json'
        state = json.loads(state_path.read_text())
        renderer = json.loads(renderer_path.read_text())
        prep = json.loads((root/f'minosoft-block-view-{facing}-preparation.json').read_text())
        marker = json.loads((root/f'release-facing-{facing}').read_text())
        if (state.get('min') != position or state.get('max') != position or state.get('volume') != 1
            or state.get('notLoaded') != 0 or state.get('palette') != [f'gecko_reference:clock_block[facing={facing}]']
            or state.get('runs') != [[0, 1]]):
            raise ValueError(f'Live facing state differs: {facing}')
        renderers = renderer.get('visibleRenderers')
        if (renderer.get('position') != position or renderer.get('entityType') != 'FabricGeckoBlockEntity'
            or not isinstance(renderers, list) or len(renderers) != 1 or renderers[0].get('type') != 'GeckoLibBlockEntityRenderer'
            or renderers[0].get('facing') != facing or renderers[0].get('currentEntity') is not True
            or renderers[0].get('model') != 'gecko_reference:geo/fixture-explicit.geo.json'
            or type(renderers[0].get('drawCalls')) is not int or renderers[0]['drawCalls'] < 1
            or type(renderers[0].get('localPositionDrawCalls')) is not int or renderers[0]['localPositionDrawCalls'] < 1
            or type(renderers[0].get('localPositionFallbackCalls')) is not int or renderers[0]['localPositionFallbackCalls'] != 0
            or type(renderer.get('frame')) is not int or type(metadata.get('frame')) is not int or renderer['frame'] < metadata['frame']):
            raise ValueError(f'Live facing renderer differs: {facing}')
        if prep.get('overlaysCleared') is not True or prep.get('hudEnabled') is not False or prep.get('armSuppressed') is not True:
            raise ValueError(f'Facing visual preparation differs: {facing}')
        image_hash = capture.digest(image)
        if metadata.get('sha256') != image_hash or metadata.get('verifiedSha256') != image_hash:
            raise ValueError(f'Facing frame fingerprint differs: {facing}')
        scene = metadata.get('scene')
        entries = [e for e in scene.get('blockEntities', []) if e.get('position') == position] if isinstance(scene, dict) else []
        if not isinstance(scene, dict) or scene.get('frame') != metadata['frame'] or len(entries) != 1:
            raise ValueError(f'Missing facing pose in frame: {facing}')
        camera = scene.get('camera')
        if (not isinstance(camera, dict) or any(type(camera.get(k)) not in (int, float) or not math.isfinite(camera[k])
            or abs(camera[k] - view['camera'][k]) > .02 for k in ('x', 'y', 'z', 'yaw', 'pitch'))):
            raise ValueError(f'Facing cameras are not aligned: {facing}')
        reference_camera = view['camera']['renderCamera']
        dimensions = (reference_camera['width'], reference_camera['height'])
        sampled = world_capture.validate_render_camera(metadata.get('camera'), dimensions)
        if sampled.get('sampleFrame') != metadata['frame']:
            raise ValueError(f'Facing camera sample frame differs: {facing}')
        eye_delta = {axis: sampled['eye'][axis] - reference_camera['eye'][axis] for axis in ('x', 'y', 'z')}
        projection_delta = [sampled['projectionRowMajor'][i] - reference_camera['projectionRowMajor'][i] for i in (0, 5)]
        if any(abs(delta) > .02 for delta in eye_delta.values()) or any(abs(delta) > .0001 for delta in projection_delta):
            raise ValueError(f'Facing rendered camera differs: {facing}')
        entry = entries[0]
        controllers = entry.get('controllers')
        if (entry.get('facing') != facing or entry.get('model') != 'gecko_reference:geo/fixture-explicit.geo.json'
            or type(entry.get('localPositionDrawCalls')) is not int or entry['localPositionDrawCalls'] < 1
            or type(entry.get('localPositionFallbackCalls')) is not int or entry['localPositionFallbackCalls'] != 0
            or renderers[0]['localPositionDrawCalls'] < entry['localPositionDrawCalls']
            or entry.get('controllerCount') != 1 or entry.get('controllersTruncated') is not False
            or not isinstance(controllers, list) or len(controllers) != 1 or controllers[0].get('currentClip') != 'animation.fixture.wave'):
            raise ValueError(f'Facing frame controller differs: {facing}')
        phase = controllers[0].get('elapsedSeconds')
        if type(phase) not in (int, float) or not math.isfinite(phase) or phase < 0:
            raise ValueError(f'Invalid facing phase: {facing}')
        expected_marker = {'imageSha256': image_hash, 'metadataSha256': capture.digest(metadata_path),
                           'stateSha256': capture.digest(state_path), 'rendererSha256': capture.digest(renderer_path),
                           'targetPhaseSeconds': phase % 2}
        if marker != expected_marker:
            raise ValueError(f'Facing capture barrier differs: {facing}')
        ref_pose = view['pose']
        ref_phase = ((ref_pose['animationTick'] - ref_pose['tickOffset']) / 20) % 2
        if phase_difference(ref_phase, phase) > .040001:
            raise ValueError(f'Facing capture phase differs: {facing}')
        bones = capture_bones({'scene': {'entities': [{'id': 0, 'uuid': 'block', 'contentPose': entry.get('pose')}]}}, {'id': 0, 'uuid': 'block'})
        matrices = captured_draw_matrices(bones)
        channels = converted_bone_channels(bones)
        delta = {key: channels[key] - ref_pose[key] for key in BONE_RESIDUAL_TOLERANCES}
        _, residual = bone_residuals(ref_phase, phase, delta)
        if any(abs(residual[k]) > tolerance for k, tolerance in BONE_RESIDUAL_TOLERANCES.items()):
            raise ValueError(f'Facing pose differs: {facing}: {residual}')
        comparison = compare_block_diagnostic_masks(root/f'minecraft-facing-view-{facing}.png', image)
        views.append({'facing': facing, 'phaseDifferenceSeconds': phase_difference(ref_phase, phase),
                      'cameraComparison': {'eyeDelta': eye_delta, 'projectionScaleDelta': projection_delta, 'viewport': list(dimensions)},
                      'localPositionDrawCalls': entry['localPositionDrawCalls'], 'localPositionFallbackCalls': entry['localPositionFallbackCalls'],
                      'boneChannelResidual': residual, 'nativeRenderTransforms': matrices, 'visualComparison': comparison})
    return {'position': reference['position'], 'views': views,
            'scope': 'six live block states and phase-matched rendered frames; masks are exploratory, not pixel parity'}


def validate_client_fog(fog, frame):
    if not isinstance(fog, dict) or set(fog) != {'sampleFrame', 'enabled', 'shape', 'start', 'end', 'colorRgba'}:
        raise ValueError('Missing or malformed Minosoft fog sample')
    if (type(fog['sampleFrame']) is not int or fog['sampleFrame'] != frame or type(fog['enabled']) is not bool
        or type(fog['shape']) is not int or fog['shape'] not in (0, 1)
        or any(type(fog[k]) not in (int, float) or not math.isfinite(fog[k]) for k in ('start', 'end'))
        or fog['end'] < fog['start']):
        raise ValueError('Invalid Minosoft fog sample')
    color = fog['colorRgba']
    if color is not None and (not isinstance(color, list) or len(color) != 4 or any(type(c) is not int or not 0 <= c <= 255 for c in color)):
        raise ValueError('Invalid Minosoft fog color')
    return fog


def validate_reference_fog(game, log):
    reference_inputs = capture.INPUTS + [Path(world_capture.__file__).resolve(), Path(world_capture.network_probe.__file__).resolve()]
    if (game.get('geckoSha512') != capture.GECKO_SHA512
        or game.get('inputsSha256') != {str(path.relative_to(capture.ROOT)): capture.digest(path) for path in reference_inputs}):
        raise ValueError('Minecraft reference source fingerprints are stale or incomplete')
    observation = world_capture.parse_fog_observation(log)
    uniform = world_capture.parse_fog_uniform(log, observation)
    if (game.get('fogObservation') != observation or game.get('fogUniform') != uniform
        or game.get('fogColor') != world_capture.parse_fog_color(log)
        or game.get('worldEnvironment') != world_capture.parse_world_environment(log, game.get('loopbackConfiguration', {}).get('fixedTime'), game.get('loopbackConfiguration', {}).get('fixedWeather', 'clear'))
        or game.get('worldBiome') != world_capture.parse_world_biome(log)
        or game.get('fogInputs') != world_capture.parse_fog_inputs(log)
        or game.get('noonFogBlend') != world_capture.verify_noon_fog_blend(game['fogInputs'], game['fogColor'], observation, game.get('loopbackConfiguration', {}).get('renderDistance'), game.get('loopbackConfiguration', {}).get('fixedTime'), game.get('loopbackConfiguration', {}).get('fixedWeather', 'clear'))
        or game.get('drawMatrices') != world_capture.parse_draw_matrices(log)
        or game.get('fogEffects') != world_capture.parse_fog_effects(log)
        or game.get('fogDistances') != world_capture.parse_fog_distances(log)):
        raise ValueError('Minecraft fog and matrix evidence differs from the client log')
    return {**uniform, 'colorRgba': game['fogColor']['rgba'], 'biome': game['worldBiome']}


def compare_fog_state(client, reference):
    result = {'minosoft': client, 'minecraft': reference,
              'shapeMatches': client['shape'] == reference['shape'],
              'startDelta': client['start'] - reference['start'],
              'endDelta': client['end'] - reference['end'],
              'colorDelta': None if client['colorRgba'] is None else [a / 255.0 - b for a, b in zip(client['colorRgba'], reference['colorRgba'])],
              'scope': 'independent render-state observations; not synchronized frame or pixel parity'}
    if not client['enabled'] or not result['shapeMatches'] or abs(result['startDelta']) > 0.1 or abs(result['endDelta']) > 0.1:
        raise ValueError('Live fog shape or distances do not match the reference')
    if result['colorDelta'] is None or any(abs(value) > 2.0 / 255.0 for value in result['colorDelta']):
        raise ValueError('Live fog color does not match the fixed-environment reference')
    return result


def validate_phase_search(search, selected_frame, selected_delta, selected_counts):
    if not isinstance(search, dict) or set(search) != {'selectedAttempt', 'samples'}:
        raise ValueError('Missing or malformed phase-search evidence')
    selected, samples = search['selectedAttempt'], search['samples']
    if type(selected) is not int or not isinstance(samples, list) or not 0 <= selected < 32 or len(samples) != selected + 1:
        raise ValueError('Invalid phase-search selection')
    for index, sample in enumerate(samples):
        if (not isinstance(sample, dict) or set(sample) != {'attempt', 'frame', 'phaseDifference', 'visible', 'phaseMatches', 'diagnosticCounts', 'imageSha256', 'metadataSha256'}
            or type(sample['attempt']) is not int or sample['attempt'] != index or type(sample['frame']) is not int or sample['frame'] < 0
            or type(sample['visible']) is not bool or type(sample['phaseMatches']) is not bool
            or type(sample['phaseDifference']) not in (int, float) or not math.isfinite(sample['phaseDifference'])
            or not 0 <= sample['phaseDifference'] <= 1
            or sample['phaseMatches'] != (sample['phaseDifference'] <= PHASE_TOLERANCE_SECONDS)):
            raise ValueError('Invalid phase-search sample')
        if any(not isinstance(sample[k], str) or re.fullmatch(r'[0-9a-f]{64}', sample[k]) is None for k in ('imageSha256', 'metadataSha256')):
            raise ValueError('Invalid phase-search fingerprints')
        counts = sample['diagnosticCounts']
        if (not isinstance(counts, dict) or set(counts) != {'magenta', 'red', 'yellow', 'blue'}
            or any(type(value) is not int or not 0 <= value <= 100_000_000 for value in counts.values())
            or sample['visible'] != (max(counts.values()) >= 100)):
            raise ValueError('Invalid phase-search visibility measurements')
        if index < selected and sample['visible'] and sample['phaseMatches']:
            raise ValueError('Phase search skipped an eligible earlier sample')
    last = samples[-1]
    if (not last['visible'] or not last['phaseMatches'] or last['frame'] != selected_frame
        or abs(last['phaseDifference'] - selected_delta) > 1e-6 or last['diagnosticCounts'] != selected_counts):
        raise ValueError('Selected phase-search sample does not match the capture')
    return search


def verify_phase_candidates(root, search, reference_pose, entity):
    """Recompute each retained candidate's image measurements and controller phase."""
    target = reference_phase(reference_pose)
    for sample in search['samples']:
        index = sample['attempt']
        image = root / 'phase-candidates' / f'{index:02}.png'
        metadata_path = root / 'phase-candidates' / f'{index:02}.json'
        if capture.digest(image) != sample['imageSha256'] or capture.digest(metadata_path) != sample['metadataSha256']:
            raise ValueError('Phase-search candidate fingerprint differs')
        metadata = json.loads(metadata_path.read_text())
        if (metadata.get('sha256') != sample['imageSha256'] or metadata.get('verifiedSha256') != sample['imageSha256']
            or metadata.get('frame') != sample['frame'] or diagnostic_counts(image) != sample['diagnosticCounts']):
            raise ValueError('Phase-search candidate image or metadata differs')
        controller = capture_controller(metadata, entity)
        if abs(phase_difference(target, controller['elapsedSeconds']) - sample['phaseDifference']) > 1e-6:
            raise ValueError('Phase-search candidate controller phase differs')
    return True


def validate_client_environment(environment, frame, weather='clear'):
    if not isinstance(environment, dict) or set(environment) != {'sampleFrame', 'timeOfDay', 'rain', 'thunder'}:
        raise ValueError('Missing or malformed Minosoft world environment')
    if weather not in ('clear', 'thunder'):
        raise ValueError('Invalid live fixture weather')
    if (type(environment['sampleFrame']) is not int or environment['sampleFrame'] != frame
        or type(environment['timeOfDay']) is not int or environment['timeOfDay'] != 6000
        or any(type(environment[k]) not in (int, float) or not math.isfinite(environment[k])
               or not (0.99 <= environment[k] <= 1.0 if weather == 'thunder' else environment[k] == 0) for k in ('rain', 'thunder'))):
        raise ValueError('Minosoft world environment does not match the fixed fixture')
    return environment


def validate_client_biome(biome, frame):
    if not isinstance(biome, dict) or set(biome) != {'sampleFrame', 'identifier', 'fogRgb', 'skyRgb', 'scope'}:
        raise ValueError('Missing or malformed Minosoft biome observation')
    if (type(biome['sampleFrame']) is not int or biome['sampleFrame'] != frame
        or biome['identifier'] is not None and not isinstance(biome['identifier'], str)
        or any(biome[k] is not None and (type(biome[k]) is not int or not 0 <= biome[k] <= 0xffffff) for k in ('fogRgb', 'skyRgb'))
        or biome['scope'] != 'camera entity physics position; not the blended eye-position sample'):
        raise ValueError('Invalid Minosoft biome observation')
    return biome


def validate_live_block_evidence(root, game, log):
    validate_wave_fixture()
    if game.get('loopbackConfiguration', {}).get('blockBarrier') is not True:
        raise ValueError('Live block lifecycle did not use capture barriers')
    placed = world_capture.validate_placed_block(log, root/'minecraft-world-block.png', root/'minecraft-world-block-removed.png')
    if (game.get('placedBlock') != placed
        or game.get('placedGeometry') != world_capture.validate_placed_geometry(log)
        or game.get('blockLightUniforms') != world_capture.validate_block_light_uniforms(log, root)
        or game.get('placedPose') != world_capture.validate_placed_pose(log)
        or game.get('placedNormals') != world_capture.validate_placed_normals(log, game['placedPose'])
        or game.get('reflectedNormalPacking') != world_capture.validate_reflected_normal_packing(log)
        or game.get('scaleNormalLadder') != world_capture.validate_scale_normal_ladder(log)
        or game.get('cameraNormalLadder') != world_capture.validate_camera_normal_ladder(log)
        or game.get('reflectedGeckoDraw') != world_capture.validate_reflected_gecko_draw(log)
        or game.get('placedVertices') != world_capture.validate_placed_vertices(log, game['placedPose'])
        or game.get('blockFacingMatrices') != world_capture.validate_block_facing_matrices(log)
        or game.get('blockPackets') != world_capture.validate_block_packets(log, root, placed['position'])
        or game.get('blockPalette') != world_capture.validate_block_palette(root/'minecraft-block-palette.json', log, game['blockPackets'])
        or game.get('facingPackets') != world_capture.validate_facing_packets(log, root)
        or game.get('fabricDirect') != world_capture.validate_fabric_direct(log, root)):
        raise ValueError('Minecraft block registry or packet evidence differs')
    if game.get('commandArguments') != world_capture.validate_command_arguments((root/'minecraft-command-arguments.json').read_bytes(), log):
        raise ValueError('Minecraft command argument registry differs')
    position = dict(zip(('x', 'y', 'z'), placed['position']))
    for filename, expected in (('minosoft-block-present.json', 'gecko_reference:clock_block[facing=north]'), ('minosoft-block-removed.json', 'minecraft:air')):
        sample = json.loads((root/filename).read_text())
        if sample.get('min') != position or sample.get('max') != position or sample.get('volume') != 1 or sample.get('notLoaded') != 0 or sample.get('palette') != [expected] or sample.get('runs') != [[0, 1]]:
            raise ValueError(f'Minosoft block observation differs: {filename}')
    present = json.loads((root/'minosoft-block-renderer-present.json').read_text())
    removed = json.loads((root/'minosoft-block-renderer-removed.json').read_text())
    renderer = present.get('visibleRenderers')
    if (present.get('position') != position or present.get('entityType') != 'FabricGeckoBlockEntity'
        or not isinstance(renderer, list) or len(renderer) != 1 or renderer[0].get('type') != 'GeckoLibBlockEntityRenderer'
        or renderer[0].get('currentEntity') is not True or renderer[0].get('model') != 'gecko_reference:geo/fixture-explicit.geo.json'
        or type(renderer[0].get('drawCalls')) is not int or renderer[0]['drawCalls'] < 1
        or type(renderer[0].get('localPositionDrawCalls')) is not int or renderer[0]['localPositionDrawCalls'] < 1
        or type(renderer[0].get('localPositionFallbackCalls')) is not int or renderer[0]['localPositionFallbackCalls'] != 0
        or removed.get('position') != position or removed.get('entityType') is not None or removed.get('visibleRenderers') != []):
        raise ValueError('Minosoft block-entity renderer lifecycle differs')
    for name in ('present', 'removed'):
        image = root/f'minosoft-block-{name}.png'
        metadata = json.loads((root/f'minosoft-block-{name}-capture.json').read_text())
        preparation = json.loads((root/f'minosoft-block-{name}-preparation.json').read_text())
        if preparation.get('overlaysCleared') is not True or preparation.get('hudEnabled') is not False or preparation.get('armSuppressed') is not True:
            raise ValueError('Minosoft block visual preparation differs')
        if metadata.get('sha256') != capture.digest(image) or metadata.get('verifiedSha256') != metadata.get('sha256'):
            raise ValueError('Minosoft block frame hash differs')
        state_file = root/f'minosoft-block-{name}.json'
        renderer_file = root/f'minosoft-block-renderer-{name}.json'
        barrier = json.loads((root/f'release-block-{name}').read_text())
        expected_barrier = {'imageSha256': capture.digest(image), 'stateSha256': capture.digest(state_file),
                            'rendererSha256': capture.digest(renderer_file),
                            'metadataSha256': capture.digest(root/f'minosoft-block-{name}-capture.json')}
        if name == 'present':
            expected_barrier['targetPhaseSeconds'] = barrier.get('targetPhaseSeconds')
        if barrier != expected_barrier:
            raise ValueError('Live block capture barrier differs')
        observed = present if name == 'present' else removed
        if type(metadata.get('frame')) is not int or type(observed.get('frame')) is not int or observed['frame'] < metadata['frame']:
            raise ValueError('Minosoft block state was not observed after its frame')
        width, height, _, _ = capture.pixels(image)
        if width < 256 or height < 256:
            raise ValueError('Minosoft block frame is too small')
    metadata = json.loads((root/'minosoft-block-present-capture.json').read_text())
    scene = metadata.get('scene')
    entries = [e for e in scene.get('blockEntities', []) if e.get('position') == position] if isinstance(scene, dict) else []
    if not isinstance(scene, dict) or scene.get('frame') != metadata.get('frame') or len(entries) != 1:
        raise ValueError('Missing placed block pose at Minosoft capture')
    entry = entries[0]
    controllers = entry.get('controllers')
    if (entry.get('model') != 'gecko_reference:geo/fixture-explicit.geo.json' or entry.get('drawCalls', 0) < 1
        or type(entry.get('localPositionDrawCalls')) is not int or entry['localPositionDrawCalls'] < 1
        or type(entry.get('localPositionFallbackCalls')) is not int or entry['localPositionFallbackCalls'] != 0
        or renderer[0]['localPositionDrawCalls'] < entry['localPositionDrawCalls']
        or entry.get('controllerCount') != 1 or entry.get('controllersTruncated') is not False
        or not isinstance(controllers, list) or len(controllers) != 1
        or controllers[0].get('currentClip') != 'animation.fixture.wave'):
        raise ValueError('Invalid placed block controller at Minosoft capture')
    client_phase = controllers[0].get('elapsedSeconds')
    if type(client_phase) not in (int, float) or not math.isfinite(client_phase) or client_phase < 0:
        raise ValueError('Invalid placed block animation phase')
    bones = capture_bones({'scene': {'entities': [{'id': 0, 'uuid': 'block', 'contentPose': entry.get('pose')}]}}, {'id': 0, 'uuid': 'block'})
    matrices = captured_draw_matrices(bones)
    client_channels = converted_bone_channels(bones)
    reference = game['placedPose']
    reference_phase = ((reference['animationTick'] - reference['tickOffset']) / 20) % 2
    target = json.loads((root/'release-block-present').read_text()).get('targetPhaseSeconds')
    if (type(target) not in (int, float) or not math.isfinite(target) or abs(target - client_phase % 2) > 1e-7
        or phase_difference(reference_phase, target) > .040001):
        raise ValueError('Minecraft block capture did not match the Minosoft phase')
    delta = {key: client_channels[key] - reference[key] for key in BONE_RESIDUAL_TOLERANCES}
    expected, residual = bone_residuals(reference_phase, client_phase, delta)
    if any(abs(residual[k]) > tolerance for k, tolerance in BONE_RESIDUAL_TOLERANCES.items()):
        raise ValueError(f'Placed block animation pose differs after phase correction: {residual}')
    pose_comparison = {'referencePhaseSeconds': reference_phase, 'minosoftPhaseSeconds': client_phase,
                       'referenceDraw': reference['draw'], 'minosoftFrame': metadata['frame'],
                       'boneChannelDelta': delta, 'expectedPhaseDelta': expected, 'boneChannelResidual': residual,
                       'nativeRenderTransforms': matrices,
                       'phaseDifferenceSeconds': phase_difference(reference_phase, client_phase),
                       'scope': 'phase-matched actual-render pose samples, corrected for remaining fixture phase difference; not pixel parity'}
    colors = diagnostic_counts(root/'minosoft-block-present.png')
    hue = max(colors, key=colors.get)
    visibility = diagnostic_overlap(root/'minosoft-block-present.png', root/'minosoft-block-removed.png', hue)
    if visibility['beforePixels'] < 100 or visibility['remainingPixels'] > visibility['beforePixels'] // 20:
        raise ValueError(f'Minosoft diagnostic block is not visibly removed: {visibility}')
    visual_comparison = compare_block_diagnostic_masks(root/'minecraft-world-block.png', root/'minosoft-block-present.png')
    facing_ladder = validate_live_visual_facings(root, game, log)
    client_log = (root/'live-minosoft-runner.log').read_text(errors='replace')
    if not re.search(r'FABRIC_REMOTE_REGISTRY_SYNCED[^\n]*blockStatesMapped=true', client_log):
        raise ValueError('Live Minosoft did not report block-state mapping during Fabric configuration')
    if 'CommandsS2CP.readCommandNode' in client_log:
        raise ValueError('Live command tree could not be decoded')
    return {'position': placed['position'], 'present': 'gecko_reference:clock_block[facing=north]', 'removed': 'minecraft:air',
            'renderer': renderer[0]['type'], 'drawCalls': renderer[0]['drawCalls'],
            'localPositionDrawCalls': entry['localPositionDrawCalls'], 'localPositionFallbackCalls': entry['localPositionFallbackCalls'],
            'visibility': visibility, 'animationComparison': pose_comparison,
            'visualComparison': visual_comparison,
            'visualFacingLadder': facing_ladder,
            'scope': 'Live block state and renderer lifecycle after acceptance-only state-order registration; no cross-client pixel parity'}


def validate_reference_frames(game, log):
    lifecycle = game.get('lifecycle')
    if not isinstance(lifecycle, dict) or game.get('frameRecords') != world_capture.validate_world_frames(log, lifecycle):
        raise ValueError('Minecraft completed-frame evidence differs from the client log')


def verify_block_report(root):
    """Recompute a retained block-only result against current source and raw evidence."""
    result = json.loads((root / 'live-block-result.json').read_text())
    game = json.loads((root / 'manifest.json').read_text())
    log = (root / 'client.log').read_text(errors='replace')
    hashes = live_inputs.selected_hashes()
    if result.get('sourceSha256') != hashes or result.get('manifestSha256') != capture.digest(root / 'manifest.json'):
        raise ValueError('Block report source or manifest fingerprints differ')
    reference_inputs = capture.INPUTS + [Path(world_capture.__file__).resolve(), Path(world_capture.network_probe.__file__).resolve()]
    if (game.get('geckoSha512') != capture.GECKO_SHA512
        or game.get('inputsSha256') != {str(path.relative_to(capture.ROOT)): capture.digest(path) for path in reference_inputs}):
        raise ValueError('Minecraft reference source fingerprints are stale or incomplete')
    fixture_root = 'src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror/'
    for name in ('fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
        key = fixture_root + name
        if not hashes.get(key) or hashes[key] != game['inputsSha256'].get(key):
            raise ValueError('Live block fixture differs from Minecraft input')
    if (game.get('status') != 'exploratory' or game.get('lifecycle') != world_capture.validate_log(log)
        or game.get('loopbackConfiguration', {}).get('offline') is not True
        or game.get('loopbackStatus', {}).get('protocol') != 765):
        raise ValueError('Minecraft loopback lifecycle differs')
    validate_reference_frames(game, log)
    if game.get('entityLightUniforms') != world_capture.validate_entity_light_uniforms(log, root):
        raise ValueError('Minecraft entity lighting evidence differs')
    definitions = (root / 'minecraft-world-entity-types.json').read_bytes()
    if game.get('entityDefinitions') != world_capture.validate_entity_definitions(definitions, log):
        raise ValueError('Minecraft entity definitions differ')
    observed = validate_live_block_evidence(root, game, log)
    expected = {**observed, 'status': 'observed', 'sourceSha256': hashes,
                'manifestSha256': capture.digest(root / 'manifest.json')}
    if result != expected:
        raise ValueError('Retained block result differs from recomputed evidence')
    return result


def verify(root):
    validate_wave_fixture()
    game = json.loads((root / 'manifest.json').read_text())
    log = (root / 'client.log').read_text(errors='replace')
    if game.get('status') != 'exploratory' or game.get('lifecycle') != world_capture.validate_log(log):
        raise ValueError('Minecraft world lifecycle differs')
    validate_reference_frames(game, log)
    if game.get('entityLightUniforms') != world_capture.validate_entity_light_uniforms(log, root):
        raise ValueError('Minecraft entity lighting evidence differs')
    reference_fog = validate_reference_fog(game, log)
    definitions = (root / 'minecraft-world-entity-types.json').read_bytes()
    if game.get('entityDefinitions') != world_capture.validate_entity_definitions(definitions, log):
        raise ValueError('Minecraft entity definitions differ')
    block_evidence = validate_live_block_evidence(root, game, log) if game.get('placedBlock') is not None else None
    if not game.get('loopbackConfiguration', {}).get('offline') or game.get('loopbackStatus', {}).get('protocol') != 765:
        raise ValueError('Expected offline loopback fixture')
    if not game.get('loopbackConfiguration', {}).get('alignRemote'):
        raise ValueError('Expected reference camera alignment')
    if game.get('loopbackConfiguration', {}).get('renderDistance') != 10:
        raise ValueError('Expected the pinned Minecraft render distance')
    if game.get('loopbackConfiguration', {}).get('fixedTime') != 6000:
        raise ValueError('Expected the fixed Minecraft world time')
    weather = game.get('loopbackConfiguration', {}).get('fixedWeather', 'clear')
    if weather not in ('clear', 'thunder'):
        raise ValueError('Expected a supported fixed live fixture weather')
    if weather == 'thunder' and (game.get('loopbackConfiguration', {}).get('spawnTick') != 240
        or game.get('worldEnvironment', {}).get('rain', 0) < .99 or game.get('worldEnvironment', {}).get('thunder', 0) < .99):
        raise ValueError('Minecraft storm had not settled at the fixture draw')
    visibility = game.get('visibility', {})
    aligned = world_capture.validate_reference_camera(root, log, (visibility.get('width'), visibility.get('height')))
    if game.get('alignedReference') != aligned:
        raise ValueError('Reference camera evidence differs')
    inputs = json.loads((root / 'minosoft-live-inputs.json').read_text())
    source_hashes = inputs.get('sourceSha256')
    if not isinstance(source_hashes, dict):
        raise ValueError('Missing live client input fingerprints')
    fixture_root = 'src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror/'
    for name in ('fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
        key = fixture_root + name
        if source_hashes.get(key) != game.get('inputsSha256', {}).get(key) or not source_hashes.get(key):
            raise ValueError('Live client fixture differs from Minecraft input')
    if source_hashes != live_inputs.selected_hashes():
        raise ValueError('Live client selected source fingerprints are stale or incomplete')
    state = json.loads((root / 'minosoft-entities.json').read_text())
    player = json.loads((root / 'minosoft-player.json').read_text())
    if state.get('sessionState') != 'playing' or player.get('sessionState') != 'playing':
        raise ValueError('Minosoft did not enter play state')
    lifecycle = game['lifecycle']
    entities = [e for e in state.get('entities', []) if e.get('type') == 'gecko_reference:fixture']
    if len(entities) != 1:
        raise ValueError('Expected exactly one tracked fixture')
    entity = entities[0]
    if (entity.get('id') != lifecycle['entityId'] or entity.get('uuid') != lifecycle['uuid']
        or entity.get('renderer') != 'RoutedSkeletalEntityRenderer' or entity.get('visibility') != 'visible'
        or entity.get('routedContentFormat') != 'geckolib'
        or entity.get('routedContentSource') != 'gecko_reference:geo/fixture-explicit.geo.json'
        or entity.get('routedContentTexture') != 'gecko_reference:textures/entity/fixture.png'
        or entity.get('contentSelectedTextureVertices', 0) <= 0
        or not any(c.get('currentClip') == 'animation.fixture.wave' for c in entity.get('contentControllers', []))):
        raise ValueError('Live fixture renderer or controller evidence differs')
    removed_state = json.loads((root / 'minosoft-entities-removed.json').read_text())
    removed_player = json.loads((root / 'minosoft-player-removed.json').read_text())
    if (removed_state.get('sessionState') != 'playing' or removed_player.get('sessionState') != 'playing'
        or removed_state.get('sessionId') != state.get('sessionId') or removed_player.get('sessionId') != player.get('sessionId')
        or any(e.get('id') == entity['id'] or e.get('uuid') == entity['uuid'] for e in removed_state.get('entities', []))):
        raise ValueError('Minosoft did not remove the tracked fixture in the same session')
    reference_pose = aligned['pose']
    client_pose = player.get('player')
    if not isinstance(client_pose, dict) or any(
        type(client_pose.get(key)) not in (int, float) or not math.isfinite(client_pose[key])
        or abs(client_pose[key] - reference_pose[key]) > .02 for key in ('x', 'y', 'z', 'yaw', 'pitch')
    ):
        raise ValueError('Minosoft and Minecraft camera poses differ')
    before_pose, after_pose = player.get('player'), removed_player.get('player')
    if not isinstance(before_pose, dict) or not isinstance(after_pose, dict):
        raise ValueError('Missing before or after player pose')
    for key in ('x', 'y', 'z', 'yaw', 'pitch'):
        if (type(before_pose.get(key)) not in (int, float) or type(after_pose.get(key)) not in (int, float)
            or not math.isfinite(before_pose[key]) or not math.isfinite(after_pose[key])
            or abs(before_pose[key] - after_pose[key]) > 0.01):
            raise ValueError('Player camera moved across the removal control')
    if player.get('world') != removed_player.get('world'):
        raise ValueError('World changed across the removal control')
    images = {}
    client_camera = None
    captured_controller = None
    captured_bones = None
    previous_route = None
    for name, metadata in [('minosoft-live.png', 'minosoft-capture.json'), ('minosoft-live-second.png', 'minosoft-capture-second.json')]:
        data = json.loads((root / metadata).read_text())
        image = root / name
        measured = magenta(image)
        if (capture.digest(image) != data.get('verifiedSha256') or data.get('sha256') != data.get('verifiedSha256')
            or measured['width'] != data.get('width') or measured['height'] != data.get('height')):
            raise ValueError('Minosoft image evidence differs')
        images[name] = {'sha256': data['sha256'], 'frame': data['frame'], **measured}
        sampled = world_capture.validate_render_camera(data.get('camera'), (measured['width'], measured['height']))
        validate_client_fog(sampled.get('fog'), data.get('frame'))
        validate_client_environment(sampled.get('environment'), data.get('frame'), weather)
        validate_client_biome(sampled.get('biome'), data.get('frame'))
        if sampled.get('sampleFrame') != data.get('frame'):
            raise ValueError('Minosoft camera sample frame differs')
        route = capture_entity_route(data, entity)
        if previous_route is not None and route['localPositionDrawCalls'] < previous_route['localPositionDrawCalls']:
            raise ValueError('Fixture entity render route counter moved backwards')
        previous_route = route
        images[name]['renderRoute'] = route
        if client_camera is None:
            client_camera = sampled
            captured_controller = capture_controller(data, entity)
            captured_bones = capture_bones(data, entity)
    diagnostic = diagnostic_counts(root / 'minosoft-live.png')
    hue = max(diagnostic, key=diagnostic.get)
    if diagnostic[hue] < 100:
        raise ValueError('Diagnostic fixture texture is not visible in the first Minosoft frame')
    removed_image = root / 'minosoft-removed.png'
    removed_capture = json.loads((root / 'minosoft-capture-removed.json').read_text())
    if (capture.digest(removed_image) != removed_capture.get('verifiedSha256')
        or removed_capture.get('sha256') != removed_capture.get('verifiedSha256')
        or removed_capture.get('width') != images['minosoft-live.png']['width']
        or removed_capture.get('height') != images['minosoft-live.png']['height']
        or removed_capture.get('frame', 0) < removed_state.get('frame', 0)
        or removed_capture.get('frame', 0) <= images['minosoft-live-second.png']['frame']):
        raise ValueError('Minosoft removal frame evidence differs')
    removal_pixels = diagnostic_overlap(root / 'minosoft-live.png', removed_image, hue)
    if (removal_pixels['beforePixels'] < 100
        or removal_pixels['remainingPixels'] > max(5, removal_pixels['beforePixels'] * .2)):
        raise ValueError('Diagnostic color did not disappear after fixture removal')
    images[removed_image.name] = {'sha256': removed_capture['sha256'], 'frame': removed_capture['frame'], **magenta(removed_image)}
    reference = root / 'minecraft-world-aligned.png'
    if capture.digest(reference) != aligned['imageSha256']:
        raise ValueError('Minecraft reference image evidence differs')
    images[reference.name] = {'sha256': capture.digest(reference), **magenta(reference)}
    if images['minosoft-live-second.png']['frame'] <= images['minosoft-live.png']['frame'] or images['minosoft-live.png']['sha256'] == images['minosoft-live-second.png']['sha256']:
        raise ValueError('Minosoft frames did not advance')
    reference_camera = reference_pose['renderCamera']
    reference_animation = reference_camera['fixturePose']
    ref_phase = reference_phase(reference_pose)
    client_phase = captured_controller['elapsedSeconds'] % 2
    phase_delta = phase_difference(ref_phase, client_phase)
    if phase_delta > PHASE_TOLERANCE_SECONDS:
        raise ValueError('Captured animation phase difference exceeds tolerance')
    phase_search_path = root / 'phase-search.json'
    phase_search = validate_phase_search(json.loads(phase_search_path.read_text()), client_camera['sampleFrame'], phase_delta, diagnostic)
    verify_phase_candidates(root, phase_search, reference_pose, entity)
    if phase_search['samples'][-1]['imageSha256'] != images['minosoft-live.png']['sha256']:
        raise ValueError('Selected phase-search image differs from retained live frame')
    animation_comparison = {'referencePhaseSeconds': ref_phase, 'minosoftPhaseSeconds': client_phase,
                            'circularDifferenceSeconds': phase_delta, 'toleranceSeconds': PHASE_TOLERANCE_SECONDS,
                            'referenceDraw': reference_animation['draw'], 'minosoftSampleFrame': client_camera['sampleFrame'],
                            'referenceBoneChannels': {name: reference_animation[name] for name in ('rootY', 'armX', 'armY', 'armScaleX')},
                            'minosoftBones': captured_bones}
    # Minosoft stores part pivots in pixels and uses the opposite X rotation
    # convention to GeckoLib; the retained Y rotation uses Gecko's sign.
    native_channels = converted_bone_channels(captured_bones)
    animation_comparison['minosoftBoneChannels'] = native_channels
    observed = {key: native_channels[key] - reference_animation[key] for key in native_channels}
    expected, residual = bone_residuals(ref_phase, client_phase, observed)
    if any(abs(residual[key]) > BONE_RESIDUAL_TOLERANCES[key] for key in residual):
        raise ValueError('Captured bone channels differ from phase-adjusted reference')
    animation_comparison.update({'boneChannelDelta': observed, 'expectedPhaseDelta': expected,
                                 'boneChannelResidual': residual, 'boneResidualTolerances': BONE_RESIDUAL_TOLERANCES})
    ref_matrix = reference_camera['projectionRowMajor']
    client_matrix = client_camera['projectionRowMajor']
    comparison = {
        'reference': reference_camera, 'minosoft': client_camera,
        'eyeDelta': {axis: client_camera['eye'][axis] - reference_camera['eye'][axis] for axis in ('x', 'y', 'z')},
        'projectionMaxAbsoluteDelta': max(abs(a - b) for a, b in zip(ref_matrix, client_matrix)),
        'referenceVerticalFovDegrees': math.degrees(2 * math.atan(1 / ref_matrix[5])),
        'minosoftVerticalFovDegrees': math.degrees(2 * math.atan(1 / client_matrix[5])),
    }
    if any(abs(delta) > .02 for delta in comparison['eyeDelta'].values()):
        raise ValueError('Rendered camera eye positions differ')
    if (reference_camera['width'], reference_camera['height']) != (client_camera['width'], client_camera['height']):
        raise ValueError('Rendered camera viewport dimensions differ')
    if any(abs(a - b) > .0001 for a, b in zip(ref_matrix[:8], client_matrix[:8])):
        raise ValueError('Rendered camera angular projections differ')
    matched_entity = validate_live_entity_phase(root, game, log, entity, client_camera, captured_controller, captured_bones)
    return {'status': 'observed', 'scope': 'Live Minosoft connection and rendered fixture with acceptance-only entity definitions and matched player pose, sampled eye position, viewport and angular projection; depth range, lighting and animation time are not controlled to match, so images are not pixel-parity evidence.',
            'worldManifestSha256': capture.digest(root / 'manifest.json'), 'entityStateSha256': capture.digest(root / 'minosoft-entities.json'),
            'playerStateSha256': capture.digest(root / 'minosoft-player.json'), 'liveInputsSha256': capture.digest(root / 'minosoft-live-inputs.json'), 'entityId': entity['id'], 'entityUuid': entity['uuid'],
            'renderer': entity['renderer'], 'animation': 'animation.fixture.wave', 'removalControl': removal_pixels,
            'removedStateSha256': capture.digest(root / 'minosoft-entities-removed.json'),
            'referenceCamera': aligned, 'cameraComparison': comparison, 'animationComparison': animation_comparison,
            'phaseSearch': phase_search, 'phaseSearchSha256': capture.digest(phase_search_path), 'matchedEntity': matched_entity, 'blockEvidence': block_evidence,
            'fogComparison': compare_fog_state(client_camera['fog'], reference_fog),
            'biomeComparison': {'minosoft': client_camera['biome'], 'minecraft': reference_fog['biome'],
                                'sameIdentifier': client_camera['biome']['identifier'] == reference_fog['biome']['identifier'],
                                'scope': 'point samples at different positions and times; not the blended fog inputs'}, 'images': images}


def write_phase_search_review(root, search):
    cards = []
    for sample in search['samples']:
        index = sample['attempt']
        selected = index == search['selectedAttempt']
        reasons = []
        if not sample['visible']:
            reasons.append('below visibility threshold')
        if not sample['phaseMatches']:
            reasons.append('phase outside tolerance')
        status = 'Selected' if selected else 'Rejected: ' + ', '.join(reasons)
        counts = sample['diagnosticCounts']
        cards.append(f'<figure><a href="phase-candidates/{index:02}.png"><img loading="lazy" src="phase-candidates/{index:02}.png" alt="Candidate {index + 1}"></a>'
                     f'<figcaption>Attempt {index + 1}: {status}<br>Frame {sample["frame"]}, phase difference {sample["phaseDifference"]:.4f} s'
                     f'<br>Pixels: magenta {counts["magenta"]}, red {counts["red"]}, yellow {counts["yellow"]}, blue {counts["blue"]}'
                     f'<br><a href="phase-candidates/{index:02}.json">Capture metadata</a></figcaption></figure>')
    summary = 'A candidate was selected.' if search['selectedAttempt'] is not None else 'No candidate met both acceptance conditions.'
    (root / 'phase-search.html').write_text('<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
        '<title>Fixture phase search</title><style>body{font:16px system-ui;margin:2rem;background:#1b2028;color:#eee}a{color:#a8d4ff}'
        'main{display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:1rem}figure{margin:0}img{width:100%}figcaption{line-height:1.4}</style>'
        f'<h1>Fixture phase search</h1><p>{summary} Each image and its metadata are retained; phase and color counts are checked independently.</p>'
        '<p><a href="phase-search.json">Search trace</a></p><main>' + ''.join(cards) + '</main></html>')


def write_review(root, evidence):
    (root / 'minosoft-live-evidence.json').write_text(json.dumps(evidence, indent=2) + '\n')
    write_phase_search_review(root, evidence['phaseSearch'])
    camera = evidence['cameraComparison']
    details = ('<p>Observed vertical FOV: Minecraft %.2f°, Minosoft %.2f°. '
               'Eye displacement (Minosoft minus Minecraft): x %.4f, y %.4f, z %.4f. '
               'Maximum projection-matrix difference: %.5f. Minecraft camera state is from its most recent world render; '
               'Minosoft state is sampled during its screenshot callback.</p>' % (
                   camera['referenceVerticalFovDegrees'], camera['minosoftVerticalFovDegrees'],
                   *(camera['eyeDelta'][axis] for axis in ('x', 'y', 'z')), camera['projectionMaxAbsoluteDelta']))
    fog = evidence['fogComparison']
    details += ('<p>Fog state: Minecraft shape %d, Minosoft shape %d; start difference %.3f and end difference %.3f blocks. '
                'These are independent render-state observations and are not synchronized pixel evidence.</p>' %
                (fog['minecraft']['shape'], fog['minosoft']['shape'], fog['startDelta'], fog['endDelta']))
    if fog['colorDelta'] is not None:
        details += ('<p>Fog color difference (Minosoft minus Minecraft, normalized RGBA): %.4f, %.4f, %.4f, %.4f. '
                    'The colors were sampled at different times and are reported as observations.</p>' % tuple(fog['colorDelta']))
    animation = evidence['animationComparison']
    matched = evidence['matchedEntity']
    details += ('<p>Later Minecraft frame targeted the retained Minosoft phase within %.4f seconds. '
                'The two captures remain asynchronous and their diagnostic masks are exploratory.</p>' % matched['phaseDifferenceSeconds'])
    details += ('<p>Estimated animation loop phase: Minecraft %.3f s, Minosoft %.3f s '
                '(circular difference %.3f s, tolerance %.3f s). These controller observations are sampled at capture; '
                'they do not prove exact framebuffer pose or synchronized clocks.</p>' % (
                    animation['referencePhaseSeconds'], animation['minosoftPhaseSeconds'], animation['circularDifferenceSeconds'], animation['toleranceSeconds']))
    details += ('<p>Observed bone-channel differences (Minosoft minus Minecraft): root Y rotation %.4f rad, '
                'arm X rotation %.4f rad, arm Y translation %.4f pixels, arm X scale %.4f. '
                'The pose samples are not synchronized framebuffer readbacks.</p>' % tuple(
                    animation['boneChannelDelta'][key] for key in ('rootY', 'armX', 'armY', 'armScaleX')))
    details += ('<p>After accounting for the fixture’s sampled phase offset, residuals are: '
                'root Y %.4f rad, arm X %.4f rad, arm Y %.4f pixels, arm scale %.4f. '
                'The acceptance gate checks these against the limits in the evidence.</p>' % tuple(
                    animation['boneChannelResidual'][key] for key in ('rootY', 'armX', 'armY', 'armScaleX')))
    (root / 'minosoft-live-review.html').write_text('''<!doctype html><html lang="en"><meta charset="utf-8"><title>Live Gecko fixture</title>
<h1>Live Gecko fixture: Minecraft and Minosoft</h1><p>The player poses, sampled eye positions, viewport sizes and angular projections match within tolerance. A fixture-only reference-client hook hides the overlapping observer avatar. Depth range, lighting and animation time are not controlled to match, so these images are exploratory rather than a pixel-parity comparison.</p>
''' + details + '''
<style>main{display:flex;gap:1em}figure{flex:1}img{width:100%}</style><main>
<figure><img src="minecraft-world-entity-phase-matched.png" alt="Minecraft phase-targeted reference"><figcaption>Minecraft phase-targeted reference</figcaption></figure>
<figure><img src="minosoft-live.png" alt="Minosoft live world"><figcaption>Minosoft live world</figcaption></figure></main>
<p><a href="phase-search.html">Phase-search contact sheet</a> · <a href="minosoft-live-second.png">Later Minosoft frame</a> · <a href="minosoft-removed.png">Minosoft after removal</a> · <a href="minosoft-live-evidence.json">Verified evidence and limitations</a></p></html>''')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    parser.add_argument('--blocks-only', action='store_true', help='revalidate an existing live-block-result.json')
    args = parser.parse_args()
    root = args.directory.resolve(strict=True)
    evidence = verify_block_report(root) if args.blocks_only else verify(root)
    if not args.blocks_only:
        write_review(root, evidence)
    print(json.dumps(evidence, indent=2))


if __name__ == '__main__':
    main()
