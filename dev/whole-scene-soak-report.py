#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify a sustained whole-scene run without promoting it to full acceptance."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path

SPEC = importlib.util.spec_from_file_location('whole_scene_report', Path(__file__).with_name('whole-scene-report.py'))
REPORT = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(REPORT)
require = REPORT.require


def verify(directory):
    path = directory / 'report.json'
    require(path.stat().st_size <= 32 * 1024 * 1024, 'Report exceeds 32 MiB')
    data = path.read_bytes()
    r = json.loads(data)
    require(r['execution'] == 'PASS' and r['restored'], 'Execution or restoration failed')
    require(r['requestedSeconds'] == 1800 and r['measuredNanos'] >= 1800 * 10**9, 'Thirty-minute duration not established')
    require(hashlib.sha256((directory / 'plan.json').read_bytes()).hexdigest() == r['planSha256'], 'Plan hash mismatch')
    expected = {'particle', 'held', 'actor', 'stage', 'mods.iris.probe', 'probe.presentation'}
    require({v['name'] for v in r['restoration']} == expected and len(r['restoration']) == 6, 'Wrong restoration inventory')
    for row in r['restoration']:
        require(row['status'] == 'RESTORED' and not row['result'].get('conflict'), 'Restoration conflict')
        require(all(v['status'] == 'restored' for v in row['result'].get('fields', [])), 'Unrestored presentation field')
    require(set(r['producerWarmupDrawDeltas']) == {'HAND/', 'ENTITIES/ENTITY/gbuffers_entities/', 'BLOCK_ENTITIES/', 'PARTICLES_TRANSLUCENT/'}, 'Wrong producer inventory')
    require(all(v > 0 for v in r['producerWarmupDrawDeltas'].values()), 'Missing producer execution')
    samples = r['samples']
    require(len(samples) == 180, 'Expected 180 ten-second samples')
    first, last = r['metricsBefore'], r['metricsAfter']
    endpoint = r['endpoints']['client']
    previous_time = previous_frames = None
    gaps, p95s, underpowered = [], [], 0
    baseline = first['runtime']['terrain']
    for sample in samples:
        m, state = sample['metrics'], sample['state']
        require(m['endpointId'] == endpoint['id'] and m['generation'] == endpoint['generation'], 'Wrong sampled endpoint')
        require(m['runtime']['renderReady'], 'Renderer lost readiness')
        require(all(m['runtime']['terrain'][key] == baseline[key] for key in ('failedBuilds', 'failedUploads')), 'Terrain failure during soak')
        require(any(e['type'] == 'naturalist:rattlesnake' and e.get('contentFormat') == 'geckolib' for e in state['entities']), 'Actor missing during soak')
        require(state['worldState']['presentationTime'] == 6000, 'Presentation time changed')
        require(state['worldState']['presentationWeather']['rain'] == 0, 'Presentation weather changed')
        require(state['timingSamples'] >= 100, 'Underpowered frame window')
        p95s.append(state['p95FrameNanos'])
        if previous_time is not None:
            require(sample['elapsedNanos'] > previous_time and m['runtime']['frames'] > previous_frames, 'Sample sequence did not advance')
            frame_delta = m['runtime']['frames'] - previous_frames
            gaps.append(max(0, frame_delta - state['timingSamples']))
            underpowered += frame_delta < state['timingSamples']
        previous_time, previous_frames = sample['elapsedNanos'], m['runtime']['frames']
    require(first['endpointId'] == last['endpointId'] == endpoint['id'], 'Measurement endpoint changed')
    require(first['generation'] == last['generation'] == endpoint['generation'], 'Measurement generation changed')
    duration = last['uptimeNanos'] - first['uptimeNanos']
    frames = last['runtime']['frames'] - first['runtime']['frames']
    require(duration > 0 and frames > 0, 'Empty measured interval')
    before, after = r['before'], r['after']
    require(before['shaderGeneration'] == after['shaderGeneration'], 'Shader generation changed')
    require(before['shaderFingerprint'] == after['shaderFingerprint'], 'Shader profile changed')
    require(not after['shaderPrograms'].get('fallbackSceneBinds') and not after['shaderPrograms'].get('rejectedSceneBinds'), 'Shader fallback or rejection')
    gpu = {name: REPORT.histogram_delta(before['gpuResources']['passTimings']['passes'].get(name, {}), value)
           for name, value in after['gpuResources']['passTimings']['passes'].items()}
    terrain = {key: last['runtime']['terrain'][key] - baseline[key]
               for key in ('failedBuilds', 'failedUploads', 'requestedBuilds', 'uploadedBytes')}
    require(all(v >= 0 for v in terrain.values()), 'Terrain counters reset')
    live_delta = after['gpuResources']['live'] - before['gpuResources']['live']
    old_draws = before['shaderPrograms'].get('submittedSceneDraws', {})
    new_draws = after['shaderPrograms'].get('submittedSceneDraws', {})
    producer_deltas = {}
    for prefix in r['producerWarmupDrawDeltas']:
        delta = sum(count - old_draws.get(name, 0) for name, count in new_draws.items() if name.startswith(prefix))
        require(delta >= 0, 'Producer counters reset')
        producer_deltas[prefix] = {'draws': delta, 'drawsPerMeasuredFrame': delta / frames}
    return {'schema': 1, 'executionAndRestoration': 'PASS',
            'fullAcceptance': 'INCOMPLETE', 'humanVisualAcceptance': 'UNREVIEWED',
            'sourceReportSha256': hashlib.sha256(data).hexdigest(),
            'durationNanos': duration, 'frames': frames, 'samples': len(samples),
            'meanFrameIntervalNanos': duration / frames,
            'worstObservedRollingP95Nanos': max(p95s),
            'rollingWindowsOver60FpsBudget': sum(v > 1e9 / 60 for v in p95s),
            'rollingWindowSampleSize': 600, 'uncoveredFramesBetweenWindows': sum(gaps),
            'overlappingWindowIntervals': underpowered,
            'allFrameTailAndHitchAcceptance': 'INCOMPLETE',
            'managedGpuResourceDelta': live_delta,
            'resourceEndpointStatus': 'MATCHED' if live_delta == 0 else 'REVIEW_REQUIRED',
            'terrainCounterDeltas': terrain, 'gpuPassDeltas': gpu,
            'producerWarmupDrawDeltas': r['producerWarmupDrawDeltas'],
            'producerIntervalDrawDeltas': producer_deltas,
            'restoredJournals': 6,
            'limits': ['Ten-second sampling leaves gaps between 600-frame windows; no global frame p95/p99 or exact hitch claim',
                       'Managed object counts do not measure total driver VRAM',
                       'Synthetic scene, one near backend, one pinned shader profile and one driver',
                       'Particle refresh includes bounded camera pose changes specified by the plan',
                       'Human visual acceptance and natural capstone gates remain open']}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    args = parser.parse_args()
    result = verify(args.directory)
    (args.directory / 'verification.json').write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps({k: v for k, v in result.items() if k not in ('gpuPassDeltas', 'limits')}))
