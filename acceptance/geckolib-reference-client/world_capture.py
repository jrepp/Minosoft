#!/usr/bin/env python3
"""Capture a server-spawned GeckoLib entity in a disposable Minecraft world."""
import argparse
import hashlib
import itertools
import json
import math
import os
from pathlib import Path
import re
import signal
import socket
import time
import subprocess
import uuid
import zipfile

import capture
import network_probe

BLOCK_LIGHT_SOURCE_HASHES = ('a0c74879d941dfec7c6dabaddd2ebd8dce39d74c71a861c643e845becaba5342',
                             'de5cc7083938a7eb72b571df4b90ce947b1ac2d2eb37498406207f3548032d3d')


def validate_light_uniforms(log, directory, kind):
    if kind not in ('block', 'entity'):
        raise ValueError('Invalid light uniform kind')
    marker = f'GECKO_{kind.upper()}_LIGHT_UNIFORM'
    pattern = marker + r' shader=([a-z0-9_]+) directions=([-+0-9.eE,]+);([-+0-9.eE,]+) sourceSha256=([0-9a-f]{64}),([0-9a-f]{64})'
    matches = re.findall(pattern, log)
    if len(matches) != 1 or log.count(marker) != 1:
        raise ValueError(f'Missing or duplicate {kind} light uniforms')
    shader, first, second, vertex_hash, include_hash = matches[0]
    if shader != 'rendertype_entity_cutout_no_cull' or (vertex_hash, include_hash) != BLOCK_LIGHT_SOURCE_HASHES:
        raise ValueError(f'Unexpected {kind} lighting shader sources')
    if (capture.digest(directory/f'minecraft-{kind}-light-vertex.glsl'), capture.digest(directory/f'minecraft-{kind}-light-include.glsl')) != BLOCK_LIGHT_SOURCE_HASHES:
        raise ValueError(f'{kind} lighting shader evidence differs')
    directions = []
    for row in (first, second):
        vector = [float(value) for value in row.split(',')]
        if len(vector) != 3 or not all(math.isfinite(value) for value in vector) or sum(value * value for value in vector) < 1e-10:
            raise ValueError(f'Invalid {kind} lighting direction')
        directions.append(vector)
    return {'shader': shader, 'directions': directions, 'vertexSha256': vertex_hash, 'includeSha256': include_hash,
            'scope': f'OpenGL uniforms at Minecraft {"placed-block" if kind == "block" else "entity"} texture-layer bind, with loaded shader sources'}


def validate_block_light_uniforms(log, directory):
    return validate_light_uniforms(log, directory, 'block')


def validate_entity_light_uniforms(log, directory):
    return validate_light_uniforms(log, directory, 'entity')


def parse_clock(log, expected_draws, kind):
    if kind not in ('item', 'block'):
        raise ValueError('Unknown Gecko clock kind')
    marker = 'GECKO_' + kind.upper() + '_CLOCK'
    number = r'([-+0-9.eE]+)'
    pattern = (marker + r' draw=(\d+) tick=' + number + r' tickDelta=' + number + r' firstTick=' + number +
               r' animationTick=' + number + r' tickOffset=' + number + r' state=([A-Z]+) rootY=' + number +
               r' armX=' + number + r' armY=' + number + r' armScaleX=' + number)
    matches = list(re.finditer(pattern, log))
    if len(matches) != expected_draws or len(matches) < 10 or log.count(marker) != len(matches):
        raise ValueError(f'Incomplete {kind} clock trace')
    samples = []
    for index, match in enumerate(matches):
        draw, tick, partial, first, animation, offset, state, root, arm_x, arm_y, scale = match.groups()
        values = list(map(float, (tick, partial, first, animation, offset, root, arm_x, arm_y, scale)))
        tick, partial, first, animation, offset, root, arm_x, arm_y, scale = values
        if (int(draw) != index + 1 or not all(math.isfinite(x) for x in values) or not 0 <= partial <= 1
            or state not in ('RUNNING', 'TRANSITIONING', 'STOPPED', 'PAUSED')
            or abs(animation - (tick - first)) > 1e-8
            or index and (tick < samples[-1]['tick'] or first != samples[0]['firstTick'])):
            raise ValueError(f'Invalid {kind} clock trace')
        samples.append({'draw': int(draw), 'tick': tick, 'tickDelta': partial, 'firstTick': first,
                        'animationTick': animation, 'tickOffset': offset, 'state': state,
                        'rootY': root, 'armX': arm_x, 'armY': arm_y, 'armScaleX': scale})
    if abs(samples[0]['firstTick'] - samples[0]['tick'] - samples[0]['tickDelta']) > 1e-6:
        raise ValueError(f'{kind} clock startup differs from the captured partial tick')
    if samples[-1]['tick'] - samples[0]['tick'] < 20:
        raise ValueError(f'{kind} clock did not advance for one second')
    scope = ('Registered GeoItem clock through GeoModel and controller in Minecraft; no item renderer draw' if kind == 'item'
             else 'GeoBlockEntity clock through GeoModel and controller in Minecraft; no block renderer draw')
    return {'samples': samples, 'scope': scope}


def parse_item_clock(log, expected_draws):
    return parse_clock(log, expected_draws, 'item')


def parse_block_clock(log, expected_draws):
    return parse_clock(log, expected_draws, 'block')


def parse_fog_observation(log):
    matches = re.findall(r'GECKO_WORLD_FOG shape=(\d+) start=([-+0-9.eE]+) end=([-+0-9.eE]+) draw=(\d+) submersion=([A-Z_]+) blindness=(true|false) darkness=(true|false) rain=(true|false)', log)
    if len(matches) != 1 or log.count('GECKO_WORLD_FOG ') != 1:
        raise ValueError('Missing or duplicate world fog observation')
    shape, start, end, draw, submersion, blindness, darkness, rain = matches[0]
    start, end, draw, shape = float(start), float(end), int(draw), int(shape)
    if shape not in (0, 1) or submersion not in ('NONE', 'WATER', 'LAVA', 'POWDER_SNOW') or not math.isfinite(start) or not math.isfinite(end) or end < start or draw < 1:
        raise ValueError('Invalid world fog observation')
    return {'shape': shape, 'start': start, 'end': end, 'draw': draw, 'submersion': submersion,
            'blindness': blindness == 'true', 'darkness': darkness == 'true', 'rain': rain == 'true',
            'scope': 'RenderSystem state at first fixture renderer entry; not a captured fragment uniform'}


def parse_fog_uniform(log, observation):
    matches = re.findall(r'GECKO_WORLD_FOG_UNIFORM shader=([a-z0-9_]+) shape=(\d+) start=([-+0-9.eE]+) end=([-+0-9.eE]+)', log)
    if len(matches) != 1 or log.count('GECKO_WORLD_FOG_UNIFORM') != 1:
        raise ValueError('Missing or duplicate world fog uniform observation')
    shader, shape, start, end = matches[0]
    shape, start, end = int(shape), float(start), float(end)
    if (shader != 'rendertype_entity_cutout_no_cull' or shape != observation['shape']
        or not math.isfinite(start) or not math.isfinite(end)
        or abs(start - observation['start']) > 0.0001 or abs(end - observation['end']) > 0.0001):
        raise ValueError('Fixture shader fog uniforms differ from renderer-entry state')
    return {'shader': shader, 'shape': shape, 'start': start, 'end': end,
            'scope': 'OpenGL uniforms after fixture render-layer shader bind, before buffered draw'}


def parse_draw_matrices(log):
    matches = re.findall(r'GECKO_WORLD_DRAW_MATRIX name=(ModelViewMat|ProjMat|IViewRotMat) columnMajor=([-+0-9.eE,]+)', log)
    if len(matches) != 3 or log.count('GECKO_WORLD_DRAW_MATRIX') != 3:
        raise ValueError('Missing or duplicate fixture shader matrices')
    matrices = {}
    for name, raw in matches:
        values = [float(value) for value in raw.split(',')]
        if name in matrices or len(values) != (9 if name == 'IViewRotMat' else 16) or not all(math.isfinite(value) for value in values) or not any(values):
            raise ValueError('Invalid fixture shader matrix')
        matrices[name] = values
    if set(matrices) != {'ModelViewMat', 'ProjMat', 'IViewRotMat'}:
        raise ValueError('Fixture shader matrices are incomplete')
    return {'columnMajor': matrices, 'scope': 'OpenGL uniforms after fixture render-layer shader bind, before buffered draw'}


def parse_fog_color(log):
    matches = re.findall(r'GECKO_WORLD_FOG_COLOR rgba=([-+0-9.eE,]+)', log)
    if len(matches) != 1 or log.count('GECKO_WORLD_FOG_COLOR') != 1:
        raise ValueError('Missing or duplicate fixture shader fog color')
    color = [float(value) for value in matches[0].split(',')]
    if len(color) != 4 or any(not math.isfinite(value) or not 0 <= value <= 1 for value in color):
        raise ValueError('Invalid fixture shader fog color')
    return {'rgba': color, 'scope': 'OpenGL uniform after fixture render-layer shader bind, before buffered draw'}


def parse_world_environment(log, fixed_time, fixed_weather='clear'):
    matches = re.findall(r'GECKO_WORLD_ENV time=(\d+) rain=([-+0-9.eE]+) thunder=([-+0-9.eE]+)', log)
    if len(matches) != 1 or log.count('GECKO_WORLD_ENV ') != 1:
        raise ValueError('Missing or duplicate world environment observation')
    time, rain, thunder = int(matches[0][0]), float(matches[0][1]), float(matches[0][2])
    if time not in range(24000) or not all(math.isfinite(x) and 0 <= x <= 1 for x in (rain, thunder)):
        raise ValueError('Invalid world environment observation')
    raining = fixed_weather in ('rain', 'thunder')
    thundering = fixed_weather == 'thunder'
    if fixed_weather not in ('clear', 'rain', 'thunder'):
        raise ValueError('Invalid fixed weather')
    if fixed_time is not None and (time != fixed_time or (rain <= 0 if raining else rain != 0)
        or (thunder <= 0 if thundering else thunder != 0)
        or log.count(f'GECKO_WORLD_FIXED_ENV time={fixed_time} rain={str(raining).lower()} thunder={str(thundering).lower()}') != 1):
        raise ValueError('World environment differs from the fixed fixture settings')
    return {'timeOfDay': time, 'rain': rain, 'thunder': thunder,
            'scope': 'client world state at first fixture renderer entry'}


def parse_world_biome(log):
    matches = re.findall(r'GECKO_WORLD_BIOME id=([a-z0-9_.-]+:[a-z0-9_./-]+) fog=(\d+) sky=(\d+)', log)
    if len(matches) != 1 or log.count('GECKO_WORLD_BIOME') != 1:
        raise ValueError('Missing or duplicate world biome observation')
    identifier, fog, sky = matches[0]
    fog, sky = int(fog), int(sky)
    if not 0 <= fog <= 0xffffff or not 0 <= sky <= 0xffffff:
        raise ValueError('Invalid world biome colors')
    return {'identifier': identifier, 'fogRgb': fog, 'skyRgb': sky,
            'scope': 'camera eye block biome at first fixture renderer entry; not the blended fog sample'}


