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
import json
import hashlib
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import live_client_evidence
import live_client_run


class LiveEvidenceTest(unittest.TestCase):
    def test_phase_matched_entity_rejects_wrong_facing_and_replaced_native_frame(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            entity = {'id': 1, 'uuid': 'fixture'}
            image = root/'minosoft-live.png'; image.write_bytes(b'native')
            metadata = root/'minosoft-capture.json'
            metadata.write_text(json.dumps({'scene': {'entities': [{**entity, 'contentBodyYaw': 90}]}}))
            digest = lambda path: hashlib.sha256(path.read_bytes()).hexdigest()
            pose = {'entityId': 1, 'entityYaw': 90, 'animationTick': 0, 'tickOffset': 0,
                    'rootY': 0, 'armX': 0, 'armY': 0, 'armScaleX': 1}
            eye = {'x': 1, 'y': 2, 'z': 3}
            projection = [1, 0, 0, 0, 0, 1] + [0] * 10
            reference = {'target': {'imageSha256': digest(image), 'metadataSha256': digest(metadata), 'targetPhaseSeconds': 0},
                         'camera': {'fixturePose': pose, 'eye': eye, 'projectionRowMajor': projection},
                         'phaseDifferenceSeconds': 0, 'imageSha256': 'reference'}
            game = {'phaseMatchedEntity': reference, 'loopbackConfiguration': {'entityYaw': 90}}
            camera = {'width': 100, 'height': 100, 'eye': eye, 'projectionRowMajor': projection}
            part = {'ry': 0, 'rx': 0, 'ty': 0, 'sx': 1}
            bones = {'root': {'part': part}, 'root/arm': {'part': part, 'pivot': {'y': 0}}}
            with patch.object(live_client_evidence.world_capture, 'validate_entity_phase_frame', return_value=reference), \
                 patch.object(live_client_evidence, 'compare_block_diagnostic_masks', return_value={}):
                validate = lambda: live_client_evidence.validate_live_entity_phase(root, game, '', entity, camera, {'elapsedSeconds': 0}, bones)
                self.assertEqual(validate()['entityYawDegrees'], 90)
                pose['entityYaw'] = 270
                with self.assertRaisesRegex(ValueError, 'facing differs'): validate()
                pose['entityYaw'] = 90
                image.write_bytes(b'replaced')
                with self.assertRaisesRegex(ValueError, 'does not identify'): validate()

    def test_entity_route_requires_local_draw_without_fallback_in_the_captured_frame(self):
        entity = {'id': 1, 'uuid': 'fixture'}
        entry = {**entity, 'contentLocalPositionDrawCalls': 3, 'contentLocalPositionFallbackCalls': 0}
        data = {'frame': 4, 'scene': {'frame': 4, 'entities': [entry]}}
        self.assertEqual(live_client_evidence.capture_entity_route(data, entity)['localPositionDrawCalls'], 3)
        for key, value in [('contentLocalPositionDrawCalls', 0), ('contentLocalPositionFallbackCalls', 1)]:
            bad = {**data, 'scene': {'frame': 4, 'entities': [{**entry, key: value}]}}
            with self.assertRaises(ValueError): live_client_evidence.capture_entity_route(bad, entity)
        with self.assertRaises(ValueError): live_client_evidence.capture_entity_route({**data, 'frame': 5}, entity)

    def test_live_source_inventory_covers_controller_and_skeletal_shader_inputs(self):
        required = {
            'src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibControllerApi.kt',
            'src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationController.kt',
            'src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationEvaluator.kt',
            'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLibAnimationManager.kt',
            'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/NeutralAnimationManager.kt',
            'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/SkeletalManager.kt',
            'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/shade.glsl',
            'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/buffer.glsl',
        }
        inventory = live_client_evidence.live_inputs.selected_hashes()
        self.assertTrue(required.issubset(inventory))
        self.assertTrue(all(len(inventory[path]) == 64 for path in required))
        self.assertEqual(len(inventory), len(live_client_evidence.live_inputs.INPUTS))

    def test_live_reference_frames_require_matching_completed_frame_evidence(self):
        expected = {'entity': {'tick': 123, 'draws': 30, 'frameDraws': 1}}
        game = {'lifecycle': {'draws': 31}, 'frameRecords': expected}
        with patch.object(live_client_evidence.world_capture, 'validate_world_frames', return_value=expected):
            live_client_evidence.validate_reference_frames(game, 'log')
            with self.assertRaisesRegex(ValueError, 'completed-frame evidence'):
                live_client_evidence.validate_reference_frames({**game, 'frameRecords': {}}, 'log')
            with self.assertRaisesRegex(ValueError, 'completed-frame evidence'):
                live_client_evidence.validate_reference_frames({'lifecycle': None}, 'log')

    def test_captured_draw_matrices_reject_invalid_or_duplicate_inputs(self):
        identity = [1,0,0,0, 0,1,0,0, 0,0,1,0, 2,3,4,1]
        bones = {name: {'transformId': index, 'renderMatrixColumnMajor': identity[:]} for index,name in enumerate(('root','root/arm'),1)}
        result = live_client_evidence.captured_draw_matrices(bones)
        self.assertEqual(result['root/arm']['columnMajor'], identity)
        for index,value in ((1,float('nan')), (15,0)):
            changed = {k:dict(v) for k,v in bones.items()}; changed['root']['renderMatrixColumnMajor'] = identity[:]
            changed['root']['renderMatrixColumnMajor'][index] = value
            with self.assertRaises(ValueError): live_client_evidence.captured_draw_matrices(changed)
        changed = {k:dict(v) for k,v in bones.items()}; changed['root/arm']['transformId'] = 1
        with self.assertRaises(ValueError): live_client_evidence.captured_draw_matrices(changed)

    def test_live_facing_ladder_rejects_misaligned_camera_and_state(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            names = ('north', 'east', 'south', 'west', 'up', 'down')
            position = {'x': 1, 'y': 2, 'z': 3}
            camera = {'x': 1, 'y': 3, 'z': 0, 'yaw': 0, 'pitch': 12}
            sampled = {'eye': {'x': 1, 'y': 3, 'z': 0}, 'projectionRowMajor': [1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1], 'width': 256, 'height': 256, 'sampleFrame': 4}
            camera['renderCamera'] = {**sampled, 'blockDraw': 1, 'renderSequence': 1}
            pose = {'draw': 1, 'state': 'RUNNING', 'animationTick': 0.0, 'tickOffset': 0.0,
                    'rootY': 0.0, 'armX': 0.0, 'armY': 0.0, 'armScaleX': 1.0}
            reference = {'position': [1, 2, 3], 'views': [{'facing': name, 'camera': camera, 'pose': pose} for name in names]}
            def write(name, value):
                (root/name).write_text(json.dumps(value))
            def digest(name):
                return hashlib.sha256((root/name).read_bytes()).hexdigest()
            for name in names:
                image = f'minosoft-block-view-{name}.png'; (root/image).write_bytes(b'fixture')
                part = {'rx': 0, 'ry': 0, 'ty': 0, 'sx': 1}
                entry = {'position': position, 'facing': name, 'model': 'gecko_reference:geo/fixture-explicit.geo.json',
                         'localPositionDrawCalls': 1, 'localPositionFallbackCalls': 0,
                         'controllerCount': 1, 'controllersTruncated': False,
                         'controllers': [{'currentClip': 'animation.fixture.wave', 'elapsedSeconds': 0}],
                         'pose': {'truncated': False, 'bones': [{'path': p, 'pivot': {'y': 0}, 'part': part, 'transformId': i,
                           'renderMatrixColumnMajor': [1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]} for i,p in enumerate(('root', 'root/arm'),1)]}}
                metadata_name = f'minosoft-block-view-{name}-capture.json'
                write(metadata_name, {'sha256': digest(image), 'verifiedSha256': digest(image), 'frame': 4,
                                      'camera': sampled,
                                      'scene': {'frame': 4, 'camera': camera, 'blockEntities': [entry]}})
                state_name = f'minosoft-facing-{name}.json'
                write(state_name, {'min': position, 'max': position, 'volume': 1, 'notLoaded': 0,
                                   'palette': [f'gecko_reference:clock_block[facing={name}]'], 'runs': [[0, 1]]})
                renderer_name = f'minosoft-facing-renderer-{name}.json'
                write(renderer_name, {'position': position, 'frame': 5, 'entityType': 'FabricGeckoBlockEntity',
                    'visibleRenderers': [{'type': 'GeckoLibBlockEntityRenderer', 'facing': name, 'currentEntity': True,
                                          'model': 'gecko_reference:geo/fixture-explicit.geo.json', 'drawCalls': 1,
                                          'localPositionDrawCalls': 1, 'localPositionFallbackCalls': 0}]})
                write(f'minosoft-block-view-{name}-preparation.json', {'overlaysCleared': True, 'hudEnabled': False, 'armSuppressed': True})
                write(f'release-facing-{name}', {'imageSha256': digest(image), 'metadataSha256': digest(metadata_name),
                    'stateSha256': digest(state_name), 'rendererSha256': digest(renderer_name), 'targetPhaseSeconds': 0})
            with patch.object(live_client_evidence.world_capture, 'validate_visual_facing_ladder', return_value=reference), \
                 patch.object(live_client_evidence, 'compare_block_diagnostic_masks', return_value={}):
                self.assertEqual(len(live_client_evidence.validate_live_visual_facings(root, {'visualFacingLadder': reference}, '')['views']), 6)
                state_path = root/'minosoft-facing-east.json'; original = state_path.read_text()
                wrong = json.loads(original); wrong['palette'] = ['minecraft:air']; state_path.write_text(json.dumps(wrong))
                with self.assertRaisesRegex(ValueError, 'state differs'):
                    live_client_evidence.validate_live_visual_facings(root, {'visualFacingLadder': reference}, '')
                state_path.write_text(original)
                meta_path = root/'minosoft-block-view-north-capture.json'; original = meta_path.read_text()
                metadata = json.loads(original); metadata['camera']['projectionRowMajor'][0] = 2; meta_path.write_text(json.dumps(metadata))
                with self.assertRaisesRegex(ValueError, 'rendered camera differs'):
                    live_client_evidence.validate_live_visual_facings(root, {'visualFacingLadder': reference}, '')
                meta_path.write_text(original)
                meta_path = root/'minosoft-block-view-north-capture.json'; metadata = json.loads(meta_path.read_text())
                metadata['scene']['camera']['pitch'] = 0; meta_path.write_text(json.dumps(metadata))
                with self.assertRaisesRegex(ValueError, 'cameras are not aligned'):
                    live_client_evidence.validate_live_visual_facings(root, {'visualFacingLadder': reference}, '')

    def test_block_visual_masks_measure_overlap_and_reject_empty(self):
        width = height = 20
        first = [bytearray(width * 3) for _ in range(height)]
        second = [bytearray(width * 3) for _ in range(height)]
        for row, x in ((first[10], 8), (first[10], 9), (second[10], 9), (second[10], 10)):
            row[x*3:x*3+3] = bytes((255, 0, 255))
        with patch.object(live_client_evidence.capture, 'pixels', side_effect=[(width, height, 3, first), (width, height, 3, second)]):
            comparison = live_client_evidence.compare_block_diagnostic_masks(Path('game'), Path('client'))
            self.assertEqual((comparison['intersectionPixels'], comparison['unionPixels']), (1, 3))
        with patch.object(live_client_evidence.capture, 'pixels', side_effect=[(width, height, 3, first), (width, height, 3, [bytearray(width * 3) for _ in range(height)])]):
            with self.assertRaisesRegex(ValueError, 'empty diagnostic mask'):
                live_client_evidence.compare_block_diagnostic_masks(Path('game'), Path('client'))

    def test_block_report_revalidates_sources_manifest_and_result(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            prefix = 'src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror/'
            names = [prefix + name for name in ('fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png')]
            paths = [root / name for name in names]
            for path in paths:
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(path.name)
            reference = root/'world_capture.py'; reference.write_text('world')
            network = root/'network_probe.py'; network.write_text('network')
            hashes = {name: hashlib.sha256(path.read_bytes()).hexdigest() for name, path in zip(names, paths)}
            reference_hashes = {str(path.relative_to(root)): hashlib.sha256(path.read_bytes()).hexdigest()
                                for path in paths + [reference, network]}
            game = {'geckoSha512': live_client_evidence.capture.GECKO_SHA512, 'inputsSha256': reference_hashes,
                    'status': 'exploratory', 'lifecycle': {}, 'frameRecords': {}, 'loopbackConfiguration': {'offline': True},
                    'loopbackStatus': {'protocol': 765}, 'entityDefinitions': {}}
            (root/'manifest.json').write_text(json.dumps(game))
            (root/'client.log').write_text('fixture log')
            (root/'minecraft-world-entity-types.json').write_text('[]')
            observed = {'position': [1, -60, 2]}
            result = {**observed, 'status': 'observed', 'sourceSha256': hashes,
                      'manifestSha256': hashlib.sha256((root/'manifest.json').read_bytes()).hexdigest()}
            result_path = root/'live-block-result.json'; result_path.write_text(json.dumps(result))
            module = live_client_evidence.world_capture
            with patch.object(live_client_evidence.live_inputs, 'selected_hashes', return_value=hashes), \
                 patch.object(live_client_evidence.capture, 'ROOT', root), patch.object(live_client_evidence.capture, 'INPUTS', paths), \
                 patch.object(module, '__file__', str(reference)), patch.object(module.network_probe, '__file__', str(network)), \
                 patch.object(module, 'validate_entity_light_uniforms', return_value=None), \
                 patch.object(module, 'validate_log', return_value={}), patch.object(module, 'validate_world_frames', return_value={}), patch.object(module, 'validate_entity_definitions', return_value={}), \
                 patch.object(live_client_evidence, 'validate_live_block_evidence', return_value=observed):
                self.assertEqual(live_client_evidence.verify_block_report(root), result)
                result_path.write_text(json.dumps({**result, 'position': [0, 0, 0]}))
                with self.assertRaisesRegex(ValueError, 'recomputed evidence'):
                    live_client_evidence.verify_block_report(root)
                result_path.write_text(json.dumps(result))
                (root/'manifest.json').write_text(json.dumps({**game, 'status': 'changed'}))
                with self.assertRaisesRegex(ValueError, 'fingerprints'):
                    live_client_evidence.verify_block_report(root)
                (root/'manifest.json').write_text(json.dumps(game))
                paths[0].write_text('changed')
                with self.assertRaisesRegex(ValueError, 'reference source fingerprints'):
                    live_client_evidence.verify_block_report(root)

    def test_live_block_observation_requires_mapping_and_both_states(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            position = {'x': 1, 'y': -60, 'z': 2}
            placed = {'position': [1, -60, 2]}
            pose = {'draw': 1, 'animationTick': 0.0, 'tickOffset': 0.0, 'state': 'RUNNING', 'rootY': 0.0, 'armX': 0.0, 'armY': 0.0, 'armScaleX': 1.0}
            game = {'placedBlock': placed, 'placedGeometry': {}, 'blockLightUniforms': {}, 'placedPose': pose, 'placedNormals': {}, 'reflectedNormalPacking': {}, 'scaleNormalLadder': {}, 'cameraNormalLadder': {}, 'reflectedGeckoDraw': {}, 'placedVertices': {}, 'blockFacingMatrices': [], 'blockPackets': {}, 'blockPalette': {}, 'facingPackets': {}, 'fabricDirect': {}, 'commandArguments': {}, 'loopbackConfiguration': {'blockBarrier': True}}
            (root/'minecraft-command-arguments.json').write_text('[]')
            def write_sample(name, palette):
                (root/name).write_text(json.dumps({'min': position, 'max': position, 'volume': 1, 'notLoaded': 0, 'palette': [palette], 'runs': [[0, 1]]}))
            write_sample('minosoft-block-present.json', 'gecko_reference:clock_block[facing=north]')
            write_sample('minosoft-block-removed.json', 'minecraft:air')
            (root/'minosoft-block-renderer-present.json').write_text(json.dumps({'position': position, 'frame': 10, 'entityType': 'FabricGeckoBlockEntity', 'visibleRenderers': [{'type': 'GeckoLibBlockEntityRenderer', 'currentEntity': True, 'model': 'gecko_reference:geo/fixture-explicit.geo.json', 'drawCalls': 1, 'localPositionDrawCalls': 1, 'localPositionFallbackCalls': 0}]}))
            (root/'minosoft-block-renderer-removed.json').write_text(json.dumps({'position': position, 'frame': 10, 'entityType': None, 'visibleRenderers': []}))
            for name in ('present', 'removed'):
                (root/f'minosoft-block-{name}.png').write_bytes(b'fixture')
                digest = hashlib.sha256(b'fixture').hexdigest()
                part = {'rx': 0, 'ry': 0, 'ty': 0, 'sx': 1}
                block = {'position': position, 'model': 'gecko_reference:geo/fixture-explicit.geo.json', 'drawCalls': 1,
                         'localPositionDrawCalls': 1, 'localPositionFallbackCalls': 0,
                         'controllerCount': 1, 'controllersTruncated': False,
                         'controllers': [{'currentClip': 'animation.fixture.wave', 'elapsedSeconds': 0}],
                         'pose': {'truncated': False, 'bones': [{'path': path, 'pivot': {'y': 0}, 'part': part, 'transformId': i,
                           'renderMatrixColumnMajor': [1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]} for i,path in enumerate(('root', 'root/arm'),1)]}}
                (root/f'minosoft-block-{name}-capture.json').write_text(json.dumps({'sha256': digest, 'verifiedSha256': digest, 'frame': 9, 'scene': {'frame': 9, 'blockEntities': [block]}}))
                (root/f'minosoft-block-{name}-preparation.json').write_text(json.dumps({'overlaysCleared': True, 'hudEnabled': False, 'armSuppressed': True}))
                marker = {'imageSha256': digest,
                    'stateSha256': hashlib.sha256((root/f'minosoft-block-{name}.json').read_bytes()).hexdigest(),
                    'rendererSha256': hashlib.sha256((root/f'minosoft-block-renderer-{name}.json').read_bytes()).hexdigest(),
                    'metadataSha256': hashlib.sha256((root/f'minosoft-block-{name}-capture.json').read_bytes()).hexdigest()}
                if name == 'present': marker['targetPhaseSeconds'] = 0
                (root/f'release-block-{name}').write_text(json.dumps(marker))
            (root/'live-minosoft-runner.log').write_text('FABRIC_REMOTE_REGISTRY_SYNCED blockStatesMapped=true\n')
            module = live_client_evidence.world_capture
            with patch.object(module, 'validate_placed_block', return_value=placed), patch.object(module, 'validate_placed_geometry', return_value={}), patch.object(module, 'validate_block_light_uniforms', return_value={}), patch.object(module, 'validate_placed_pose', return_value=pose), patch.multiple(module, validate_placed_normals=lambda *args: {}, validate_reflected_normal_packing=lambda *args: {}, validate_reflected_gecko_draw=lambda *args: {}, validate_scale_normal_ladder=lambda *args: {}, validate_camera_normal_ladder=lambda *args: {}), patch.object(module, 'validate_placed_vertices', return_value={}), patch.object(module, 'validate_block_facing_matrices', return_value=[]), patch.object(module, 'validate_block_packets', return_value={}), \
                 patch.object(module, 'validate_block_palette', return_value={}), patch.object(module, 'validate_facing_packets', return_value={}), \
                 patch.object(module, 'validate_fabric_direct', return_value={}), patch.object(module, 'validate_command_arguments', return_value={}), \
                 patch.object(live_client_evidence.capture, 'pixels', return_value=(256, 256, 4, [])), \
                 patch.object(live_client_evidence, 'diagnostic_counts', return_value={'red': 200}), \
                 patch.object(live_client_evidence, 'diagnostic_overlap', return_value={'hue': 'red', 'beforePixels': 200, 'remainingPixels': 0}), \
                 patch.object(live_client_evidence, 'compare_block_diagnostic_masks', return_value={}), \
                 patch.object(live_client_evidence, 'validate_live_visual_facings', return_value={}):
                self.assertEqual(live_client_evidence.validate_live_block_evidence(root, game, '')['position'], [1, -60, 2])
                with self.assertRaisesRegex(ValueError, 'block registry or packet evidence'):
                    live_client_evidence.validate_live_block_evidence(root, {**game, 'cameraNormalLadder': {'changed': True}}, '')
                metadata_path = root/'minosoft-block-present-capture.json'
                original_metadata = metadata_path.read_text()
                metadata = json.loads(original_metadata)
                metadata['scene']['blockEntities'][0]['pose']['bones'][1]['part']['ty'] = 10
                metadata_path.write_text(json.dumps(metadata))
                marker_path = root/'release-block-present'
                marker_original = marker_path.read_text()
                marker = json.loads(marker_original)
                marker['metadataSha256'] = hashlib.sha256(metadata_path.read_bytes()).hexdigest()
                marker_path.write_text(json.dumps(marker))
                with self.assertRaisesRegex(ValueError, 'pose differs'):
                    live_client_evidence.validate_live_block_evidence(root, game, '')
                metadata_path.write_text(original_metadata)
                marker_path.write_text(marker_original)
                pose['animationTick'] = 10
                with self.assertRaisesRegex(ValueError, 'did not match'):
                    live_client_evidence.validate_live_block_evidence(root, game, '')
                pose['animationTick'] = 0.0
                with patch.object(live_client_evidence, 'diagnostic_overlap', return_value={'hue': 'red', 'beforePixels': 0, 'remainingPixels': 0}):
                    with self.assertRaises(ValueError): live_client_evidence.validate_live_block_evidence(root, game, '')
                renderer_path = root/'minosoft-block-renderer-present.json'
                renderer = json.loads(renderer_path.read_text()); renderer['visibleRenderers'][0]['drawCalls'] = 0
                renderer_path.write_text(json.dumps(renderer))
                with self.assertRaises(ValueError): live_client_evidence.validate_live_block_evidence(root, game, '')
                renderer['visibleRenderers'][0]['drawCalls'] = 1; renderer_path.write_text(json.dumps(renderer))
                renderer['visibleRenderers'][0]['localPositionDrawCalls'] = 0; renderer_path.write_text(json.dumps(renderer))
                with self.assertRaises(ValueError): live_client_evidence.validate_live_block_evidence(root, game, '')
                renderer['visibleRenderers'][0]['localPositionDrawCalls'] = 1; renderer_path.write_text(json.dumps(renderer))
                renderer['visibleRenderers'][0]['localPositionFallbackCalls'] = 1; renderer_path.write_text(json.dumps(renderer))
                with self.assertRaises(ValueError): live_client_evidence.validate_live_block_evidence(root, game, '')
                renderer['visibleRenderers'][0]['localPositionFallbackCalls'] = 0; renderer_path.write_text(json.dumps(renderer))
                write_sample('minosoft-block-removed.json', 'gecko_reference:clock_block')
                with self.assertRaises(ValueError): live_client_evidence.validate_live_block_evidence(root, game, '')
                write_sample('minosoft-block-removed.json', 'minecraft:air')
                (root/'live-minosoft-runner.log').write_text('FABRIC_REMOTE_REGISTRY_SYNCED blockStatesMapped=false\n')
                with self.assertRaises(ValueError): live_client_evidence.validate_live_block_evidence(root, game, '')
                (root/'live-minosoft-runner.log').write_text('FABRIC_REMOTE_REGISTRY_SYNCED blockStatesMapped=true\nCommandsS2CP.readCommandNode\n')
                with self.assertRaises(ValueError): live_client_evidence.validate_live_block_evidence(root, game, '')

    def test_phase_search_contact_sheet_shows_reasons_and_links(self):
        counts = {'magenta': 0, 'red': 120, 'yellow': 0, 'blue': 0}
        samples = [{'attempt': 0, 'frame': 10, 'phaseDifference': .4, 'visible': True, 'phaseMatches': False, 'diagnosticCounts': counts},
                   {'attempt': 1, 'frame': 11, 'phaseDifference': .1, 'visible': True, 'phaseMatches': True, 'diagnosticCounts': counts}]
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            live_client_evidence.write_phase_search_review(root, {'selectedAttempt': 1, 'samples': samples})
            content = (root / 'phase-search.html').read_text()
            for expected in ('phase-candidates/00.png', 'phase-candidates/01.json', 'phase outside tolerance', 'Attempt 2: Selected'):
                self.assertIn(expected, content)
            live_client_evidence.write_phase_search_review(root, {'selectedAttempt': None, 'samples': samples[:1]})
            self.assertIn('No candidate met both acceptance conditions', (root / 'phase-search.html').read_text())

    def test_phase_candidate_verification_rechecks_retained_bytes_and_measurements(self):
        counts = {'magenta': 200, 'red': 0, 'yellow': 0, 'blue': 0}
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            directory = root / 'phase-candidates'
            directory.mkdir()
            image = directory / '00.png'
            image.write_bytes(b'fixture image')
            image_hash = hashlib.sha256(image.read_bytes()).hexdigest()
            metadata = directory / '00.json'
            metadata.write_text(json.dumps({'sha256': image_hash, 'verifiedSha256': image_hash, 'frame': 7}))
            sample = {'attempt': 0, 'frame': 7, 'phaseDifference': .1, 'diagnosticCounts': counts,
                      'imageSha256': image_hash, 'metadataSha256': hashlib.sha256(metadata.read_bytes()).hexdigest()}
            with patch.object(live_client_evidence, 'reference_phase', return_value=0.0), \
                 patch.object(live_client_evidence, 'capture_controller', return_value={'elapsedSeconds': .1}), \
                 patch.object(live_client_evidence, 'diagnostic_counts', return_value=counts):
                self.assertTrue(live_client_evidence.verify_phase_candidates(root, {'samples': [sample]}, {}, {}))
                second_image = directory / '01.png'
                second_image.write_bytes(b'second image')
                second_hash = hashlib.sha256(second_image.read_bytes()).hexdigest()
                second_metadata = directory / '01.json'
                second_metadata.write_text(json.dumps({'sha256': second_hash, 'verifiedSha256': second_hash, 'frame': 8}))
                second = {**sample, 'attempt': 1, 'frame': 8, 'imageSha256': second_hash,
                          'metadataSha256': hashlib.sha256(second_metadata.read_bytes()).hexdigest()}
                self.assertTrue(live_client_evidence.verify_phase_candidates(root, {'samples': [sample, second]}, {}, {}))
                image.write_bytes(b'changed')
                with self.assertRaisesRegex(ValueError, 'fingerprint'):
                    live_client_evidence.verify_phase_candidates(root, {'samples': [sample, second]}, {}, {})

    def test_phase_search_cadence_is_bounded_and_varied(self):
        pauses = [live_client_run.phase_search_pause(i) for i in range(32)]
        self.assertTrue(all(.04 <= pause <= .21 for pause in pauses))
        self.assertGreater(len({round(pause, 3) for pause in pauses}), 20)
        for invalid in (-1, 32, True):
            with self.assertRaises(ValueError):
                live_client_run.phase_search_pause(invalid)

    def test_phase_search_binds_selected_frame_and_enforces_first_match(self):
        counts = {'magenta': 200, 'red': 0, 'yellow': 0, 'blue': 0}
        sample = {'attempt': 0, 'frame': 7, 'phaseDifference': .1, 'visible': True, 'phaseMatches': True, 'diagnosticCounts': counts,
                  'imageSha256': 'a' * 64, 'metadataSha256': 'b' * 64}
        search = {'selectedAttempt': 0, 'samples': [sample]}
        self.assertEqual(live_client_evidence.validate_phase_search(search, 7, .1, counts), search)
        for invalid in ({**search, 'selectedAttempt': None}, {'selectedAttempt': 1, 'samples': [sample, {**sample, 'attempt': 1}]},
                        {'selectedAttempt': 0, 'samples': [{**sample, 'visible': False}]},
                        {'selectedAttempt': 0, 'samples': [{**sample, 'phaseDifference': float('nan')}]}):
            with self.assertRaises(ValueError):
                live_client_evidence.validate_phase_search(invalid, 7, .1, counts)
        with self.assertRaises(ValueError):
            live_client_evidence.validate_phase_search(search, 8, .1, counts)
        with self.assertRaises(ValueError):
            live_client_evidence.validate_phase_search(search, 7, .1, {**counts, 'magenta': 201})

    def test_reference_fog_rejects_stale_or_missing_source_inventory(self):
        with patch.object(live_client_evidence.capture, 'INPUTS', []), \
             patch.object(live_client_evidence.capture, 'digest', return_value='digest'):
            with self.assertRaisesRegex(ValueError, 'stale or incomplete'):
                live_client_evidence.validate_reference_fog({'geckoSha512': live_client_evidence.capture.GECKO_SHA512,
                                                             'inputsSha256': {}}, '')

    def test_client_biome_is_frame_bound_and_color_bounded(self):
        biome = {'sampleFrame': 1, 'identifier': 'minecraft:plains', 'fogRgb': 1, 'skyRgb': 2,
                 'scope': 'camera entity physics position; not the blended eye-position sample'}
        self.assertEqual(live_client_evidence.validate_client_biome(biome, 1), biome)
        for invalid in ({**biome, 'sampleFrame': 2}, {**biome, 'fogRgb': -1}, {**biome, 'skyRgb': 0x1000000}):
            with self.assertRaises(ValueError):
                live_client_evidence.validate_client_biome(invalid, 1)

    def test_client_fog_requires_frame_matched_finite_state(self):
        fog = {'sampleFrame': 1, 'enabled': True, 'shape': 1, 'start': 10.0, 'end': 20.0, 'colorRgba': [1, 2, 3, 255]}
        self.assertEqual(live_client_evidence.validate_client_fog(fog, 1), fog)
        for invalid in ({**fog, 'sampleFrame': 2}, {**fog, 'shape': 3}, {**fog, 'end': float('nan')},
                        {**fog, 'start': 21.0}, {**fog, 'enabled': 1}, {**fog, 'colorRgba': [1, 2, 3, 256]}):
            with self.assertRaises(ValueError):
                live_client_evidence.validate_client_fog(invalid, 1)

    def test_fog_comparison_requires_enabled_matching_shape_and_distances(self):
        reference = {'shape': 1, 'start': 10.0, 'end': 20.0, 'colorRgba': [0., 0., 0., 1.]}
        client = {'enabled': True, 'shape': 1, 'start': 10.0, 'end': 20.0, 'colorRgba': [0, 0, 0, 255]}
        self.assertTrue(live_client_evidence.compare_fog_state(client, reference)['shapeMatches'])
        for invalid in ({**client, 'enabled': False}, {**client, 'shape': 0},
                        {**client, 'start': 9.8}, {**client, 'end': 20.2},
                        {**client, 'colorRgba': None}, {**client, 'colorRgba': [3, 0, 0, 255]}):
            with self.assertRaises(ValueError):
                live_client_evidence.compare_fog_state(invalid, reference)

    def test_client_environment_requires_fixed_time_and_clear_weather(self):
        environment = {'sampleFrame': 1, 'timeOfDay': 6000, 'rain': 0.0, 'thunder': 0.0}
        self.assertEqual(live_client_evidence.validate_client_environment(environment, 1), environment)
        for invalid in ({**environment, 'sampleFrame': 2}, {**environment, 'timeOfDay': 5999},
                        {**environment, 'rain': 0.1}, {**environment, 'thunder': float('nan')}):
            with self.assertRaises(ValueError):
                live_client_evidence.validate_client_environment(invalid, 1)
        storm = {**environment, 'rain': 1.0, 'thunder': 1.0}
        self.assertEqual(live_client_evidence.validate_client_environment(storm, 1, 'thunder'), storm)
        with self.assertRaises(ValueError):
            live_client_evidence.validate_client_environment({**storm, 'rain': 0.8}, 1, 'thunder')

    def test_diagnostic_hues_exclude_common_ground_and_sky_colors(self):
        self.assertEqual(live_client_evidence.diagnostic_hue(255, 0, 255), 'magenta')
        self.assertEqual(live_client_evidence.diagnostic_hue(255, 0, 0), 'red')
        self.assertEqual(live_client_evidence.diagnostic_hue(255, 255, 0), 'yellow')
        self.assertEqual(live_client_evidence.diagnostic_hue(0, 0, 255), 'blue')
        self.assertIsNone(live_client_evidence.diagnostic_hue(80, 140, 45))
        self.assertIsNone(live_client_evidence.diagnostic_hue(112, 155, 230))

    def test_animation_phase_wrap_and_tolerance(self):
        self.assertAlmostEqual(live_client_evidence.phase_difference(1.99, .01), .02)
        self.assertAlmostEqual(live_client_evidence.phase_difference(.25, 1.25), 1)
        expected, residual = live_client_evidence.bone_residuals(.9, 1.1, {'rootY': 0, 'armX': 0, 'armY': 0, 'armScaleX': 0})
        self.assertAlmostEqual(expected['rootY'], 0)
        self.assertAlmostEqual(residual['armY'], 0)
        expected, _ = live_client_evidence.bone_residuals(1.8, 1.9, {'rootY': 0, 'armX': 0, 'armY': 0, 'armScaleX': 0})
        self.assertAlmostEqual(expected['armY'], -.2)
        self.assertAlmostEqual(expected['armScaleX'], -.1)

    def test_wave_contract_rejects_changed_animation(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)
            (path / 'fixture.animation.json').write_text(json.dumps({'animations': {'animation.fixture.wave': {'loop': True, 'animation_length': 2, 'bones': {}}}}))
            with patch.object(live_client_evidence.capture, 'EXPLICIT', path):
                with self.assertRaisesRegex(ValueError, 'wave fixture'):
                    live_client_evidence.validate_wave_fixture()

    def test_diagnostic_overlap_uses_the_same_pixel_positions(self):
        before = (10, 10, 3, [bytes([255, 0, 255] * 10) for _ in range(10)])
        after = (10, 10, 3, [bytes([0, 100, 0] * 10) for _ in range(10)])
        with patch.object(live_client_evidence.capture, 'pixels', side_effect=[before, after]):
            self.assertEqual(live_client_evidence.diagnostic_overlap(Path('before'), Path('after'), 'magenta'),
                             {'hue': 'magenta', 'beforePixels': 15, 'remainingPixels': 0})
        with patch.object(live_client_evidence.capture, 'pixels', side_effect=[before, (1, 1, 3, [b'\x00\x00\x00'])]):
            with self.assertRaisesRegex(ValueError, 'dimensions differ'):
                live_client_evidence.diagnostic_overlap(Path('before'), Path('after'), 'magenta')

    def test_rejects_another_entity_or_inactive_animation(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            lifecycle = {'entityId': 17, 'uuid': 'e9cf1d59-0717-42d8-9403-048669d67412'}
            entity = {'id': 17, 'uuid': lifecycle['uuid'], 'type': 'gecko_reference:fixture',
                      'renderer': 'RoutedSkeletalEntityRenderer', 'visibility': 'visible',
                      'routedContentFormat': 'geckolib', 'routedContentSource': 'gecko_reference:geo/fixture-explicit.geo.json',
                      'routedContentTexture': 'gecko_reference:textures/entity/fixture.png',
                      'contentSelectedTextureVertices': 72, 'contentControllers': [{'currentClip': 'animation.fixture.wave'}]}
            def save(name, value):
                (root / name).write_text(json.dumps(value))
            fixture_root = 'src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror/'
            hashes = {fixture_root + name: 'fixture-hash' for name in ('fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png')}
            save('minosoft-live-inputs.json', {'sourceSha256': hashes})
            pose = {'x': 0, 'y': 2, 'z': 0, 'yaw': 20, 'pitch': 5}
            camera = {'eye': {'x': 0, 'y': 3.62, 'z': 0}, 'projectionRowMajor': [1 if i % 5 == 0 else 0 for i in range(16)], 'width': 100, 'height': 100,
                      'fog': {'sampleFrame': 1, 'enabled': True, 'shape': 1, 'start': 10.0, 'end': 20.0, 'colorRgba': [0, 0, 0, 255]},
                      'environment': {'sampleFrame': 1, 'timeOfDay': 6000, 'rain': 0.0, 'thunder': 0.0},
                      'biome': {'sampleFrame': 1, 'identifier': 'minecraft:plains', 'fogRgb': 1, 'skyRgb': 2,
                                'scope': 'camera entity physics position; not the blended eye-position sample'}}
            reference_camera = {**camera, 'fixturePose': {'animationTick': 10, 'tickOffset': 0, 'draw': 5, 'rootY': 0, 'armX': 0, 'armY': 0, 'armScaleX': 1}}
            aligned = {'pose': {**pose, 'renderCamera': reference_camera}, 'imageSha256': 'minecraft-world-aligned.png'}
            save('manifest.json', {'status': 'exploratory', 'lifecycle': lifecycle, 'frameRecords': {}, 'entityDefinitions': {'count': 9}, 'inputsSha256': hashes,
                                   'loopbackConfiguration': {'offline': True, 'alignRemote': True, 'renderDistance': 10, 'fixedTime': 6000}, 'loopbackStatus': {'protocol': 765},
                                   'alignedReference': aligned, 'visibility': {'width': 100, 'height': 100}})
            player = {'sessionState': 'playing', 'sessionId': 'session', 'world': 'minecraft:overworld', 'player': pose}
            save('minosoft-player.json', player)
            save('minosoft-player-removed.json', player)
            save('minosoft-entities-removed.json', {'sessionState': 'playing', 'sessionId': 'session', 'entities': []})
            save('minosoft-capture-removed.json', {'sha256': 'minosoft-removed.png', 'verifiedSha256': 'minosoft-removed.png', 'width': 100, 'height': 100, 'frame': 3})
            fixture_bone = {'pivot': {'y': 0}, 'part': {'rx': 0, 'ry': 0, 'ty': 0, 'sx': 1}}
            fixture_pose = {'truncated': False, 'bones': [{**fixture_bone, 'path': 'root'}, {**fixture_bone, 'path': 'root/arm'}]}
            for filename, frame, image in [('minosoft-capture.json', 1, 'minosoft-live.png'),
                                           ('minosoft-capture-second.json', 2, 'minosoft-live-second.png')]:
                save(filename, {'sha256': image, 'verifiedSha256': image, 'width': 100, 'height': 100, 'frame': frame, 'camera': {**camera, 'sampleFrame': frame, 'fog': {**camera['fog'], 'sampleFrame': frame}, 'environment': {**camera['environment'], 'sampleFrame': frame}, 'biome': {**camera['biome'], 'sampleFrame': frame}},
                                'scene': {'frame': frame, 'entities': [{'id': 17, 'uuid': lifecycle['uuid'], 'contentLocalPositionDrawCalls': frame, 'contentLocalPositionFallbackCalls': 0, 'contentControllers': [{'currentClip': 'animation.fixture.wave', 'elapsedSeconds': .5}], 'contentPose': fixture_pose}]}})
            (root / 'client.log').write_text('fixture')
            save('phase-search.json', {'selectedAttempt': 0, 'samples': [{'attempt': 0, 'frame': 1, 'phaseDifference': 0.0, 'visible': True, 'phaseMatches': True,
                  'diagnosticCounts': {'magenta': 200, 'red': 0, 'yellow': 0, 'blue': 0}, 'imageSha256': 'minosoft-live.png', 'metadataSha256': 'b' * 64}]})
            (root / 'minecraft-world-entity-types.json').write_text('[]')
            with patch.object(live_client_evidence.world_capture, 'validate_log', return_value=lifecycle), \
                 patch.object(live_client_evidence.world_capture, 'validate_world_frames', return_value={}), \
                 patch.object(live_client_evidence.world_capture, 'validate_entity_light_uniforms', return_value=None), \
                 patch.object(live_client_evidence.live_inputs, 'selected_hashes', return_value=hashes), \
                 patch.object(live_client_evidence, 'validate_reference_fog', return_value={'shape': 1, 'start': 10.0, 'end': 20.0, 'colorRgba': [0., 0., 0., 1.], 'biome': {'identifier': 'minecraft:plains'}}), \
                 patch.object(live_client_evidence, 'validate_phase_search', side_effect=lambda search, frame, delta, counts: search), \
                 patch.object(live_client_evidence, 'verify_phase_candidates', return_value=True), \
                 patch.object(live_client_evidence, 'validate_live_entity_phase', return_value={'phaseDifferenceSeconds': 0}), \
                 patch.object(live_client_evidence.world_capture, 'validate_entity_definitions', return_value={'count': 9}), \
                 patch.object(live_client_evidence.world_capture, 'validate_reference_camera', return_value=aligned), \
                 patch.object(live_client_evidence.capture, 'digest', side_effect=lambda path: path.name), \
                 patch.object(live_client_evidence, 'magenta', return_value={'width': 100, 'height': 100, 'magentaPixels': 200}), \
                 patch.object(live_client_evidence, 'diagnostic_counts', return_value={'magenta': 200, 'red': 0, 'yellow': 0, 'blue': 0}), \
                 patch.object(live_client_evidence, 'diagnostic_overlap', return_value={'hue': 'magenta', 'beforePixels': 200, 'remainingPixels': 0}):
                save('minosoft-entities.json', {'sessionState': 'playing', 'sessionId': 'session', 'entities': [entity]})
                result = live_client_evidence.verify(root)
                self.assertEqual(result['entityId'], 17)
                with patch.object(live_client_evidence.live_inputs, 'selected_hashes', return_value={**hashes, 'new-source': 'changed'}):
                    with self.assertRaisesRegex(ValueError, 'stale or incomplete'):
                        live_client_evidence.verify(root)
                self.assertEqual(result['cameraComparison']['eyeDelta'], {'x': 0, 'y': 0, 'z': 0})
                self.assertEqual(result['cameraComparison']['projectionMaxAbsoluteDelta'], 0)
                self.assertAlmostEqual(result['animationComparison']['circularDifferenceSeconds'], 0)
                self.assertEqual(result['animationComparison']['boneChannelDelta'], {'rootY': 0, 'armX': 0, 'armY': 0, 'armScaleX': 0})
                original_capture = json.loads((root / 'minosoft-capture.json').read_text())
                adjusted = json.loads(json.dumps(original_capture))
                bones = adjusted['scene']['entities'][0]['contentPose']['bones']
                bones[0]['part']['ry'] = .25
                bones[1]['part'].update({'rx': -.5, 'ty': 14, 'sx': 1.25})
                bones[1]['pivot']['y'] = .75
                save('minosoft-capture.json', adjusted)
                self.assertEqual(live_client_evidence.converted_bone_channels(live_client_evidence.capture_bones(adjusted, entity)),
                                 {'rootY': .25, 'armX': .5, 'armY': 2, 'armScaleX': 1.25})
                with self.assertRaisesRegex(ValueError, 'phase-adjusted reference'):
                    live_client_evidence.verify(root)
                missing_bones = {'frame': 1, 'entities': [{'id': 17, 'uuid': lifecycle['uuid'], 'contentLocalPositionDrawCalls': 1, 'contentLocalPositionFallbackCalls': 0, 'contentControllers': [{'currentClip': 'animation.fixture.wave', 'elapsedSeconds': .5}], 'contentPose': {'truncated': True, 'bones': []}}]}
                save('minosoft-capture.json', {**original_capture, 'scene': missing_bones})
                with self.assertRaisesRegex(ValueError, 'fixture pose'):
                    live_client_evidence.verify(root)
                other_scene = {'frame': 1, 'entities': [{'id': 17, 'uuid': lifecycle['uuid'], 'contentLocalPositionDrawCalls': 1, 'contentLocalPositionFallbackCalls': 0, 'contentControllers': [{'currentClip': 'animation.fixture.wave', 'elapsedSeconds': 1.2}], 'contentPose': fixture_pose}]}
                save('minosoft-capture.json', {**original_capture, 'scene': other_scene})
                with self.assertRaisesRegex(ValueError, 'phase difference exceeds'):
                    live_client_evidence.verify(root)
                save('minosoft-capture.json', {**original_capture, 'scene': {'frame': 1, 'entities': []}})
                with self.assertRaisesRegex(ValueError, 'fixture render route'):
                    live_client_evidence.verify(root)
                save('minosoft-capture.json', original_capture)
                wrong_projection = camera['projectionRowMajor'].copy()
                wrong_projection[0] = 1.1
                save('minosoft-capture.json', {'sha256': 'minosoft-live.png', 'verifiedSha256': 'minosoft-live.png',
                                              'width': 100, 'height': 100, 'frame': 1,
                                              'camera': {**camera, 'projectionRowMajor': wrong_projection, 'sampleFrame': 1},
                                              'scene': original_capture['scene']})
                with self.assertRaisesRegex(ValueError, 'angular projections differ'):
                    live_client_evidence.verify(root)
                with patch.object(live_client_evidence.world_capture, 'validate_render_camera', side_effect=lambda c, d: {**c, 'width': 101}):
                    with self.assertRaisesRegex(ValueError, 'viewport dimensions differ'):
                        live_client_evidence.verify(root)
                save('minosoft-capture.json', {'sha256': 'minosoft-live.png', 'verifiedSha256': 'minosoft-live.png',
                                              'width': 100, 'height': 100, 'frame': 1,
                                              'camera': {**camera, 'eye': {**camera['eye'], 'y': 3.5}, 'sampleFrame': 1},
                                              'scene': original_capture['scene']})
                with self.assertRaisesRegex(ValueError, 'eye positions differ'):
                    live_client_evidence.verify(root)
                save('minosoft-capture.json', {'sha256': 'minosoft-live.png', 'verifiedSha256': 'minosoft-live.png',
                                              'width': 100, 'height': 100, 'frame': 1, 'camera': {**camera, 'sampleFrame': 2}})
                with self.assertRaisesRegex(ValueError, 'sample frame differs'):
                    live_client_evidence.verify(root)
                save('minosoft-capture.json', {'sha256': 'minosoft-live.png', 'verifiedSha256': 'minosoft-live.png',
                                              'width': 100, 'height': 100, 'frame': 1, 'camera': {**camera, 'sampleFrame': 1},
                                              'scene': original_capture['scene']})
                save('minosoft-player.json', {**player, 'player': {**pose, 'yaw': 21}})
                with self.assertRaisesRegex(ValueError, 'camera poses differ'):
                    live_client_evidence.verify(root)
                save('minosoft-player.json', player)
                save('minosoft-entities-removed.json', {'sessionState': 'playing', 'sessionId': 'session', 'entities': [entity]})
                with self.assertRaisesRegex(ValueError, 'did not remove'):
                    live_client_evidence.verify(root)
                save('minosoft-entities-removed.json', {'sessionState': 'playing', 'sessionId': 'session', 'entities': []})
                save('minosoft-player-removed.json', {**player, 'player': {**pose, 'yaw': 21}})
                with self.assertRaisesRegex(ValueError, 'camera moved'):
                    live_client_evidence.verify(root)
                save('minosoft-player-removed.json', player)
                with patch.object(live_client_evidence, 'diagnostic_overlap', return_value={'hue': 'magenta', 'beforePixels': 200, 'remainingPixels': 150}):
                    with self.assertRaisesRegex(ValueError, 'did not disappear'):
                        live_client_evidence.verify(root)
                save('minosoft-live-inputs.json', {'sourceSha256': {**hashes, fixture_root + 'fixture.geo.json': 'wrong'}})
                with self.assertRaisesRegex(ValueError, 'fixture differs'):
                    live_client_evidence.verify(root)
                save('minosoft-live-inputs.json', {'sourceSha256': hashes})
                with patch.object(live_client_evidence, 'diagnostic_counts', return_value={'magenta': 0}):
                    with self.assertRaisesRegex(ValueError, 'not visible'):
                        live_client_evidence.verify(root)
                save('minosoft-entities.json', {'sessionState': 'playing', 'sessionId': 'session', 'entities': [{**entity, 'uuid': 'different'}]})
                with self.assertRaisesRegex(ValueError, 'renderer or controller'):
                    live_client_evidence.verify(root)
                save('minosoft-entities.json', {'sessionState': 'playing', 'sessionId': 'session', 'entities': [{**entity, 'contentControllers': []}]})
                with self.assertRaisesRegex(ValueError, 'renderer or controller'):
                    live_client_evidence.verify(root)


if __name__ == '__main__':
    unittest.main()
