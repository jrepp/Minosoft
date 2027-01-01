#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify whole-scene probe evidence and summarize matched counter intervals."""
import argparse
import hashlib
import html
import json
import math
from pathlib import Path
import struct


def require(predicate, message):
    if not predicate:
        raise ValueError(message)


def read_artifact(artifact):
    path = Path(artifact['path'])
    require(path.stat().st_size <= 16 * 1024 * 1024, 'Artifact exceeds 16 MiB')
    data = path.read_bytes()
    require(hashlib.sha256(data).hexdigest() == artifact['sha256'], f'Artifact hash mismatch: {path.name}')
    require(len(data) == artifact['bytes'], f'Artifact size mismatch: {path.name}')
    return data


def histogram_delta(before, after):
    bounds = after['bucketUpperBoundsNanos']
    require(before.get('bucketUpperBoundsNanos', bounds) == bounds, 'Histogram bounds changed')
    old = before.get('buckets', [0] * len(bounds))
    require(len(old) == len(after['buckets']) == len(bounds), 'Histogram lengths differ')
    counts = [b - a for a, b in zip(old, after['buckets'])]
    require(all(n >= 0 for n in counts), 'Histogram reset within interval')
    n = after['samples'] - before.get('samples', 0)
    require(sum(counts) == n, 'Histogram sample count mismatch')
    total = after['totalNanos'] - before.get('totalNanos', 0)
    require(total >= 0, 'GPU timer reset within interval')
    def percentile(p):
        threshold, count = math.ceil(n * p), 0
        for bound, size in zip(bounds, counts):
            count += size
            if count >= threshold:
                return bound
        raise ValueError('Unreachable histogram percentile')
    valid = n >= 100 and total > 0
    return {'samples': n, 'totalNanos': total,
            'meanNanos': total / n if n else None,
            'medianUpperBoundNanos': percentile(.5) if valid else None,
            'p95UpperBoundNanos': percentile(.95) if valid else None,
            'status': 'MEASURED' if valid else 'INCOMPLETE',
            'bounds': bounds, 'buckets': counts}



def verify_inputs(identity):
    inputs = identity.get('activeInputs')
    if inputs is None:
        return 'NOT_RECORDED'
    raw = inputs['resourceProfileText'].encode()
    require(hashlib.sha256(raw).hexdigest() == inputs['resourceProfileSha256'], 'Resource profile snapshot changed')
    assets = json.loads(raw)['assets']
    require(assets['play_content_fingerprint'] == inputs['contentFingerprint'], 'Content fingerprint differs')
    require(assets.get('data_packs', []) == inputs['dataPacks'], 'Active fixture profile differs')
    for provenance in inputs['composedProvenance']:
        require(hashlib.sha256(provenance['text'].encode()).hexdigest() == provenance['sha256'], 'Composed provenance snapshot changed')
    return 'BOUND'


