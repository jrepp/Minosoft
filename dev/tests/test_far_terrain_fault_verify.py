# Minosoft — Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
import copy
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location('fault_verify', Path(__file__).parents[1] / 'far-terrain-fault-verify.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class FaultVerificationTest(unittest.TestCase):
    def fixture(self):
        state = dict(active=False, consumedCount=7, invalidatedCount=2, worldEpoch=1,
                     shaderGeneration=9, providerGeneration=1, layoutGeneration=1, endpointGeneration=1)
        before = copy.deepcopy(state)
        armed = dict(state, active=True, fault='reject-next-near-upload', restorationToken='terrain-fault-b')
        after = dict(state, consumedCount=8)
        idle = dict.fromkeys(('queuedBuilds', 'outstandingBuilds', 'activeBuilds', 'completionDepth',
                              'pendingUploads', 'pendingSubmissions', 'pendingFences', 'retiredPages', 'retiredBytes'), 0)
        return dict(status='passed', name='far-terrain-basic-upload-fault', endpoints={'client': {'generation': 1}},
                    results=dict(profile={}, distantOff={}, idleBefore={'idleState': idle.copy()},
                                 before=before, armed=armed, consumed=after, sign=dict(enabled=True, currentBlock='minecraft:oak_sign'),
                                 idleAfter={'idleState': idle.copy()}, coverage={}),
                    restoration=[dict(operation='core.ping', status='restored', result={}) for _ in range(4)] + [
                        dict(operation='render.prepare-sign-text', status='restored', result=dict(enabled=False, restored=True)),
                        dict(operation='mods.distanthorizons.presentation', status='restored', result=dict(override=None, enabled=True)),
                        dict(operation='render.terrain.fault', status='restored', result=dict(active=False))])

    def test_repeated_token_and_nonzero_prior_counts_pass(self):
        self.assertEqual(module.verify(self.fixture())['status'], 'PASS')

    def test_unconsumed_or_multiple_consumption_rejected(self):
        for count in (7, 9):
            report = self.fixture()
            report['results']['consumed']['consumedCount'] = count
            with self.assertRaises(ValueError):
                module.verify(report)

    def test_invalidated_or_changed_generation_rejected(self):
        for key in ('invalidatedCount', 'shaderGeneration', 'endpointGeneration'):
            report = self.fixture()
            report['results']['consumed'][key] += 1
            with self.assertRaises(ValueError):
                module.verify(report)

    def test_restore_conflict_or_armed_fault_rejected(self):
        report = self.fixture()
        report['restoration'][0]['status'] = 'conflict'
        with self.assertRaises(ValueError):
            module.verify(report)
        report = self.fixture()
        report['restoration'][-1]['result']['active'] = True
        with self.assertRaises(ValueError):
            module.verify(report)

    def test_pending_work_or_missing_production_mutation_rejected(self):
        report = self.fixture()
        report['results']['idleAfter']['idleState']['queuedBuilds'] = 1
        with self.assertRaises(ValueError):
            module.verify(report)
        report = self.fixture()
        report['results']['idleAfter']['idleState'] = {}
        with self.assertRaises(ValueError):
            module.verify(report)
        report = self.fixture()
        report['results']['sign']['currentBlock'] = None
        with self.assertRaises(ValueError):
            module.verify(report)


if __name__ == '__main__':
    unittest.main()
