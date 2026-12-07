import importlib.util
import random
from pathlib import Path
import struct
import tempfile
import unittest
from unittest import mock
import zlib
import clip_replay_report
import full_viewport_report
import wave_uv_report

spec = importlib.util.spec_from_file_location('capture', Path(__file__).with_name('capture.py'))
capture = importlib.util.module_from_spec(spec)
spec.loader.exec_module(capture)
depth_spec = importlib.util.spec_from_file_location('depth_experiment', Path(__file__).with_name('depth_experiment.py'))
depth_experiment = importlib.util.module_from_spec(depth_spec)
depth_spec.loader.exec_module(depth_experiment)


def png(path, foreground=None, shade=150, size=64):
    width, height = size, size
    rows = []
    for y in range(height):
        pixels = bytearray()
        for x in range(width):
            if foreground and foreground(x, y):
                pixels.extend((50 + x, 70 + y, shade, 255))
            else:
                pixels.extend((51, 51, 51, 255))
        rows.append(b'\x00' + pixels)
    def chunk(name, body):
        return struct.pack('>I', len(body)) + name + body + struct.pack('>I', zlib.crc32(name + body))
    data = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0)) +
            chunk(b'IDAT', zlib.compress(b''.join(rows))) + chunk(b'IEND', b''))
    path.write_bytes(data)


