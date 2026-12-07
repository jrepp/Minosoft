import unittest
import json
import socket
import tempfile
import threading
import hashlib

import network_probe
from unittest import mock
from pathlib import Path

import world_capture


class NetworkProbeTest(unittest.TestCase):
    def test_completed_frame_records_require_fixture_draws_and_removal(self):
        rows = [('empty', 60, 0, 0), ('wave-early', 83, 10, 1), ('wave-late', 103, 20, 2),
                ('entity', 123, 30, 1), ('removed', 135, 31, 0)]
        def log(records):
            return '\n'.join(f'GECKO_WORLD_FRAME name=minecraft-world-{name}.png tick={tick} draws={draws} frameDraws={frame}'
                             for name, tick, draws, frame in records)
        lifecycle = {'trackedTick': 63, 'removedTick': 125, 'draws': 31}
        self.assertEqual(world_capture.validate_world_frames(log(rows), lifecycle)['entity']['frameDraws'], 1)
        bad_rows = [rows[:-1], rows + [rows[-1]], [*rows[:3], ('entity', 123, 30, 0), rows[-1]],
                    [*rows[:4], ('removed', 135, 31, 1)]]
        for bad in bad_rows:
            with self.assertRaises(ValueError): world_capture.validate_world_frames(log(bad), lifecycle)

    def test_camera_normal_ladder_requires_complete_oriented_packed_samples(self):
        rows = []
        angles = [(0,0,0), (0,17,0), (0,37,0), (0,70,0), (0,90,0), (0,135,0),
                  (25,17,0), (-35,70,20), (60,135,-45), (-90,0,90)]
        for x, y, z in angles:
            normal = '0.5' if (x,y,z) != (0,0,0) else '0.0'
            rows.append({'viewDegreesX': x, 'viewDegreesY': y, 'viewDegreesZ': z, 'normals': [[normal, '0', '0']] * 3,
                         'packed': [[63 if (x,y,z) != (0,0,0) else 0, 0, 0]] * 3})
        marker = 'GECKO_REFERENCE_CAMERA_NORMAL_LADDER '
        log = marker + json.dumps(rows)
        self.assertEqual(len(world_capture.validate_camera_normal_ladder(log)['rows']), 10)
        for bad in (log + '\n' + log, marker + json.dumps(rows[:-1])):
            with self.assertRaises(ValueError): world_capture.validate_camera_normal_ladder(bad)
        changed = [dict(row) for row in rows]; changed[1]['packed'] = [[1, 0, 0]] * 3
        with self.assertRaises(ValueError): world_capture.validate_camera_normal_ladder(marker + json.dumps(changed))

    def test_scale_normal_ladder_requires_inventory_and_packed_samples(self):
        rows = []
        for name, scale in world_capture.SCALE_NORMAL_CASES:
            sign = -1 if name in ('uniform_negative', 'negative_x') else 1
            vectors = [[sign if axis == component else 0 for component in range(3)] for axis in range(3)]
            rows.append({'name': name, 'scale': list(scale), 'normals': [[str(v) for v in row] for row in vectors],
                         'packed': [[127*v for v in row] for row in vectors]})
        marker = 'GECKO_REFERENCE_SCALE_NORMAL_LADDER '
        log = marker + json.dumps(rows)
        self.assertEqual(len(world_capture.validate_scale_normal_ladder(log)['rows']), 14)
        changed = [dict(row) for row in rows]; changed[0]['scale'] = [2,2,2]
        for bad in (log + '\n' + log, marker + json.dumps(rows[:-1]), marker + json.dumps(changed)):
            with self.assertRaises(ValueError): world_capture.validate_scale_normal_ladder(bad)

    def test_reflected_gecko_draw_requires_full_consistent_vertex_stream(self):
        raw = [['NaN', 'Infinity', '-Infinity'] for _ in range(48)]
        packed = [[0, 127, -127] for _ in range(48)]
        pose = {'draw': 1, 'state': 'RUNNING', 'animationTick': 4., 'tickOffset': 1., 'rootY': 0., 'armX': 0., 'armY': 0.}
        vertices = [[0., 1., 2., 0., 1.] for _ in range(48)]
        marker = 'GECKO_REFERENCE_REFLECTED_DRAW pose=' + json.dumps(pose) + ' vertices=' + json.dumps(vertices) + ' values='
        log = marker + json.dumps(raw) + ' packed=' + json.dumps(packed)
        self.assertEqual(world_capture.validate_reflected_gecko_draw(log)['nonfiniteComponents'], 144)
        changed = [row[:] for row in packed]; changed[0] = [127,127,-127]
        for bad in (log + '\n' + log, marker + json.dumps(raw[:-1]) + ' packed=' + json.dumps(packed),
                    marker + json.dumps(raw) + ' packed=' + json.dumps(changed)):
            with self.assertRaises(ValueError): world_capture.validate_reflected_gecko_draw(bad)

    def test_reflected_normal_packing_checks_identity_and_nonfinite_bytes(self):
        rows = []
        for stage in range(3):
            for axis in range(3):
                raw = ([str(int(i == axis)) for i in range(3)] if stage == 0 else
                       ['1e25' if i == axis else '0' for i in range(3)] if stage == 1 else
                       ['Infinity' if i == axis else 'NaN' for i in range(3)])
                packed = [127 if i == axis else 0 for i in range(3)]
                rows.append({'stage': stage, 'axis': axis, 'raw': raw, 'packed': packed})
        marker = 'GECKO_REFERENCE_REFLECTED_PACKING '
        log = marker + json.dumps(rows)
        self.assertEqual(world_capture.validate_reflected_normal_packing(log)['rows'], rows)
        changed = [dict(row) for row in rows]; changed[6]['packed'] = [127,127,0]
        for bad in (log + '\n' + log, marker + json.dumps(rows[:-1]), marker + json.dumps(changed)):
            with self.assertRaises(ValueError): world_capture.validate_reflected_normal_packing(bad)

    def test_placed_vertices_require_finite_complete_non_degenerate_draw(self):
        quad = [[0, 0, 0, 0, 0], [1, 0, 0, 1, 0], [1, 1, 0, 1, 1], [0, 1, 0, 0, 1]]
        rows = quad * 12
        marker = 'GECKO_REFERENCE_PLACED_VERTICES draw=9 values='
        log = marker + json.dumps(rows)
        self.assertEqual(world_capture.validate_placed_vertices(log, {'draw': 9})['vertices'], rows)
        for bad in (log + '\n' + log, marker + json.dumps(rows[:-1]), marker + json.dumps([[0, 0, 0, 0, 0]] * 48),
                    marker + json.dumps([[float('nan'), 0, 0, 0, 0]] + rows[1:])):
            with self.assertRaises(ValueError): world_capture.validate_placed_vertices(bad, {'draw': 9})
        with self.assertRaises(ValueError): world_capture.validate_placed_vertices(log, {'draw': 10})

    def test_placed_normals_require_complete_consistent_draw(self):
        values = [[1, 0, 0] for _ in range(48)]
        packed = [[127, 0, 0] for _ in range(48)]
        marker = 'GECKO_REFERENCE_PLACED_NORMALS draw=9 values='
        log = marker + json.dumps(values) + ' packed=' + json.dumps(packed)
        self.assertEqual(world_capture.validate_placed_normals(log, {'draw': 9})['normals'], values)
        with self.assertRaises(ValueError): world_capture.validate_placed_normals(log, {'draw': 10})
        with self.assertRaises(ValueError): world_capture.validate_placed_normals(marker + json.dumps(values[:-1]) + ' packed=' + json.dumps(packed), {'draw': 9})
        changed = [v[:] for v in values]; changed[3] = [0, 1, 0]
        with self.assertRaises(ValueError): world_capture.validate_placed_normals(marker + json.dumps(changed) + ' packed=' + json.dumps(packed), {'draw': 9})
        bad = [v[:] for v in packed]; bad[0] = [0, 0, 0]
        with self.assertRaises(ValueError): world_capture.validate_placed_normals(marker + json.dumps(values) + ' packed=' + json.dumps(bad), {'draw': 9})

    def test_block_light_uniforms_check_sources_and_vectors(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            vertex, include = b'vertex', b'include'
            (root/'minecraft-block-light-vertex.glsl').write_bytes(vertex)
            (root/'minecraft-block-light-include.glsl').write_bytes(include)
            hashes = (hashlib.sha256(vertex).hexdigest(), hashlib.sha256(include).hexdigest())
            log = 'GECKO_BLOCK_LIGHT_UNIFORM shader=rendertype_entity_cutout_no_cull directions=0.2,1,0;-0.2,1,0 sourceSha256=' + ','.join(hashes)
            with mock.patch.object(world_capture, 'BLOCK_LIGHT_SOURCE_HASHES', hashes):
                self.assertEqual(len(world_capture.validate_block_light_uniforms(log, root)['directions']), 2)
                for bad in ('', log + '\n' + log, log.replace('0.2,1,0', '0,0,0', 1)):
                    with self.assertRaises(ValueError): world_capture.validate_block_light_uniforms(bad, root)
                (root/'minecraft-block-light-vertex.glsl').write_bytes(b'changed')
                with self.assertRaises(ValueError): world_capture.validate_block_light_uniforms(log, root)

    def test_entity_light_uniforms_reject_changed_shader_or_sources(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            vertex, include = b'entity-vertex', b'light-include'
            (root/'minecraft-entity-light-vertex.glsl').write_bytes(vertex)
            (root/'minecraft-entity-light-include.glsl').write_bytes(include)
            hashes = (hashlib.sha256(vertex).hexdigest(), hashlib.sha256(include).hexdigest())
            log = 'GECKO_ENTITY_LIGHT_UNIFORM shader=rendertype_entity_cutout_no_cull directions=0.2,1,0;-0.2,1,0 sourceSha256=' + ','.join(hashes)
            with mock.patch.object(world_capture, 'BLOCK_LIGHT_SOURCE_HASHES', hashes):
                self.assertEqual(world_capture.validate_entity_light_uniforms(log, root)['shader'], 'rendertype_entity_cutout_no_cull')
                for bad in ('', log + '\n' + log, log.replace('rendertype_entity_cutout_no_cull', 'rendertype_entity_translucent'), log.replace('0.2,1,0', '0,0,0', 1)):
                    with self.assertRaises(ValueError): world_capture.validate_entity_light_uniforms(bad, root)
                (root/'minecraft-entity-light-include.glsl').write_bytes(b'changed')
                with self.assertRaises(ValueError): world_capture.validate_entity_light_uniforms(log, root)

    def test_entity_phase_frame_requires_matching_draw_and_target(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            marker = {'targetPhaseSeconds': .5, 'imageSha256': 'a'*64, 'metadataSha256': 'b'*64}
            (root/'entity-phase-target.json').write_text(json.dumps(marker))
            pose = {'entityId': 5, 'draw': 9, 'age': 20, 'state': 'RUNNING', 'entityYaw': 180, 'animationTick': 10.1, 'tickOffset': 0,
                    'rootY': 0, 'armX': 0, 'armY': 0, 'armScaleX': 1}
            camera = {'eye': {'x': 0, 'y': 1, 'z': 2}, 'projectionRowMajor': [1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1],
                      'width': 256, 'height': 256, 'renderSequence': 7, 'fixturePose': pose}
            (root/'minecraft-entity-phase-camera.json').write_text(json.dumps(camera))
            (root/'minecraft-world-entity-phase-matched.png').write_bytes(b'fixture')
            fields = ' '.join(f'{key}={pose[key]}' for key in ('state','entityYaw','animationTick','tickOffset','rootY','armX','armY','armScaleX'))
            log = f'GECKO_WORLD_POSE id=5 draw=9 age=20 {fields}\nGECKO_WORLD_PHASE_FRAME tick=30 draws=9 frameDraws=1 renderSequence=7\n'
            with mock.patch.object(world_capture.capture, 'pixels', return_value=(256,256,4,[])):
                self.assertAlmostEqual(world_capture.validate_entity_phase_frame(root, log, (256,256))['phaseDifferenceSeconds'], .005)
                for bad in (log.replace('draws=9', 'draws=8'), log.replace('renderSequence=7', 'renderSequence=6'), log+log):
                    with self.assertRaises(ValueError): world_capture.validate_entity_phase_frame(root, bad, (256,256))
                marker['targetPhaseSeconds'] = .7; (root/'entity-phase-target.json').write_text(json.dumps(marker))
                with self.assertRaisesRegex(ValueError, 'phase exceeds'): world_capture.validate_entity_phase_frame(root, log, (256,256))

    def test_visual_facing_ladder_requires_six_ordered_visible_frames(self):
        names = ('north', 'east', 'south', 'west', 'up', 'down')
        pose = {'draw': 2, 'state': 'RUNNING', 'animationTick': 12.5, 'tickOffset': 2.5,
                'rootY': 0.1, 'armX': 0.2, 'armY': 1.0, 'armScaleX': 1.5}
        camera = {'x': 1, 'y': 2, 'z': 3, 'yaw': 0, 'pitch': 12}
        camera['renderCamera'] = {'eye': {'x': 1, 'y': 2, 'z': 3}, 'projectionRowMajor': [1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1], 'width': 256, 'height': 256, 'blockDraw': 2, 'renderSequence': 1}
        log = 'GECKO_REFERENCE_VISUAL_FACING_BEGIN pos=1,2,3\n' + ''.join(
            f'GECKO_REFERENCE_VISUAL_FACING_SET facing={name}\nGECKO_BLOCK_FRAME name=minecraft-facing-view-{name}.png tick=120 draws=2 frameDraws=1\nGECKO_REFERENCE_VISUAL_FACING_CAPTURE facing={name} camera={json.dumps(camera)} pose={json.dumps(pose)}\n' for name in names
        ) + 'GECKO_REFERENCE_VISUAL_FACING_FINISH count=6\n'
        rows = [bytearray(256 * 3) for _ in range(256)]
        for x in range(100, 130): rows[128][x*3:x*3+3] = bytes((255, 0, 255))
        with mock.patch.object(world_capture.capture, 'pixels', return_value=(256, 256, 3, rows)), \
             mock.patch.object(world_capture.capture, 'digest', return_value='a' * 64):
            result = world_capture.validate_visual_facing_ladder(log, Path('/fixture'))
            self.assertEqual([view['facing'] for view in result['views']], list(names))
            with self.assertRaises(ValueError): world_capture.validate_visual_facing_ladder(log.replace('facing=west', 'facing=east', 1), Path('/fixture'))
            with self.assertRaises(ValueError): world_capture.validate_visual_facing_ladder(log.replace('frameDraws=1', 'frameDraws=0', 1), Path('/fixture'))
            with self.assertRaises(ValueError): world_capture.validate_visual_facing_ladder(log.replace('draws=2 frameDraws=1', 'draws=3 frameDraws=1', 1), Path('/fixture'))
            with self.assertRaises(ValueError): world_capture.validate_visual_facing_ladder(log.replace('"blockDraw": 2', '"blockDraw": 3', 1), Path('/fixture'))
            with mock.patch.object(world_capture.capture, 'pixels', return_value=(256, 256, 3, [bytearray(256 * 3) for _ in range(256)])):
                with self.assertRaises(ValueError): world_capture.validate_visual_facing_ladder(log, Path('/fixture'))

    def test_block_facing_matrices_require_all_six_and_bottom_center(self):
        matrix = [1, 0, 0, .5, 0, 1, 0, 0, 0, 0, 1, .5, 0, 0, 0, 1]
        rows = [{'direction': direction, 'matrixRowMajor': matrix} for direction in ('down', 'up', 'north', 'south', 'west', 'east')]
        marker = 'GECKO_REFERENCE_BLOCK_FACING_MATRICES '
        log = marker + json.dumps(rows)
        self.assertEqual(world_capture.validate_block_facing_matrices(log), rows)
        for bad in (marker + json.dumps(rows[:-1]), log + '\n' + log,
                    marker + json.dumps([{**rows[0], 'matrixRowMajor': [0] * 16}] + rows[1:])):
            with self.assertRaises(ValueError): world_capture.validate_block_facing_matrices(bad)

    def test_placed_pose_requires_one_finite_running_sample(self):
        pose = {'draw': 2, 'state': 'RUNNING', 'animationTick': 12.5, 'tickOffset': 2.5,
                'rootY': 0.1, 'armX': 0.2, 'armY': 1.0, 'armScaleX': 1.5}
        log = 'GECKO_REFERENCE_PLACED_POSE ' + json.dumps(pose)
        self.assertEqual(world_capture.validate_placed_pose(log), pose)
        for bad in ('', log + '\n' + log,
                    'GECKO_REFERENCE_PLACED_POSE ' + json.dumps({**pose, 'state': 'STOPPED'}),
                    'GECKO_REFERENCE_PLACED_POSE ' + json.dumps({**pose, 'rootY': float('nan')})):
            with self.assertRaises(ValueError): world_capture.validate_placed_pose(bad)

    def test_placed_geometry_requires_the_exact_explicit_resource(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            data = b'explicit geometry'
            (root/'fixture.geo.json').write_bytes(data)
            digest = hashlib.sha256(data).hexdigest()
            log = f'GECKO_REFERENCE_PLACED_GEOMETRY bytes={len(data)} sha256={digest}'
            with mock.patch.object(world_capture.capture, 'EXPLICIT', root):
                self.assertEqual(world_capture.validate_placed_geometry(log)['sha256'], digest)
                for bad in ('', log + '\n' + log, log.replace(digest, '0' * 64), log.replace('bytes=17', 'bytes=18')):
                    with self.assertRaises(ValueError): world_capture.validate_placed_geometry(bad)

    def test_command_argument_inventory_validates_fixture_serializers(self):
        rows = [{'id': name, 'rawId': raw, 'class': 'net.minecraft.command.argument.serialize.ConstantArgumentSerializer'}
                for name, raw in (('minecraft:test_argument', 50), ('minecraft:test_class', 51))]
        data = json.dumps(rows).encode()
        log = f'GECKO_COMMAND_ARGUMENTS count=2 sha256={hashlib.sha256(data).hexdigest()}'
        self.assertEqual(world_capture.validate_command_arguments(data, log)['count'], 2)
        with self.assertRaises(ValueError): world_capture.validate_command_arguments(data, log + log)
        rows[0]['class'] = 'unknown'
        bad = json.dumps(rows).encode()
        with self.assertRaises(ValueError): world_capture.validate_command_arguments(bad, f'GECKO_COMMAND_ARGUMENTS count=2 sha256={hashlib.sha256(bad).hexdigest()}')

    def test_fabric_direct_binds_payload_registry_map_and_palette(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            data = b'registry payload'
            (root / 'minecraft-fabric-direct.packet').write_bytes(data)
            (root / 'minecraft-fabric-registries.json').write_text(json.dumps({'minecraft:block': {'minecraft:air': 0}}))
            (root / 'minecraft-block-palette.json').write_text(json.dumps([{'id': 'minecraft:air', 'rawId': 0}]))
            log = f'GECKO_FABRIC_DIRECT fragments=2 bytes={len(data)} sha256={hashlib.sha256(data).hexdigest()} registries=1'
            self.assertEqual(world_capture.validate_fabric_direct(log, root)['registryCount'], 1)
            with self.assertRaises(ValueError): world_capture.validate_fabric_direct(log + log, root)
            (root / 'minecraft-block-palette.json').write_text(json.dumps([{'id': 'minecraft:air', 'rawId': 1}]))
            with self.assertRaises(ValueError): world_capture.validate_fabric_direct(log, root)
            (root / 'minecraft-fabric-direct.packet').write_bytes(b'altered')
            with self.assertRaises(ValueError): world_capture.validate_fabric_direct(log, root)

    def test_facing_packets_check_order_position_and_payload(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            rows = [{'id': name, 'states': [{'rawId': state} for state in ids]}
                    for name, ids in (('geckolib:gecko_habitat', range(1, 7)), ('geckolib:fertilizer', range(7, 13)))]
            (root / 'minecraft-block-palette.json').write_text(json.dumps(rows))
            lines = ['GECKO_FACING_BEGIN pos=1,-60,2']
            packed = (1 << 38) | (2 << 12) | (-60 & 0xfff)
            for index in range(12):
                data = packed.to_bytes(8, 'big') + bytes([index + 1])
                (root / f'minecraft-facing-{index}.packet').write_bytes(data)
                lines.append(f'GECKO_FACING_PACKET index={index} state={index + 1} bytes={len(data)} sha256={hashlib.sha256(data).hexdigest()}')
            log = '\n'.join(lines + ['GECKO_FACING_FINISH count=12'])
            self.assertEqual(len(world_capture.validate_facing_packets(log, root)['packets']), 12)
            for invalid in (log.replace('index=2 state=3', 'index=2 state=4'), log.replace('pos=1,-60,2', 'pos=2,-60,2'), log + log):
                with self.assertRaises(ValueError): world_capture.validate_facing_packets(invalid, root)
            (root / 'minecraft-facing-0.packet').write_bytes(b'bad')
            with self.assertRaises(ValueError): world_capture.validate_facing_packets(log, root)

    def test_block_palette_binds_packet_ids_and_rejects_duplicate_states(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'palette.json'
            values = ['north', 'east', 'south', 'west', 'up', 'down']
            rows = [{'id': 'minecraft:air', 'rawId': 0, 'propertyValues': {}, 'states': [{'rawId': 0, 'properties': {}}]},
                    {'id': 'gecko_reference:clock_block', 'rawId': 3, 'propertyValues': {'facing': values},
                     'states': [{'rawId': i + 1, 'properties': {'facing': value}} for i, value in enumerate(values)]}]
            packets = {'packets': {'placed': {'stateId': 1}, 'removed': {'stateId': 0}}}
            path.write_text(json.dumps(rows))
            log = 'GECKO_BLOCK_PALETTE blocks=2\n'
            self.assertEqual(world_capture.validate_block_palette(path, log, packets)['states'], 7)
            with self.assertRaises(ValueError): world_capture.validate_block_palette(path, log + log, packets)
            with self.assertRaises(ValueError): world_capture.validate_block_palette(path, log, {'packets': {'placed': {'stateId': 0}, 'removed': {'stateId': 1}}})
            rows[1]['states'][0]['rawId'] = 0
            path.write_text(json.dumps(rows))
            with self.assertRaises(ValueError): world_capture.validate_block_palette(path, log, packets)

    def test_block_palette_order_uses_declared_values_and_raw_block_order(self):
        row = {'rawId': 1, 'propertyValues': {'b': ['on', 'off'], 'a': ['x', 'y']},
               'states': [{'rawId': i, 'properties': {'a': a, 'b': b}}
                          for i, (a, b) in enumerate((('x', 'on'), ('x', 'off'), ('y', 'on'), ('y', 'off')))]}
        self.assertEqual(world_capture.audit_block_palette_order([row])['multiPropertyBlocks'], 1)
        row['propertyValues']['b'].reverse()
        with self.assertRaises(ValueError): world_capture.audit_block_palette_order([row])
        row['propertyValues']['b'].reverse()
        row['states'][0]['rawId'] = 3
        with self.assertRaises(ValueError): world_capture.audit_block_palette_order([row])

    def test_block_packets_require_matching_position_state_hash_and_order(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            packed = ((-5 & ((1 << 26) - 1)) << 38) | (12 << 12) | (-60 & 0xfff)
            placed = packed.to_bytes(8, 'big') + bytes((0xa0, 0xd0, 0x01))
            removed = packed.to_bytes(8, 'big') + bytes((0,))
            for kind, data in (('placed', placed), ('removed', removed)):
                (root / f'minecraft-block-{kind}.packet').write_bytes(data)
            def marker(kind, state, data):
                return f'GECKO_BLOCK_PACKET kind={kind} state={state} bytes={len(data)} sha256={hashlib.sha256(data).hexdigest()}\n'
            log = ('GECKO_PLACED_BLOCK_SERVER_PLACE\n' + marker('placed', 26656, placed) +
                   'GECKO_PLACED_BLOCK_CLIENT_TRACK\nGECKO_PLACED_BLOCK_SERVER_REMOVE\n' + marker('removed', 0, removed) +
                   'GECKO_PLACED_BLOCK_CLIENT_REMOVE\n')
            self.assertEqual(world_capture.validate_block_packets(log, root, [-5, -60, 12])['packets']['placed']['stateId'], 26656)
            for bad in (log.replace('state=26656', 'state=26657'), log + log, log.replace('kind=placed', 'kind=removed')):
                with self.assertRaises(ValueError): world_capture.validate_block_packets(bad, root, [-5, -60, 12])
            with self.assertRaises(ValueError): world_capture.validate_block_packets(log, root, [-4, -60, 12])
            (root / 'minecraft-block-placed.packet').write_bytes(placed[:-1])
            with self.assertRaises(ValueError): world_capture.validate_block_packets(log, root, [-5, -60, 12])

    def test_placed_block_requires_ordered_lifecycle_and_visible_removed_control(self):
        empty = [bytearray([30, 110, 30, 255] * 256) for _ in range(256)]
        present = [row[:] for row in empty]
        for y in range(80, 90):
            for x in range(80, 100): present[y][x * 4:x * 4 + 3] = bytes((220, 10, 10))
        def pixels(path): return 256, 256, 4, present if path == 'present' else empty
        log = ('GECKO_REFERENCE_CLEAR_MOBS count=3\nGECKO_PLACED_BLOCK_SERVER_PLACE pos=2,-60,4\nGECKO_PLACED_BLOCK_CLIENT_TRACK tick=100\n'
               'GECKO_BLOCK_FRAME name=minecraft-world-block.png tick=119 draws=30 frameDraws=1\n'
               'GECKO_REFERENCE_PLACED_POSE {"draw":30}\n'
               'GECKO_PLACED_BLOCK_SERVER_REMOVE\nGECKO_PLACED_BLOCK_CLIENT_REMOVE tick=120 draws=30\n'
               'GECKO_BLOCK_FRAME name=minecraft-world-block-removed.png tick=131 draws=32 frameDraws=0\n'
               'GECKO_PLACED_BLOCK_FINISH draws=32 lateDraws=2 quietTicks=10 tick=132\n')
        with mock.patch.object(world_capture.capture, 'pixels', side_effect=pixels), mock.patch.object(world_capture.capture, 'digest', return_value='hash'):
            self.assertEqual(world_capture.validate_placed_block(log, 'present', 'removed')['diagnosticPixels'], 200)
            for invalid in ('', log + log, log.replace('lateDraws=2', 'lateDraws=0'), log.replace('quietTicks=10', 'quietTicks=9'), log.replace('GECKO_REFERENCE_CLEAR_MOBS', 'MISSING'),
                            log.replace('draws=30 frameDraws=1', 'draws=30 frameDraws=0'),
                            log.replace('draws=32 frameDraws=0', 'draws=31 frameDraws=0')):
                with self.assertRaises(ValueError): world_capture.validate_placed_block(invalid, 'present', 'removed')
            with self.assertRaises(ValueError): world_capture.validate_placed_block(log, 'removed', 'removed')

    def test_item_renderer_requires_visible_textured_draw_and_running_controller(self):
        background = [bytearray([51, 51, 51, 255] * 256) for _ in range(256)]
        rendered = [row[:] for row in background]
        for x in range(256):
            rendered[0][x * 4:x * 4 + 3] = bytes((x % 4 * 60, 10, 200))
        def pixels(path):
            return 256, 256, 4, background if path == 'background' else rendered
        log = 'GECKO_ITEM_RENDER instance=1 controller=RUNNING\n'
        with mock.patch.object(world_capture.capture, 'pixels', side_effect=pixels), mock.patch.object(world_capture.capture, 'digest', return_value='hash'):
            self.assertEqual(world_capture.validate_item_render(log, 'background', 'rendered')['changedPixels'], 256)
            for invalid in ('', log + log, log.replace('RUNNING', 'STOPPED'), log.replace('instance=1', 'instance=2')):
                with self.assertRaises(ValueError): world_capture.validate_item_render(invalid, 'background', 'rendered')
            with self.assertRaises(ValueError): world_capture.validate_item_render(log, 'background', 'background')
            block_log = 'GECKO_BLOCK_RENDER instance=0 controller=RUNNING\n'
            self.assertEqual(world_capture.validate_block_render(block_log, 'background', 'rendered')['changedPixels'], 256)
            background[1][0] = 0
            with self.assertRaises(ValueError): world_capture.validate_block_render(block_log, 'background', 'rendered')

    def test_item_clock_trace_checks_startup_and_progress(self):
        lines = []
        for i in range(11):
            tick = 100 + 2.5 * i
            lines.append(f'GECKO_ITEM_CLOCK draw={i + 1} tick={tick} tickDelta=0.5 firstTick=100.5 '
                         f'animationTick={tick - 100.5} tickOffset=0 state=RUNNING rootY=0 armX=0 armY=0 armScaleX=1')
        log = '\n'.join(lines)
        self.assertEqual(len(world_capture.parse_item_clock(log, 11)['samples']), 11)
        for invalid in (log + '\nGECKO_ITEM_CLOCK malformed', log.replace('firstTick=100.5', 'firstTick=101', 1),
                        log.replace('animationTick=-0.5', 'animationTick=0'), log.replace('draw=5', 'draw=6')):
            with self.assertRaises(ValueError):
                world_capture.parse_item_clock(invalid, 11)
        block = log.replace('GECKO_ITEM_CLOCK', 'GECKO_BLOCK_CLOCK')
        self.assertEqual(len(world_capture.parse_block_clock(block, 11)['samples']), 11)
        with self.assertRaises(ValueError):
            world_capture.parse_block_clock(block.replace('draw=5', 'draw=6'), 11)

    def test_noon_fog_blend_checks_reference_and_conditions(self):
        inputs = {'brightness': 1.0, 'dimensionAdjustedFog': [0.8, 0.7, 0.6], 'sky': [0.2, 0.3, 0.4]}
        factor = 1 - (0.25 + 0.75 * 10 / 32) ** 0.25
        color = {'rgba': [a + (b - a) * factor for a, b in zip(inputs['dimensionAdjustedFog'], inputs['sky'])] + [1.0]}
        observation = {'submersion': 'NONE', 'blindness': False, 'darkness': False, 'rain': False}
        self.assertIsNotNone(world_capture.verify_noon_fog_blend(inputs, color, observation, 10, 6000))
        self.assertIsNone(world_capture.verify_noon_fog_blend(inputs, color, observation, 12, 6000))
        with self.assertRaises(ValueError):
            world_capture.verify_noon_fog_blend(inputs, {'rgba': [0, 0, 0, 1]}, observation, 10, 6000)
        with self.assertRaises(ValueError):
            world_capture.verify_noon_fog_blend(inputs, color, {**observation, 'rain': True}, 10, 6000)

    def test_fog_inputs_require_finite_bounded_vectors(self):
        log = 'GECKO_WORLD_FOG_INPUT brightness=1.0 raw=0.1,0.2,0.3 adjusted=0.1,0.2,0.3 sky=0.4,0.5,0.6\n'
        self.assertEqual(world_capture.parse_fog_inputs(log)['brightness'], 1.0)
        for invalid in ('', log + log, log.replace('brightness=1.0', 'brightness=2.0'),
                        log.replace('raw=0.1,0.2,0.3', 'raw=1e999,0.2,0.3'), log.replace('sky=0.4,0.5,0.6', 'sky=0.4,0.5')):
            with self.assertRaises(ValueError):
                world_capture.parse_fog_inputs(invalid)

    def test_world_biome_requires_one_bounded_observation(self):
        log = 'GECKO_WORLD_BIOME id=minecraft:plains fog=12638463 sky=7907327\n'
        self.assertEqual(world_capture.parse_world_biome(log)['identifier'], 'minecraft:plains')
        for invalid in ('', log + log, log.replace('12638463', '16777216'), log.replace('minecraft:plains', 'INVALID')):
            with self.assertRaises(ValueError):
                world_capture.parse_world_biome(invalid)

    def test_world_environment_checks_fixed_clear_state(self):
        log = 'GECKO_WORLD_FIXED_ENV time=6000 rain=false thunder=false\nGECKO_WORLD_ENV time=6000 rain=0.0 thunder=0.0\n'
        self.assertEqual(world_capture.parse_world_environment(log, 6000)['timeOfDay'], 6000)
        for invalid in ('', log + log, log.replace('time=6000 rain=0.0', 'time=5999 rain=0.0'),
                        log.replace('rain=0.0', 'rain=0.2'), log.replace('thunder=0.0', 'thunder=1e999')):
            with self.assertRaises(ValueError):
                world_capture.parse_world_environment(invalid, 6000)
        rain = 'GECKO_WORLD_FIXED_ENV time=6000 rain=true thunder=false\nGECKO_WORLD_ENV time=6000 rain=0.4 thunder=0.0\n'
        self.assertEqual(world_capture.parse_world_environment(rain, 6000, 'rain')['rain'], .4)
        with self.assertRaises(ValueError):
            world_capture.parse_world_environment(rain.replace('rain=0.4', 'rain=0.0'), 6000, 'rain')
        with self.assertRaises(ValueError):
            world_capture.parse_world_environment(rain, 6000, 'clear')
        storm = 'GECKO_WORLD_FIXED_ENV time=6000 rain=true thunder=true\nGECKO_WORLD_ENV time=6000 rain=0.4 thunder=0.16\n'
        self.assertEqual(world_capture.parse_world_environment(storm, 6000, 'thunder')['thunder'], .16)
        with self.assertRaises(ValueError):
            world_capture.parse_world_environment(storm.replace('thunder=0.16', 'thunder=0.0'), 6000, 'thunder')

    def test_fog_color_requires_one_normalized_finite_rgba(self):
        log = 'GECKO_WORLD_FOG_COLOR rgba=0.1,0.2,0.3,1.0\n'
        self.assertEqual(world_capture.parse_fog_color(log)['rgba'], [.1, .2, .3, 1.0])
        for invalid in ('', log + log, log.replace('0.1', '1e999'), log.replace('0.3', '-0.3'),
                        log.replace('1.0', '1.1'), log.replace(',1.0', '')):
            with self.assertRaises(ValueError):
                world_capture.parse_fog_color(invalid)

    def test_world_fog_observation_requires_one_finite_known_shape(self):
        log = 'GECKO_WORLD_FOG shape=1 start=8.0 end=16.0 draw=5 submersion=NONE blindness=false darkness=false rain=false\n'
        observation = world_capture.parse_fog_observation(log)
        self.assertEqual((observation['shape'], observation['submersion'], observation['blindness'],
                          observation['darkness'], observation['rain']), (1, 'NONE', False, False, False))
        for invalid in ('', log + log, log + 'GECKO_WORLD_FOG malformed\n', log.replace('shape=1', 'shape=9'),
                        log.replace('submersion=NONE', 'submersion=UNKNOWN'), log.replace('rain=false', 'rain=maybe'),
                        log.replace('start=8.0', 'start=1e999'), log.replace('end=16.0', 'end=2.0'),
                        log.replace('draw=5', 'draw=0')):
            with self.assertRaises(ValueError):
                world_capture.parse_fog_observation(invalid)

    def test_world_fog_uniform_matches_observed_fixture_layer(self):
        observation = {'shape': 1, 'start': 8.0, 'end': 16.0}
        log = 'GECKO_WORLD_FOG_UNIFORM shader=rendertype_entity_cutout_no_cull shape=1 start=8.0 end=16.0\n'
        self.assertEqual(world_capture.parse_fog_uniform(log, observation)['shape'], 1)
        for invalid in ('', log + log, log.replace('shape=1', 'shape=0'),
                        log.replace('start=8.0', 'start=9.0'), log.replace('end=16.0', 'end=1e999'),
                        log.replace('rendertype_entity_cutout_no_cull', 'rendertype_eyes')):
            with self.assertRaises(ValueError):
                world_capture.parse_fog_uniform(invalid, observation)

    def test_fog_effect_controls_require_both_valid_spherical_results(self):
        log = ('GECKO_WORLD_FOG_EFFECT effect=blindness shape=0 start=1.25 end=5.0\n'
               'GECKO_WORLD_FOG_EFFECT effect=darkness shape=0 start=144.0 end=192.0\n')
        result = world_capture.parse_fog_effects(log)
        self.assertEqual(set(result['effects']), {'blindness', 'darkness'})
        for invalid in ('', log + log, log.replace('effect=darkness', 'effect=blindness'),
                        log.replace('shape=0', 'shape=1', 1), log.replace('end=5.0', 'end=1e999')):
            with self.assertRaises(ValueError):
                world_capture.parse_fog_effects(invalid)

    def test_terrain_fog_distance_controls_require_all_reference_samples(self):
        log = ''.join(f'GECKO_WORLD_FOG_DISTANCE distance={distance} shape=1 start={start} end={distance}\n'
                      for distance, start in ((32, 28), (64, 57.6), (192, 172.8), (1024, 960)))
        self.assertEqual(len(world_capture.parse_fog_distances(log)['samples']), 4)
        for invalid in ('', log + log, log.replace('start=28', 'start=29'),
                        log.replace('distance=1024', 'distance=192'), log.replace('shape=1', 'shape=0', 1)):
            with self.assertRaises(ValueError):
                world_capture.parse_fog_distances(invalid)

    def test_fixture_draw_matrices_require_complete_finite_uniforms(self):
        def line(name, count):
            return f'GECKO_WORLD_DRAW_MATRIX name={name} columnMajor=' + ','.join(['1'] * count) + '\n'
        log = line('ModelViewMat', 16) + line('ProjMat', 16) + line('IViewRotMat', 9)
        self.assertEqual(len(world_capture.parse_draw_matrices(log)['columnMajor']['IViewRotMat']), 9)
        for invalid in ('', log + log, log.replace('name=ProjMat', 'name=ModelViewMat'),
                        log.replace('1,1,1,1,1,1,1,1,1\n', '1e999,1,1,1,1,1,1,1,1\n'),
                        line('ModelViewMat', 15) + line('ProjMat', 16) + line('IViewRotMat', 9)):
            with self.assertRaises(ValueError):
                world_capture.parse_draw_matrices(invalid)

    def test_real_status_request_and_response(self):
        with socket.socket() as listener:
            listener.bind(('127.0.0.1', 0))
            listener.listen(1)
            listener.settimeout(5)
            port = listener.getsockname()[1]
            def serve():
                with listener.accept()[0] as connection:
                    connection.settimeout(5)
                    data = connection.recv(1024)
                    if b'127.0.0.1' not in data:
                        return
                    payload = json.dumps({'version': {'name': 'fixture', 'protocol': 765}}).encode()
                    body = b'\x00' + network_probe.varint(len(payload)) + payload
                    connection.sendall(network_probe.varint(len(body)) + body)
            thread = threading.Thread(target=serve)
            thread.start()
            result = network_probe.status(port)
            thread.join(timeout=5)
            self.assertFalse(thread.is_alive())
            self.assertEqual(result['protocol'], 765)
            self.assertEqual(result['version'], 'fixture')
            self.assertEqual(len(result['responseSha256']), 64)

    def test_invalid_varints_and_ports(self):
        with self.assertRaises(ValueError):
            network_probe.varint(-1)
        with self.assertRaises(ValueError):
            network_probe.status(0)


class FixtureInventoryTest(unittest.TestCase):
    def test_rejects_wrong_fixture_duplicate_or_unbounded_dimensions(self):
        fixture = {'id': 'gecko_reference:fixture', 'width': 1, 'height': 2, 'kind': 'ENTITY'}
        other = {'id': 'geckolib:bat', 'width': .7, 'height': 1.3, 'kind': 'LIVING'}
        log = 'GECKO_WORLD_ENTITY_TYPES count=2'
        result = world_capture.validate_entity_definitions(json.dumps([fixture, other]).encode(), log)
        self.assertEqual(result['count'], 2)
        with self.assertRaises(ValueError):
            world_capture.validate_entity_definitions(json.dumps([fixture, fixture]).encode(), log)
        with self.assertRaises(ValueError):
            world_capture.validate_entity_definitions(json.dumps([fixture, {**other, 'width': 1e9}]).encode(), log)
        with self.assertRaises(ValueError):
            world_capture.validate_entity_definitions(json.dumps([{**fixture, 'height': 3}, other]).encode(), log)


class ReferenceCameraTest(unittest.TestCase):
    def test_rejects_wrong_pose_and_out_of_order_alignment(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            rendered = {'eye': {'x': 1, 'y': -58.38, 'z': 2}, 'projectionRowMajor': [1 if i % 5 == 0 else 0 for i in range(16)],
                        'width': 100, 'height': 100, 'tickDelta': .5, 'renderSequence': 1,
                        'fixturePose': {'entityId': 42, 'draw': 2, 'age': 1, 'entityYaw': 180, 'animationTick': 1.5, 'tickOffset': 1,
                                        'state': 'RUNNING', 'rootY': 0, 'armX': 0, 'armY': 0, 'armScaleX': 1}}
            pose = {'x': 1, 'y': -60, 'z': 2, 'yaw': 0, 'pitch': 12, 'eyeHeight': 1.62, 'fovDegrees': 70, 'renderCamera': rendered}
            (root/'minecraft-world-camera.json').write_text(json.dumps(pose))
            (root/'minecraft-world-aligned.png').write_bytes(b'fake')
            log = ('GECKO_WORLD_CLIENT_TRACKED\nGECKO_WORLD_REMOTE_ALIGNED uuid=12345678-1234-1234-1234-123456789abc\n'
                   'GECKO_WORLD_POSE id=42 draw=2 age=1 tickDelta=0.5 animationTick=1.5 tickOffset=1 state=RUNNING rootY=0 armX=0 armY=0 armScaleX=1 entityYaw=180\n'
                   'GECKO_WORLD_ALIGNED_FRAME tick=80 draws=2 frameDraws=1 renderSequence=1\n'
                   'GECKO_WORLD_REFERENCE_CAMERA_CAPTURED\nGECKO_WORLD_SERVER_REMOVE\nGECKO_WORLD_REMOTE_HIDDEN draws=7')
            with mock.patch.object(world_capture.capture, 'pixels', return_value=(100, 100, 4, [])):
                self.assertEqual(world_capture.validate_reference_camera(root, log, (100, 100))['pose'], pose)
                with self.assertRaisesRegex(ValueError, 'completed-frame camera'):
                    world_capture.validate_reference_camera(root, log.replace('frameDraws=1', 'frameDraws=0'), (100, 100))
                with self.assertRaisesRegex(ValueError, 'completed-frame camera'):
                    world_capture.validate_reference_camera(root, log.replace('renderSequence=1', 'renderSequence=2'), (100, 100))
                with self.assertRaisesRegex(ValueError, 'suppression'):
                    world_capture.validate_reference_camera(root, log.replace('draws=7', 'draws=0'), (100, 100))
                with self.assertRaisesRegex(ValueError, 'ordering'):
                    world_capture.validate_reference_camera(root, 'GECKO_WORLD_SERVER_REMOVE\n' + log.replace('GECKO_WORLD_SERVER_REMOVE', ''), (100, 100))
                (root/'minecraft-world-camera.json').write_text(json.dumps({**pose, 'renderCamera': {**rendered, 'projectionRowMajor': [1]}}))
                with self.assertRaisesRegex(ValueError, 'render camera'):
                    world_capture.validate_reference_camera(root, log, (100, 100))
                (root/'minecraft-world-camera.json').write_text(json.dumps({**pose, 'renderCamera': {**rendered, 'fixturePose': {**rendered['fixturePose'], 'draw': 3}}}))
                with self.assertRaisesRegex(ValueError, 'pose draw'):
                    world_capture.validate_reference_camera(root, log, (100, 100))
                (root/'minecraft-world-camera.json').write_text(json.dumps({**pose, 'renderCamera': {**rendered, 'fixturePose': {**rendered['fixturePose'], 'rootY': 1}}}))
                with self.assertRaisesRegex(ValueError, 'pose values'):
                    world_capture.validate_reference_camera(root, log, (100, 100))
                (root/'minecraft-world-camera.json').write_text(json.dumps({**pose, 'pitch': 45}))
                with self.assertRaisesRegex(ValueError, 'camera pose'):
                    world_capture.validate_reference_camera(root, log, (100, 100))


class WorldCaptureTest(unittest.TestCase):
    def test_lifecycle_requires_draw_and_no_draw_after_removal(self):
        matrix = ','.join(str(int(i % 5 == 0)) for i in range(16))
        poses = ''.join(f'GECKO_WORLD_POSE id=42 draw={i + 1} age={i * 2} tickDelta=0.5 animationTick={i * 2}.5 tickOffset=0 state=RUNNING rootY={i / 10} armX={i / 10} armY={i / 10} armScaleX={1 + i / 20}\nGECKO_WORLD_MATRIX id=42 draw={i + 1} age={i * 2} root={matrix} arm={matrix}\n' for i in range(11))
        log = ('GECKO_WORLD_CREATE_REQUESTED\nGECKO_WORLD_CREATE_STARTED\n'
               'GECKO_WORLD_SPAWN_PACKET id=42 uuid=12345678-1234-1234-1234-123456789abc rawType=250 bytes=64 sha256=' + 'a' * 64 + '\n' +
               'GECKO_WORLD_SERVER_SPAWN id=42 uuid=12345678-1234-1234-1234-123456789abc\n'
               'GECKO_WORLD_CLIENT_TRACKED id=42 uuid=12345678-1234-1234-1234-123456789abc tick=64\n'
               'GECKO_WORLD_SPAWN_REPEAT id=42 uuid=12345678-1234-1234-1234-123456789abc\n' + poses +
               'GECKO_WORLD_SERVER_REMOVE id=42 uuid=12345678-1234-1234-1234-123456789abc\n'
               'GECKO_WORLD_CLIENT_REMOVED id=42 uuid=12345678-1234-1234-1234-123456789abc draws=11 tick=125\n'
               'GECKO_WORLD_CAPTURE draws=11 removedDraws=11 ticks=135 dimension=minecraft:overworld\n')
        self.assertEqual(world_capture.validate_log(log)['draws'], 11)
        with self.assertRaisesRegex(ValueError, 'lifecycle differs'):
            world_capture.validate_log(log.replace('GECKO_WORLD_CAPTURE draws=11', 'GECKO_WORLD_CAPTURE draws=12'))
        with self.assertRaisesRegex(ValueError, 'exactly one'):
            world_capture.validate_log(log + 'GECKO_WORLD_SERVER_SPAWN id=2 uuid=abc-def\n')
        with self.assertRaisesRegex(ValueError, 'lifecycle differs'):
            world_capture.validate_log(log.replace('CLIENT_TRACKED id=42', 'CLIENT_TRACKED id=43'))
        with self.assertRaisesRegex(ValueError, 'lifecycle differs'):
            world_capture.validate_log(log.replace('SPAWN_PACKET id=42', 'SPAWN_PACKET id=43'))
        with self.assertRaisesRegex(ValueError, 'lifecycle differs'):
            world_capture.validate_log(log.replace('rawType=250', 'rawType=65536'))
        with self.assertRaisesRegex(ValueError, 'Invalid world entity UUID'):
            world_capture.validate_log(log.replace('12345678-1234-1234-1234-123456789abc', 'abc-def'))
        with self.assertRaisesRegex(ValueError, 'Repeated spawn packet'):
            world_capture.validate_log(log.replace('SPAWN_REPEAT id=42', 'SPAWN_REPEAT id=43'))
        with self.assertRaisesRegex(ValueError, 'Incomplete world animation pose trace'):
            world_capture.validate_log(log.replace(poses, ''))
        with self.assertRaisesRegex(ValueError, 'Invalid world animation pose sample'):
            world_capture.validate_log(log.replace('GECKO_WORLD_POSE id=42 draw=1 age=0', 'GECKO_WORLD_POSE id=43 draw=1 age=0'))
        with self.assertRaisesRegex(ValueError, 'Invalid world bone matrix sample'):
            world_capture.validate_log(log.replace('GECKO_WORLD_MATRIX id=42 draw=1 age=0', 'GECKO_WORLD_MATRIX id=43 draw=1 age=0'))
        missing = ''.join(line + '\n' for line in poses.splitlines() if ' draw=6 ' not in line)
        with self.assertRaisesRegex(ValueError, 'Invalid world bone matrix sample'):
            world_capture.validate_log(log.replace(poses, missing))
        with self.assertRaisesRegex(ValueError, 'pose ages do not advance'):
            world_capture.validate_log(log.replace('draw=6 age=10 tickDelta=0.5 animationTick=10.5', 'draw=6 age=10 tickDelta=0.5 animationTick=1.5'))
        static_poses = ''.join(f'GECKO_WORLD_POSE id=42 draw={i + 1} age={i * 2} tickDelta=0.5 animationTick={i * 2}.5 tickOffset=0 state=RUNNING rootY=0 armX=0 armY=0 armScaleX=1\nGECKO_WORLD_MATRIX id=42 draw={i + 1} age={i * 2} root={matrix} arm={matrix}\n' for i in range(11))
        with self.assertRaisesRegex(ValueError, 'pose channels did not advance'):
            world_capture.validate_log(log.replace(poses, static_poses))

    def test_visibility_requires_change_in_center_and_equal_dimensions(self):
        blank = [bytearray([10, 20, 30, 255] * 256) for _ in range(256)]
        changed = [row.copy() for row in blank]
        for y in range(100, 120):
            for x in range(100, 120):
                changed[y][x * 4:x * 4 + 3] = bytes((200, 0, 200))
        with mock.patch.object(world_capture.capture, 'pixels', side_effect=[(256, 256, 4, changed), (256, 256, 4, blank)]):
            self.assertEqual(world_capture.image_changes(Path('a'), Path('b'))['centerChangedPixels'], 400)
        dark = [row.copy() for row in blank]
        for y in range(100, 120):
            for x in range(100, 120):
                dark[y][x * 4:x * 4 + 3] = bytes((70, 15, 100))
        with mock.patch.object(world_capture.capture, 'pixels', side_effect=[(256, 256, 4, dark), (256, 256, 4, blank)]):
            self.assertEqual(world_capture.image_changes(Path('a'), Path('b'))['magentaMode'], 'dark')
        with mock.patch.object(world_capture.capture, 'pixels', side_effect=[(256, 256, 4, dark), (256, 256, 4, dark)]):
            with self.assertRaises(ValueError):
                world_capture.image_changes(Path('a'), Path('b'))
        with mock.patch.object(world_capture.capture, 'pixels', side_effect=[(256, 256, 4, blank), (256, 256, 4, blank)]):
            with self.assertRaisesRegex(ValueError, 'insufficient visible change'):
                world_capture.image_changes(Path('a'), Path('b'))
        unrelated = [row.copy() for row in blank]
        for y in range(100, 120):
            for x in range(100, 120):
                unrelated[y][x * 4:x * 4 + 3] = bytes((200, 200, 0))
        with mock.patch.object(world_capture.capture, 'pixels', side_effect=[(256, 256, 4, unrelated), (256, 256, 4, blank)]):
            with self.assertRaisesRegex(ValueError, 'magenta texture'):
                world_capture.image_changes(Path('a'), Path('b'))
        with mock.patch.object(world_capture.capture, 'pixels', side_effect=[(256, 256, 4, changed), (256, 256, 4, changed)]):
            with self.assertRaises(ValueError):
                world_capture.image_changes(Path('a'), Path('b'))


if __name__ == '__main__':
    unittest.main()
