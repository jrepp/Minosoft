# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
import copy
import importlib.util
from pathlib import Path
import unittest

SPEC = importlib.util.spec_from_file_location('scene_probe_report', Path(__file__).parents[1] / 'scene-probe-report.py')
REPORT = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(REPORT)


class SceneProbeReportTest(unittest.TestCase):
    def setUp(self):
        self.evidence = dict(depthDomain='native_shared_pre_hand', worldWidth=1, worldHeight=1,
            viewProjectionColumnMajor=[float(row == col) for col in range(4) for row in range(4)],
            localEye=dict(x=0, y=0, z=2), samples=[dict(x=0,y=0,status='QUALIFIED_CUBE',distance=2,block='stone')])
        self.depths = dict(nonFiniteCount=0, samples=[dict(x=0,y=0,value=.5)])
        self.region = dict(x=0,y=0,width=1,height=1)

    def test_matching_depth(self):
        self.assertEqual('PASS', REPORT.compare_depths(self.evidence, self.depths, self.region)[0]['status'])

    def test_missing_and_corrupt_depth_are_detected(self):
        for depth in (1, .8):
            self.depths['samples'][0]['value'] = depth
            self.assertEqual('FAIL', REPORT.compare_depths(self.evidence, self.depths, self.region)[0]['status'])

    def test_unknown_semantics_never_pass(self):
        self.evidence['samples'][0].update(status='UNSUPPORTED_SURFACE', distance=None)
        self.assertEqual('INCOMPLETE', REPORT.compare_depths(self.evidence, self.depths, self.region)[0]['status'])

    def test_corrupt_controls_rejected(self):
        for mutation in ('domain', 'camera', 'nan', 'duplicate', 'missing', 'outside', 'expected'):
            evidence, depths, region = copy.deepcopy((self.evidence, self.depths, self.region))
            if mutation == 'domain': evidence['depthDomain'] = 'iris_separate_domain'
            if mutation == 'camera': evidence['viewProjectionColumnMajor'] = [0] * 16
            if mutation == 'nan': depths['samples'][0]['value'] = float('nan')
            if mutation == 'duplicate':
                evidence['samples'] *= 2
                depths['samples'] *= 2
            if mutation == 'missing': depths['samples'] = []
            if mutation == 'outside': region['x'] = 2
            if mutation == 'expected': evidence['samples'][0]['distance'] = float('inf')
            with self.subTest(mutation=mutation), self.assertRaises(ValueError):
                REPORT.compare_depths(evidence, depths, region)


if __name__ == '__main__':
    unittest.main()
