# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import live_block_replay as replay


class LiveBlockReplayTest(unittest.TestCase):
    def test_reconstructs_only_from_verified_combined_evidence(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'manifest.json').write_text('{}')
            (root / 'minosoft-live-inputs.json').write_text(json.dumps({'sourceSha256': {'fixture': 'abc'}}))
            with patch.object(replay.live, 'verify', return_value={'blockEvidence': {'present': 'block'}}), \
                 patch.object(replay.live, 'verify_block_report') as verify:
                result = replay.ensure_block_result(root)
            stored = json.loads(result.read_text())
            self.assertEqual(stored['present'], 'block')
            self.assertEqual(stored['sourceSha256'], {'fixture': 'abc'})
            self.assertEqual(stored['manifestSha256'], replay.capture.digest(root / 'manifest.json'))
            verify.assert_called_once_with(root)

    def test_failed_verification_removes_new_result(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'manifest.json').write_text('{}')
            (root / 'minosoft-live-inputs.json').write_text('{"sourceSha256": {}}')
            with patch.object(replay.live, 'verify', return_value={'blockEvidence': {}}), \
                 patch.object(replay.live, 'verify_block_report', side_effect=ValueError('invalid')):
                with self.assertRaisesRegex(ValueError, 'invalid'):
                    replay.ensure_block_result(root)
            self.assertFalse((root / 'live-block-result.json').exists())

    def test_existing_result_is_verified_without_overwrite(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            target = root / 'live-block-result.json'
            target.write_text('original')
            with patch.object(replay.live, 'verify') as combined, \
                 patch.object(replay.live, 'verify_block_report', side_effect=ValueError('stale')):
                with self.assertRaisesRegex(ValueError, 'stale'):
                    replay.ensure_block_result(root)
            combined.assert_not_called()
            self.assertEqual(target.read_text(), 'original')

    def test_output_must_be_new_before_any_evidence_is_modified(self):
        with TemporaryDirectory() as directory:
            with patch.object(replay, 'ensure_block_result') as ensure:
                with self.assertRaisesRegex(ValueError, 'already exists'):
                    replay.run(Path(directory), Path(directory))
            ensure.assert_not_called()


if __name__ == '__main__':
    unittest.main()