def parse_fog_inputs(log):
    matches = re.findall(r'GECKO_WORLD_FOG_INPUT brightness=([-+0-9.eE]+) raw=([-+0-9.eE,]+) adjusted=([-+0-9.eE,]+) sky=([-+0-9.eE,]+)', log)
    if len(matches) != 1 or log.count('GECKO_WORLD_FOG_INPUT') != 1:
        raise ValueError('Missing or duplicate fog input observation')
    brightness, *vectors = matches[0]
    brightness = float(brightness)
    parsed = [[float(component) for component in vector.split(',')] for vector in vectors]
    if (not math.isfinite(brightness) or not 0 <= brightness <= 1
        or any(len(vector) != 3 or any(not math.isfinite(value) or not 0 <= value <= 1 for value in vector) for vector in parsed)):
        raise ValueError('Invalid fog input observation')
    return {'brightness': brightness, 'rawBiomeFog': parsed[0], 'dimensionAdjustedFog': parsed[1], 'sky': parsed[2],
            'scope': 'recomputed Minecraft client biome sampler and dimension adjustment at first fixture renderer entry'}


def verify_noon_fog_blend(inputs, color, observation, render_distance, fixed_time, fixed_weather='clear'):
    if fixed_time != 6000 or render_distance != 10 or fixed_weather != 'clear':
        return None
    if (observation['submersion'] != 'NONE' or observation['blindness'] or observation['darkness'] or observation['rain']
        or abs(inputs['brightness'] - 1.0) > 1e-6):
        raise ValueError('Noon fog blend control requires dry, clear, unmodified full-bright conditions')
    factor = 1.0 - (0.25 + 0.75 * render_distance / 32.0) ** 0.25
    expected = [fog + (sky - fog) * factor for fog, sky in zip(inputs['dimensionAdjustedFog'], inputs['sky'])]
    delta = [actual - target for actual, target in zip(color['rgba'][:3], expected)]
    if any(abs(value) > 1e-5 for value in delta):
        raise ValueError('Minecraft noon fog color differs from the bounded biome/sky blend control')
    return {'factor': factor, 'expectedRgb': expected, 'actualMinusExpected': delta,
            'scope': 'fixed noon clear-air 10-chunk reference; not a general fog-color contract'}


def parse_fog_effects(log):
    matches = re.findall(r'GECKO_WORLD_FOG_EFFECT effect=(blindness|darkness) shape=(\d+) start=([-+0-9.eE]+) end=([-+0-9.eE]+)', log)
    if len(matches) != 2 or log.count('GECKO_WORLD_FOG_EFFECT') != 2:
        raise ValueError('Missing or duplicate fog effect controls')
    observations = {}
    for effect, shape, start, end in matches:
        shape, start, end = int(shape), float(start), float(end)
        if effect in observations or shape != 0 or not math.isfinite(start) or not math.isfinite(end) or end < start:
            raise ValueError('Invalid fog effect control')
        observations[effect] = {'shape': shape, 'start': start, 'end': end}
    if set(observations) != {'blindness', 'darkness'}:
        raise ValueError('Fog effect controls are incomplete')
    return {'effects': observations, 'scope': 'direct Minecraft terrain fog setup with temporarily injected effects; no shader draw'}


def parse_fog_distances(log):
    matches = re.findall(r'GECKO_WORLD_FOG_DISTANCE distance=([-+0-9.eE]+) shape=(\d+) start=([-+0-9.eE]+) end=([-+0-9.eE]+)', log)
    if len(matches) != 4 or log.count('GECKO_WORLD_FOG_DISTANCE') != 4:
        raise ValueError('Missing or duplicate terrain fog distance controls')
    expected = {32.0: 28.0, 64.0: 57.6, 192.0: 172.8, 1024.0: 960.0}
    results = []
    seen = set()
    for distance, shape, start, end in matches:
        distance, shape, start, end = float(distance), int(shape), float(start), float(end)
        if (not all(math.isfinite(x) for x in (distance, start, end)) or distance not in expected or distance in seen
            or shape != 1 or abs(end - distance) > 0.0001 or abs(start - expected[distance]) > 0.0001):
            raise ValueError('Terrain fog distance control differs from the pinned reference samples')
        seen.add(distance)
        results.append({'distance': distance, 'shape': shape, 'start': start, 'end': end})
    return {'samples': results, 'scope': 'direct Minecraft terrain fog setup in the dry fixture; no shader draw'}


def validate_log(log):
    for marker in ('GECKO_WORLD_CREATE_REQUESTED', 'GECKO_WORLD_CREATE_STARTED', 'GECKO_WORLD_SERVER_SPAWN', 'GECKO_WORLD_SPAWN_PACKET',
                   'GECKO_WORLD_CLIENT_TRACKED', 'GECKO_WORLD_SERVER_REMOVE', 'GECKO_WORLD_CLIENT_REMOVED'):
        if log.count(marker) != 1:
            raise ValueError(f'Expected exactly one {marker} marker')
    spawn = re.findall(r'GECKO_WORLD_SERVER_SPAWN id=(\d+) uuid=([0-9a-f-]+)', log)
    packet = re.findall(r'GECKO_WORLD_SPAWN_PACKET id=(\d+) uuid=([0-9a-f-]+) rawType=(\d+) bytes=(\d+) sha256=([0-9a-f]{64})', log)
    tracked = re.findall(r'GECKO_WORLD_CLIENT_TRACKED id=(\d+) uuid=([0-9a-f-]+) tick=(\d+)', log)
    removal = re.findall(r'GECKO_WORLD_SERVER_REMOVE id=(\d+) uuid=([0-9a-f-]+)', log)
    removed = re.findall(r'GECKO_WORLD_CLIENT_REMOVED id=(\d+) uuid=([0-9a-f-]+) draws=(\d+) tick=(\d+)', log)
    finished = re.findall(r'GECKO_WORLD_CAPTURE draws=(\d+) removedDraws=(\d+) ticks=(\d+) dimension=([^\s]+)', log)
    if any(len(events) != 1 for events in (spawn, packet, tracked, removal, removed, finished)):
        raise ValueError('Missing or duplicate world lifecycle markers')
    draws, recorded, ticks, dimension = finished[0]
    try:
        if str(uuid.UUID(spawn[0][1])) != spawn[0][1]:
            raise ValueError('Noncanonical world entity UUID')
    except ValueError as error:
        raise ValueError('Invalid world entity UUID') from error
    if (spawn[0] != packet[0][:2] or not 0 <= int(packet[0][2]) <= 65535 or not 1 <= int(packet[0][3]) <= 1024
        or spawn[0] != tracked[0][:2] or spawn[0] != removal[0] or spawn[0] != removed[0][:2]
        or int(draws) < 1 or draws != recorded or draws != removed[0][2]
        or int(removed[0][3]) < int(tracked[0][2]) + 60 or int(ticks) < int(removed[0][3]) + 10
        or dimension != 'minecraft:overworld'):
        raise ValueError('World entity render or removal lifecycle differs')
    repeated = re.findall(r'GECKO_WORLD_SPAWN_REPEAT id=(\d+) uuid=([0-9a-f-]+)', log)
    if (len(repeated) != 1 or repeated[0] != spawn[0]
        or not log.index('GECKO_WORLD_CLIENT_TRACKED') < log.index('GECKO_WORLD_SPAWN_REPEAT') < log.index('GECKO_WORLD_SERVER_REMOVE')):
        raise ValueError('Repeated spawn packet check missing or incorrect')
    markers = ('GECKO_WORLD_CREATE_REQUESTED', 'GECKO_WORLD_CREATE_STARTED', 'GECKO_WORLD_SERVER_SPAWN',
               'GECKO_WORLD_CLIENT_TRACKED', 'GECKO_WORLD_SERVER_REMOVE', 'GECKO_WORLD_CLIENT_REMOVED', 'GECKO_WORLD_CAPTURE')
    if ([log.index(marker) for marker in markers] != sorted(log.index(marker) for marker in markers)
        or not log.index('GECKO_WORLD_CREATE_STARTED') < log.index('GECKO_WORLD_SPAWN_PACKET') < log.index('GECKO_WORLD_CLIENT_TRACKED')):
        raise ValueError('World lifecycle markers are out of order')
    pattern = (r'GECKO_WORLD_POSE id=(\d+) draw=(\d+) age=(\d+) tickDelta=([-+0-9.eE]+) animationTick=([-+0-9.eE]+) '
               r'tickOffset=([-+0-9.eE]+) state=([A-Z]+) rootY=([-+0-9.eE]+) armX=([-+0-9.eE]+) '
               r'armY=([-+0-9.eE]+) armScaleX=([-+0-9.eE]+)')
    samples = list(re.finditer(pattern, log))
    if len(samples) < 10 or log.count('GECKO_WORLD_POSE') != len(samples):
        raise ValueError('Incomplete world animation pose trace')
    matrix_pattern = r'GECKO_WORLD_MATRIX id=(\d+) draw=(\d+) age=(\d+) root=([-+0-9.eE,]+) arm=([-+0-9.eE,]+)'
    matrices = list(re.finditer(matrix_pattern, log))
    if len(matrices) != len(samples) or log.count('GECKO_WORLD_MATRIX') != len(samples):
        raise ValueError('Incomplete world bone matrix trace')
    ages, channels, pose_samples = [], [[], [], [], []], []
    for index, (match, matrix_match) in enumerate(zip(samples, matrices)):
        entity_id, draw, age, tick_delta, animation_tick, tick_offset, state, *values = match.groups()
        tick_delta, animation_tick, tick_offset = map(float, (tick_delta, animation_tick, tick_offset))
        values = [float(value) for value in values]
        if (entity_id != spawn[0][0] or not log.index('GECKO_WORLD_SERVER_SPAWN') < match.start() < log.index('GECKO_WORLD_CLIENT_REMOVED')
            or state not in ('RUNNING', 'TRANSITIONING', 'STOPPED', 'PAUSED')
            or not all(math.isfinite(value) for value in (tick_delta, animation_tick, tick_offset, *values))):
            raise ValueError('Invalid world animation pose sample')
        matrix_id, matrix_draw, matrix_age, root_matrix, arm_matrix = matrix_match.groups()
        root_matrix, arm_matrix = ([float(value) for value in matrix.split(',')] for matrix in (root_matrix, arm_matrix))
        if (matrix_id != entity_id or matrix_draw != draw or matrix_age != age or int(draw) != index + 1 or not match.end() < matrix_match.start()
            or index + 1 < len(samples) and matrix_match.start() >= samples[index + 1].start()
            or any(len(matrix) != 16 or not all(math.isfinite(value) for value in matrix) for matrix in (root_matrix, arm_matrix))):
            raise ValueError('Invalid world bone matrix sample')
        ages.append(int(age))
        pose_samples.append({'draw': int(draw), 'age': int(age), 'tickDelta': tick_delta, 'animationTick': animation_tick,
                             'tickOffset': tick_offset, 'state': state, 'rootY': values[0], 'armX': values[1],
                             'armY': values[2], 'armScaleX': values[3], 'rootMatrix': root_matrix, 'armMatrix': arm_matrix})
        for channel, value in zip(channels, values):
            channel.append(value)
    if (len(samples) != int(draws) or any(a > b for a, b in zip(ages, ages[1:])) or ages[-1] - ages[0] < 20
        or any(a['animationTick'] > b['animationTick'] for a, b in zip(pose_samples, pose_samples[1:]))):
        raise ValueError('World animation pose ages do not advance')
    ranges = {name: {'min': min(values), 'max': max(values)} for name, values in zip(('rootY', 'armX', 'armY', 'armScaleX'), channels)}
    if any(ranges[name]['max'] - ranges[name]['min'] < threshold for name, threshold in
           (('rootY', 0.5), ('armX', 0.5), ('armY', 0.5), ('armScaleX', 0.25))):
        raise ValueError('World animation pose channels did not advance')
    return {'draws': int(draws), 'ticks': int(ticks), 'dimension': dimension, 'entityId': int(spawn[0][0]),
            'uuid': spawn[0][1], 'repeatedSpawnPacket': True, 'trackedTick': int(tracked[0][2]), 'removedTick': int(removed[0][3]),
            'spawnPacket': {'rawType': int(packet[0][2]), 'bytes': int(packet[0][3]), 'sha256': packet[0][4]},
            'animation': {'samples': len(samples), 'firstAge': ages[0], 'lastAge': ages[-1], 'ranges': ranges,
                          'poseSamples': pose_samples}}


