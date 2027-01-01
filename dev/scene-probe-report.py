#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify scene probe artifacts and independently reconstruct captured production depth."""
import argparse
import base64
import hashlib
import html
import json
import math
from pathlib import Path
import struct


def require(condition, message):
    if not condition:
        raise ValueError(message)


def inverse(matrix):
    require(len(matrix) == 16 and all(math.isfinite(v) for v in matrix), 'invalid camera matrix')
    rows = [[float(matrix[col * 4 + row]) for col in range(4)] + [float(row == col) for col in range(4)] for row in range(4)]
    for col in range(4):
        pivot = max(range(col, 4), key=lambda row: abs(rows[row][col]))
        require(abs(rows[pivot][col]) > 1e-12, 'singular camera matrix')
        rows[col], rows[pivot] = rows[pivot], rows[col]
        scale = rows[col][col]
        rows[col] = [value / scale for value in rows[col]]
        for row in range(4):
            if row != col:
                scale = rows[row][col]
                rows[row] = [a - scale * b for a, b in zip(rows[row], rows[col])]
    return [row[4:] for row in rows]


def compare_depths(evidence, diagnostics, region, tolerance=0.05):
    require(evidence['depthDomain'] == 'native_shared_pre_hand', 'unqualified depth domain')
    width, height = evidence['worldWidth'], evidence['worldHeight']
    require(isinstance(width, int) and isinstance(height, int) and 0 < width <= 16384 and 0 < height <= 16384, 'invalid viewport')
    require(0 < region['width'] <= 256 and 0 < region['height'] <= 256, 'invalid region')
    require(0 <= region['x'] <= width-region['width'] and 0 <= region['y'] <= height-region['height'], 'region outside viewport')
    require(diagnostics['nonFiniteCount'] == 0, 'nonfinite captured depth')
    expected = evidence['samples']
    actual = diagnostics['samples']
    require(0 < len(expected) <= 64 and len(expected) == len(actual), 'sample inventory mismatch')
    def keyed(values):
        result = {}
        for sample in values:
            x, y = sample['x'], sample['y']
            require(isinstance(x, int) and isinstance(y, int) and 0 <= x < region['width'] and 0 <= y < region['height'], 'invalid sample coordinate')
            require((x, y) not in result, 'duplicate sample')
            result[x, y] = sample
        return result
    expected, actual = keyed(expected), keyed(actual)
    require(expected.keys() == actual.keys(), 'sample positions changed')
    matrix = inverse(evidence['viewProjectionColumnMajor'])
    eye = [evidence['localEye'][axis] for axis in ('x', 'y', 'z')]
    require(all(math.isfinite(v) for v in eye), 'invalid eye')
    rows = []
    for (x, y), sample in expected.items():
        depth = actual[x, y]['value']
        require(isinstance(depth, (int, float)) and math.isfinite(depth) and 0 <= depth <= 1, 'invalid raw depth')
        ndc = [2 * (region['x'] + x + 0.5) / width - 1,
               1 - 2 * (region['y'] + y + 0.5) / height, 2 * depth - 1, 1]
        point = [sum(a*b for a, b in zip(row, ndc)) for row in matrix]
        require(all(math.isfinite(v) for v in point) and abs(point[3]) > 1e-12, 'invalid homogeneous depth')
        distance = math.dist([v / point[3] for v in point[:3]], eye)
        qualified = sample['status'] == 'QUALIFIED_CUBE'
        if qualified:
            require(isinstance(sample['distance'], (int, float)) and math.isfinite(sample['distance']) and sample['distance'] >= 0, 'invalid expected distance')
        mismatch = qualified and (depth == 1 or abs(distance - sample['distance']) > tolerance)
        rows.append(dict(x=x, y=y, expectedStatus=sample['status'], expectedDistance=sample['distance'],
                         observedDistance=distance, rawDepth=depth, block=sample.get('block'),
                         status='FAIL' if mismatch else 'PASS' if qualified else 'INCOMPLETE'))
    return rows


def load_artifact(record, directory, maximum):
    path = Path(record['path']).resolve()
    require(path.parent == directory and path.is_file(), 'artifact escaped report directory')
    require(path.stat().st_size <= maximum, 'artifact exceeds size limit')
    data = path.read_bytes()
    require(hashlib.sha256(data).hexdigest() == record['sha256'], 'artifact hash mismatch')
    return data


