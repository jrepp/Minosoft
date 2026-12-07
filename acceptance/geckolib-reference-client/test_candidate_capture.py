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
import hashlib
import json
from pathlib import Path
import tempfile
import unittest

import candidate_capture


class CandidateReferenceCaptureTest(unittest.TestCase):
    def test_animation_plan_binds_clip_samples_and_rejects_changed_images(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            files = {'fixture.animation.json': json.dumps({'animations': {'animation.test': {}}}).encode()}
            views = []; images = {}
            for sample, seconds in enumerate((0, .25, .5, .75), 1):
                name = f'clip-1-sample-{sample}.png'; data = name.encode()
                (root/name).write_bytes(data); images[name] = hashlib.sha256(data).hexdigest()
                views.append({'clip': 'animation.test', 'seconds': seconds, 'image': name})
            manifest = {'views': views, 'images': images}
            self.assertEqual(candidate_capture.animation_plan(files, root, manifest),
                             [{'name': 'animation.test', 'times': [0, .25, .5, .75]}])
            (root/'clip-1-sample-2.png').write_bytes(b'changed')
            with self.assertRaisesRegex(ValueError, 'animation view differs'):
                candidate_capture.animation_plan(files, root, manifest)
            views[1]['seconds'] = float('nan')
            with self.assertRaisesRegex(ValueError, 'Unsupported candidate animation'):
                candidate_capture.animation_plan(files, root, manifest)

    def test_native_views_bind_all_candidate_bytes_and_images(self):
        digest = lambda data: hashlib.sha256(data).hexdigest()
        files = {'manifest.json': b'manifest', 'fixture.geo.json': b'geometry', 'fixture.animation.json': b'animation', 'textures/a.png': b'texture'}
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            images = {}
            for yaw in (0, 90, 180, 270):
                name = f'yaw-{yaw}.png'; image = name.encode(); (root/name).write_bytes(image); images[name] = digest(image)
            manifest = {'candidateManifestSha256': digest(files['manifest.json']),
                        'inputs': {key: digest(value) for key, value in files.items() if key != 'manifest.json'},
                        'images': images, 'bounds': {'yaw-0.png': [-1, -1, -1, 1, 1, 1]}}
            (root/'manifest.json').write_text(json.dumps(manifest))
            _, camera = candidate_capture.validate_native_candidate(files, root)
            self.assertEqual(camera['center'], [0, 0, 0])
            changed = {**files, 'fixture.geo.json': b'changed'}
            with self.assertRaisesRegex(ValueError, 'candidate snapshot'):
                candidate_capture.validate_native_candidate(changed, root)
            (root/'yaw-90.png').write_bytes(b'changed')
            with self.assertRaisesRegex(ValueError, 'view differs'):
                candidate_capture.validate_native_candidate(files, root)


if __name__ == '__main__':
    unittest.main()