def validate_entity_definitions(data, log):
    if len(data) > 16384:
        raise ValueError('Entity definition inventory is too large')
    definitions = json.loads(data)
    if not isinstance(definitions, list) or not 1 <= len(definitions) <= 32:
        raise ValueError('Invalid entity definition inventory')
    ids = set()
    for entry in definitions:
        if (not isinstance(entry, dict) or set(entry) != {'id', 'width', 'height', 'kind'}
            or not isinstance(entry['id'], str) or not re.fullmatch(r'(gecko_reference|geckolib):[a-z0-9_./-]{1,128}', entry['id'])
            or entry['id'] in ids or entry['kind'] not in ('LIVING', 'ENTITY')
            or any(type(entry[key]) not in (int, float) or not math.isfinite(entry[key]) or not 0 < entry[key] <= 64 for key in ('width', 'height'))):
            raise ValueError('Invalid fixture entity definition')
        ids.add(entry['id'])
    fixture = next((entry for entry in definitions if entry['id'] == 'gecko_reference:fixture'), None)
    if fixture != {'id': 'gecko_reference:fixture', 'width': 1.0, 'height': 2.0, 'kind': 'ENTITY'}:
        raise ValueError('Fixture entity definition differs')
    if log.count(f'GECKO_WORLD_ENTITY_TYPES count={len(definitions)}') != 1:
        raise ValueError('Entity definition inventory marker differs')
    return {'count': len(definitions), 'sha256': hashlib.sha256(data).hexdigest()}


def validate_command_arguments(data, log):
    if len(data) > 65536:
        raise ValueError('Command argument inventory is too large')
    rows = json.loads(data)
    if not isinstance(rows, list) or not 1 <= len(rows) <= 1024:
        raise ValueError('Invalid command argument inventory')
    identifiers, raw_ids = set(), set()
    for row in rows:
        if (not isinstance(row, dict) or set(row) != {'id', 'rawId', 'class'} or not isinstance(row['id'], str)
            or not re.fullmatch(r'[a-z0-9_.-]+:[a-z0-9_./-]+', row['id']) or row['id'] in identifiers
            or type(row['rawId']) is not int or row['rawId'] < 0 or row['rawId'] in raw_ids
            or not isinstance(row['class'], str) or not row['class']):
            raise ValueError('Invalid command argument entry')
        identifiers.add(row['id']); raw_ids.add(row['rawId'])
    by_id = {row['id']: row for row in rows}
    for name, number in (('minecraft:test_argument', 50), ('minecraft:test_class', 51)):
        if by_id.get(name) != {'id': name, 'rawId': number, 'class': 'net.minecraft.command.argument.serialize.ConstantArgumentSerializer'}:
            raise ValueError('Unexpected development command argument definition')
    digest = hashlib.sha256(data).hexdigest()
    marker = f'GECKO_COMMAND_ARGUMENTS count={len(rows)} sha256={digest}'
    if log.count('GECKO_COMMAND_ARGUMENTS') != 1 or log.count(marker) != 1:
        raise ValueError('Command argument inventory marker differs')
    return {'count': len(rows), 'sha256': digest, 'scope': 'Minecraft fixture command argument registry; dev-only entries checked'}


def validate_render_camera(camera, dimensions):
    if not isinstance(camera, dict):
        raise ValueError('Missing render camera')
    eye = camera.get('eye')
    matrix = camera.get('projectionRowMajor')
    if (not isinstance(eye, dict) or set(eye) != {'x', 'y', 'z'}
        or any(type(v) not in (int, float) or not math.isfinite(v) for v in eye.values())
        or not isinstance(matrix, list) or len(matrix) != 16
        or any(type(v) not in (int, float) or not math.isfinite(v) for v in matrix)
        or matrix[0] <= 0 or matrix[5] <= 0
        or (camera.get('width'), camera.get('height')) != dimensions
        or any(type(v) is not int or v <= 0 for v in dimensions)):
        raise ValueError('Invalid render camera')
    return camera


def validate_reference_camera(root, log, dimensions):
    camera_path = root / 'minecraft-world-camera.json'
    image_path = root / 'minecraft-world-aligned.png'
    camera = json.loads(camera_path.read_text())
    keys = {'x', 'y', 'z', 'yaw', 'pitch', 'eyeHeight', 'fovDegrees'}
    if (not isinstance(camera, dict) or set(camera) != keys | {'renderCamera'}
        or any(type(camera[key]) not in (int, float) or not math.isfinite(camera[key]) for key in keys)
        or abs(camera['yaw']) > .001 or abs(camera['pitch'] - 12) > .001
        or not 0 < camera['eyeHeight'] < 3 or not 30 <= camera['fovDegrees'] <= 110):
        raise ValueError('Invalid Minecraft reference camera pose')
    rendered = validate_render_camera(camera['renderCamera'], dimensions)
    if (type(rendered.get('renderSequence')) is not int or rendered['renderSequence'] < 1
        or type(rendered.get('tickDelta')) not in (int, float) or not math.isfinite(rendered['tickDelta'])):
        raise ValueError('Invalid Minecraft render camera sample')
    pose = rendered.get('fixturePose')
    numbers = ('entityYaw', 'animationTick', 'tickOffset', 'rootY', 'armX', 'armY', 'armScaleX')
    if (not isinstance(pose, dict) or any(type(pose.get(k)) is not int or pose[k] < 0 for k in ('entityId', 'draw', 'age'))
        or pose['draw'] < 1 or pose.get('state') != 'RUNNING'
        or any(type(pose.get(k)) not in (int, float) or not math.isfinite(pose[k]) for k in numbers)):
        raise ValueError('Invalid reference fixture pose sample')
    marker = f"GECKO_WORLD_POSE id={pose['entityId']} draw={pose['draw']} age={pose['age']} "
    if log.count(marker) != 1:
        raise ValueError('Reference fixture pose draw does not match log')
    line = log[log.index(marker):].splitlines()[0]
    fields = dict(token.split('=', 1) for token in line.split() if '=' in token)
    try:
        if fields.get('state') != pose['state'] or any(float(fields[k]) != pose[k] for k in numbers):
            raise ValueError('Reference fixture pose values do not match log')
    except (KeyError, ValueError) as error:
        raise ValueError('Reference fixture pose values do not match log') from error
    frame_pattern = r'GECKO_WORLD_ALIGNED_FRAME tick=(\d+) draws=(\d+) frameDraws=(\d+) renderSequence=(\d+)'
    frame_matches = re.findall(frame_pattern, log)
    if (len(frame_matches) != 1 or log.count('GECKO_WORLD_ALIGNED_FRAME ') != 1
        or int(frame_matches[0][1]) != pose['draw'] or int(frame_matches[0][2]) < 1
        or int(frame_matches[0][3]) != rendered['renderSequence']):
        raise ValueError('Aligned image and completed-frame camera evidence differ')
    if not log.index(marker) < log.index('GECKO_WORLD_ALIGNED_FRAME ') < log.index('GECKO_WORLD_REFERENCE_CAMERA_CAPTURED'):
        raise ValueError('Aligned image and pose capture ordering differs')
    matches = re.findall(r'GECKO_WORLD_REMOTE_ALIGNED uuid=([0-9a-f-]+)', log)
    if len(matches) != 1 or str(uuid.UUID(matches[0])) != matches[0] or log.count('GECKO_WORLD_REFERENCE_CAMERA_CAPTURED') != 1:
        raise ValueError('Remote camera alignment markers differ')
    if not log.index('GECKO_WORLD_CLIENT_TRACKED') < log.index('GECKO_WORLD_REMOTE_ALIGNED') < log.index('GECKO_WORLD_REFERENCE_CAMERA_CAPTURED') < log.index('GECKO_WORLD_SERVER_REMOVE'):
        raise ValueError('Remote camera alignment ordering differs')
    hidden = re.findall(r'GECKO_WORLD_REMOTE_HIDDEN draws=(\d+)', log)
    if len(hidden) != 1 or int(hidden[0]) < 1:
        raise ValueError('Remote avatar suppression was not observed')
    if capture.pixels(image_path)[:2] != dimensions:
        raise ValueError('Aligned reference image dimensions differ')
    return {'remoteUuid': matches[0], 'suppressedRemoteDraws': int(hidden[0]), 'pose': camera, 'poseSha256': capture.digest(camera_path),
            'imageSha256': capture.digest(image_path)}


def validate_entity_phase_frame(root, log, dimensions):
    """Verify a game frame captured at a previously retained native phase."""
    marker_path = root/'entity-phase-target.json'
    image_path = root/'minecraft-world-entity-phase-matched.png'
    camera_path = root/'minecraft-entity-phase-camera.json'
    marker = json.loads(marker_path.read_text())
    if (not isinstance(marker, dict) or set(marker) != {'targetPhaseSeconds', 'imageSha256', 'metadataSha256'}
        or type(marker['targetPhaseSeconds']) not in (int, float) or not math.isfinite(marker['targetPhaseSeconds'])
        or not 0 <= marker['targetPhaseSeconds'] < 2
        or any(not isinstance(marker[k], str) or re.fullmatch(r'[0-9a-f]{64}', marker[k]) is None for k in ('imageSha256', 'metadataSha256'))):
        raise ValueError('Invalid entity phase target')
    camera = validate_render_camera(json.loads(camera_path.read_text()), dimensions)
    if capture.pixels(image_path)[:2] != dimensions:
        raise ValueError('Entity phase image dimensions differ')
    pose = camera.get('fixturePose')
    numbers = ('entityYaw', 'animationTick', 'tickOffset', 'rootY', 'armX', 'armY', 'armScaleX')
    if (not isinstance(pose, dict) or any(type(pose.get(k)) is not int or pose[k] < 0 for k in ('entityId', 'draw', 'age'))
        or pose['draw'] < 1 or pose.get('state') != 'RUNNING'
        or any(type(pose.get(k)) not in (int, float) or not math.isfinite(pose[k]) for k in numbers)
        or type(camera.get('renderSequence')) is not int or camera['renderSequence'] < 1):
        raise ValueError('Invalid matched entity pose')
    marker_text = f"GECKO_WORLD_POSE id={pose['entityId']} draw={pose['draw']} age={pose['age']} "
    if log.count(marker_text) != 1: raise ValueError('Matched entity pose draw differs')
    fields = dict(token.split('=', 1) for token in log[log.index(marker_text):].splitlines()[0].split() if '=' in token)
    if fields.get('state') != pose['state'] or any(k not in fields or float(fields[k]) != pose[k] for k in numbers):
        raise ValueError('Matched entity pose values differ')
    frames = re.findall(r'GECKO_WORLD_PHASE_FRAME tick=(\d+) draws=(\d+) frameDraws=(\d+) renderSequence=(\d+)', log)
    if (len(frames) != 1 or log.count('GECKO_WORLD_PHASE_FRAME ') != 1 or int(frames[0][1]) != pose['draw']
        or int(frames[0][2]) < 1 or int(frames[0][3]) != camera['renderSequence']
        or log.index(marker_text) > log.index('GECKO_WORLD_PHASE_FRAME ')):
        raise ValueError('Matched entity completed frame differs')
    phase = ((pose['animationTick'] - pose['tickOffset']) / 20) % 2
    distance = abs(phase - marker['targetPhaseSeconds']); delta = min(distance, 2-distance)
    if delta > .012001: raise ValueError('Matched entity phase exceeds tolerance')
    return {'camera': camera, 'target': marker, 'phaseDifferenceSeconds': delta,
            'imageSha256': capture.digest(image_path), 'cameraSha256': capture.digest(camera_path),
            'scope': 'Asynchronous fixture frames requested at a shared animation phase; not exact pixel parity'}


