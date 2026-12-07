import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import fog_color_compare as compare


class FogColorReferenceTest(unittest.TestCase):
    def test_reference_checks_fog_evidence_and_pinned_weather(self):
        observation = {'submersion': 'NONE', 'blindness': False, 'darkness': False, 'rain': True}
        evidence = {'lifecycle': {'entity': 1}, 'fogObservation': observation, 'fogUniform': {'shape': 1},
                    'fogColor': {'rgba': [.1, .2, .3, 1.]}, 'worldEnvironment': {'rain': .2},
                    'worldBiome': {'identifier': 'minecraft:plains'}, 'fogInputs': {'sky': [.1, .2, .3]},
                    'drawMatrices': {'sample': 1}, 'frameRecords': {'sample': 1}}
        inputs = [Path(compare.world_capture.__file__).resolve(), Path(compare.network_probe.__file__).resolve()]
        hashes = {str(path.relative_to(compare.capture.ROOT)): 'digest' for path in inputs}
        manifest = {**evidence, 'status': 'exploratory', 'geckoSha512': compare.capture.GECKO_SHA512,
                    'loopbackConfiguration': {'fixedTime': 6000, 'fixedWeather': 'rain', 'renderDistance': 10},
                    'inputsSha256': hashes}
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            (root / 'client.log').write_text('fixture')
            path = root / 'manifest.json'
            path.write_text(json.dumps(manifest))
            with patch.object(compare.capture, 'INPUTS', []), patch.object(compare.capture, 'digest', return_value='digest'), \
                 patch.object(compare.world_capture, 'validate_log', return_value=evidence['lifecycle']), \
                 patch.object(compare.world_capture, 'validate_world_frames', return_value=evidence['frameRecords']), \
                 patch.object(compare.world_capture, 'parse_fog_observation', return_value=observation), \
                 patch.object(compare.world_capture, 'parse_fog_uniform', return_value=evidence['fogUniform']), \
                 patch.object(compare.world_capture, 'parse_fog_color', return_value=evidence['fogColor']), \
                 patch.object(compare.world_capture, 'parse_world_environment', return_value=evidence['worldEnvironment']), \
                 patch.object(compare.world_capture, 'parse_world_biome', return_value=evidence['worldBiome']), \
                 patch.object(compare.world_capture, 'parse_fog_inputs', return_value=evidence['fogInputs']), \
                 patch.object(compare.world_capture, 'parse_draw_matrices', return_value=evidence['drawMatrices']):
                self.assertEqual(compare.validate_reference(root), path.resolve())
                path.write_text(json.dumps({**manifest, 'fogColor': {'rgba': [0, 0, 0, 1]}}))
                with self.assertRaisesRegex(ValueError, 'differs from the log'):
                    compare.validate_reference(root)
                path.write_text(json.dumps({**manifest, 'loopbackConfiguration': {'fixedTime': 6000, 'fixedWeather': 'clear', 'renderDistance': 10}}))
                with self.assertRaisesRegex(ValueError, 'rainy noon'):
                    compare.validate_reference(root)
                path.write_text(json.dumps({**manifest, 'inputsSha256': {}}))
                with self.assertRaisesRegex(ValueError, 'stale'):
                    compare.validate_reference(root)