def verify(output):
    output = Path(output).resolve()
    envelope = json.loads((output / 'result.json').read_text())
    require(envelope['status'] == 'passed', 'probe execution failed')
    report_path = Path(envelope['artifact']['path']).resolve()
    report = json.loads(load_artifact(envelope['artifact'], report_path.parent, 8 * 1024 * 1024))
    require(report['name'] == 'scene-geometry-native' and report['status'] == 'passed', 'wrong or failed probe')
    require(report['restoration'] and all(row['status'] == 'restored' for row in report['restoration']), 'restoration incomplete')
    identity = json.loads((output / 'identity.json').read_text())
    require(hashlib.sha256((output / 'plan.json').read_bytes()).hexdigest() == identity['planSha256'], 'plan changed')
    results = report['results']
    depth, image = results['depth'], results['image0']
    target = depth['result']['target']
    framebuffer = image['result']['target']
    require(target['source'] == 'native:opaque/pre-hand-depth' and target['semantic'] == 'pre_hand_depth', 'wrong depth source')
    require(target['copiedFrame'] == framebuffer['copiedFrame'] == target['requestedFrame'] and not target['late'], 'frames differ or late')
    require(depth['result']['generation'] == image['result']['generation'] == report['endpoints']['client']['generation'], 'endpoint generation changed')
    require(target['readbackFrame'] >= target['copiedFrame'], 'readback predates copy')
    for key in ('absoluteEye', 'playerPose', 'renderOrigin', 'worldAge', 'shaderGeneration', 'shaderFingerprint', 'nearStorageRevision', 'nearPublicationRevision'):
        require(target['frameState'].get(key) == framebuffer['frameState'].get(key), f'{key} changed between captures')
    for record in (depth, image):
        png = load_artifact(record['artifact'], report_path.parent, 16 * 1024 * 1024)
        require(png[:8] == b'\x89PNG\r\n\x1a\n' and record['result']['sha256'] == record['artifact']['sha256'], 'invalid PNG identity')
    rows = compare_depths(target['frameState']['sceneProbe'], target['depthDiagnostics'], target['region'])
    first, second = results['geometrySample'], results['geometryRepeat']
    require(first['pendingPages'] == second['pendingPages'] == 0 and first['rejectedPages'] == second['rejectedPages'] == 0, 'geometry cache incomplete')
    for key in ('uploads', 'uploadedBytes', 'geometryBytes'):
        require(first['cache'][key] == second['cache'][key], 'stationary repeat changed cached geometry')
    failures = sum(row['status'] == 'FAIL' for row in rows)
    replay_failures = sum(row['status'] == 'FAIL' for row in first['samples'])
    qualified = sum(row['status'] != 'INCOMPLETE' for row in rows)
    return dict(schema=1, captureIntegrity='PASS', pixelAcceptance='FAIL' if failures or replay_failures else 'PASS' if qualified else 'INCOMPLETE',
        fullAcceptance='INCOMPLETE', humanVisualAcceptance='UNREVIEWED', sourceIdentity=identity,
        verifierSha256=hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
        reportSha256=envelope['artifact']['sha256'], frame=target['copiedFrame'], endpointGeneration=depth['result']['generation'],
        cache=second['cache'], qualifiedDepthSamples=qualified, depthFailures=failures, replayFailures=replay_failures,
        samples=rows, image=image['artifact'], worldWidth=target['frameState']['sceneProbe']['worldWidth'],
        worldHeight=target['frameState']['sceneProbe']['worldHeight'], region=target['region'], restoredCompensations=len(report['restoration']))


def gallery(result, output):
    screenshot = Path(result['image']['path']).read_bytes()
    width, height = struct.unpack('>II', screenshot[16:24])
    sx, sy = width / result['worldWidth'], height / result['worldHeight']
    circles = []
    for row in result['samples']:
        color = {'PASS': '#00ff88', 'FAIL': '#ff3355', 'INCOMPLETE': '#ffcc00'}[row['status']]
        x, y = (result['region']['x'] + row['x'] + .5) * sx, (result['region']['y'] + row['y'] + .5) * sy
        label = html.escape(f"{row['status']} {row['block']} expected={row['expectedDistance']} actual={row['observedDistance']:.4f}")
        circles.append(f'<circle cx="{x}" cy="{y}" r="5" fill="none" stroke="{color}" stroke-width="2"><title>{label}</title></circle>')
    image = base64.b64encode(screenshot).decode()
    (output / 'index.html').write_text(f'''<!doctype html><meta charset="utf-8"><title>Scene visibility probes</title>
<style>body{{font:16px system-ui;background:#181b20;color:#eee;margin:2rem}}svg{{width:100%}}a{{color:#9cf}}</style>
<h1>Scene visibility probes</h1><p>Capture integrity: PASS. Pixel result: {result['pixelAcceptance']}. Full acceptance INCOMPLETE; human approval UNREVIEWED.</p>
<p>Green: qualified match. Red: mismatch. Yellow: unsupported or unloaded oracle. Hover markers for metric distances.</p>
<p>{result['qualifiedDepthSamples']} qualified depth samples; {result['depthFailures']} depth mismatches; {result['replayFailures']} replay mismatches. Diagnostic replay uses IDs/normals and shares cached geometry; production capture uses native opaque depth.</p>
<a href="verification.json">Measurements and source identity</a>
<svg viewBox="0 0 {width} {height}" xmlns="http://www.w3.org/2000/svg"><image width="{width}" height="{height}" href="data:image/png;base64,{image}"/>{''.join(circles)}</svg>''')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    try:
        result = verify(args.output)
        gallery(result, args.output)
    except (ValueError, KeyError, TypeError, OSError, struct.error) as error:
        result = dict(schema=1, captureIntegrity='FAIL', reason=str(error))
    (args.output / 'verification.json').write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps({key: value for key, value in result.items() if key not in ('samples', 'sourceIdentity')}))
    return 0 if result.get('captureIntegrity') == 'PASS' else 1


if __name__ == '__main__':
    raise SystemExit(main())