def validate_renderer_draw(log, background, image, kind):
    if kind not in ('item', 'block'):
        raise ValueError('Unknown renderer draw kind')
    marker = 'GECKO_' + kind.upper() + '_RENDER'
    instance = 1 if kind == 'item' else 0
    matches = re.findall(marker + r' instance=(\d+) controller=([A-Z]+)', log)
    if matches != [(str(instance), 'RUNNING')] or log.count(marker) != 1:
        raise ValueError(f'Missing or invalid Gecko {kind} renderer observation')
    width, height, channels, before = capture.pixels(background)
    width2, height2, channels2, after = capture.pixels(image)
    if (width, height, channels) != (width2, height2, channels2) or width < 256 or height < 256:
        raise ValueError(f'Invalid Gecko {kind} renderer image dimensions')
    changed, colors, background_colors = 0, set(), set()
    for y in range(height):
        for i in range(0, width * channels, channels):
            if kind == 'block': background_colors.add(bytes(before[y][i:i + 3]))
            if before[y][i:i + 3] != after[y][i:i + 3]:
                changed += 1
                colors.add(bytes(after[y][i:i + 3]))
    if changed < 200 or changed > width * height // 2 or len(colors) < 4 or kind == 'block' and background_colors != {bytes((51, 51, 51))}:
        raise ValueError(f'Gecko {kind} renderer did not produce isolated visible textured geometry')
    return {'instance': instance, 'controller': 'RUNNING', 'width': width, 'height': height,
            'changedPixels': changed, 'distinctColors': len(colors),
            'backgroundSha256': capture.digest(background), 'imageSha256': capture.digest(image),
            'scope': ('Minecraft GeoItemRenderer GUI draw; not Minosoft pixel parity' if kind == 'item'
                      else 'Minecraft GeoBlockRenderer in an isolated GUI capture; not a placed world block or Minosoft pixel parity')}


def validate_item_render(log, background, image):
    return validate_renderer_draw(log, background, image, 'item')


def validate_block_render(log, background, image):
    return validate_renderer_draw(log, background, image, 'block')


def validate_placed_geometry(log):
    marker = 'GECKO_REFERENCE_PLACED_GEOMETRY'
    matches = re.findall(marker + r' bytes=(\d+) sha256=([0-9a-f]{64})', log)
    source = capture.EXPLICIT / 'fixture.geo.json'
    if (len(matches) != 1 or log.count(marker) != 1 or int(matches[0][0]) != source.stat().st_size
        or matches[0][1] != capture.digest(source)):
        raise ValueError('Placed block renderer geometry differs from the explicit fixture')
    return {'bytes': int(matches[0][0]), 'sha256': matches[0][1],
            'resource': 'gecko_reference:geo/fixture-placed-block.geo.json'}


def validate_placed_pose(log):
    marker = 'GECKO_REFERENCE_PLACED_POSE '
    matches = re.findall(marker + r'(\{[^\n]*\})', log)
    if len(matches) != 1 or log.count(marker) != 1:
        raise ValueError('Missing or duplicate placed block pose')
    pose = json.loads(matches[0])
    keys = ('animationTick', 'tickOffset', 'rootY', 'armX', 'armY', 'armScaleX')
    if (set(pose) != {'draw', 'state', *keys} or type(pose['draw']) is not int or pose['draw'] < 1
        or pose['state'] != 'RUNNING' or any(type(pose[k]) not in (int, float) or not math.isfinite(pose[k]) for k in keys)):
        raise ValueError('Invalid placed block pose')
    return pose


def validate_placed_vertices(log, pose):
    """Retain game-space positions and UVs to pair faces with native geometry."""
    marker = 'GECKO_REFERENCE_PLACED_VERTICES'
    matches = re.findall(marker + r' draw=(\d+) values=(\[[^\n]*\])', log)
    if len(matches) != 1 or log.count(marker) != 1 or int(matches[0][0]) != pose['draw']:
        raise ValueError('Missing or mismatched placed block vertex stream')
    values = json.loads(matches[0][1])
    if (not isinstance(values, list) or len(values) != 48 or any(not isinstance(v, list) or len(v) != 5
        or any(type(x) not in (int, float) or not math.isfinite(x) or abs(x) > 1e6 for x in v) for v in values)):
        raise ValueError('Invalid placed block vertex stream')
    if any(len({tuple(row[:3]) for row in values[i:i+4]}) < 3 for i in range(0, 48, 4)):
        raise ValueError('Degenerate placed block quad')
    return {'draw': int(matches[0][0]), 'vertices': values,
            'scope': 'Positions and UVs forwarded to Minecraft buffer in the captured block draw'}


SCALE_NORMAL_CASES = (
    ('identity', (1,1,1)), ('uniform_positive', (2,2,2)), ('uniform_negative', (-2,-2,-2)),
    ('nonuniform_positive', (1.5,.75,1.25)), ('negative_x', (-1,1.2,.8)), ('negative_y', (1,-1.2,.8)),
    ('negative_z', (1,1.2,-.8)), ('negative_xy', (-1,-1.2,.8)), ('negative_xyz', (-1,-1.2,-.8)),
    ('tiny_positive', (.0001,.0001,.001)), ('zero_x', (0,1,1)), ('zero_y', (1,0,1)),
    ('zero_z', (1,1,0)), ('zero_all', (0,0,0)),
)


def validate_scale_normal_ladder(log):
    marker = 'GECKO_REFERENCE_SCALE_NORMAL_LADDER '
    matches = re.findall(marker + r'(\[[^\n]*\])', log)
    if len(matches) != 1 or log.count(marker) != 1:
        raise ValueError('Missing or duplicate scale normal ladder')
    rows = json.loads(matches[0])
    if not isinstance(rows, list) or len(rows) != len(SCALE_NORMAL_CASES):
        raise ValueError('Incomplete scale normal ladder')
    for row, (name, scale) in zip(rows, SCALE_NORMAL_CASES):
        if (not isinstance(row, dict) or set(row) != {'name', 'scale', 'normals', 'packed'} or row['name'] != name
            or not isinstance(row['scale'], list) or len(row['scale']) != 3
            or any(type(a) not in (int,float) or not math.isfinite(a) or abs(a-b) > 1e-6 for a,b in zip(row['scale'], scale))
            or not isinstance(row['normals'], list) or len(row['normals']) != 3
            or not isinstance(row['packed'], list) or len(row['packed']) != 3):
            raise ValueError('Malformed scale normal ladder')
        for values, packed in zip(row['normals'], row['packed']):
            if (not isinstance(values,list) or len(values) != 3 or not isinstance(packed,list) or len(packed) != 3
                or any(not isinstance(v,str) for v in values) or any(type(v) is not int or not -127 <= v <= 127 for v in packed)):
                raise ValueError('Malformed scale normal sample')
            for text, byte in zip(values, packed):
                try: value = float(text)
                except ValueError: raise ValueError('Invalid scale normal') from None
                expected = 0 if math.isnan(value) else int(max(-1., min(1., value)) * 127)
                if abs(byte-expected) > (1 if math.isfinite(value) else 0):
                    raise ValueError('Scale normal packing differs')
    if rows[0]['packed'] == rows[2]['packed'] or rows[0]['packed'] == rows[4]['packed']:
        raise ValueError('Scale normal orientation controls did not differ')
    return {'rotationDegreesY': 37, 'rows': rows, 'scope': 'Game matrix stack and normal byte packing; not a rendered Gecko model'}


def validate_camera_normal_ladder(log):
    marker = 'GECKO_REFERENCE_CAMERA_NORMAL_LADDER '
    matches = re.findall(marker + r'(\[[^\n]*\])', log)
    if len(matches) != 1 or log.count(marker) != 1:
        raise ValueError('Missing or duplicate camera normal ladder')
    rows = json.loads(matches[0])
    angles = [(0,0,0), (0,17,0), (0,37,0), (0,70,0), (0,90,0), (0,135,0),
              (25,17,0), (-35,70,20), (60,135,-45), (-90,0,90)]
    if not isinstance(rows, list) or len(rows) != len(angles):
        raise ValueError('Incomplete camera normal ladder')
    for row, angle in zip(rows, angles):
        if (not isinstance(row, dict) or set(row) != {'viewDegreesX', 'viewDegreesY', 'viewDegreesZ', 'normals', 'packed'}
            or (row['viewDegreesX'], row['viewDegreesY'], row['viewDegreesZ']) != angle
            or not isinstance(row['normals'], list) or len(row['normals']) != 3
            or not isinstance(row['packed'], list) or len(row['packed']) != 3):
            raise ValueError('Malformed camera normal ladder')
        for values, packed in zip(row['normals'], row['packed']):
            if (not isinstance(values, list) or len(values) != 3 or not isinstance(packed, list) or len(packed) != 3
                or any(not isinstance(value, str) for value in values)
                or any(type(value) is not int or not -127 <= value <= 127 for value in packed)):
                raise ValueError('Malformed camera normal sample')
            for text, byte in zip(values, packed):
                try: value = float(text)
                except ValueError: raise ValueError('Invalid camera normal') from None
                if not math.isfinite(value) or abs(byte - int(max(-1., min(1., value)) * 127)) > 1:
                    raise ValueError('Camera normal packing differs')
    if rows[0]['packed'] == rows[-1]['packed']:
        raise ValueError('Camera orientation control did not change packed normals')
    return {'modelRotationDegreesY': 37, 'viewRotationOrder': 'Y-X-Z', 'scale': [1.5, .75, 1.25], 'rows': rows,
            'scope': 'Direct game matrix-stack and byte packing control; not a live camera or framebuffer comparison'}


