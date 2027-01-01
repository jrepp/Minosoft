#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Run a restoring composed-scene probe through the repository's play utility."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
SCENE = ROOT / 'acceptance/scenes/whole-scene.json'


def ref(path, add=None):
    value = {'$ref': path}
    if add is not None:
        value['add'] = add
    return value


def query(name, operation, body=None, **extra):
    return dict(name=name, type='query', operation=operation, body=body or {}, **extra)


def request(name, operation, body, restore=None, **extra):
    return dict(name=name, type='request', operation=operation, body=body,
                restore=restore or {'operation': 'core.ping'}, **extra)


def fixture(name, operation, **body):
    return request(name, operation, dict(enabled=True, **body),
                   {'operation': operation, 'body': {'enabled': False}})


def placements(scene):
    blocks = [dict(x=104 + i, y=9, z=109, state='minecraft:' + name)
              for i, name in enumerate(scene['swatches'])]
    for x, z, state in [(117, 107, 'oak_log'), (118, 107, 'oak_leaves'),
                         (108, 107, 'glass'), (104, 107, 'stone')]:
        blocks.extend(dict(x=x, y=y, z=z, state='minecraft:' + state)
                      for y in range(9, 12))
    blocks.append(dict(x=116, y=9, z=106, state='minecraft:chest'))
    return blocks


