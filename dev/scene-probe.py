#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Run restoring visibility probes on an isolated whole-scene trajectory."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location('whole_scene', Path(__file__).with_name('whole-scene.py'))
DRIVER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(DRIVER)


def plan():
    scene = json.loads((ROOT / 'acceptance/scenes/whole-scene.json').read_text())
    value = DRIVER.build_plan(scene, 'native', 'day', measure_ms=1000)
    value['name'] = 'scene-geometry-native'
    steps = value['steps']
    index = next(i for i, step in enumerate(steps) if step['name'] == 'captureFrame')
    token = DRIVER.ref('/results/geometry/token')
    steps[index:index] = [
        DRIVER.request('geometry', 'render.scene-probe.begin', {'sectionRadius': 1}, {
            'operation': 'render.scene-probe.end', 'body': {'token': token}}),
        dict(name='geometrySettle', type='sleep', durationMs=3000),
        DRIVER.query('geometryProgress', 'render.scene-probe.sample', {'token': token, 'statusOnly': True}),
        dict(name='geometryReady', type='await', operation='render.scene-probe.sample',
             body={'token': token, 'statusOnly': True}, until={'/pendingPages': 0}, timeoutMs=30000),
        DRIVER.query('geometrySample', 'render.scene-probe.sample', {'token': token}),
        DRIVER.query('geometryRepeat', 'render.scene-probe.sample', {'token': token})]
    capture = next(step for step in steps if step['name'] == 'captures')
    capture['body']['targets'].append(dict(frame=DRIVER.ref('/results/captureFrame/correlation/frame', 30),
        semantic='pre_hand_depth', region=dict(x=600, y=350, width=64, height=64)))
    ready = next(step for step in steps if step['name'] == 'imagesReady')
    ready['until']['/targets/1/ready'] = True
    image = next(i for i, step in enumerate(steps) if step['name'] == 'image0')
    steps.insert(image + 1, DRIVER.query('depth', 'render.capture.collect', {
        'scheduleId': DRIVER.ref('/results/captures/scheduleId'), 'index': 1}))
    return value


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--trajectory', required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--plan-only', action='store_true')
    args = parser.parse_args()
    if not args.trajectory.startswith('whole-scene-'):
        parser.error('Use an isolated whole-scene-* trajectory')
    args.output.mkdir(parents=True, exist_ok=False)
    destination = args.output.resolve()
    path = destination / 'plan.json'
    path.write_text(json.dumps(plan(), indent=2) + '\n')
    if args.plan_only:
        return 0
    identity = DRIVER.active_input_identity(args.trajectory)
    dirty = subprocess.check_output(['git', 'diff', '--binary'], cwd=ROOT)
    sources = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
               for directory in ('src/main', 'render-contracts/src/main')
               for p in (ROOT / directory).rglob('*') if p.suffix in ('.kt', '.java')}
    (destination / 'identity.json').write_text(json.dumps(dict(activeInputs=identity,
        planSha256=hashlib.sha256(path.read_bytes()).hexdigest(), dirtyPatchSha256=hashlib.sha256(dirty).hexdigest(),
        probeSources=sources), indent=2) + '\n')
    result = subprocess.run([str(ROOT / 'play.sh'), 'probe', 'run', str(path), '--trajectory', args.trajectory, '--json'],
        cwd=ROOT, capture_output=True, text=True, timeout=260)
    (destination / 'result.json').write_text(result.stdout)
    (destination / 'stderr.log').write_text(result.stderr)
    print(result.stdout or result.stderr)
    return result.returncode


if __name__ == '__main__':
    raise SystemExit(main())