def verify(directory):
    identity = json.loads((directory / 'identity.json').read_text())
    input_status = verify_inputs(identity)
    plan_bytes = (directory / 'plan.json').read_bytes()
    require(hashlib.sha256(plan_bytes).hexdigest() == identity['planSha256'], 'Plan changed')
    plan = json.loads(plan_bytes)
    envelope = json.loads((directory / 'result.json').read_text())
    report = json.loads(read_artifact(envelope['artifact']))
    require(envelope['status'] == report['status'] == 'passed', 'Probe failed')
    require(report['name'] == plan['name'], 'Wrong probe report')
    endpoint = report['endpoints']['client']
    require(endpoint['trajectory'] == identity['trajectory'], 'Wrong trajectory')
    restorations = report['restoration']
    expected = sum(step['type'] == 'request' for step in plan['steps']) + bool(plan.get('reference'))
    require(len(restorations) == expected, 'Incomplete compensation inventory')
    for row in restorations:
        require(row['status'] == 'restored', 'Failed compensation')
        require(not row.get('result', {}).get('conflict'), 'Restoration conflict')
        require(all(f['status'] == 'restored' for f in row.get('result', {}).get('fields', [])), 'Unrestored presentation field')
    results = report['results']
    require(results['emptyStage']['notLoaded'] == 0, 'Stage not loaded')
    stage = results['stageBlocks']
    require(stage['notLoaded'] == 0, 'Prepared stage unloaded')
    cells = [stage['palette'][index] for index, count in stage['runs'] for _ in range(count)]
    bounds = next(step['body'] for step in plan['steps'] if step['name'] == 'emptyStage')
    sx = bounds['max']['x'] - bounds['min']['x'] + 1
    sz = bounds['max']['z'] - bounds['min']['z'] + 1
    stage_body = next(step['body'] for step in plan['steps'] if step['name'] == 'stage')
    for block in stage_body['blocks']:
        index = ((block['y'] - bounds['min']['y']) * sz + block['z'] - bounds['min']['z']) * sx + block['x'] - bounds['min']['x']
        require(cells[index].split('[')[0] == block['state'], 'Wrong material fixture cell')
    world = results['entities']['worldState']
    require(world['presentationTime'] == plan['reference']['timeOfDay'], 'Wrong presentation time')
    rain = world['presentationWeather']['rain']
    require(rain > 0 if identity['condition'] == 'rain' else rain == 0, 'Wrong presentation weather')
    actor = [e for e in results['entities']['entities'] if e['type'] == 'naturalist:rattlesnake']
    require(len(actor) == 1 and actor[0].get('contentFormat') == 'geckolib', 'Gecko actor not retained')
    require(actor[0].get('contentSelectedTextureVertices', 0) > 0, 'Actor geometry missing')
    require(actor[0].get('contentControllerCount') == 4, 'Actor controllers missing')
    images = []
    for step in plan['steps']:
        if step['name'].startswith('image') and step['type'] == 'query':
            image = results[step['name']]
            png = read_artifact(image['artifact'])
            require(png[:8] == b'\x89PNG\r\n\x1a\n', 'Not a PNG')
            target = image['result']['target']
            require(target['requestedFrame'] == target['copiedFrame'] and not target['late'], 'Late or wrong-frame capture')
            require(image['result']['generation'] == endpoint['generation'], 'Wrong capture generation')
            size = struct.unpack('>II', png[16:24])
            require(size == (target['region']['width'], target['region']['height']), 'PNG dimensions differ')
            state = target['frameState']
            require(state['shaderGeneration'] == results['captureFrame']['correlation']['shaderGeneration'], 'Shader changed during capture')
            images.append({'path': image['artifact']['path'], 'sha256': image['artifact']['sha256'],
                           'frame': target['copiedFrame'], 'pose': state['playerPose'],
                           'shaderFingerprint': state['shaderFingerprint']})
    require(bool(images), 'No images collected')
    presentation = results['presentation']
    expect_iris = identity['profile'] == 'bliss'
    require(presentation['enabled'] == expect_iris and presentation['installed'] == expect_iris, 'Wrong shader presentation')
    for im in images:
        require(im['shaderFingerprint'] == presentation.get('fingerprint'), 'Capture shader fingerprint differs')
    before, after = results['metricsBefore'], results['metricsAfter']
    require(before['endpointId'] == after['endpointId'] == endpoint['id'], 'Endpoint changed')
    a, b = before['runtime'], after['runtime']
    frames = b['frames'] - a['frames']
    duration = after['uptimeNanos'] - before['uptimeNanos']
    require(frames > 0 and duration > 0, 'Empty measurement interval')
    terrain = {}
    for key in ('failedBuilds', 'failedUploads', 'requestedBuilds', 'uploadedBytes'):
        delta = b['terrain'][key] - a['terrain'][key]
        require(delta >= 0, 'Terrain counters reset')
        terrain[key] = delta
    require(terrain['failedBuilds'] == terrain['failedUploads'] == 0, 'Terrain failures during measurement')
    first, last = results['before'], results['after']
    require(first['shaderGeneration'] == last['shaderGeneration'], 'Shader changed during measurement')
    gpu = {name: histogram_delta(first['gpuResources']['passTimings']['passes'].get(name, {}), value)
           for name, value in last['gpuResources']['passTimings']['passes'].items()}
    timing = results.get('timingsAfter', {})
    window_inside = 0 < timing.get('timingSamples', 0) <= frames
    programs = last['shaderPrograms']
    require(not programs.get('fallbackSceneBinds') and not programs.get('rejectedSceneBinds'), 'Unexpected shader fallback or rejection')
    draws_before = first['shaderPrograms'].get('submittedSceneDraws', {})
    draw_deltas = {name: count - draws_before.get(name, 0)
                   for name, count in programs.get('submittedSceneDraws', {}).items()}
    require(all(count >= 0 for count in draw_deltas.values()), 'Draw counters reset')
    if identity['profile'] == 'bliss':
        required = ['HAND/', 'BLOCK_ENTITIES/']
        if identity.get('control', 'none') != 'entity-off':
            required.append('ENTITIES/ENTITY/gbuffers_entities/')
        if identity.get('control', 'none') != 'particle-off':
            required.append('PARTICLES_TRANSLUCENT/')
        for prefix in required:
            require(sum(count for name, count in draw_deltas.items() if name.startswith(prefix)) > 0,
                    'Required producer did not draw: ' + prefix)
    return {'schema': 1, 'probeIntegrity': 'PASS', 'fullAcceptance': 'INCOMPLETE',
            'humanVisualAcceptance': 'UNREVIEWED', 'identity': identity,
            'inputIdentityStatus': input_status, 'reportSha256': envelope['artifact']['sha256'], 'images': images,
            'actor': {'vertices': actor[0]['contentSelectedTextureVertices'], 'controllers': 4},
            'interval': {'frames': frames, 'durationNanos': duration,
                         'meanFrameIntervalNanos': duration / frames,
                         'terrainCounterDeltas': terrain,
                         'framePercentileStatus': 'MEASURED' if window_inside else 'INCOMPLETE',
                         'frameWindowSamples': timing.get('timingSamples'),
                         'medianFrameNanos': timing.get('medianFrameNanos') if window_inside else None,
                         'p95FrameNanos': timing.get('p95FrameNanos') if window_inside else None},
            'gpuPassDeltas': gpu, 'physicalDrawDeltas': draw_deltas,
            'resources': {'beforeLive': first['gpuResources']['live'], 'afterLive': last['gpuResources']['live']},
            'shaderFallbacks': programs.get('fallbackSceneBinds', {}),
            'shaderRejections': programs.get('rejectedSceneBinds', {}),
            'restoredCompensations': len(restorations),
            'limits': ['Pixel composition and artistic quality require image review',
                       'Percentiles describe a contained rolling frame window, not all frames',
                       'GPU percentiles are fixed histogram upper bounds',
                       'This short interval does not close the sustained performance gate']}