def build_plan(scene, profile, condition, motion=False, measure_ms=10000, quality='baseline', control='none'):
    if profile not in ('native', 'bliss') or condition not in scene['conditions']:
        raise ValueError('Unsupported profile or condition')
    if not 1000 <= measure_ms <= 10000:
        raise ValueError('Measurement interval must be 1000–10000 ms')
    options = {} if quality == 'baseline' else {'SSS_TYPE': '3', 'EMISSIVE_TYPE': '1'}
    if quality == 'balanced':
        options.update(shadowMapResolution='1024', SHADOW_FILTER_SAMPLE_COUNT='7')
    profile_values = {'enabled': profile == 'bliss'}
    if options and profile == 'bliss':
        profile_values['options'] = options
    steps = [query('initial', 'state.sample', {'view': 'client.player'},
                   **{'assert': {'/player/gamemode': 'creative'}}),
             query('emptyStage', 'world.blocks.sample', scene['emptyBounds'],
                   **{'assert': {'/notLoaded': 0, '/palette': ['minecraft:air']}}),
             request('clearGui', 'visual.prepare-reference', {
                 'hideHud': True, 'hideHitboxes': True, 'hideClouds': False,
                 'hideEntities': control == 'entity-off', 'hideParticles': control == 'particle-off', 'hideArm': False}),
             request('iris', 'mods.iris.probe', {'action': 'capture'}, {
                 'operation': 'mods.iris.probe', 'body': {
                     'action': 'restore', 'token': ref('/results/iris/token')}}),
             request('profile', 'mods.iris.probe', {
                 'action': 'apply', 'token': ref('/results/iris/token'),
                 'values': profile_values}, deadlineMs=30000)]
    if condition == 'rain':
        steps[0]['assert']['/worldState/presentationWeather/overridden'] = False
    saved_pose = {key: ref('/results/initial/player/' + key)
                  for key in ('x', 'y', 'z', 'yaw', 'pitch')}
    steps.append(request('stage', 'content.place-blocks', {
        'blocks': placements(scene), 'camera': scene['camera']}, {
            'operation': 'content.place-blocks', 'body': {
                'blocks': [dict(block, state='minecraft:air') for block in placements(scene)],
                'camera': saved_pose}}))
    actor_body = dict(function='minosoft_acceptance:naturalist_snake/summon',
                      arguments={}, origin=scene['origin'], camera=scene['camera'])
    steps.append(request('actor', 'content.execute-local', actor_body, {
        'operation': 'content.execute-local', 'body': dict(
            actor_body, function='minosoft_acceptance:naturalist_snake/remove')}))
    steps.extend([fixture('held', 'render.prepare-translucent-held-item', item='minecraft:glass'),
                  request('idle', 'render.terrain.flush-idle',
                          {'condition': 'ALL', 'timeoutMs': 29000}, deadlineMs=30000),
                  dict(name='settle', type='sleep', durationMs=3000)])
    if condition == 'rain':
        steps.append(fixture('weather', 'render.prepare-weather'))
    side_pose = dict(scene['camera'], yaw=50.0)
    steps.extend([request('particlePose', 'content.execute-local', dict(
                      actor_body, function='minosoft:terrain_reference_pose', camera=side_pose)),
                  fixture('particle', 'render.prepare-translucent-particle'),
                  request('restoreScenePose', 'content.execute-local', dict(
                      actor_body, function='minosoft:terrain_reference_pose')),
                  query('stageBlocks', 'world.blocks.sample', scene['emptyBounds']),
                  query('entities', 'state.sample', {'view': 'client.entities'}),
                  query('world', 'state.sample', {'view': 'client.world'}),
                  query('presentation', 'mods.iris.presentation'),
                  request('drawInventory', 'render.substrate', {}),
                  request('clearBeforeCapture', 'visual.prepare-reference', {
                      'hideHud': True, 'hideHitboxes': True, 'hideClouds': False,
                      'hideEntities': control == 'entity-off', 'hideParticles': control == 'particle-off', 'hideArm': False}),
                  query('captureFrame', 'render.query')])
    targets = [dict(frame=ref('/results/captureFrame/correlation/frame', add))
               for add in ((30, 45, 60, 90) if motion else (30,))]
    steps.append(request('captures', 'render.capture.schedule', {'targets': targets, 'expireAfterFrames': 1800}, {
        'operation': 'render.capture.cancel', 'body': {
            'scheduleId': ref('/results/captures/scheduleId')}}))
    if motion:
        steps.append(request('motion', 'input.schedule', {
            'events': [dict(frame=ref('/results/captureFrame/correlation/frame', add),
                            code='key_w', action=action)
                       for add, action in ((35, 'press'), (65, 'release'))],
            'settleFrames': 20}, {'operation': 'input.schedule.cancel', 'body': {
                'scheduleId': ref('/results/motion/scheduleId')}}))
        steps.append(dict(name='motionDone', type='await', operation='input.schedule.inspect',
                          body={'scheduleId': ref('/results/motion/scheduleId')},
                          until={'/status': 'complete'}, timeoutMs=20000))
    steps.append(dict(name='imagesReady', type='await', operation='render.capture.collect',
                      body={'scheduleId': ref('/results/captures/scheduleId')},
                      until={f'/targets/{i}/ready': True for i in range(len(targets))},
                      timeoutMs=20000))
    steps.extend(query(f'image{i}', 'render.capture.collect', {
        'scheduleId': ref('/results/captures/scheduleId'), 'index': i})
        for i in range(len(targets)))
    if motion:
        steps.extend([request('returnMeasuredView', 'content.execute-local', dict(
            actor_body, function='minosoft:terrain_reference_pose')),
            dict(name='settleMeasuredView', type='sleep', durationMs=1500)])
    steps.extend([request('before', 'render.substrate', {}),
                  query('metricsBefore', 'metrics.snapshot'),
                  dict(name='measuredInterval', type='sleep', durationMs=measure_ms),
                  query('metricsAfter', 'metrics.snapshot'),
                  query('timingsAfter', 'state.sample', {'view': 'client.player'}), request('after', 'render.substrate', {})])
    return dict(schema=1, name=f'whole-scene-{profile}-{condition}' + ('-motion' if motion else '') + '-' + quality + '-' + control,
                maxDurationMs=180000, reference={
                    'hudEnabled': False, 'hitboxesEnabled': False,
                    'cloudsSuppressed': False, 'worldBorderSuppressed': False, 'particlesSuppressed': control == 'particle-off',
                    'entitiesSuppressed': control == 'entity-off', 'armSuppressed': False,
                    'backgroundThrottle': False, 'timeOfDay': scene['conditions'][condition],
                    **({'clearWeather': True} if condition != 'rain' else {})}, steps=steps)



