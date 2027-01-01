#!/usr/bin/env python3
# Minosoft — Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Verify one returned-token upload-fault probe, including counter deltas."""
import argparse
import hashlib
import json
from pathlib import Path


def verify(report):
    def require(condition, message):
        if not condition:
            raise ValueError(message)

    require(report['status'] == 'passed', 'Probe did not pass')
    require(report['name'] == 'far-terrain-basic-upload-fault', 'Wrong probe')
    results = report['results']
    require(set(results) == {'profile', 'distantOff', 'idleBefore', 'before', 'armed',
                             'sign', 'idleAfter', 'consumed', 'coverage'}, 'Wrong step inventory')
    before, armed, after = (results[key] for key in ('before', 'armed', 'consumed'))
    require(before['active'] is False and armed['active'] is True and after['active'] is False,
            'Fault lifecycle was not inactive/armed/consumed')
    require(armed['fault'] == 'reject-next-near-upload' and bool(armed['restorationToken']),
            'Wrong fault or missing ownership token')
    require(after['consumedCount'] == before['consumedCount'] + 1, 'Fault was not consumed exactly once')
    require(after['invalidatedCount'] == before['invalidatedCount'], 'Fault was invalidated')
    for key in ('worldEpoch', 'shaderGeneration', 'providerGeneration', 'layoutGeneration', 'endpointGeneration'):
        require(before[key] == armed[key] == after[key], 'Generation changed: ' + key)
    require(before['endpointGeneration'] == report['endpoints']['client']['generation'], 'Endpoint mismatch')
    idle_fields = {'queuedBuilds', 'outstandingBuilds', 'activeBuilds', 'completionDepth',
                   'pendingUploads', 'pendingSubmissions', 'pendingFences', 'retiredPages', 'retiredBytes'}
    for name in ('idleBefore', 'idleAfter'):
        idle = results[name]['idleState']
        require(set(idle) == idle_fields and all(value == 0 for value in idle.values()), 'Terrain did not drain')
    require(results['sign']['enabled'] is True and results['sign']['currentBlock'] == 'minecraft:oak_sign',
            'Production mutation absent')
    restored = report['restoration']
    require(len(restored) == 7 and all(item['status'] == 'restored' and not item['result'].get('conflict')
                                      for item in restored), 'Restoration failed')
    sign = next(item['result'] for item in restored if item['operation'] == 'render.prepare-sign-text')
    distant = next(item['result'] for item in restored if item['operation'] == 'mods.distanthorizons.presentation')
    fault = next(item['result'] for item in restored if item['operation'] == 'render.terrain.fault')
    require(sign['enabled'] is False and sign['restored'] is True, 'Sign not restored')
    require(distant['override'] is None and distant['enabled'] is True, 'Distant override not restored')
    require(fault['active'] is False, 'Fault left armed')
    return {'status': 'PASS', 'consumedBefore': before['consumedCount'],
            'consumedAfter': after['consumedCount'], 'invalidatedCount': after['invalidatedCount'],
            'restorationToken': armed['restorationToken'], 'restored': len(restored)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('report', type=Path)
    parser.add_argument('--sha256', required=True)
    args = parser.parse_args()
    if args.report.stat().st_size > 8 * 1024 * 1024:
        raise ValueError('Report exceeds 8 MiB bound')
    raw = args.report.read_bytes()
    if hashlib.sha256(raw).hexdigest() != args.sha256:
        raise ValueError('Report SHA-256 differs from returned artifact')
    print(json.dumps(verify(json.loads(raw)), indent=2))


if __name__ == '__main__':
    main()