def validate_reflected_gecko_draw(log):
    marker = 'GECKO_REFERENCE_REFLECTED_DRAW'
    matches = re.findall(marker + r' pose=(\{[^\n]*?\}) vertices=(\[[^\n]*?\]) values=(\[[^\n]*?\]) packed=(\[[^\n]*\])', log)
    if len(matches) != 1 or log.count(marker) != 1:
        raise ValueError('Missing or duplicate reflected Gecko draw')
    pose, vertices, raw, packed = map(json.loads, matches[0])
    if (not isinstance(pose, dict) or set(pose) != {'draw', 'animationTick', 'tickOffset', 'state', 'rootY', 'armX', 'armY'}
        or type(pose['draw']) is not int or pose['draw'] < 1 or pose['state'] != 'RUNNING'
        or any(type(pose[k]) not in (float, int) or not math.isfinite(pose[k]) for k in ('animationTick', 'tickOffset', 'rootY', 'armX', 'armY'))
        or not isinstance(vertices, list) or len(vertices) != 48 or any(not isinstance(v, list) or len(v) != 5
        or any(type(x) not in (int, float) or not math.isfinite(x) or abs(x) > 1e6 for x in v) for v in vertices)):
        raise ValueError('Invalid reflected Gecko pose or vertices')
    if (not isinstance(raw, list) or len(raw) != 48 or not isinstance(packed, list) or len(packed) != 48
        or any(not isinstance(row, list) or len(row) != 3 or any(not isinstance(v, str) for v in row) for row in raw)
        or any(not isinstance(row, list) or len(row) != 3 or any(type(v) is not int or not -127 <= v <= 127 for v in row) for row in packed)):
        raise ValueError('Invalid reflected Gecko vertex stream')
    nonfinite = 0
    for values, bytes_ in zip(raw, packed):
        for text, byte in zip(values, bytes_):
            try: value = float(text)
            except ValueError: raise ValueError('Invalid reflected Gecko normal') from None
            if not math.isfinite(value): nonfinite += 1
            expected = 0 if math.isnan(value) else int(max(-1., min(1., value)) * 127)
            if abs(expected - byte) > (1 if math.isfinite(value) else 0):
                raise ValueError('Reflected Gecko packed normal differs')
    if nonfinite == 0 or any(raw[i] != raw[i+j] or packed[i] != packed[i+j] for i in range(0,48,4) for j in (1,2,3)):
        raise ValueError('Reflected Gecko draw lacks nonfinite or consistent quad normals')
    return {'pose': pose, 'vertices': vertices, 'normals': raw, 'packedNormals': packed, 'nonfiniteComponents': nonfinite,
            'scope': 'Separate actual GeckoLib block renderer draw with diagnostic reflected bones, consumed without rendering'}


def validate_reflected_normal_packing(log):
    marker = 'GECKO_REFERENCE_REFLECTED_PACKING '
    matches = re.findall(marker + r'(\[[^\n]*\])', log)
    if len(matches) != 1 or log.count(marker) != 1:
        raise ValueError('Missing or duplicate reflected normal packing diagnostic')
    rows = json.loads(matches[0])
    if not isinstance(rows, list) or len(rows) != 9:
        raise ValueError('Incomplete reflected normal packing diagnostic')
    for index, row in enumerate(rows):
        if (not isinstance(row, dict) or set(row) != {'stage', 'axis', 'raw', 'packed'}
            or row['stage'] != index // 3 or row['axis'] != index % 3
            or not isinstance(row['raw'], list) or len(row['raw']) != 3
            or not isinstance(row['packed'], list) or len(row['packed']) != 3
            or any(not isinstance(v, str) for v in row['raw'])
            or any(type(v) is not int or not -127 <= v <= 127 for v in row['packed'])):
            raise ValueError('Malformed reflected normal packing diagnostic')
        for value, byte in zip(row['raw'], row['packed']):
            try: number = float(value)
            except ValueError: raise ValueError('Invalid reflected normal') from None
            expected = 0 if math.isnan(number) else int(max(-1., min(1., number)) * 127)
            if abs(byte - expected) > (1 if math.isfinite(number) else 0):
                raise ValueError('Reflected normal packing differs from recorded values')
    if any(rows[i]['packed'] != [127 if j == i else 0 for j in range(3)] for i in range(3)):
        raise ValueError('Reflected normal identity control differs')
    if (any(not any(math.isfinite(float(v)) and abs(float(v)) > 1e19 for v in row['raw']) for row in rows[3:6])
        or any(sum(math.isinf(float(v)) for v in row['raw']) != 1 or sum(math.isnan(float(v)) for v in row['raw']) != 2 for row in rows[6:9])):
        raise ValueError('Reflected normal diagnostic did not exercise the expected extreme and nonfinite stages')
    return {'rows': rows, 'scope': 'Isolated Minecraft matrix stack and packByte; not a live Gecko block draw'}


def validate_placed_normals(log, pose):
    marker = 'GECKO_REFERENCE_PLACED_NORMALS'
    matches = re.findall(marker + r' draw=(\d+) values=(\[[^\n]*?\]) packed=(\[[^\n]*\])', log)
    if len(matches) != 1 or log.count(marker) != 1 or int(matches[0][0]) != pose['draw']:
        raise ValueError('Missing or mismatched placed block vertex normals')
    values = json.loads(matches[0][1])
    packed = json.loads(matches[0][2])
    if (not isinstance(values, list) or len(values) != 48 or any(not isinstance(v, list) or len(v) != 3
        or any(type(x) not in (int, float) or not math.isfinite(x) or abs(x) > 1e6 for x in v)
        or sum(x*x for x in v) < 1e-12 for v in values)):
        raise ValueError('Invalid placed block vertex normal stream')
    if any(any(abs(a - b) > 1e-6 for a, b in zip(values[i], values[i + j])) for i in range(0, 48, 4) for j in (1, 2, 3)):
        raise ValueError('Placed block quad normals differ within a quad')
    if (not isinstance(packed, list) or len(packed) != 48 or any(not isinstance(row, list) or len(row) != 3
        or any(type(v) is not int or not -127 <= v <= 127 for v in row) for row in packed)
        or any(abs(byte - int(max(-1., min(1., raw)) * 127)) > 1 for row, bits in zip(values, packed) for raw, byte in zip(row, bits))
        or any(packed[i] != packed[i+j] for i in range(0, 48, 4) for j in (1, 2, 3))):
        raise ValueError('Invalid packed placed block normals')
    return {'draw': int(matches[0][0]), 'normals': values, 'packedNormals': packed,
            'scope': 'Transformed normals forwarded to Minecraft buffer and bytes from its packByte function; not Minosoft normals'}


def validate_block_facing_matrices(log):
    marker = 'GECKO_REFERENCE_BLOCK_FACING_MATRICES '
    matches = re.findall(marker + r'(\[[^\n]*\])', log)
    if len(matches) != 1 or log.count(marker) != 1:
        raise ValueError('Missing or duplicate Gecko block facing matrices')
    rows = json.loads(matches[0])
    if not isinstance(rows, list) or len(rows) != 6 or {row.get('direction') for row in rows} != {'north', 'south', 'east', 'west', 'up', 'down'}:
        raise ValueError('Invalid Gecko block facing inventory')
    for row in rows:
        matrix = row.get('matrixRowMajor')
        if (set(row) != {'direction', 'matrixRowMajor'} or not isinstance(matrix, list) or len(matrix) != 16
            or any(type(v) not in (float, int) or not math.isfinite(v) for v in matrix)
            or any(abs(matrix[i] - expected) > 1e-6 for i, expected in ((3, .5), (7, 0), (11, .5), (12, 0), (13, 0), (14, 0), (15, 1)))):
            raise ValueError('Invalid Gecko block facing matrix')
    return rows


def validate_visual_facing_ladder(log, directory):
    names = ('north', 'east', 'south', 'west', 'up', 'down')
    begin = re.findall(r'GECKO_REFERENCE_VISUAL_FACING_BEGIN pos=(-?\d+),(-?\d+),(-?\d+)', log)
    sets = list(re.finditer(r'GECKO_REFERENCE_VISUAL_FACING_SET facing=([a-z]+)', log))
    shots = list(re.finditer(r'GECKO_REFERENCE_VISUAL_FACING_CAPTURE facing=([a-z]+) camera=(\{[^\n]*?\}) pose=(\{[^\n]*\})', log))
    finish = list(re.finditer(r'GECKO_REFERENCE_VISUAL_FACING_FINISH count=6', log))
    if (len(begin) != 1 or len(sets) != 6 or len(shots) != 6 or len(finish) != 1
        or [m[1] for m in sets] != list(names) or [m[1] for m in shots] != list(names)
        or not all(sets[i].start() < shots[i].start() < (sets[i + 1].start() if i < 5 else finish[0].start()) for i in range(6))):
        raise ValueError('Incomplete or out-of-order visual facing ladder')
    views = []
    for match in shots:
        name = match[1]
        camera = json.loads(match[2])
        if (not isinstance(camera, dict) or set(camera) != {'x', 'y', 'z', 'yaw', 'pitch', 'renderCamera'}
            or any(type(camera[k]) not in (int, float) or not math.isfinite(camera[k]) for k in ('x', 'y', 'z', 'yaw', 'pitch'))):
            raise ValueError(f'Invalid reference facing camera: {name}')
        pose = validate_placed_pose('GECKO_REFERENCE_PLACED_POSE ' + match[3])
        frame_pattern = rf'GECKO_BLOCK_FRAME name=minecraft-facing-view-{name}\.png tick=(\d+) draws=(\d+) frameDraws=(\d+)'
        frames = list(re.finditer(frame_pattern, log))
        if (len(frames) != 1 or int(frames[0][2]) != pose['draw'] or int(frames[0][3]) < 1
            or not sets[names.index(name)].start() < frames[0].start() < match.start()):
            raise ValueError(f'Reference facing completed frame differs: {name}')
        path = directory / f'minecraft-facing-view-{name}.png'
        width, height, channels, rows = capture.pixels(path)
        rendered = validate_render_camera(camera['renderCamera'], (width, height))
        if rendered.get('blockDraw') != pose['draw'] or type(rendered.get('renderSequence')) is not int or rendered['renderSequence'] < 1:
            raise ValueError(f'Reference facing rendered camera frame differs: {name}')
        count = 0
        for row in rows[int(height * .35):int(height * .85)]:
            for x in range(int(width * .35), int(width * .65)):
                i = x * channels
                red, green, blue = row[i:i + 3]
                count += (red > 120 and green < 80 and blue > 120) or (red > 180 and green < 70 and blue < 70) or (red > 170 and green > 150 and blue < 55) or (red < 55 and green < 80 and blue > 150)
        if width < 256 or height < 256 or count < 20:
            raise ValueError(f'Reference facing view is not visibly diagnostic: {name}')
        views.append({'facing': name, 'camera': camera, 'pose': pose, 'imageSha256': capture.digest(path), 'diagnosticPixels': count})
    return {'position': [int(v) for v in begin[0]], 'views': views,
            'scope': 'Minecraft elevated placed block, six actual states and phase-matched frames'}