def active_input_identity(trajectory):
    result = subprocess.run([str(ROOT / 'play.sh'), 'setup', 'list', '--json'],
                            cwd=ROOT, capture_output=True, text=True, check=True, timeout=30)
    setups = [entry for entry in json.loads(result.stdout)['setups']
              if entry['trajectory'] == trajectory and entry['modpack'] == 'whole-scene-acceptance']
    if len(setups) != 1:
        raise ValueError('Expected exactly one configured whole-scene acceptance setup')
    profile = Path(setups[0]['path']) / 'profiles/minosoft/resources/Default.json'
    data = profile.read_bytes()
    assets = json.loads(data)['assets']
    inputs = {'resourceProfilePath': str(profile),
              'resourceProfileSha256': hashlib.sha256(data).hexdigest(),
              'resourceProfileText': data.decode('utf-8'),
              'resourceProfileMtimeNanos': profile.stat().st_mtime_ns,
              'contentFingerprint': assets['play_content_fingerprint'],
              'dataPacks': assets.get('data_packs', []), 'resourcePacks': assets['resource_packs']}
    inputs['composedProvenance'] = []
    for pack in assets['resource_packs']:
        provenance = Path(pack['path']) / 'provenance.json'
        if provenance.is_file():
            inputs['composedProvenance'].append({'path': str(provenance),
                'sha256': hashlib.sha256(provenance.read_bytes()).hexdigest(),
                'text': provenance.read_text()})
    return inputs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--trajectory', required=True)
    parser.add_argument('--profile', choices=('native', 'bliss'), required=True)
    parser.add_argument('--condition', choices=('day', 'dusk', 'night', 'rain'), default='day')
    parser.add_argument('--view', choices=('composition', 'underwater', 'vista'), default='composition')
    parser.add_argument('--motion', action='store_true')
    parser.add_argument('--quality', choices=('baseline', 'authored', 'balanced'), default='baseline')
    parser.add_argument('--control', choices=('none', 'entity-off', 'particle-off'), default='none')
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--plan-only', action='store_true')
    args = parser.parse_args()
    if not args.trajectory.startswith('whole-scene-'):
        parser.error('Use an explicit whole-scene-* acceptance trajectory')
    args.output.mkdir(parents=True, exist_ok=False)
    scene = json.loads(SCENE.read_text())
    if args.view != 'composition':
        scene['camera'] = scene['views'][args.view]
    plan = build_plan(scene, args.profile, args.condition, args.motion, quality=args.quality, control=args.control)
    plan_file = args.output.resolve() / 'plan.json'
    plan_file.write_text(json.dumps(plan, indent=2) + '\n')
    inputs = None if args.plan_only else active_input_identity(args.trajectory)
    identity = {'activeInputs': inputs, 'sceneSha256': hashlib.sha256(SCENE.read_bytes()).hexdigest(),
                'driverSha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
                'planSha256': hashlib.sha256(plan_file.read_bytes()).hexdigest(),
                'trajectory': args.trajectory, 'profile': args.profile,
                'condition': args.condition, 'view': args.view, 'quality': args.quality, 'control': args.control, 'humanVisualAcceptance': 'UNREVIEWED',
                'fullAcceptance': 'INCOMPLETE'}
    (args.output / 'identity.json').write_text(json.dumps(identity, indent=2) + '\n')
    if args.plan_only:
        return
    result = subprocess.run([str(ROOT / 'play.sh'), 'probe', 'run', str(plan_file),
                             '--trajectory', args.trajectory, '--json'], cwd=ROOT,
                            capture_output=True, text=True, timeout=260)
    (args.output / 'result.json').write_text(result.stdout)
    (args.output / 'stderr.log').write_text(result.stderr)
    print(result.stdout or result.stderr, flush=True)
    sys.exit(result.returncode)


if __name__ == '__main__':
    main()
