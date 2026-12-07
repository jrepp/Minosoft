# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful, but WITHOUT
# ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
# FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
#
# You should have received a copy of the GNU General Public License along with
# this program. If not, see <https://www.gnu.org/licenses/>.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.
import unittest
from unittest.mock import patch

import entity_facing_ladder


class EntityFacingLadderTest(unittest.TestCase):
    def test_existing_report_directory_is_not_reused(self):
        import sys
        import tempfile
        with tempfile.TemporaryDirectory() as directory:
            argv = ['ladder', '--output', directory]
            for yaw in (0, 90, 180, 270):
                argv += [f'--yaw-{yaw}', directory]
            with patch.object(sys, 'argv', argv), patch.object(entity_facing_ladder.live_client_evidence, 'verify') as verify:
                with self.assertRaises(FileExistsError): entity_facing_ladder.main()
                verify.assert_not_called()

    def test_entity_crop_rejects_a_different_colored_face(self):
        width = height = 100
        def frame(color):
            rows = [bytearray([0, 0, 0] * width) for _ in range(height)]
            for y in range(40, 60):
                for x in range(40, 60):
                    rows[y][x * 3:x * 3 + 3] = bytes(color)
            return width, height, 3, rows
        magenta = frame((255, 0, 255))
        red = frame((255, 0, 0))
        with patch.object(entity_facing_ladder.capture, 'pixels', side_effect=[magenta, magenta]):
            self.assertEqual(entity_facing_ladder.compare_entity_region('game', 'native')['sameHueOverUnion'], 1)
        with patch.object(entity_facing_ladder.capture, 'pixels', side_effect=[magenta, red]):
            self.assertEqual(entity_facing_ladder.compare_entity_region('game', 'native')['sameHueOverUnion'], 0)
        with patch.object(entity_facing_ladder.capture, 'pixels', side_effect=[frame((0, 0, 0)), magenta]):
            with self.assertRaisesRegex(ValueError, 'too few'): entity_facing_ladder.compare_entity_region('game', 'native')


class EntityFacingCaptureTest(unittest.TestCase):
    def test_orchestrator_runs_all_facings_before_the_report(self):
        import sys
        import tempfile
        from pathlib import Path
        import entity_facing_capture
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)/'run'
            options = ('gecko-jar', 'gradle-java-home', 'client-java', 'profiles-template', 'fabric-pack', 'assets-dir')
            argv = ['capture']
            for option in options:
                argv += ['--' + option, directory]
            argv += ['--output', str(output)]
            with patch.object(sys, 'argv', argv), patch.object(entity_facing_capture.subprocess, 'run') as run:
                entity_facing_capture.main()
            self.assertEqual(run.call_count, 5)
            calls = [call.args[0] for call in run.call_args_list]
            self.assertEqual([call[call.index('--entity-yaw') + 1] for call in calls[:4]], ['0', '90', '180', '270'])
            self.assertTrue(calls[4][1].endswith('entity_facing_ladder.py'))

    def test_capture_failure_stops_before_a_passing_report(self):
        import subprocess
        import sys
        import tempfile
        from pathlib import Path
        import entity_facing_capture
        with tempfile.TemporaryDirectory() as directory:
            options = ('gecko-jar', 'gradle-java-home', 'client-java', 'profiles-template', 'fabric-pack', 'assets-dir')
            argv = ['capture']
            for option in options:
                argv += ['--' + option, directory]
            argv += ['--output', str(Path(directory)/'run')]
            with patch.object(sys, 'argv', argv), patch.object(entity_facing_capture.subprocess, 'run', side_effect=subprocess.CalledProcessError(1, 'capture')) as run:
                with self.assertRaises(subprocess.CalledProcessError): entity_facing_capture.main()
            self.assertEqual(run.call_count, 1)


if __name__ == '__main__':
    unittest.main()