def validate_placed_block(log, present, removed):
    patterns = (r'GECKO_PLACED_BLOCK_SERVER_PLACE pos=(-?\d+),(-?\d+),(-?\d+)',
                r'GECKO_PLACED_BLOCK_CLIENT_TRACK tick=(\d+)', r'GECKO_PLACED_BLOCK_SERVER_REMOVE',
                r'GECKO_PLACED_BLOCK_CLIENT_REMOVE tick=(\d+) draws=(\d+)',
                r'GECKO_PLACED_BLOCK_FINISH draws=(\d+) lateDraws=(\d+) quietTicks=(\d+) tick=(\d+)')
    markers = [list(re.finditer(pattern, log)) for pattern in patterns]
    if any(len(matches) != 1 for matches in markers) or log.count('GECKO_PLACED_BLOCK_') != len(patterns):
        raise ValueError('Incomplete placed Gecko block lifecycle')
    markers = [matches[0] for matches in markers]
    clear = list(re.finditer(r'GECKO_REFERENCE_CLEAR_MOBS count=(\d+)', log))
    if len(clear) != 1 or log.count('GECKO_REFERENCE_CLEAR_MOBS') != 1 or clear[0].start() >= markers[0].start():
        raise ValueError('Missing or out-of-order reference mob cleanup')
    if [m.start() for m in markers] != sorted(m.start() for m in markers):
        raise ValueError('Placed Gecko block lifecycle is out of order')
    block_frame = list(re.finditer(r'GECKO_BLOCK_FRAME name=minecraft-world-block\.png tick=(\d+) draws=(\d+) frameDraws=(\d+)', log))
    removed_frame = list(re.finditer(r'GECKO_BLOCK_FRAME name=minecraft-world-block-removed\.png tick=(\d+) draws=(\d+) frameDraws=(\d+)', log))
    poses = list(re.finditer(r'GECKO_REFERENCE_PLACED_POSE (\{[^\n]*\})', log))
    if (len(block_frame) != 1 or len(removed_frame) != 1 or len(poses) != 1
        or int(block_frame[0][3]) < 1 or int(removed_frame[0][3]) != 0
        or not markers[1].start() < block_frame[0].start() < poses[0].start() < markers[2].start()
        or not markers[3].start() < removed_frame[0].start() < markers[4].start()
        or int(block_frame[0][2]) != json.loads(poses[0][1]).get('draw')
        or int(removed_frame[0][2]) != int(markers[4][1])):
        raise ValueError('Placed block completed-frame evidence differs')
    position = list(map(int, markers[0].groups()))
    tracked = int(markers[1][1]); removed_tick, draws_at_removal = map(int, markers[3].groups())
    draws, late, quiet, finished = map(int, markers[4].groups())
    if (any(abs(x) > 30_000_000 for x in position) or removed_tick < tracked + 20 or draws_at_removal < 10
        or draws != draws_at_removal + late or quiet < 10 or finished < removed_tick + quiet or finished > removed_tick + 100):
        raise ValueError('Invalid placed Gecko block timing or draw count')
    width, height, channels, a = capture.pixels(present)
    width2, height2, channels2, b = capture.pixels(removed)
    if (width, height, channels) != (width2, height2, channels2) or width < 256 or height < 256:
        raise ValueError('Invalid placed Gecko block image dimensions')
    def diagnostic_colors(rows):
        count = 0
        for row in rows[height // 4:15 * height // 16]:
            for i in range((width // 4) * channels, (3 * width // 4) * channels, channels):
                r, g, blue = row[i:i + 3]
                if (r > 140 and g < 100 and blue < 100) or (blue > 140 and g < 100 and r < 100) or (r > 140 and blue > 140 and g < 100):
                    count += 1
        return count
    visible, absent = diagnostic_colors(a), diagnostic_colors(b)
    if visible < 100 or absent > visible // 20:
        raise ValueError('Placed Gecko block diagnostic colors are not visible only before removal')
    return {'position': position, 'clearedMobs': int(clear[0][1]), 'trackedTick': tracked, 'removedTick': removed_tick, 'finishedTick': finished,
            'drawsAtRemoval': draws_at_removal, 'lateDraws': late, 'quietTicks': quiet,
            'diagnosticPixels': visible, 'removedDiagnosticPixels': absent,
            'imageSha256': capture.digest(present), 'removedImageSha256': capture.digest(removed),
            'scope': 'Server-placed Gecko block tracked and rendered in Minecraft with explicit full brightness; not Minosoft pixel parity'}


def validate_block_packets(log, directory, position):
    pattern = r'GECKO_BLOCK_PACKET kind=(placed|removed) state=(\d+) bytes=(\d+) sha256=([0-9a-f]{64})'
    matches = list(re.finditer(pattern, log))
    if len(matches) != 2 or log.count('GECKO_BLOCK_PACKET') != 2 or [m[1] for m in matches] != ['placed', 'removed']:
        raise ValueError('Missing or duplicate placed block update payloads')
    milestones = ('GECKO_PLACED_BLOCK_SERVER_PLACE', 'GECKO_PLACED_BLOCK_CLIENT_TRACK',
                  'GECKO_PLACED_BLOCK_SERVER_REMOVE', 'GECKO_PLACED_BLOCK_CLIENT_REMOVE')
    if not (log.index(milestones[0]) < matches[0].start() < log.index(milestones[1]) < log.index(milestones[2]) < matches[1].start() < log.index(milestones[3])):
        raise ValueError('Placed block packet observations are out of order')
    result = {}
    for match in matches:
        kind, state_text, size_text, digest = match.groups()
        state, size = int(state_text), int(size_text)
        data = (directory / f'minecraft-block-{kind}.packet').read_bytes()
        if not 9 <= size <= 13 or len(data) != size or hashlib.sha256(data).hexdigest() != digest:
            raise ValueError('Placed block packet payload differs')
        packed = int.from_bytes(data[:8], 'big')
        def signed(value, bits): return value - (1 << bits) if value & (1 << (bits - 1)) else value
        packet_position = [signed((packed >> 38) & ((1 << 26) - 1), 26), signed(packed & 0xfff, 12), signed((packed >> 12) & ((1 << 26) - 1), 26)]
        value, shift = 0, 0
        for index, byte in enumerate(data[8:]):
            value |= (byte & 0x7f) << shift
            shift += 7
            if not byte & 0x80:
                if index != len(data) - 9 or value != state or packet_position != position:
                    raise ValueError('Placed block packet position or state differs')
                break
        else:
            raise ValueError('Invalid placed block state varint')
        if kind == 'placed' and state == 0 or kind == 'removed' and state != 0:
            raise ValueError('Placed block packet state is invalid')
        result[kind] = {'stateId': state, 'bytes': size, 'sha256': digest}
    return {'position': position, 'packets': result,
            'scope': 'Reserialized BlockUpdateS2CPacket objects received by the Minecraft client; no transport framing'}


def validate_block_palette(path, log, packets):
    matches = re.findall(r'GECKO_BLOCK_PALETTE blocks=(\d+)', log)
    rows = json.loads(path.read_bytes())
    if len(matches) != 1 or log.count('GECKO_BLOCK_PALETTE') != 1 or not isinstance(rows, list) or len(rows) != int(matches[0]) or not rows:
        raise ValueError('Missing or inconsistent block palette observation')
    blocks, block_ids, states = set(), set(), {}
    for row in rows:
        if not isinstance(row, dict) or set(row) != {'id', 'rawId', 'states', 'propertyValues'}:
            raise ValueError('Invalid block palette entry')
        name, raw, values = row['id'], row['rawId'], row['states']
        if not isinstance(name, str) or ':' not in name or name in blocks or type(raw) is not int or raw < 0 or raw in block_ids or not isinstance(values, list) or not values:
            raise ValueError('Duplicate or invalid block palette identifier')
        blocks.add(name)
        block_ids.add(raw)
        signatures = set()
        for state in values:
            if not isinstance(state, dict) or set(state) != {'rawId', 'properties'}:
                raise ValueError('Invalid block state')
            state_id, properties = state['rawId'], state['properties']
            if type(state_id) is not int or state_id < 0 or state_id in states or not isinstance(properties, dict) or any(not isinstance(k, str) or not isinstance(v, str) for k, v in properties.items()):
                raise ValueError('Duplicate or invalid block state ID or properties')
            signature = tuple(sorted(properties.items()))
            if signature in signatures:
                raise ValueError('Duplicate block state properties')
            signatures.add(signature)
            states[state_id] = name
    if set(states) != set(range(len(states))):
        raise ValueError('Block state IDs are not a contiguous palette')
    if states.get(packets['packets']['placed']['stateId']) != 'gecko_reference:clock_block' or states.get(packets['packets']['removed']['stateId']) != 'minecraft:air':
        raise ValueError('Packet states do not match observed block palette')
    fixture = next(row for row in rows if row['id'] == 'gecko_reference:clock_block')
    values = ['north', 'east', 'south', 'west', 'up', 'down']
    if (fixture['propertyValues'] != {'facing': values}
        or [state['properties'] for state in fixture['states']] != [{'facing': value} for value in values]
        or next(state for state in fixture['states'] if state['rawId'] == packets['packets']['placed']['stateId'])['properties'] != {'facing': 'north'}):
        raise ValueError('Diagnostic block facing order or placed state differs')
    order = audit_block_palette_order(rows)
    return {'blocks': len(blocks), 'states': len(states), 'sha256': hashlib.sha256(path.read_bytes()).hexdigest(), 'orderObservation': order,
            'scope': 'Minecraft client block and state IDs observed in this run; not Fabric wire synchronization'}


def audit_block_palette_order(rows):
    """Check state ordering against independently recorded property definitions."""
    next_id, multi_property = 0, 0
    for row in sorted(rows, key=lambda entry: entry['rawId']):
        states = row['states']
        values = row['propertyValues']
        if not isinstance(values, dict) or any(not isinstance(key, str) or not isinstance(options, list) or not options or any(not isinstance(value, str) for value in options) or len(set(options)) != len(options) for key, options in values.items()):
            raise ValueError('Invalid block property definitions')
        keys = sorted(values)
        for state in states:
            properties = state['properties']
            if sorted(properties) != keys or state['rawId'] != next_id:
                raise ValueError('Block states do not follow block registry and state iteration order')
            next_id += 1
        expected = itertools.product(*(values[key] for key in keys))
        if any(state is None or combination is None or tuple(state['properties'][key] for key in keys) != combination for state, combination in itertools.zip_longest(states, expected, fillvalue=None)):
            raise ValueError('Block states are not the observed property Cartesian order')
        multi_property += len(keys) > 1
    return {'registryOrderedStates': next_id, 'multiPropertyBlocks': multi_property,
            'scope': 'Observed ordering for this palette using Minecraft property definition order'}


def validate_facing_packets(log, directory):
    begin = list(re.finditer(r'GECKO_FACING_BEGIN pos=(-?\d+),(-?\d+),(-?\d+)', log))
    matches = list(re.finditer(r'GECKO_FACING_PACKET index=(\d+) state=(\d+) bytes=(\d+) sha256=([0-9a-f]{64})', log))
    end = list(re.finditer(r'GECKO_FACING_FINISH count=(\d+)', log))
    if len(begin) != 1 or len(end) != 1 or len(matches) != 12 or log.count('GECKO_FACING_PACKET') != 12 or int(end[0][1]) != 12:
        raise ValueError('Missing or duplicate facing packet observations')
    if not begin[0].end() < matches[0].start() or not matches[-1].end() < end[0].start():
        raise ValueError('Facing packets are out of order')
    position = [int(value) for value in begin[0].groups()]
    rows = json.loads((directory / 'minecraft-block-palette.json').read_bytes())
    by_name = {row['id']: row for row in rows}
    expected = [state['rawId'] for name in ('geckolib:gecko_habitat', 'geckolib:fertilizer') for state in by_name[name]['states']]
    packed = ((position[0] & ((1 << 26) - 1)) << 38) | ((position[2] & ((1 << 26) - 1)) << 12) | (position[1] & 0xfff)
    packets = []
    for index, match in enumerate(matches):
        packet_index, state, size = map(int, match.group(1, 2, 3))
        if packet_index != index or state != expected[index] or (index and matches[index - 1].end() >= match.start()):
            raise ValueError('Facing packet state or ordering differs from palette')
        value, encoded = state, bytearray()
        while value >= 128:
            encoded.append((value & 127) | 128); value >>= 7
        encoded.append(value)
        data = (directory / f'minecraft-facing-{index}.packet').read_bytes()
        if data != packed.to_bytes(8, 'big') + bytes(encoded) or len(data) != size or hashlib.sha256(data).hexdigest() != match[4]:
            raise ValueError('Facing packet payload differs')
        packets.append({'stateId': state, 'bytes': size, 'sha256': match[4]})
    return {'position': position, 'packets': packets, 'scope': 'Reserialized client-received Minecraft block update packets; no transport framing'}


def validate_fabric_direct(log, directory):
    matches = list(re.finditer(r'GECKO_FABRIC_DIRECT fragments=(\d+) bytes=(\d+) sha256=([0-9a-f]{64}) registries=(\d+)', log))
    if len(matches) != 1 or log.count('GECKO_FABRIC_DIRECT') != 1:
        raise ValueError('Missing or duplicate Fabric direct capture')
    fragments, size, digest, count = matches[0].groups()
    packet = (directory / 'minecraft-fabric-direct.packet').read_bytes()
    registry_bytes = (directory / 'minecraft-fabric-registries.json').read_bytes()
    registries = json.loads(registry_bytes)
    palette = json.loads((directory / 'minecraft-block-palette.json').read_bytes())
    if int(fragments) < 2 or int(size) != len(packet) or not packet or hashlib.sha256(packet).hexdigest() != digest or not isinstance(registries, dict) or len(registries) != int(count):
        raise ValueError('Fabric direct capture differs')
    if registries.get('minecraft:block') != {row['id']: row['rawId'] for row in palette}:
        raise ValueError('Fabric block registry differs from Minecraft block palette')
    return {'fragmentsIncludingTerminator': int(fragments), 'bytes': len(packet), 'sha256': digest,
            'registryCount': len(registries), 'registriesSha256': hashlib.sha256(registry_bytes).hexdigest(),
            'scope': 'Fabric-generated direct packet fragments combined without transport framing; not a network handshake'}


def validate_world_frames(log, lifecycle):
    """Check that retained world images were requested from completed render frames."""
    pattern = r'GECKO_WORLD_FRAME name=(minecraft-world-[a-z-]+\.png) tick=(\d+) draws=(\d+) frameDraws=(\d+)'
    rows = [(name, int(tick), int(draws), int(frame_draws)) for name, tick, draws, frame_draws in re.findall(pattern, log)]
    names = ['empty', 'wave-early', 'wave-late', 'entity', 'removed']
    if len(rows) != len(names) or log.count('GECKO_WORLD_FRAME name=') != len(rows):
        raise ValueError('Missing or duplicate completed world frame records')
    if [row[0] for row in rows] != [f'minecraft-world-{name}.png' for name in names]:
        raise ValueError('Completed world frame records are out of order')
    ticks = [row[1] for row in rows]
    draws = [row[2] for row in rows]
    if (ticks != sorted(ticks) or draws != sorted(draws) or draws[0] != 0
        or any(row[3] < 1 or row[3] > row[2] for row in rows[1:4])
        or rows[4][3] != 0 or rows[4][2] != lifecycle['draws']
        or rows[0][1] >= lifecycle['trackedTick'] or rows[3][1] >= lifecycle['removedTick']
        or rows[4][1] < lifecycle['removedTick']):
        raise ValueError('Completed world frame records do not match the entity lifecycle')
    return {name: {'tick': tick, 'draws': draw, 'frameDraws': frame_draw} for name, (_, tick, draw, frame_draw) in zip(names, rows)}


def image_changes(before, after):
    w, h, channels, a = capture.pixels(before)
    w2, h2, channels2, b = capture.pixels(after)
    if (w, h, channels) != (w2, h2, channels2) or w < 256 or h < 256:
        raise ValueError('World screenshot dimensions differ or are too small')
    # World lighting and other entities can change. This is only a visibility
    # sensitivity check, not attribution or cross-renderer pixel parity.
    changed = 0
    for y in range(h // 4, 3 * h // 4):
        for x in range(w // 4, 3 * w // 4):
            i = x * channels
            if a[y][i:i + 3] != b[y][i:i + 3]:
                changed += 1
    if changed < 200:
        raise ValueError('World screenshot has insufficient visible change near the fixture')
    def magenta(rows, dark=False):
        return sum(1 for row in rows[h // 4:15 * h // 16]
                   for i in range((w // 4) * channels, (3 * w // 4) * channels, channels)
                   if (row[i] >= 40 and row[i + 2] >= 40 and 2 * row[i + 1] < min(row[i], row[i + 2]))
                   if dark or (row[i] > 120 and row[i + 1] < 80 and row[i + 2] > 120))
    present, removed = magenta(a), magenta(b)
    mode = 'bright'
    if present < 200:
        present, removed = magenta(a, dark=True), magenta(b, dark=True)
        mode = 'dark'
    if present < 200 or removed > present // 20:
        raise ValueError('Diagnostic magenta texture was not visible only while the fixture was present')
    return {'width': w, 'height': h, 'centerChangedPixels': changed,
            'fixtureMagentaPixels': present, 'removedMagentaPixels': removed, 'magentaMode': mode}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--gecko-jar', type=Path, required=True)
    parser.add_argument('--gradle-java-home', type=Path, required=True)
    parser.add_argument('--client-java', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True, help='new directory')
    parser.add_argument('--loopback-port', type=int, default=0, help='optional loopback listener port for external network probes')
    parser.add_argument('--verify-loopback', action='store_true', help='check a real loopback Minecraft status handshake')
    parser.add_argument('--item-render', action='store_true', help='capture a separate real GeoItemRenderer GUI draw')
    parser.add_argument('--placed-block', action='store_true', help='place, render and remove a server-side Gecko block entity')
    parser.add_argument('--block-hold-ticks', type=int, default=20, help='block observation duration before and after removal, 20–400 ticks')
    parser.add_argument('--block-barrier', action='store_true', help='wait for explicit live-client capture markers before advancing the block lifecycle')
    parser.add_argument('--hold-ticks', type=int, default=60, help='entity lifetime in game ticks, 60–3000')
    parser.add_argument('--post-removal-ticks', type=int, default=10, help='world lifetime after removal, 10–400 ticks')
    parser.add_argument('--offline-loopback', action='store_true', help='allow offline login to this disposable loopback server')
    parser.add_argument('--align-reference-camera', action='store_true', help='align the external client to the Minecraft reference camera')
    parser.add_argument('--render-distance', type=int, help='pin the disposable Minecraft client render distance in chunks (2–32)')
    parser.add_argument('--fixed-time', type=int, help='freeze disposable server time and clear weather (0–23999)')
    parser.add_argument('--fixed-weather', choices=('clear', 'rain', 'thunder'), default='clear', help='weather when fixed time is enabled')
    parser.add_argument('--spawn-tick', type=int, default=60, help='fixture spawn tick, 60–600')
    parser.add_argument('--entity-yaw', type=int, choices=(0,90,180,270), default=180, help='fixture entity cardinal yaw')
    args = parser.parse_args()
    if not 0 <= args.loopback_port <= 65535 or not 60 <= args.hold_ticks <= 3000 or not 10 <= args.post_removal_ticks <= 400 or not 20 <= args.block_hold_ticks <= 400:
        raise ValueError('Invalid loopback port or fixture duration')
    if args.render_distance is not None and not 2 <= args.render_distance <= 32:
        raise ValueError('Invalid Minecraft render distance')
    if args.fixed_time is not None and not 0 <= args.fixed_time < 24000:
        raise ValueError('Invalid fixed world time')
    if args.fixed_weather != 'clear' and args.fixed_time is None:
        raise ValueError('Fixed weather requires a fixed world time')
    if not 60 <= args.spawn_tick <= 600:
        raise ValueError('Invalid fixture spawn tick')
    if args.offline_loopback and not (args.loopback_port or args.verify_loopback):
        raise ValueError('Offline loopback requires a listener')
    if args.align_reference_camera and not args.offline_loopback:
        raise ValueError('Camera alignment requires the disposable offline server')
    if args.block_barrier and not args.placed_block:
        raise ValueError('Block barrier requires the placed-block fixture')
    jar = args.gecko_jar.resolve(strict=True)
    if capture.digest(jar, 'sha512') != capture.GECKO_SHA512:
        raise ValueError('GeckoLib jar differs from the pinned artifact')
    capture.verify_fixture_pair()
    inputs = capture.INPUTS + [Path(__file__).resolve(), Path(network_probe.__file__).resolve()]
    before = {str(p.relative_to(capture.ROOT)): capture.digest(p) for p in inputs}
    out = args.output.absolute()
    out.mkdir(parents=False, exist_ok=False)
    run = out / 'client-run'
    run.mkdir()
    (run / 'options.txt').write_text('onboardAccessibility:false\npauseOnLostFocus:false\n' +
                                     (f'renderDistance:{args.render_distance}\n' if args.render_distance is not None else ''))
    mclib = out / 'mclib-20.jar'
    with zipfile.ZipFile(jar) as archive:
        mclib.write_bytes(archive.read('META-INF/jars/mclib-20.jar'))
    if args.verify_loopback and not args.loopback_port:
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as reservation:
            reservation.bind(('127.0.0.1', 0))
            args.loopback_port = reservation.getsockname()[1]
    command = [str(capture.ROOT / 'gradlew'), '--no-watch-fs', '-p', str(capture.PROJECT), 'runClient',
               '-PgeckoReferenceJar=' + str(jar), '-PgeckoReferenceMclibJar=' + str(mclib),
               '-PgeckoReferenceRunDir=' + str(run), '-PgeckoReferenceOutput=' + str(out / 'unused.png'),
               '-PgeckoReferenceJava=' + str(args.client_java.resolve(strict=True)), '-PgeckoReferenceWorld=true',
               '-PgeckoReferenceItemRender=' + str(args.item_render).lower(),
               '-PgeckoReferencePlacedBlock=' + str(args.placed_block).lower(),
               '-PgeckoReferenceBlockHoldTicks=' + str(args.block_hold_ticks),
               '-PgeckoReferenceBlockBarrier=' + (str(out) if args.block_barrier else ''),
               '-PgeckoReferenceLoopbackPort=' + str(args.loopback_port),
               '-PgeckoReferenceHoldTicks=' + str(args.hold_ticks),
               '-PgeckoReferencePostRemovalTicks=' + str(args.post_removal_ticks),
               '-PgeckoReferenceOfflineLoopback=' + str(args.offline_loopback).lower(),
               '-PgeckoReferenceAlignRemote=' + str(args.align_reference_camera).lower()]
    command.append('-PgeckoReferenceFixedTime=' + str(args.fixed_time if args.fixed_time is not None else -1))
    command.append('-PgeckoReferenceFixedWeather=' + args.fixed_weather)
    command.append('-PgeckoReferenceSpawnTick=' + str(args.spawn_tick))
    command.append('-PgeckoReferenceEntityYaw=' + str(args.entity_yaw))
    loopback_status = None
    with (out / 'client.log').open('w') as log:
        process = subprocess.Popen(command, cwd=capture.ROOT, env={**os.environ, 'JAVA_HOME': str(args.gradle_java_home.resolve(strict=True))},
                                   stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
        try:
            deadline = time.monotonic() + (480 if args.block_barrier else 240)
            if args.verify_loopback:
                marker = 'GECKO_WORLD_LOOPBACK_READY port=' + str(args.loopback_port)
                while marker not in (out / 'client.log').read_text(errors='replace'):
                    if process.poll() is not None or time.monotonic() >= deadline:
                        raise ValueError('Minecraft loopback listener did not become ready; see client.log')
                    time.sleep(0.1)
                loopback_status = network_probe.status(args.loopback_port)
            process.wait(timeout=max(1, deadline - time.monotonic()))
        except BaseException:
            try:
                os.killpg(process.pid, signal.SIGTERM)
            except ProcessLookupError:
                pass
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL)
                process.wait()
            raise
    if process.returncode:
        raise ValueError(f'Minecraft world capture failed ({process.returncode}); see client.log')
    if before != {str(p.relative_to(capture.ROOT)): capture.digest(p) for p in inputs} or capture.digest(jar, 'sha512') != capture.GECKO_SHA512:
        raise ValueError('World capture inputs changed during execution')
    lifecycle = validate_log((out / 'client.log').read_text(errors='replace'))
    if lifecycle['trackedTick'] < args.spawn_tick:
        raise ValueError('Fixture was tracked before the requested spawn tick')
    spawn_packet = out / 'minecraft-world-spawn.packet'
    if (spawn_packet.stat().st_size != lifecycle['spawnPacket']['bytes']
        or capture.digest(spawn_packet) != lifecycle['spawnPacket']['sha256']):
        raise ValueError('Server spawn packet payload differs from its trace')
    images = {name: out / f'minecraft-world-{name}.png' for name in ('empty', 'wave-early', 'wave-late', 'entity', 'removed')}
    frame_records = validate_world_frames((out / 'client.log').read_text(errors='replace'), lifecycle)
    visibility = image_changes(images['entity'], images['removed'])
    for name, image in images.items():
        if capture.pixels(image)[:2] != (visibility['width'], visibility['height']):
            raise ValueError(f'World screenshot dimensions differ: {name}')
    log_text = (out / 'client.log').read_text(errors='replace')
    if args.loopback_port:
        expected_listener = f"GECKO_WORLD_LOOPBACK_READY port={args.loopback_port} online={str(not args.offline_loopback).lower()}"
        if expected_listener not in log_text:
            raise ValueError('Loopback server login mode differs from the requested configuration')
    if lifecycle['ticks'] < lifecycle['removedTick'] + args.post_removal_ticks:
        raise ValueError('Post-removal fixture lifetime was shorter than requested')
    entity_definitions = None
    command_arguments = None
    if args.offline_loopback or args.placed_block:
        entity_definitions = validate_entity_definitions((out / 'minecraft-world-entity-types.json').read_bytes(), log_text)
        command_arguments = validate_command_arguments((out / 'minecraft-command-arguments.json').read_bytes(), log_text)
    aligned_reference = None
    if args.align_reference_camera:
        aligned_reference = validate_reference_camera(out, log_text, (visibility['width'], visibility['height']))
    fog_observation = parse_fog_observation(log_text)
    fog_uniform = parse_fog_uniform(log_text, fog_observation)
    draw_matrices = parse_draw_matrices(log_text)
    fog_color = parse_fog_color(log_text)
    world_environment = parse_world_environment(log_text, args.fixed_time, args.fixed_weather)
    world_biome = parse_world_biome(log_text)
    fog_inputs = parse_fog_inputs(log_text)
    noon_fog_blend = verify_noon_fog_blend(fog_inputs, fog_color, fog_observation, args.render_distance, args.fixed_time, args.fixed_weather)
    fog_effects = parse_fog_effects(log_text)
    fog_distances = parse_fog_distances(log_text)
    item_clock = parse_item_clock(log_text, lifecycle['draws'])
    block_clock = parse_block_clock(log_text, lifecycle['draws'])
    item_render = validate_item_render(log_text, out / 'minecraft-item-background.png', out / 'minecraft-item-render.png') if args.item_render else None
    block_render = validate_block_render(log_text, out / 'minecraft-block-background.png', out / 'minecraft-block-render.png') if args.item_render else None
    placed_block = validate_placed_block(log_text, out / 'minecraft-world-block.png', out / 'minecraft-world-block-removed.png') if args.placed_block else None
    placed_geometry = validate_placed_geometry(log_text) if args.placed_block else None
    block_light = validate_block_light_uniforms(log_text, out) if args.placed_block else None
    entity_light = validate_entity_light_uniforms(log_text, out)
    phase_matched_entity = validate_entity_phase_frame(out, log_text, (visibility['width'], visibility['height'])) if (out/'entity-phase-target.json').is_file() else None
    placed_pose = validate_placed_pose(log_text) if args.placed_block else None
    scale_normal_ladder = validate_scale_normal_ladder(log_text) if args.placed_block else None
    camera_normal_ladder = validate_camera_normal_ladder(log_text) if args.placed_block else None
    reflected_packing = validate_reflected_normal_packing(log_text) if args.placed_block else None
    reflected_draw = validate_reflected_gecko_draw(log_text) if args.placed_block else None
    placed_normals = validate_placed_normals(log_text, placed_pose) if args.placed_block else None
    placed_vertices = validate_placed_vertices(log_text, placed_pose) if args.placed_block else None
    facing_matrices = validate_block_facing_matrices(log_text) if args.placed_block else None
    visual_facings = validate_visual_facing_ladder(log_text, out) if args.block_barrier else None
    block_packets = validate_block_packets(log_text, out, placed_block['position']) if placed_block else None
    block_palette = validate_block_palette(out / 'minecraft-block-palette.json', log_text, block_packets) if block_packets else None
    facing_packets = validate_facing_packets(log_text, out) if block_packets else None
    fabric_direct = validate_fabric_direct(log_text, out) if block_packets else None
    result = {'status': 'exploratory', 'scope': 'Minecraft 1.20.4 integrated flat world and server-spawned GeckoLib 4.4.4 entity tracked over the local connection; no Minosoft world comparison',
              'geckoSha512': capture.GECKO_SHA512, 'inputsSha256': before, 'lifecycle': lifecycle, 'loopbackStatus': loopback_status,
              'loopbackConfiguration': {'port': args.loopback_port, 'offline': args.offline_loopback, 'holdTicks': args.hold_ticks, 'postRemovalTicks': args.post_removal_ticks, 'blockHoldTicks': args.block_hold_ticks, 'blockBarrier': args.block_barrier, 'alignRemote': args.align_reference_camera, 'renderDistance': args.render_distance, 'fixedTime': args.fixed_time, 'fixedWeather': args.fixed_weather, 'spawnTick': args.spawn_tick, 'entityYaw': args.entity_yaw},
              'alignedReference': aligned_reference, 'phaseMatchedEntity': phase_matched_entity, 'fogObservation': fog_observation, 'fogUniform': fog_uniform, 'fogColor': fog_color, 'worldEnvironment': world_environment, 'worldBiome': world_biome, 'fogInputs': fog_inputs, 'noonFogBlend': noon_fog_blend, 'drawMatrices': draw_matrices, 'fogEffects': fog_effects, 'fogDistances': fog_distances,
              'entityDefinitions': entity_definitions, 'commandArguments': command_arguments, 'itemClock': item_clock, 'blockClock': block_clock, 'itemRender': item_render, 'blockRender': block_render, 'placedBlock': placed_block, 'placedGeometry': placed_geometry, 'entityLightUniforms': entity_light, 'blockLightUniforms': block_light, 'placedPose': placed_pose, 'placedNormals': placed_normals, 'reflectedNormalPacking': reflected_packing, 'scaleNormalLadder': scale_normal_ladder, 'cameraNormalLadder': camera_normal_ladder, 'reflectedGeckoDraw': reflected_draw, 'placedVertices': placed_vertices, 'blockFacingMatrices': facing_matrices, 'visualFacingLadder': visual_facings, 'blockPackets': block_packets, 'blockPalette': block_palette, 'facingPackets': facing_packets, 'fabricDirect': fabric_direct,
              'images': {name: capture.digest(path) for name, path in images.items()}, 'frameRecords': frame_records, 'visibility': visibility}
    (out / 'manifest.json').write_text(json.dumps(result, indent=2) + '\n')
    (out / 'index.html').write_text('<!doctype html><html lang="en"><meta charset="utf-8"><title>GeckoLib world probe</title>'
        '<h1>GeckoLib entity in a disposable Minecraft world</h1><p>Server-spawned diagnostic entity tracked over the local connection. '
        'World and lighting may change between frames; this is not a Minosoft pixel comparison.</p>'
        f'<p>First entity renderer entry: fog shape {fog_observation["shape"]} '
        f'(0 spherical, 1 cylindrical), start {fog_observation["start"]}, end {fog_observation["end"]}; '
        f'camera submersion {fog_observation["submersion"]}, blindness {fog_observation["blindness"]}, '
        f'darkness {fog_observation["darkness"]}, rain {fog_observation["rain"]}. '
        'This is submission-time RenderSystem state, not a captured fragment uniform.</p>'
        f'<p>Fixture draw shader {fog_uniform["shader"]}: OpenGL uniforms after shader bind '
        f'shape {fog_uniform["shape"]}, start {fog_uniform["start"]}, end {fog_uniform["end"]}.</p>'
        f'<p>Fixture shader fog color RGBA: {fog_color["rgba"]}.</p>'
        '<p>The evidence manifest also retains the fixture shader model-view, projection and inverse-view-rotation matrices read at bind time.</p>'
        '<p>Direct terrain fog controls with temporarily injected blindness and darkness both selected spherical fog. '
        'They do not capture a shader draw or the full effect lifetime.</p>'
        '<p>Four direct terrain fog distance controls cover the near and far clamp and intermediate distances; see the evidence manifest.</p>'
        f'<p>A registered GeoItem also exercises the GeckoLib model and controller using its default monotonic clock for {len(item_clock["samples"])} frames. This probe does not draw the item.</p>'
        f'<p>A GeoBlockEntity separately exercises its default clock through the model and controller for {len(block_clock["samples"])} frames; it is not drawn in this probe.</p>'
        + ('<h2>GeckoLib GUI item renderer</h2><p>Actual GeoItemRenderer draw on an isolated background; no Minosoft pixel comparison.</p><img style="max-width:100%" src="minecraft-item-render.png" alt="Minecraft GeckoLib item renderer">' if item_render else '') +
        ('<h2>GeckoLib block renderer</h2><p>GeoBlockRenderer on an isolated GUI framebuffer; no placed block or Minosoft pixel comparison.</p><img style="max-width:100%" src="minecraft-block-render.png" alt="Minecraft GeckoLib block renderer">' if block_render else '') +
        ('<h2>Placed GeckoLib block entity</h2><p>Server placement, client tracking and world rendering with explicit full brightness, followed by removal; no Minosoft pixel comparison.</p><main><figure><img src="minecraft-world-block.png" alt="Placed Gecko block"><figcaption>Placed</figcaption></figure><figure><img src="minecraft-world-block-removed.png" alt="After removal"><figcaption>Removed</figcaption></figure></main>' if placed_block else '') +
        '<style>main{display:flex;gap:1em}figure{flex:1;margin:0}img{width:100%}</style><h2>Entity lifecycle</h2><main>' +
        ''.join(f'<figure><img src="{images[name].name}" alt="{name}"><figcaption>{name}</figcaption></figure>' for name in ('empty', 'entity', 'removed')) +
        '</main><h2>Wave animation</h2><p>Two real-time samples; the pose trace checks root rotation and arm rotation, translation and scale over '
        + str(lifecycle['animation']['samples']) + ' observed entity ages. Images are not fixed-time parity samples.</p><main>' +
        ''.join(f'<figure><img src="{images[name].name}" alt="{name}"><figcaption>{name}</figcaption></figure>' for name in ('wave-early', 'wave-late')) +
        '</main><p><a href="manifest.json">Evidence and scope</a></p></html>')
    print(json.dumps(result, indent=2))


if __name__ == '__main__':
    main()
