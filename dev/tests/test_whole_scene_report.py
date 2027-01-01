# Minosoft
# Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
import hashlib
import importlib.util
from pathlib import Path
import tempfile
import unittest

SPEC = importlib.util.spec_from_file_location('whole_scene_report', Path(__file__).parents[1] / 'whole-scene-report.py')
REPORT = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(REPORT)


class WholeSceneReportTest(unittest.TestCase):
    def histogram(self, samples=100, total=1000):
        return dict(samples=samples, totalNanos=total,
                    bucketUpperBoundsNanos=[100, 1000], buckets=[samples // 2, samples - samples // 2])

    def test_subtracts_prior_uptime_and_returns_upper_bounds(self):
        first = self.histogram(1000, 10000)
        last = self.histogram(1100, 11000)
        result = REPORT.histogram_delta(first, last)
        self.assertEqual(result['samples'], 100)
        self.assertEqual(result['meanNanos'], 10)
        self.assertEqual(result['medianUpperBoundNanos'], 100)
        self.assertEqual(result['p95UpperBoundNanos'], 1000)

    def test_rejects_reset_counters(self):
        with self.assertRaises(ValueError):
            REPORT.histogram_delta(self.histogram(1000), self.histogram(100))

    def test_rejects_changed_histogram_layout(self):
        last = self.histogram()
        last['bucketUpperBoundsNanos'] = [200, 1000]
        with self.assertRaises(ValueError):
            REPORT.histogram_delta(self.histogram(), last)

    def test_rejects_missing_buckets(self):
        last = self.histogram()
        last['buckets'] = [100]
        with self.assertRaises(ValueError):
            REPORT.histogram_delta({}, last)

    def test_rejects_inconsistent_sample_count(self):
        last = self.histogram()
        last['samples'] += 1
        with self.assertRaises(ValueError):
            REPORT.histogram_delta({}, last)

    def test_no_percentile_claim_for_underpowered_or_zero_timers(self):
        for samples, total in ((99, 1000), (100, 0), (0, 0)):
            result = REPORT.histogram_delta({}, self.histogram(samples, total))
            self.assertEqual(result['status'], 'INCOMPLETE')
            self.assertIsNone(result['p95UpperBoundNanos'])

    def test_detects_tampered_artifact_even_when_size_matches(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'artifact.json'
            path.write_bytes(b'original')
            artifact = dict(path=str(path), bytes=8, sha256=hashlib.sha256(b'original').hexdigest())
            self.assertEqual(REPORT.read_artifact(artifact), b'original')
            path.write_bytes(b'modified')
            with self.assertRaises(ValueError):
                REPORT.read_artifact(artifact)

    def test_detects_wrong_artifact_size(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'artifact.json'
            path.write_bytes(b'original')
            artifact = dict(path=str(path), bytes=9, sha256=hashlib.sha256(b'original').hexdigest())
            with self.assertRaises(ValueError):
                REPORT.read_artifact(artifact)


if __name__ == '__main__':
    unittest.main()