def verify_environment(directory):
    identity = json.loads((directory / 'identity.json').read_text())
    input_status = verify_inputs(identity)
    plan_bytes = (directory / 'plan.json').read_bytes()
    require(hashlib.sha256(plan_bytes).hexdigest() == identity['planSha256'], 'Environment plan changed')
    plan = json.loads(plan_bytes)
    envelope = json.loads((directory / 'result.json').read_text())
    report = json.loads(read_artifact(envelope['artifact']))
    require(envelope['status'] == report['status'] == 'passed', 'Environment probe failed')
    require(report['name'] == plan['name'], 'Wrong environment report')
    restores = report['restoration']
    expected = sum(step['type'] == 'request' for step in plan['steps']) + 1
    require(len(restores) == expected, 'Wrong environment compensation count')
    for row in restores:
        require(row['status'] == 'restored' and not row.get('result', {}).get('conflict'), 'Environment restoration conflict')
        require(all(f['status'] == 'restored' for f in row.get('result', {}).get('fields', [])), 'Unrestored environment field')
    results, images, profiles = report['results'], [], {}
    for profile in ('native', 'bliss'):
        prefix = profile + '_'
        image = results[prefix + 'image']
        png = read_artifact(image['artifact'])
        target = image['result']['target']
        require(png[:8] == b'\x89PNG\r\n\x1a\n', 'Not an environment PNG')
        require(struct.unpack('>II', png[16:24]) == (target['region']['width'], target['region']['height']), 'Environment PNG dimensions differ')
        require(target['requestedFrame'] == target['copiedFrame'] and not target['late'], 'Late environment capture')
        require(image['result']['generation'] == report['endpoints']['client']['generation'], 'Environment endpoint changed')
        state = target['frameState']
        frame = results[prefix + 'frame']
        require(state['shaderGeneration'] == frame['correlation']['shaderGeneration'], 'Environment shader generation changed')
        require(state['shaderFingerprint'] == frame['data']['summary']['shaderFingerprint'], 'Environment fingerprint mismatch')
        require(bool(state['shaderFingerprint']) == (profile == 'bliss'), 'Wrong environment presentation')
        require(state['dimension'] == 'minecraft:overworld', 'Wrong environment dimension')
        require(results[prefix + 'player']['worldState']['presentationTime'] == plan['reference']['timeOfDay'], 'Wrong environment time')
        require(results[prefix + 'player']['worldState']['presentationWeather']['rain'] == 0, 'Wrong environment weather')
        programs = results[prefix + 'substrate']['shaderPrograms']
        require(not programs.get('fallbackSceneBinds') and not programs.get('rejectedSceneBinds'), 'Environment shader fallback or rejection')
        images.append({'profile': profile, 'path': image['artifact']['path'], 'sha256': image['artifact']['sha256'],
                       'frame': target['copiedFrame'], 'pose': state['playerPose'], 'shaderFingerprint': state['shaderFingerprint']})
        profiles[profile] = {'renderSummary': frame['data']['summary'],
                             'entityCount': results[prefix + 'entities'].get('entityCount'),
                             'physicalSceneDrawInventory': programs.get('submittedSceneDraws', {})}
    for key in ('x', 'y', 'z', 'yaw', 'pitch'):
        require(abs(images[0]['pose'][key] - images[1]['pose'][key]) <= 0.05, 'Environment A/B poses differ')
    return {'schema': 1, 'probeIntegrity': 'PASS', 'fullAcceptance': 'INCOMPLETE',
            'humanVisualAcceptance': 'UNREVIEWED', 'identity': identity,
            'inputIdentityStatus': input_status, 'reportSha256': envelope['artifact']['sha256'], 'images': images, 'profiles': profiles,
            'restoredCompensations': len(restores),
            'limits': ['Matched-view native/Bliss diagnostic composition, not pixel parity or artistic approval',
                       'No steady-state performance claim from these captures',
                       'Fixture list and content provenance remain part of the supported scope']}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('directory', type=Path)
    p.add_argument('--environment', action='store_true')
    args = p.parse_args()
    result = verify_environment(args.directory) if args.environment else verify(args.directory)
    (args.directory / 'verification.json').write_text(json.dumps(result, indent=2) + '\n')
    rows = ''.join(f'<figure><img src="{html.escape(Path(im["path"]).as_uri(), quote=True)}"><figcaption>Frame {im["frame"]}</figcaption></figure>' for im in result['images'])
    (args.directory / 'index.html').write_text('<!doctype html><meta charset="utf-8"><title>Whole-scene evidence</title><style>body{font:16px system-ui;margin:24px;background:#15191f;color:#eee}img{max-width:100%}pre{white-space:pre-wrap}</style><h1>Whole-scene evidence</h1><p>Probe integrity verified. Full acceptance incomplete; human visual review unreviewed.</p>' + rows + '<pre>' + html.escape(json.dumps(result, indent=2)) + '</pre>')
    print(json.dumps({'integrity': result['probeIntegrity'], 'interval': result.get('interval'),
                      'images': len(result['images']), 'restored': result['restoredCompensations']}))


if __name__ == '__main__':
    main()
