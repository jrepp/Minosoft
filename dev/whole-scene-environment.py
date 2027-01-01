#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Capture native/Bliss composition at an already established natural-world pose."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location('whole_scene', Path(__file__).with_name('whole-scene.py'))
DRIVER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(DRIVER)
query, request, ref = DRIVER.query, DRIVER.request, DRIVER.ref


def plan(condition):
    steps = [query('initial', 'state.sample', {'view': 'client.player'},
                   **{'assert': {'/worldState/dimension': 'minecraft:overworld'}}),
             request('clearGui', 'visual.prepare-reference', {
                 'hideHud': True, 'hideHitboxes': True, 'hideClouds': False,
                 'hideEntities': False, 'hideParticles': False, 'hideArm': False}),
             request('iris', 'mods.iris.probe', {'action': 'capture'}, {
                 'operation': 'mods.iris.probe', 'body': {
                     'action': 'restore', 'token': ref('/results/iris/token')}})]
    for profile in ('native', 'bliss'):
        prefix = profile + '_'
        values = {'enabled': profile == 'bliss'}
        steps.extend([
            request(prefix + 'profile', 'mods.iris.probe', {
                'action': 'apply', 'token': ref('/results/iris/token'), 'values': values}, deadlineMs=30000),
            *([request(prefix + 'options', 'mods.iris.probe', {
                'action': 'apply', 'token': ref('/results/iris/token'),
                'values': {'options': {'SSS_TYPE': '3', 'EMISSIVE_TYPE': '1'}}}, deadlineMs=30000)]
              if profile == 'bliss' else []),
            dict(name=prefix + 'settle', type='sleep', durationMs=6000),
            query(prefix + 'player', 'state.sample', {'view': 'client.player'}),
            query(prefix + 'entities', 'state.sample', {'view': 'client.entities'}),
            request(prefix + 'clearGui', 'visual.prepare-reference', {
                'hideHud': True, 'hideHitboxes': True, 'hideClouds': False,
                'hideEntities': False, 'hideParticles': False, 'hideArm': False}),
            query(prefix + 'frame', 'render.query', {'sections': ['summary', 'terrain']}),
            request(prefix + 'schedule', 'render.capture.schedule', {
                'expireAfterFrames': 1800,
                'targets': [{'frame': ref('/results/' + prefix + 'frame/correlation/frame', 30)}]}, {
                    'operation': 'render.capture.cancel', 'body': {
                        'scheduleId': ref('/results/' + prefix + 'schedule/scheduleId')}}),
            dict(name=prefix + 'ready', type='await', operation='render.capture.collect',
                 body={'scheduleId': ref('/results/' + prefix + 'schedule/scheduleId')},
                 until={'/targets/0/ready': True}, timeoutMs=30000),
            query(prefix + 'image', 'render.capture.collect', {
                'scheduleId': ref('/results/' + prefix + 'schedule/scheduleId'), 'index': 0}),
            request(prefix + 'substrate', 'render.substrate', {}),
            query(prefix + 'metrics', 'metrics.snapshot')])
    return dict(schema=1, name='whole-scene-natural-' + condition, maxDurationMs=180000,
                reference={'hudEnabled': False, 'hitboxesEnabled': False,
                           'cloudsSuppressed': False, 'worldBorderSuppressed': False, 'entitiesSuppressed': False,
                           'particlesSuppressed': False, 'armSuppressed': False,
                           'backgroundThrottle': False, 'clearWeather': True,
                           'timeOfDay': {'day': 6000, 'dusk': 12000, 'night': 18000}[condition]}, steps=steps)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--trajectory', required=True)
    parser.add_argument('--condition', choices=('day', 'dusk', 'night'), default='day')
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    if not args.trajectory.startswith('whole-scene-environment-'):
        parser.error('Use an isolated whole-scene-environment-* trajectory')
    args.output.mkdir(parents=True, exist_ok=False)
    path = args.output.resolve() / 'plan.json'
    path.write_text(json.dumps(plan(args.condition), indent=2) + '\n')
    inputs = DRIVER.active_input_identity(args.trajectory)
    result = subprocess.run([str(ROOT / 'play.sh'), 'probe', 'run', str(path), '--trajectory', args.trajectory, '--json'],
                            cwd=ROOT, capture_output=True, text=True, timeout=260)
    (args.output / 'result.json').write_text(result.stdout)
    (args.output / 'stderr.log').write_text(result.stderr)
    (args.output / 'identity.json').write_text(json.dumps({
        'activeInputs': inputs,
        'planSha256': hashlib.sha256(path.read_bytes()).hexdigest(),
        'driverSha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
        'fullAcceptance': 'INCOMPLETE', 'humanVisualAcceptance': 'UNREVIEWED'}, indent=2) + '\n')
    print(result.stdout or result.stderr, flush=True)
    sys.exit(result.returncode)


if __name__ == '__main__':
    main()
