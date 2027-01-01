#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Falsify a completed live report without changing its original artifacts."""
import argparse
import copy
import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile

SPEC = importlib.util.spec_from_file_location('whole_scene_report', Path(__file__).with_name('whole-scene-report.py'))
VERIFY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFY)


def run(source):
    VERIFY.verify(source)
    original = json.loads((source / 'result.json').read_text())
    report = json.loads(Path(original['artifact']['path']).read_text())
    first_image = next(k for k in report['results'] if k.startswith('image') and 'artifact' in report['results'][k])
    def change_frame(r):
        r['results'][first_image]['result']['target']['copiedFrame'] += 1
    def change_generation(r):
        r['results'][first_image]['result']['generation'] += 1
    def change_fingerprint(r):
        r['results'][first_image]['result']['target']['frameState']['shaderFingerprint'] = 'wrong-pack'
    def missing_restore(r):
        r['restoration'].pop()
    def restore_conflict(r):
        r['restoration'][0]['result']['conflict'] = True
    def missing_actor(r):
        r['results']['entities']['entities'] = []
    def wrong_stage(r):
        r['results']['stageBlocks']['palette'] = ['minecraft:air'] * len(r['results']['stageBlocks']['palette'])
    def reset_frames(r):
        r['results']['metricsAfter']['runtime']['frames'] = 0
    def wrong_endpoint(r):
        r['results']['metricsAfter']['endpointId'] = 'another-endpoint'
    def fallback(r):
        r['results']['after']['shaderPrograms']['fallbackSceneBinds'] = {'unexpected': 1}
    def missing_foreground(r):
        first = r['results']['before']['shaderPrograms'].get('submittedSceneDraws', {})
        last = r['results']['after']['shaderPrograms']['submittedSceneDraws']
        for name in list(last):
            if name.startswith('HAND/'):
                last[name] = first.get(name, 0)
    changes = (missing_foreground, change_frame, change_generation, change_fingerprint, missing_restore,
               restore_conflict, missing_actor, wrong_stage, reset_frames, wrong_endpoint, fallback)
    results = []
    with tempfile.TemporaryDirectory(prefix='whole-scene-mutations-') as temp:
        root = Path(temp)
        for change in changes:
            candidate = root / change.__name__
            candidate.mkdir()
            for name in ('identity.json', 'plan.json'):
                (candidate / name).write_bytes((source / name).read_bytes())
            mutated = copy.deepcopy(report)
            change(mutated)
            data = json.dumps(mutated).encode()
            report_file = candidate / 'report.json'
            report_file.write_bytes(data)
            envelope = copy.deepcopy(original)
            envelope['artifact'].update(path=str(report_file), bytes=len(data), sha256=hashlib.sha256(data).hexdigest())
            (candidate / 'result.json').write_text(json.dumps(envelope))
            try:
                VERIFY.verify(candidate)
            except (ValueError, KeyError, IndexError) as error:
                results.append({'mutation': change.__name__, 'rejected': True, 'reason': str(error)})
            else:
                raise AssertionError('Verifier accepted mutation: ' + change.__name__)
    return {'sourceReportSha256': original['artifact']['sha256'], 'positiveControl': 'PASS', 'mutations': results}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    args = parser.parse_args()
    outcome = run(args.directory)
    (args.directory / 'mutation-check.json').write_text(json.dumps(outcome, indent=2) + '\n')
    print(f"Positive control passed; {len(outcome['mutations'])} corrupted reports rejected.")