class CaptureValidationTest(unittest.TestCase):
    def test_capture_source_provenance_includes_split_implementation_when_present(self):
        legacy = {'captureSourceSha256': capture.digest(capture.ROOT / capture.CAPTURE_IMPLEMENTATION_SOURCES[0])}
        capture.validate_capture_source_hashes(legacy)
        current = {**legacy, 'captureImplementationSha256': capture.capture_implementation_digest()}
        capture.validate_capture_source_hashes(current)
        with self.assertRaisesRegex(ValueError, 'implementation differs'):
            capture.validate_capture_source_hashes({**current, 'captureImplementationSha256': '0' * 64})

    def test_game_wave_uv_trace_retains_uncovered_target_and_rejects_missing(self):
        digest = 'a' * 64
        log = 'GECKO_WAVE_UV_SHADER_SHA256 value=' + digest + '\n'
        log += ''.join(f'GECKO_WAVE_UV_VERTEX vertex={i} x=1 y=2 z=3 u=.25 v=.5\n' for i in range(4))
        log += ''.join(f'GECKO_WAVE_UV_CLIP vertex={i} x=0 y=0 z=0 w=1\n' for i in range(4))
        log += ''.join(f'GECKO_WAVE_UV_SAMPLE x={x} y=187 u=.25 v=.5 covered=1.0\n' for x in (94, 95, 96))
        self.assertTrue(capture.parse_game_wave_uv_log(log, digest)['samples'][95]['covered'])
        uncovered = capture.parse_game_wave_uv_log(log.replace('x=95 y=187 u=.25 v=.5 covered=1.0', 'x=95 y=187 u=0 v=0 covered=0.0'), digest)
        self.assertFalse(uncovered['samples'][95]['covered'])
        with self.assertRaisesRegex(ValueError, 'Missing or duplicate'):
            capture.parse_game_wave_uv_log(log, 'b' * 64)

    def test_gpu_uv_mapping_requires_coverage_and_nonzero_extent(self):
        uv = wave_uv_report.fixture_uv([.25, .125, 1, 1], [0, 0], [1, .5])
        self.assertEqual(uv, [.25, .25])
        with self.assertRaisesRegex(ValueError, 'uncovered'):
            wave_uv_report.fixture_uv([.25, .125, 0, 0], [0, 0], [1, .5])
        with self.assertRaisesRegex(ValueError, 'mapping'):
            wave_uv_report.fixture_uv([.25, .125, 1, 1], [0, 0], [0, .5])

    def test_wave_projected_edges_detect_opposite_sides(self):
        def clips(right):
            return [[x / 128 - 1, 1 - y / 128, 0, 1] for x, y in ((90, 180), (right, 180), (right, 195), (90, 195))]
        result = wave_uv_report.compare_projected_edges(clips(95.49), clips(95.51), 256, 256, 4)
        self.assertEqual(result['nearestEdge'], [1, 2])
        self.assertFalse(result['sameSide'])
        self.assertTrue(result['nearestGridModel']['sameEndpoints'])
        self.assertAlmostEqual(abs(result['gameSignedDistancePixels']), .01)
        with self.assertRaisesRegex(ValueError, 'clip vertex'):
            wave_uv_report.compare_projected_edges([[0, 0, 0, 0]] * 4, clips(95.51), 256, 256)
        with self.assertRaisesRegex(ValueError, 'subpixel precision'):
            wave_uv_report.compare_projected_edges(clips(95.49), clips(95.51), 256, 256, -1)

    def test_wave_coverage_replay_reports_differences_and_rejects_bad_controls(self):
        raster = {'subpixelBits': 4, 'sampleBuffers': 0, 'samples': 0, 'multisample': True,
                  'scissor': False, 'viewport': [0, 0, 1708, 960]}
        replay = {'negativeControlPassed': True, 'pixels': [94, 95, 96], 'raster': raster,
                  'gameCoverage': [True, False, False], 'nativeCoverage': [True, True, False]}
        game = {str(x): {'covered': covered} for x, covered in zip((94, 95, 96), (True, False, False))}
        native = [{'x': x, 'native': [0, 0, 0, int(covered)]}
                  for x, covered in zip((94, 95, 96), (True, True, False))]
        result = wave_uv_report.compare_replayed_coverage(replay, game, native)
        self.assertTrue(result['gameReplayMatches'])
        self.assertTrue(result['nativeReplayMatches'])
        replay['nativeCoverage'] = [True, False, False]
        self.assertFalse(wave_uv_report.compare_replayed_coverage(replay, game, native)['nativeReplayMatches'])
        replay['negativeControlPassed'] = False
        with self.assertRaisesRegex(ValueError, 'controls'):
            wave_uv_report.compare_replayed_coverage(replay, game, native)
        replay['negativeControlPassed'] = True
        replay['gameCoverage'] = [1, False, False]
        with self.assertRaisesRegex(ValueError, 'samples'):
            wave_uv_report.compare_replayed_coverage(replay, game, native)

    def test_uv_boundary_diagnostic_requires_matching_neighbor_color(self):
        texture = (2, 1, 4, [bytes.fromhex('3030ffff' 'ffcc00ff')])
        hit = {'quad': 1, 'triangle': [0, 1, 2], 'texel': '3030ffff',
               'texelCoordinate': [0, 0], 'uv': [.49999, .5]}
        with mock.patch.object(full_viewport_report.capture, 'pixels', return_value=texture):
            result = full_viewport_report.nearest_color_boundary([hit], Path('texture'), 'ffcc00', '3030ff')
            self.assertEqual(result['axis'], 'u')
            self.assertEqual(result['neighborTexel'], [1, 0])
            self.assertAlmostEqual(result['distanceTexels'], .00002)
            self.assertIsNone(full_viewport_report.nearest_color_boundary([hit], Path('texture'), 'ff0000', '3030ff'))

    def test_clip_replay_rejects_bad_depth_bits_and_missing_cases(self):
        raster = {'subpixelBits': 4, 'sampleBuffers': 0, 'samples': 0, 'multisample': True, 'scissor': False, 'viewport': [0, 0, 256, 256]}
        sample = {'rgba': 'ff0000ff', 'depth': .5, 'depthBits': 1056964608}
        rows = {name: dict(sample) for name in clip_replay_report.CASES}
        rows['raster'] = raster
        self.assertEqual(clip_replay_report.validate_samples(rows), rows)
        rows['quad7']['depthBits'] += 1
        with self.assertRaisesRegex(ValueError, 'sample'):
            clip_replay_report.validate_samples(rows)
        del rows['quad9']
        with self.assertRaisesRegex(ValueError, 'inventory'):
            clip_replay_report.validate_samples(rows)

    def test_shared_edge_diagnostic_and_one_pixel_control(self):
        a = [-0.0040802956, 0.15659994, -0.008213552, 1.0]
        b = [-0.03511536, 0.10775691, -0.0078499, 1.0]
        vertices = [{'referenceQuad': q, 'gameEmissionVertex': i, 'gameGpuClip': v}
                    for q, i, v in [(7, 1, a), (9, 0, a), (7, 2, b), (9, 3, b)]]
        result = capture.shared_edge_diagnostic({'vertices': vertices}, 1708, 960)
        self.assertLess(abs(result['signedDistancePixels']), .001)
        self.assertGreater(abs(result['shiftedOnePixelDistance']), .5)
        vertices[-1] = {**vertices[-1], 'gameGpuClip': [0, 0, 0, 1]}
        with self.assertRaisesRegex(ValueError, 'do not share'):
            capture.shared_edge_diagnostic({'vertices': vertices}, 1708, 960)

    def test_edge_comparison_maps_native_crop_coordinates(self):
        a = [-0.0040802956, 0.15659994, -0.008213552, 1.0]
        b = [-0.03511536, 0.10775691, -0.0078499, 1.0]
        vertices = [{'referenceQuad': q, 'gameEmissionVertex': i, 'referenceVertex': i, 'gameGpuClip': v}
                    for q, i, v in [(7, 1, a), (9, 0, a), (7, 2, b), (9, 3, b)]]
        def crop_clip(clip):
            x = (clip[0] + 1) * 854 - 726
            y = (1 - clip[1]) * 480 - 352
            return [x / 128 - 1, 1 - y / 128, 0, 1]
        probes = [{'referenceQuad': 7, 'referenceVertex': i, 'nativeClip': crop_clip(clip)} for i, clip in ((1, a), (2, b))]
        raster = {'subpixelBits': 4, 'sampleBuffers': 0, 'samples': 0, 'multisample': True, 'scissor': False, 'viewport': [0, 0, 256, 256]}
        result = depth_experiment.compare_edge_positions({'vertices': vertices}, {'vertexProbes': probes}, 1708, 960, raster, raster)
        self.assertAlmostEqual(result['game']['signedDistancePixels'], result['nativeSignedDistancePixels'], places=9)
        self.assertTrue(result['sameSide'])
        self.assertAlmostEqual(result['signedDistanceDifferencePixels'], 0, places=9)
        self.assertTrue(result['nearestGridModel']['sameEndpoints'])
        for probe in probes:
            probe['nativeClip'][0] += 1 / 128
        shifted = depth_experiment.compare_edge_positions({'vertices': vertices}, {'vertexProbes': probes}, 1708, 960, raster, raster)
        self.assertGreater(abs(shifted['nativeSignedDistancePixels'] - result['nativeSignedDistancePixels']), .5)
        self.assertFalse(shifted['nearestGridModel']['sameEndpoints'])

    def test_eyes_controls_require_disable_reenable_and_closure(self):
        with tempfile.TemporaryDirectory() as temp:
            paths = {name: Path(temp) / f'{name}.png' for name in ('feature', 'reenabled', 'disabled', 'closed')}
            for name in ('feature', 'reenabled'):
                png(paths[name], lambda x, y: 10 <= x < 60 and 10 <= y < 60, size=256)
            for name in ('disabled', 'closed'):
                png(paths[name], size=256)
            views = {name: {'path': path} for name, path in paths.items()}
            capture.verify_eyes_layer_controls(views)
            png(paths['disabled'], lambda x, y: 10 <= x < 60 and 10 <= y < 60, size=256)
            with self.assertRaisesRegex(ValueError, 'disabled control is not blank'):
                capture.verify_eyes_layer_controls(views)
            png(paths['disabled'], size=256)
            png(paths['closed'], lambda x, y: 10 <= x < 60 and 10 <= y < 60, size=256)
            with self.assertRaisesRegex(ValueError, 'closed control is not blank'):
                capture.verify_eyes_layer_controls(views)
            png(paths['closed'], size=256)
            png(paths['reenabled'], size=256)
            with self.assertRaisesRegex(ValueError, 're-enabling'):
                capture.verify_eyes_layer_controls(views)

    def test_three_color_eyes_fixture_uses_its_explicit_palette_limit(self):
        background = bytes((51, 51, 51, 255))
        colors = (bytes((255, 255, 83, 255)), bytes((83, 255, 255, 255)), bytes((255, 83, 243, 255)))
        rows = [b''.join(colors[x % 3] if 8 <= x < 56 and 8 <= y < 56 else background for x in range(64)) for y in range(64)]
        with mock.patch.object(capture, 'pixels', return_value=(64, 64, 4, rows)):
            with self.assertRaisesRegex(ValueError, 'multicolor'):
                capture.validate(Path('unused.png'))
            self.assertEqual(capture.validate(Path('unused.png'), minimum_colors=3)['colorsAtLeast'], 3)

    def test_png_decoder_reconstructs_all_filters_for_rgb_and_rgba(self):
        generator = random.Random(3721)
        with tempfile.TemporaryDirectory() as directory:
            for channels, color in ((3, 2), (4, 6)):
                width, height = 17, 15
                rows = [bytes(generator.randrange(256) for _ in range(width * channels)) for _ in range(height)]
                filtered = []
                previous = bytes(width * channels)
                for y, row in enumerate(rows):
                    mode = y % 5
                    encoded = bytearray()
                    for i, value in enumerate(row):
                        left = row[i - channels] if i >= channels else 0
                        up = previous[i]
                        upper_left = previous[i - channels] if i >= channels else 0
                        if mode == 0: predictor = 0
                        elif mode == 1: predictor = left
                        elif mode == 2: predictor = up
                        elif mode == 3: predictor = (left + up) // 2
                        else:
                            p = left + up - upper_left
                            a, b, c = abs(p-left), abs(p-up), abs(p-upper_left)
                            predictor = left if a <= b and a <= c else up if b <= c else upper_left
                        encoded.append((value - predictor) & 255)
                    filtered.append(bytes([mode]) + encoded)
                    previous = row
                path = Path(directory) / f'{channels}.png'
                header = struct.pack('>IIBBBBB', width, height, 8, color, 0, 0, 0)
                path.write_bytes(b'\x89PNG\r\n\x1a\n' + capture.png_chunk(b'IHDR', header) +
                                 capture.png_chunk(b'IDAT', zlib.compress(b''.join(filtered))) + capture.png_chunk(b'IEND', b''))
                actual_width, actual_height, actual_channels, actual_rows = capture.pixels(path)
                self.assertEqual((actual_width, actual_height, actual_channels), (width, height, channels))
                self.assertEqual([bytes(row) for row in actual_rows], rows)

    def test_valid_blank_clipped_and_corrupted(self):
        with tempfile.TemporaryDirectory() as directory:
            p = Path(directory) / 'capture.png'
            png(p, lambda x, y: 10 <= x < 40 and 10 <= y < 40)
            stats = capture.validate(p)
            self.assertEqual(stats['foregroundPixels'], 900)
            self.assertEqual(stats['bounds'], [10, 10, 39, 39])
            png(p)
            with self.assertRaisesRegex(ValueError, 'no recognizable'):
                capture.validate(p)
            png(p, lambda x, y: x < 30 and 10 <= y < 40)
            with self.assertRaisesRegex(ValueError, 'clipped'):
                capture.validate(p)
            data = bytearray(p.read_bytes())
            data[40] ^= 1
            p.write_bytes(data)
            with self.assertRaises(ValueError):
                capture.validate(p)

    def test_mirror_comparison_rejects_identical_or_changed_silhouette(self):
        with tempfile.TemporaryDirectory() as directory:
            a, b = Path(directory) / 'a.png', Path(directory) / 'b.png'
            rectangle = lambda x, y: 10 <= x < 40 and 10 <= y < 40
            png(a, rectangle)
            png(b, rectangle, shade=151)
            self.assertEqual(capture.compare_images(a, b), {'differentPixels': 900, 'silhouetteDifferentPixels': 0})
            png(b, rectangle)
            self.assertEqual(capture.image_difference(a, b), {'differentPixels': 0, 'silhouetteDifferentPixels': 0})
            with self.assertRaisesRegex(ValueError, 'did not change'):
                capture.compare_images(a, b)
            png(b, lambda x, y: 9 <= x < 40 and 10 <= y < 40)
            with self.assertRaisesRegex(ValueError, 'silhouette'):
                capture.compare_images(a, b)

    def test_experimental_depth_shader_cannot_be_mislabeled_native_capture(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)
            (path / 'manifest.json').write_text('{"schema":1,"experimentalGameDepth":{"guiScale":4}}')
            with self.assertRaisesRegex(ValueError, 'not a production native capture'):
                capture.read_native_view(path)

    def test_distinct_texture_layer_requires_callbacks_and_three_alpha_levels(self):
        log = 'GECKO_TEXTURE_LAYER frame=360 before=1 bones=2 after=1\nGECKO_TEXTURE_LAYER frame=361 before=1 bones=2 after=1'
        self.assertEqual(capture.parse_texture_layer_log(log)['frames'], [360, 361])
        with self.assertRaisesRegex(ValueError, 'callback trace'):
            capture.parse_texture_layer_log(log.replace('frame=361 before=1', 'frame=361 before=0'))
        counts = capture.layer_texture_inventory()
        self.assertEqual(sum(counts.values()), 256)
        self.assertTrue(all(counts.values()))

    def test_eyes_layer_requires_callbacks_on_both_frames(self):
        log = 'GECKO_EYES_LAYER frame=362 before=1 bones=2 after=1\nGECKO_EYES_LAYER frame=363 before=1 bones=2 after=1'
        self.assertEqual(capture.parse_eyes_layer_log(log)['frames'], [362, 363])
        with self.assertRaisesRegex(ValueError, 'callback trace'):
            capture.parse_eyes_layer_log(log.replace('frame=363 before=1', 'frame=363 before=0'))

    def test_layer_order_trace_requires_both_registered_orders_and_repeats(self):
        lines = ['GECKO_LAYER_ORDER frame=356 callbacks=GR', 'GECKO_LAYER_ORDER frame=357 callbacks=GR',
                 'GECKO_LAYER_ORDER frame=358 callbacks=RG', 'GECKO_LAYER_ORDER frame=359 callbacks=RG']
        self.assertEqual(capture.parse_layer_order_log('\n'.join(lines))['green-red'], [356, 357])
        with self.assertRaisesRegex(ValueError, 'registered order'):
            capture.parse_layer_order_log('\n'.join(lines).replace('frame=358 callbacks=RG', 'frame=358 callbacks=GR'))
        with self.assertRaisesRegex(ValueError, 'registered order'):
            capture.parse_layer_order_log('\n'.join(lines[:-1]))

    def test_layer_trace_requires_every_callback_on_every_frame(self):
        log = '\n'.join(f'GECKO_LAYER_API frame={frame} before=1 bones=2 after=1 tinted={str(352 <= frame < 354).lower()} translucent={str(frame >= 354).lower()}' for frame in range(348, 356))
        self.assertEqual(capture.parse_live_layer_log(log)['perBone'], 2)
        with self.assertRaisesRegex(ValueError, 'expected layer callbacks'):
            capture.parse_live_layer_log(log.replace('frame=350 before=1 bones=2', 'frame=350 before=1 bones=1'))
        with self.assertRaisesRegex(ValueError, 'expected layer callbacks'):
            capture.parse_live_layer_log('\n'.join(log.splitlines()[:-1]))

    def test_trigger_api_trace_requires_complete_paired_lifecycle(self):
        expected = [
            (332, 11.0, 'false', 'RUNNING', 'animation.fixture.wave'),
            (334, 12.0, 'true', 'TRANSITIONING', 'animation.fixture.trigger'),
            (336, 17.0, 'true', 'RUNNING', 'animation.fixture.trigger'),
            (338, 22.0, 'true', 'RUNNING', 'animation.fixture.trigger'),
            (340, 32.0, 'true', 'RUNNING', 'animation.fixture.trigger'),
            (342, 37.0, 'false', 'STOPPED', 'animation.fixture.trigger'),
            (344, 38.0, 'false', 'TRANSITIONING', 'animation.fixture.wave'),
            (346, 39.0, 'false', 'RUNNING', 'animation.fixture.wave'),
        ]
        lines = ['GECKO_TRIGGER_ACCEPTED value=true']
        for frame, tick, triggered, state, clip in expected:
            for offset in (0, 1):
                lines.append(f'GECKO_TRIGGER_API frame={frame + offset} tick={tick} triggered={triggered} state={state} clip={clip}')
        trace = '\n'.join(lines)
        self.assertEqual(capture.parse_trigger_api_log(trace)['finish']['state'], 'STOPPED')
        with self.assertRaisesRegex(ValueError, 'Unexpected GeckoLib trigger API state'):
            capture.parse_trigger_api_log(trace.replace('frame=343 tick=37.0 triggered=false', 'frame=343 tick=37.0 triggered=true'))
        with self.assertRaisesRegex(ValueError, 'Incomplete or duplicate'):
            capture.parse_trigger_api_log('\n'.join(lines[:-1]))
        with self.assertRaisesRegex(ValueError, 'did not accept'):
            capture.parse_trigger_api_log(trace.replace('value=true', 'value=false', 1))

    def test_borrowed_ladder_camera_cannot_be_mislabeled_native_capture(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)
            (path / 'manifest.json').write_text('{"schema":1,"experimentalLadderCamera":"borrowed"}')
            with self.assertRaisesRegex(ValueError, 'not a production native capture'):
                capture.read_native_view(path)

    def test_full_viewport_cannot_be_mislabeled_native_capture(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)
            (path / 'manifest.json').write_text('{"schema":1,"experimentalFullViewport":{}}')
            with self.assertRaisesRegex(ValueError, 'not a production native capture'):
                capture.read_native_view(path)
            (path / 'manifest.json').write_text('{"schema":1,"experimentalWaveUvProbe":true}')
            with self.assertRaisesRegex(ValueError, 'not a production native capture'):
                capture.read_native_view(path)

    def test_full_viewport_control_requires_matching_state_and_sources(self):
        source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko'
        viewport = {'width': 1708, 'height': 960, 'cropSize': 256, 'sourceSha256': capture.digest(source / 'GeckoViewportControl.kt')}
        raster = {'subpixelBits': 4, 'sampleBuffers': 0, 'samples': 0, 'multisample': True, 'scissor': False, 'viewport': [0, 0, 1708, 960]}
        manifest = {'experimentalFullViewport': viewport, 'captureSourceSha256': capture.digest(source / 'GeckoCandidateRenderTest.kt'),
                    'rasterProbeSourceSha256': capture.digest(source / 'GeckoRasterStateProbe.kt'), 'quadIsolationRasterState': raster,
                    'quadIsolationDepthBits': 32, 'quadIsolationDepthComponentType': 5126, 'quadIsolationDepthFunction': 515,
                    'inputs': {name: capture.digest(capture.EXPLICIT / name) for name in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png')}}
        self.assertEqual(full_viewport_report.validate_viewport(manifest, 1708, 960, False), viewport)
        with self.assertRaisesRegex(ValueError, 'configuration'):
            full_viewport_report.validate_viewport(manifest, 1708, 960, True)
        with self.assertRaisesRegex(ValueError, 'framebuffer state'):
            full_viewport_report.validate_viewport({**manifest, 'quadIsolationDepthFunction': 513}, 1708, 960, False)

    def test_depth_perturbation_control_requires_matching_setup(self):
        common = {'guiScale': 4, 'guiModelScale': 38, 'scope': 'test', 'vertexProbeSourceSha256': 'a'}
        biased = dict(common, guiUlpBias=-1)
        control = dict(common, guiUlpBias=0)
        depth_experiment.validate_control_pair(biased, control)
        with self.assertRaisesRegex(ValueError, 'expected -1 ULP'):
            depth_experiment.validate_control_pair(control, control)
        with self.assertRaisesRegex(ValueError, 'guiScale'):
            depth_experiment.validate_control_pair(biased, dict(control, guiScale=3))

    def test_depth_experiment_requires_explicit_nonproduction_state(self):
        source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateRenderTest.kt'
        names = ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png')
        probe_source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoVertexPrecisionProbe.kt'
        raster_source = capture.ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoRasterStateProbe.kt'
        experiment = {'guiScale': 4, 'vertexProbeSourceSha256': capture.digest(probe_source),
                      'vertexProbes': [{'referenceQuad': q, 'referenceVertex': v, 'worldZGuiZClipZW': [0, 1, 2, 3], 'nativeClip': [0, 0, 0, 1]}
                                       for q in (7, 9) for v in range(4)]}
        manifest = {'schema': 1, 'experimentalGameDepth': experiment,
                    'rasterProbeSourceSha256': capture.digest(raster_source),
                    'quadIsolationRasterState': {'subpixelBits': 8, 'sampleBuffers': 0, 'samples': 0, 'multisample': True, 'scissor': False, 'viewport': [0, 0, 256, 256]},
                    'quadIsolationDepthBits': 32, 'quadIsolationDepthComponentType': 5126,
                    'quadIsolationDepthFunction': 515, 'captureSourceSha256': capture.digest(source),
                    'inputs': {name: capture.digest(capture.EXPLICIT / name) for name in names}}
        self.assertEqual(depth_experiment.validate_native(manifest), experiment)
        for key, invalid in [('experimentalGameDepth', None), ('quadIsolationDepthFunction', 513),
                             ('captureSourceSha256', 'bad')]:
            changed = dict(manifest, **{key: invalid})
            with self.assertRaises(ValueError):
                depth_experiment.validate_native(changed)

    def test_gui_vertex_comparison_detects_float_ulp_and_projection_mismatch(self):
        projection = [0.0] * 16
        projection[10], projection[14] = -0.0001, -1.1
        model_view = [0.0] * 16
        model_view[14] = -11000
        one_ulp_above = struct.unpack('>f', struct.pack('>I', struct.unpack('>I', struct.pack('>f', 100.0))[0] + 1))[0]
        vertices = [{'referenceQuad': q, 'referenceVertex': v, 'guiPosition': [0, 0, 100.0], 'uv': [v / 4, 0], 'gameGpuClip': [0, 0, 0, 1]}
                    for q in (7, 9) for v in range(4)]
        probes = [{'referenceQuad': q, 'referenceVertex': v, 'worldZGuiZClipZW': [0, one_ulp_above, 0, 1]}
                  for q in (7, 9) for v in range(4)]
        game = {'guiScale': 4, 'guiModelScale': 38, 'projection': projection, 'modelView': model_view, 'vertices': vertices}
        experiment = {'guiScale': 4, 'guiModelScale': 38, 'vertexProbes': probes}
        self.assertTrue(all(row['guiZFloatUlpDelta'] == 1 and row['clipZFloatUlpDistance'] == 0 for row in depth_experiment.compare_vertex_observations(game, experiment)))
        with self.assertRaisesRegex(ValueError, 'scales differ'):
            depth_experiment.compare_vertex_observations(game, dict(experiment, guiScale=3))
        with self.assertRaisesRegex(ValueError, 'incomplete'):
            depth_experiment.compare_vertex_observations(dict(game, vertices=vertices[:-1]), experiment)

    def test_game_vertex_log_requires_one_to_one_reference_mapping(self):
        rows = [[0, 0, 0, i % 4 / 4, i % 4 / 8, 0, 0, 1] for i in range(48)]
        matrix = '[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]'
        log = f'GECKO_PROJECTION guiScale=4.0 scale=38.0 projection={matrix} modelView={matrix}\n'
        for quad in (7, 9):
            for vertex in range(4):
                log += f'GECKO_VERTEX quad={quad} vertex={vertex} x=1 y=2 z=3 u={vertex / 4} v={vertex / 8}\n'
        log += 'GECKO_GPU_SHADER_SHA256 value=' + 'a' * 64 + '\n'
        for quad in (7, 9):
            for vertex in range(4):
                log += f'GECKO_GPU_CLIP quad={quad} vertex={vertex} x=0 y=0 z=-0.1 w=1\n'
        result = capture.parse_game_vertex_log(log, rows)
        self.assertEqual(len(result['vertices']), 8)
        self.assertEqual(result['vertices'][0]['gameGpuClip'], [0.0, 0.0, -0.1, 1.0])
        self.assertEqual(result['vertices'][7]['referenceVertex'], 3)
        with self.assertRaisesRegex(ValueError, 'missing or duplicate'):
            capture.parse_game_vertex_log(log + log, rows)
        rows[7 * 4 + 1][3:5] = rows[7 * 4][3:5]
        with self.assertRaisesRegex(ValueError, 'one reference vertex'):
            capture.parse_game_vertex_log(log, rows)

    def test_depth_log_requires_complete_controls_and_matching_float_bits(self):
        state = 'GECKO_DEPTH_STATE func=515 framebuffer=1 bits=32 type=5126\n'
        state += 'GECKO_RASTER_STATE subpixel=8 sampleBuffers=0 samples=0 multisample=true scissor=false viewport=0,0,1708,960\n'
        filters = ''.join(f'GECKO_QUAD_FILTER mode={mode} seen=48 emitted={count}\n' for mode, count in
                          [(0, 4), (1, 4), (2, 8), (3, 40), (4, 8), (2, 8), (2, 8)])
        bits = struct.unpack('>i', struct.pack('>f', 0.5))[0]
        samples = ''.join(f'GECKO_DEPTH_SAMPLE frame={frame} value=0.5 bits={bits}\n' for frame in range(227, 238))
        parsed = capture.parse_game_depth_log(state + filters + samples)
        self.assertEqual(parsed['function'], 515)
        self.assertEqual(parsed['raster']['viewport'], [0, 0, 1708, 960])
        self.assertEqual(parsed['raster']['subpixelBits'], 8)
        self.assertEqual(parsed['samples'][227]['floatBits'], bits)
        with self.assertRaises(ValueError):
            capture.parse_game_depth_log(state + filters + samples + samples)
        with self.assertRaisesRegex(ValueError, 'raster state'):
            capture.parse_game_depth_log(state.replace('1708,960', '0,960') + filters + samples)
        with self.assertRaises(ValueError):
            capture.parse_game_depth_log(state + filters + samples.replace(f'bits={bits}', 'bits=1', 1))
        with self.assertRaises(ValueError):
            capture.parse_game_depth_log(state + filters.replace('emitted=8', 'emitted=4', 1) + samples)

    def test_projected_quad_trace_and_offscreen_point(self):
        with tempfile.TemporaryDirectory() as directory:
            texture = Path(directory) / 'texture.png'
            png(texture)
            rows = [[-1, -1, 0.25, 0, 1, 0, 0, 1],
                    [1, -1, 0.25, 1, 1, 0, 0, 1],
                    [1, 1, 0.25, 1, 0, 0, 0, 1],
                    [-1, 1, 0.25, 0, 0, 0, 0, 1]]
            hits = capture.trace_projected_quads(rows, [0, 0, 0], 0.5, 100, 90, texture)
            self.assertEqual(len(hits), 1)
            self.assertEqual(hits[0]['quad'], 0)
            self.assertAlmostEqual(sum(hits[0]['barycentric']), 1.0)
            self.assertAlmostEqual(hits[0]['modelDepth'], 0.25)
            self.assertEqual(capture.trace_projected_quads(rows, [0, 0, 0], 0.5, 5, 5, texture), [])

    def test_clip_failure_list_retains_exact_mismatch(self):
        exact = {'gameOnlyForeground': 0, 'nativeOnlyForeground': 0, 'overlapDifferentRgb': 0}
        mismatch = dict(exact, overlapDifferentRgb=1)
        self.assertEqual(capture.clip_failures({'0': {'comparison': exact}, '025': {'comparison': mismatch}}), ['025'])
        self.assertEqual(capture.clip_failures({'0': {'comparison': exact}}), [])

    def test_scoped_gate_rejects_any_foreground_difference_and_inert_control(self):
        exact = {'gameOnlyForeground': 0, 'nativeOnlyForeground': 0, 'overlapDifferentRgb': 0}
        shifted = {'gameOnlyForeground': 1, 'nativeOnlyForeground': 1, 'overlapDifferentRgb': 0}
        capture.require_scoped_unshaded_parity(exact, shifted)
        for key in exact:
            changed = dict(exact, **{key: 1})
            with self.assertRaisesRegex(ValueError, 'differ'):
                capture.require_scoped_unshaded_parity(changed, shifted)
        with self.assertRaisesRegex(ValueError, 'negative control'):
            capture.require_scoped_unshaded_parity(exact, exact)

    def test_crop_and_renderer_comparison(self):
        with tempfile.TemporaryDirectory() as directory:
            a, b, crop = (Path(directory) / n for n in ('a.png', 'b.png', 'crop.png'))
            png(a, lambda x, y: 16 <= x < 32 and 16 <= y < 32)
            png(b, lambda x, y: 17 <= x < 33 and 16 <= y < 32)
            capture.crop_center(a, crop, size=32)
            width, height, channels, rows = capture.pixels(crop)
            self.assertEqual((width, height, channels), (32, 32, 4))
            self.assertEqual(bytes(rows[0][:4]), bytes([66, 86, 150, 255]))
            stats = capture.compare_renderers(a, b)
            self.assertEqual(stats['foregroundIntersection'], 240)
            self.assertEqual(stats['foregroundUnion'], 272)
            self.assertEqual(stats['gameOnlyForeground'], 16)
            self.assertEqual(stats['nativeOnlyForeground'], 16)


if __name__ == '__main__':
    unittest.main()
