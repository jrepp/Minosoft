# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.

import hashlib
import json
import runpy
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

MODULE = runpy.run_path(str(Path(__file__).resolve().parents[1] / "gecko-acceptance.py"), run_name="gecko_test")
FRESHNESS = runpy.run_path(str(Path(__file__).resolve().parents[1] / "gecko-verify-report.py"), run_name="gecko_freshness_test")


class GeckoAcceptanceReportTest(unittest.TestCase):
    def test_candidate_reference_lane_fails_closed_when_client_capture_fails(self):
        from types import SimpleNamespace
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            with patch.object(MODULE['subprocess'], 'run', return_value=SimpleNamespace(returncode=2)):
                lane, details = MODULE['minecraft_candidate_lane'](output, {'geckoReferenceJar': output/'ref.jar'}, output, output/'java')
            self.assertEqual((lane['status'], lane['failures'], details['reportAvailable']), ('failed', 1, False))
            self.assertIn('capture failed', lane['failureDetails'][0]['message'])

    def test_facing_lane_accepts_complete_verified_report_and_rejects_failure(self):
        from types import SimpleNamespace
        run_lane = MODULE['entity_facing_lane']
        script = MODULE['ROOT'] / 'acceptance/geckolib-reference-client/entity_facing_ladder.py'
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            runs = [root / str(yaw) for yaw in (0, 90, 180, 270)]
            for run in runs: run.mkdir()
            def completed(command, **kwargs):
                review = Path(command[command.index('--output') + 1]); review.mkdir()
                (review / 'index.html').write_text('review')
                (review / 'entity-facing-ladder.json').write_text(json.dumps({
                    'status': 'passed', 'verifierSha256': hashlib.sha256(script.read_bytes()).hexdigest(),
                    'views': [{'yawDegrees': yaw} for yaw in (0, 90, 180, 270)]}))
                return SimpleNamespace(returncode=0)
            passed = root / 'passed'; passed.mkdir()
            with patch.object(MODULE['subprocess'], 'run', side_effect=completed):
                lane, result = run_lane(passed, runs)
            self.assertEqual((lane['status'], lane['tests'], result['reportAvailable']), ('passed', 4, True))
            failed = root / 'failed'; failed.mkdir()
            with patch.object(MODULE['subprocess'], 'run', return_value=SimpleNamespace(returncode=2)):
                lane, result = run_lane(failed, runs)
            self.assertEqual((lane['status'], result['reportAvailable']), ('failed', False))
            invalid = root / 'invalid'; invalid.mkdir()
            def malformed(command, **kwargs):
                review = Path(command[command.index('--output') + 1]); review.mkdir()
                (review / 'index.html').write_text('review')
                (review / 'entity-facing-ladder.json').write_text(json.dumps({
                    'status': 'passed', 'verifierSha256': hashlib.sha256(script.read_bytes()).hexdigest(),
                    'views': [None]}))
                return SimpleNamespace(returncode=0)
            with patch.object(MODULE['subprocess'], 'run', side_effect=malformed):
                lane, result = run_lane(invalid, runs)
            self.assertEqual((lane['status'], result['reportAvailable']), ('failed', False))

    def test_world_loopback_configuration_requires_the_recorded_default_yaw(self):
        validate = MODULE['validate_world_loopback_configuration']
        config = {'port': 25565, 'offline': False, 'holdTicks': 60, 'postRemovalTicks': 10,
                  'blockHoldTicks': 20, 'blockBarrier': False, 'alignRemote': False,
                  'renderDistance': None, 'fixedTime': None, 'fixedWeather': 'clear',
                  'spawnTick': 60, 'entityYaw': 180}
        validate(config, 25565)
        for changed in ({**config, 'entityYaw': 90}, {key: value for key, value in config.items() if key != 'entityYaw'}):
            with self.assertRaisesRegex(ValueError, 'loopback fixture configuration'):
                validate(changed, 25565)

    def test_naturalist_entity_stream_requires_passes_and_visible_layer(self):
        import struct, zlib
        def chunk(kind, value): return struct.pack('>I', len(value))+kind+value+struct.pack('>I', zlib.crc32(kind+value))
        def png(color):
            background = b'\0'+bytes([0,0,0,255])*256
            foreground = b'\0'+bytes(color)*20+bytes([0,0,0,255])*236
            return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',256,256,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(background+foreground+background*254))+chunk(b'IEND',b'')
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            images = {}
            for state, color in [('lit', [255,0,0,255]), ('unlit', [0,255,0,255])]:
                name = f'naturalist-entity-stream-{state}.png'; (root/name).write_bytes(png(color))
                images[name] = hashlib.sha256((root/name).read_bytes()).hexdigest()
            counts = {'lit': {'opaqueDraws': 1, 'totalDraws': 2, 'fallbacks': 0}, 'unlit': {'opaqueDraws': 2, 'totalDraws': 2, 'fallbacks': 0}}
            manifest = root/'manifest.json'; manifest.write_text(json.dumps({'images': images, 'naturalistEntityStream': counts}))
            self.assertEqual(MODULE['verify_naturalist_entity_stream'](root)['differentPixels'], 20)
            counts['lit']['fallbacks'] = 1; manifest.write_text(json.dumps({'images': images, 'naturalistEntityStream': counts}))
            with self.assertRaises(ValueError): MODULE['verify_naturalist_entity_stream'](root)
            counts['lit']['fallbacks'] = 0; manifest.write_text(json.dumps({'images': images, 'naturalistEntityStream': counts}))
            (root/'naturalist-entity-stream-lit.png').write_bytes(png([0,0,0,255]))
            with self.assertRaises(ValueError): MODULE['verify_naturalist_entity_stream'](root)

    def test_normal_stream_gate_requires_every_history_and_finite_error(self):
        gate = MODULE['scale_normal_stream_lane']
        def report():
            return {'gpu': {'packedLight': {'faces': 816, 'nativeStreamShaderFaces': 816,
                'nativeStreamComparison': {'tolerance': .00001, 'histories': {
                    name: {'faces': count, 'maxDifference': 0.0} for name, count in
                    [('positive scale', 540), ('zero scale', 144), ('reflected scale', 132)]}}}}}
        self.assertEqual(gate(report())['tests'], 816)
        for name, value in [('zero scale', {'faces': 143, 'maxDifference': 0.0}),
                            ('reflected scale', {'faces': 132, 'maxDifference': float('nan')}),
                            ('positive scale', {'faces': 540, 'maxDifference': .001})]:
            data = report(); data['gpu']['packedLight']['nativeStreamComparison']['histories'][name] = value
            with self.assertRaises(ValueError): gate(data)

    def test_production_shade_gate_fails_differences_and_rejects_incomplete_inventory(self):
        gate = MODULE['scale_production_shading_lane']
        def report(faces=552, failures=0, tolerance=.005):
            return {'gpu':{'packedLight':{'productionComparison':{'tolerance':tolerance,
                    'eligible':{'faces':faces,'outsideTolerance':failures}}}}}
        self.assertEqual(gate(report())['status'], 'passed')
        failed = gate(report(failures=536))
        self.assertEqual((failed['status'],failed['tests'],failed['failures']), ('failed',552,536))
        for value in (report(faces=551),report(failures=-1),report(failures=553),report(failures=True),report(tolerance=.01)):
            with self.subTest(value=value), self.assertRaises(ValueError): gate(value)

    def test_scale_normal_light_rejects_wrong_and_missing_include(self):
        with tempfile.TemporaryDirectory() as temporary:
            root=Path(temporary); jar=root/'reference.jar'; output=root/'light.glsl'
            with zipfile.ZipFile(jar,'w') as archive:
                archive.writestr('assets/minecraft/shaders/include/light.glsl','wrong shader')
            with self.assertRaisesRegex(ValueError,'does not match'):
                MODULE['extract_scale_normal_light'](jar,output)
            self.assertFalse(output.exists())
            with zipfile.ZipFile(jar,'w') as archive: archive.writestr('other','content')
            with self.assertRaises(KeyError): MODULE['extract_scale_normal_light'](jar,output)
            self.assertFalse(output.exists())

    def test_minecraft_and_native_lanes_use_distinct_gradle_homes(self):
        from types import SimpleNamespace
        minecraft_home, native_home, client = Path('/minecraft-jdk'),Path('/native-jdk'),Path('/client-java')
        framebuffer = MODULE['minecraft_framebuffer_lane']; rain = MODULE['minecraft_rain_fog_lane']
        calls = []
        def fail_native(command, **kwargs):
            calls.append((command,kwargs)); return SimpleNamespace(returncode=1)
        with tempfile.TemporaryDirectory() as temporary, patch.object(framebuffer.__globals__['subprocess'], 'run', side_effect=fail_native):
            lane,_ = framebuffer(Path(temporary),{},minecraft_home,client,native_home)
            self.assertEqual(lane['status'],'failed')
            self.assertEqual(calls[0][1]['env']['JAVA_HOME'],str(native_home))
        calls.clear()
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            def capture_then_fail(command, **kwargs):
                calls.append((command,kwargs))
                if len(calls) == 1:
                    game = root/'minecraft-rain-fog'; game.mkdir(); (game/'manifest.json').write_text('{}')
                    return SimpleNamespace(returncode=0)
                return SimpleNamespace(returncode=1)
            with patch.object(rain.__globals__['subprocess'], 'run', side_effect=capture_then_fail):
                lane,_ = rain(root,{'geckoReferenceJar':Path('/gecko.jar')},minecraft_home,client,native_home)
            self.assertEqual(lane['status'],'failed')
            self.assertEqual(calls[0][0][calls[0][0].index('--gradle-java-home')+1],str(minecraft_home))
            self.assertEqual(calls[1][0][calls[1][0].index('--gradle-java-home')+1],str(native_home))

    def test_gpu_uniform_readback_requires_complete_unaltered_inventory(self):
        verify = MODULE['verify_gpu_uniform_readback']
        evidence = {'frames':68,'floatsPerFrame':48,'bitExact':True,
                    'scope':'isolated OpenGL candidate buffer readback before drawing; not live GPU capture'}
        self.assertEqual(verify({'gpuUniformReadback':evidence},68),evidence)
        for change in ({'frames':67},{'frames':True},{'floatsPerFrame':47},{'floatsPerFrame':1040},
                       {'bitExact':False},{'scope':'live GPU'},{'extra':1}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                verify({'gpuUniformReadback':{**evidence,**change}},68)
        with self.assertRaises(ValueError): verify({},68)

    def test_scale_preview_requires_complete_bounded_pose_evidence(self):
        verify = MODULE['verify_scale_preview_vertices']
        views = [{'image':'yaw-0.png','yawDegrees':0},{'image':'yaw-90.png','yawDegrees':90}]
        self.assertEqual(verify({'scalePreviewVertexErrors':{'yaw-0.png':0.0000002}},views)['poses'],1)
        for errors in ({}, {'yaw-0.png':0.00001}, {'yaw-0.png':float('nan')}, {'yaw-0.png':True}, {'yaw-90.png':0}):
            with self.subTest(errors=errors), self.assertRaises(ValueError):
                verify({'scalePreviewVertexErrors':errors},views)

    def test_scale_paired_verifier_checks_isolated_face_images(self):
        import struct, zlib
        fixture = Path(__file__).resolve().parents[2] / 'src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder'
        def chunk(kind, data): return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data))
        scanline = b'\0'+bytes([0,0,0,255])*256
        png = b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',256,256,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(scanline*256))+chunk(b'IEND',b'')
        digest = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); render = root/'paired'; render.mkdir()
            reference = root/'reference.json'
            reference.write_text(json.dumps({'frameInfo': {'yaw-0.png': {'safeForStandardReferenceRenderer':True, 'clip':None, 'yawRadians':0}, 'yaw-90.png': {'safeForStandardReferenceRenderer':False, 'clip':None, 'yawRadians':1.5707963267948966}}}))
            (render/'reference-vertices.json').write_bytes(reference.read_bytes())
            names = ['yaw-0.png','upstream-yaw-0.png','isolated-native-1.png','isolated-upstream-1.png','isolated-alternate-diagonal-1.png']
            for name in names: (render/name).write_bytes(png)
            (render/'index.html').write_text('review')
            metadata = {'schema':1, 'candidateManifestSha256':digest(fixture/'manifest.json'), 'referenceVerticesSha256':digest(reference),
                        'inputs':json.loads((fixture/'manifest.json').read_text())['files'], 'experimentalPartialReferenceExcluded':['yaw-90.png'],
                        'views':[{'image':'yaw-0.png','yawDegrees':0}], 'images':{name:digest(render/name) for name in names},
                        'gpuUniformReadback':{'frames':1,'floatsPerFrame':48,'bitExact':True,'scope':'isolated OpenGL candidate buffer readback before drawing; not live GPU capture'},
                        'differentPixels':{'yaw-0.png':0}, 'isolatedProbeView':'yaw-0.png',
                        'isolatedQuadDifferences':[{'nativeQuad':1,'differentPixels':0,'alternateDiagonalDifferentPixels':0}]}
            manifest = render/'manifest.json'; manifest.write_text(json.dumps(metadata))
            verify = MODULE['verify_scale_ladder_paired']
            with patch.dict(verify.__globals__, {'verify_scale_ladder_reference': lambda *_: None, 'verify_scale_light_samples': lambda *_: {}}):
                self.assertEqual(verify(render,fixture,reference)['frames'],1)
                (render/'isolated-native-1.png').write_bytes(png+b'changed')
                with self.assertRaisesRegex(ValueError, 'paired image differs'): verify(render,fixture,reference)
                (render/'isolated-native-1.png').write_bytes(png)
                metadata['isolatedQuadDifferences'][0]['differentPixels'] = 1; manifest.write_text(json.dumps(metadata))
                with self.assertRaisesRegex(ValueError, 'isolated face pixel difference'): verify(render,fixture,reference)
                metadata['isolatedQuadDifferences'][0]['differentPixels'] = 0
                for name in ('yaw-90.png','upstream-yaw-90.png'):
                    (render/name).write_bytes(png); metadata['images'][name] = digest(render/name)
                for name in ('scale-depth-less-yaw-0.png','scale-depth-lequal-yaw-0.png','scale-depth-less-yaw-90.png','scale-depth-lequal-yaw-90.png',
                             'scale-depth-float-less-yaw-0.png','scale-depth-float-lequal-yaw-0.png','scale-depth-float-less-yaw-90.png','scale-depth-float-lequal-yaw-90.png',
                             'upstream-scale-depth-float-less-yaw-0.png','upstream-scale-depth-float-lequal-yaw-0.png',
                             'upstream-scale-depth-float-less-yaw-90.png','upstream-scale-depth-float-lequal-yaw-90.png'):
                    (render/name).write_bytes(png); metadata['images'][name] = digest(render/name)
                colored_scanline = b'\0'+bytes([255,255,255,255])+bytes([0,0,0,255])*255
                colored_png = b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',256,256,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(scanline+colored_scanline+scanline*254))+chunk(b'IEND',b'')
                for name in ('skeletal-automatic-local-entity.png', 'skeletal-automatic-local-block.png', 'skeletal-instance-local-block.png'):
                    (render/name).write_bytes(colored_png); metadata['images'][name] = digest(render/name)
                metadata.pop('experimentalPartialReferenceExcluded')
                metadata.update(experimentalScaleGeometryOnly=True, experimentalScaleGeometryReplacedNormals=['yaw-90.png'])
                metadata['scalePreviewVertexErrors'] = {'yaw-0.png':0.0}
                metadata['scaleDepthControl'] = {'baselineFunction':0x0201,'framebufferDepthBits':32,'framebufferDepthComponentType':0x1406,
                                                 'floatDepthBits':32,'floatDepthComponentType':0x1406}
                metadata['views'].append({'image':'yaw-90.png','yawDegrees':90}); metadata['differentPixels']['yaw-90.png'] = 0
                metadata['gpuUniformReadback']['frames'] = 2
                manifest.write_text(json.dumps(metadata))
                self.assertEqual(verify(render,fixture,reference,geometry_only=True)['replacedNormalFrames'],1)
                metadata['gpuUniformReadback']['floatsPerFrame'] = 32; manifest.write_text(json.dumps(metadata))
                with self.assertRaisesRegex(ValueError, 'uniform transform inventory differs'):
                    verify(render,fixture,reference,geometry_only=True)
                metadata['gpuUniformReadback']['floatsPerFrame'] = 48
                for name in ('scale-full-viewport-yaw-0.png','upstream-scale-full-viewport-yaw-0.png',
                             'scale-full-viewport-yaw-90.png','upstream-scale-full-viewport-yaw-90.png'):
                    (render/name).write_bytes(png); metadata['images'][name] = digest(render/name)
                metadata['scaleViewportControl'] = {'width':1708,'height':960,'cropSize':256,'depthBits':32,'depthComponentType':0x1406,'depthFunction':0x0203}
                manifest.write_text(json.dumps(metadata))
                self.assertEqual(verify(render,fixture,reference,geometry_only=True)['fullViewport']['width'],1708)
                metadata['scaleViewportControl']['width'] = 1709; manifest.write_text(json.dumps(metadata))
                with self.assertRaisesRegex(ValueError, 'viewport control state invalid'): verify(render,fixture,reference,geometry_only=True)
                metadata['scaleViewportControl']['width'] = 1708; manifest.write_text(json.dumps(metadata))
                with self.assertRaises(ValueError): verify(render,fixture,reference)
                metadata['experimentalScaleGeometryReplacedNormals'] = []; manifest.write_text(json.dumps(metadata))
                with self.assertRaises(ValueError): verify(render,fixture,reference,geometry_only=True)

    def test_scale_light_probe_binds_samples_to_packed_reference(self):
        reference = {'frameInfo':{'pose.png':{}}, 'packedNormals':{'pose.png':[[0,0,0] for _ in range(48)]}}
        identity = [1.,0.,0.,0., 0.,1.,0.,0., 0.,0.,1.,0., 0.,0.,0.,1.]
        normals = [{'view':'pose.png','quad':i,'referenceQuad':i,'localNormalAndShade':[0.,0.,0.,0.],
                    'inputNormal':[0.,0.,0.], 'inputTransform':identity[:], 'flatMask':0} for i in range(12)]
        samples = [{'view':'pose.png','nativeQuad':i,'referenceQuad':i,'gamePackedNormal':[0,0,0], 'nativeHistoryPackedNormal':[0,0,0], 'gameShade':.4, 'nativeShade':0.} for i in range(12)]
        data = {'gpuProductionStreamDrawVerified':True, 'gpuProductionStreamBatchFaces':1025, 'gpuProductionStreamDraw':{'view':'pose.png','packedNormals':[[0,0,0] for _ in range(12)]}, 'gpuRangedDrawVerified':True, 'scaleLightIncludeSha256':'de5cc7083938a7eb72b571df4b90ce947b1ac2d2eb37498406207f3548032d3d', 'scaleLightSamples':samples, 'normalPrecisionSamples':normals, 'scaleFaceOrders':{'pose.png':list(range(12))}, 'scaleFaceCorrespondenceAmbiguity':{'pose.png':0}}
        verify = MODULE['verify_scale_light_samples']
        self.assertEqual(verify(data,reference)['differentSamplesOver005'],12)
        data['gpuProductionStreamDraw']['packedNormals'][0]=[0,0,1]
        with self.assertRaisesRegex(ValueError, 'GPU readback differs'): verify(data,reference)
        data['gpuProductionStreamDraw']['packedNormals'][0]=[0,0,0]
        samples[0]['nativeHistoryPackedNormal']=[0,0,1]
        with self.assertRaisesRegex(ValueError, 'inputs differ'): verify(data,reference)
        samples[0]['nativeHistoryPackedNormal']=[0,0,0]
        data['scaleFaceOrders']['pose.png'][0],data['scaleFaceOrders']['pose.png'][1] = 1,0
        with self.assertRaisesRegex(ValueError, 'inputs differ'): verify(data,reference)
        data['scaleFaceOrders']['pose.png'] = list(range(12))
        data['scaleFaceCorrespondenceAmbiguity']['pose.png'] = 13
        with self.assertRaisesRegex(ValueError, 'inventory differs'): verify(data,reference)
        data['scaleFaceCorrespondenceAmbiguity']['pose.png'] = 0
        samples[0]['gameShade'] = .5
        with self.assertRaisesRegex(ValueError, 'shader result differs'): verify(data,reference)
        samples[0]['gameShade'] = .4; samples[0]['gamePackedNormal'] = [1,0,0]
        with self.assertRaisesRegex(ValueError, 'inputs differ'): verify(data,reference)
        samples[0]['gamePackedNormal'] = [0,0,0]; normals[0]['inputNormal'] = [1.,0.,0.]
        with self.assertRaisesRegex(ValueError, 'normal transform differs'): verify(data,reference)
        normals[0]['inputTransform'] = [-2.,0.,0.,0., 0.,1.,0.,0., 0.,0.,1.,0., 0.,0.,0.,1.]
        normals[0]['localNormalAndShade'] = [-1.,0.,0.,.6]; samples[0]['nativeShade'] = .6
        self.assertEqual(verify(data,reference)['normalTransformsChecked'],12)
        normals[0]['localNormalAndShade'][0] = 1.
        with self.assertRaisesRegex(ValueError, 'normal transform differs'): verify(data,reference)
        normals[0]['inputTransform'] = [0.]*16
        normals[0]['localNormalAndShade'] = [0.,0.,0.,0.]; samples[0]['nativeShade'] = 0.
        self.assertEqual(verify(data,reference)['normalTransformsChecked'],12)
        normals[0]['inputTransform'] = [0.,0.,0.,0., 0.,1.,0.,0., 0.,0.,1.,0., 0.,0.,0.,1.]
        self.assertEqual(verify(data,reference)['nearSingularDirectionBounded'],1)
        normals[0]['localNormalAndShade'] = [0.,1.,0.,1.]; samples[0]['nativeShade'] = 1.
        with self.assertRaisesRegex(ValueError, 'outside candidate branches'): verify(data,reference)

    def test_partial_reference_cannot_pass_candidate_parity(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            render = root / 'candidate-render'; render.mkdir()
            (root / 'candidate-reference-vertices.json').write_bytes(b'reference')
            (render / 'reference-vertices.json').write_bytes(b'reference')
            (render / 'manifest.json').write_text(json.dumps({'experimentalPartialReferenceExcluded': []}))
            with self.assertRaisesRegex(ValueError, 'Partial reference capture'):
                MODULE['verify_candidate_reference'](root)
            (render / 'manifest.json').write_text(json.dumps({'experimentalScaleGeometryOnly': True}))
            with self.assertRaisesRegex(ValueError, 'Unshaded geometry diagnostic'):
                MODULE['verify_candidate_reference'](root)

    def test_scale_ladder_review_identifies_unsafe_reference_normals(self):
        reference = {'frameInfo': {'a.png': {'safeForStandardReferenceRenderer': False,
                                              'nonfiniteNormalComponents': 3, 'extremeNormalComponents': 1}},
                     'packedNormals': {'a.png': [[0,0,0], [127,0,-127]]}}
        native = {'views': [{'image': 'a.png', 'label': '<test>'}]}
        page = MODULE['render_scale_ladder_reference_review'](reference, native)
        self.assertIn('&lt;test&gt;', page); self.assertIn('3 non-finite, 1 extreme', page)
        self.assertIn('1 zero packed vectors, 2 saturated packed components', page)
        self.assertIn('no GeckoLib image is rendered here', page)

    def test_scale_ladder_native_verifier_rejects_changed_image_and_metadata(self):
        import math, struct, zlib
        fixture = Path(__file__).resolve().parents[2] / 'src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder'
        clips = json.loads((fixture/'fixture.animation.json').read_text())['animations']
        expected = {f'yaw-{y}.png': (None,0.,y) for y in (0,90,180,270)}
        for i,(name,clip) in enumerate(sorted(clips.items()),1):
            for j,fraction in enumerate((0.,.25,.5,.75),1): expected[f'clip-{i}-sample-{j}.png'] = (name,clip['animation_length']*fraction,0)
        def chunk(kind, data): return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data))
        background = bytes([0,0,0,255])*256; foreground = bytes([255,255,255,255])*11 + bytes([0,0,0,255])*245
        scanlines = b''.join(b'\0'+(foreground if y == 1 else background) for y in range(256))
        png = b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',256,256,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(scanlines))+chunk(b'IEND',b'')
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory); native = root/'native'; native.mkdir(); (native/'index.html').write_text('review')
            info = {}; views = []; images = {}
            for name,(clip,seconds,yaw) in expected.items():
                info[name] = {'clip':clip,'seconds':seconds,'yawRadians':math.radians(yaw)}
                view = {'image':name, 'yawDegrees':yaw, 'emptyCollapsedGeometry':False,'smallProjectedGeometry':False}
                if clip is not None: view.update(clip=clip,seconds=seconds)
                views.append(view); (native/name).write_bytes(png); images[name] = hashlib.sha256(png).hexdigest()
            reference = root/'reference.json'; reference.write_text(json.dumps({'frameInfo':info}))
            fixture_manifest = json.loads((fixture/'manifest.json').read_text())
            data = {'schema':1,'candidateManifestSha256':hashlib.sha256((fixture/'manifest.json').read_bytes()).hexdigest(),
                    'inputs':fixture_manifest['files'], 'views':views, 'images':images, 'emptyCollapsedFrames':[], 'smallProjectedFrames':[]}
            metadata = native/'manifest.json'; metadata.write_text(json.dumps(data))
            verify = MODULE['verify_scale_ladder_native']; self.assertEqual(verify(native,fixture,reference)['frames'],68)
            (native/'yaw-0.png').write_bytes(png+b'changed')
            with self.assertRaises(ValueError): verify(native,fixture,reference)
            (native/'yaw-0.png').write_bytes(png)
            views[0]['yawDegrees'] = 9; metadata.write_text(json.dumps(data))
            with self.assertRaises(ValueError): verify(native,fixture,reference)

    def test_scale_ladder_reference_verifier_rejects_missing_and_misclassified_frames(self):
        import math
        fixture = Path(__file__).resolve().parents[2] / 'src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder'
        clips = json.loads((fixture/'fixture.animation.json').read_text())['animations']
        expected = {f'yaw-{y}.png': (None,0.,math.radians(y)) for y in (0,90,180,270)}
        for i,(name,clip) in enumerate(sorted(clips.items()),1):
            for j,fraction in enumerate((0.,.25,.5,.75),1): expected[f'clip-{i}-sample-{j}.png'] = (name,clip['animation_length']*fraction,0.)
        frames = {name: [[0.,0.,0.,0.,0.,0.,1.,0.] for _ in range(48)] for name in expected}
        frames['clip-1-sample-1.png'][0][5] = 'NaN'; frames['clip-1-sample-2.png'][0][5] = 1e20
        packed = {name: [[0,127,0] for _ in range(48)] for name in expected}
        packed['clip-1-sample-2.png'][0][0] = 127
        info = {}
        for name,(clip,seconds,yaw) in expected.items():
            nonfinite = int(name == 'clip-1-sample-1.png'); extreme = int(name == 'clip-1-sample-2.png')
            info[name] = {'vertices':48, 'nonfiniteNormalComponents': nonfinite, 'extremeNormalComponents':extreme,
                          'safeForStandardReferenceRenderer': not (nonfinite or extreme), 'clip':clip, 'seconds':seconds, 'yawRadians':yaw}
        digest = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
        data = {'schema':1, 'kind':'geckolib-scale-ladder-reference', 'candidateManifestSha256':digest(fixture/'manifest.json'),
                'geometrySha256':digest(fixture/'fixture.geo.json'), 'animationSha256':digest(fixture/'fixture.animation.json'),
                'geckoSha512':'6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568',
                'minecraftSha256':'085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21', 'frames':frames, 'frameInfo':info, 'packedNormals':packed}
        verify = MODULE['verify_scale_ladder_reference']
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)/'capture.json'; path.write_text(json.dumps(data))
            self.assertEqual(verify(path, fixture)['unsafeFrames'], 2)
            altered_packed = {key:[row[:] for row in values] for key,values in packed.items()}
            altered_packed['clip-1-sample-1.png'][0][0] = 1
            path.write_text(json.dumps({**data, 'packedNormals':altered_packed}))
            with self.assertRaisesRegex(ValueError, 'packed normal differs'): verify(path, fixture)
            altered = {**data, 'frameInfo': {**info, 'clip-1-sample-1.png': {**info['clip-1-sample-1.png'], 'safeForStandardReferenceRenderer': True}}}
            path.write_text(json.dumps(altered))
            with self.assertRaises(ValueError): verify(path, fixture)
            altered = {**data, 'frames': {key:value for key,value in frames.items() if key != 'yaw-0.png'}}
            path.write_text(json.dumps(altered))
            with self.assertRaises(ValueError): verify(path, fixture)

    def test_block_light_parity_gate_distinguishes_match_mismatch_and_missing(self):
        matching = [{'minecraftShade': .4, 'nativeShade': .4} for _ in range(12)]
        light = {'matchedNativeSamples': matching, 'reflectedMatchedSamples': matching}
        assess = MODULE['assess_block_light_parity']
        self.assertEqual([row['status'] for row in assess(light)], ['passed', 'passed'])
        changed = [dict(row) for row in matching]; changed[0]['nativeShade'] = .41
        result = assess({**light, 'reflectedMatchedSamples': changed})
        self.assertEqual([row['status'] for row in result], ['passed', 'failed'])
        self.assertEqual(result[1]['failingFaces'], 1)
        with self.assertRaises(ValueError): assess({**light, 'reflectedMatchedSamples': matching[:-1]})
        changed[0]['nativeShade'] = float('nan')
        with self.assertRaises(ValueError): assess({**light, 'reflectedMatchedSamples': changed})

    def test_block_light_review_shows_both_poses_and_numeric_differences(self):
        samples = [{'referenceQuad': i, 'nativeQuad': i, 'minecraftShade': .4, 'nativeShade': .6} for i in range(12)]
        pairs = {'pairs': [{}] * 12, 'maxError': .000001}
        page = MODULE['render_block_light_review']({'matchedNativeSamples': samples, 'reflectedMatchedSamples': samples}, {**pairs, 'reflected': pairs})
        self.assertEqual(page.count('<tr><th scope="row">'), 24)
        self.assertIn('Ordinary pose: FAIL', page); self.assertIn('Reflected root and child: FAIL', page)
        self.assertIn('+0.20000', page); self.assertIn('not asset colors or framebuffer pixels', page)
        self.assertIn('minecraft-world-block.png', page)
        with self.assertRaises(ValueError): MODULE['render_block_light_review']({'matchedNativeSamples': samples[:-1]}, pairs)

    def test_face_pair_geometry_recomputes_positions_uv_and_assignment(self):
        matrix = [1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]
        rows, captured = [], []
        for i in range(12):
            vertices = [[i,0,0,0,0], [i+1,0,0,1,0], [i+1,1,0,1,1], [i,1,0,0,1]]
            captured.extend(vertices)
            rows.append({'referenceQuad': i, 'nativeQuad': i, 'maxError': 0., 'nativeInput': {'matrix': matrix, 'vertices': vertices}})
        pair = {'pairs': rows, 'offset': [0,0,0], 'maxError': 0.}
        manifest = {'placedVertices': {'vertices': captured}, 'reflectedGeckoDraw': {'vertices': captured},
                    'drawMatrices': {'columnMajor': {'IViewRotMat': [1,0,0,0,1,0,0,0,1]}}}
        verify = MODULE['verify_face_pair_geometry']; verify(pair, manifest); verify({'reflected': pair}, manifest, reflected=True)
        changed = [dict(row) for row in rows]; changed[0]['nativeInput'] = {**rows[0]['nativeInput'], 'vertices': [[2,0,0,0,0]] + rows[0]['nativeInput']['vertices'][1:]}
        with self.assertRaises(ValueError): verify({**pair, 'pairs': changed}, manifest)
        changed = [dict(row) for row in rows]; changed[0]['nativeInput'] = {**rows[0]['nativeInput'], 'vertices': [[0,0,0,.5,0]] + rows[0]['nativeInput']['vertices'][1:]}
        with self.assertRaises(ValueError): verify({**pair, 'pairs': changed}, manifest)
        changed = [dict(row) for row in rows]; changed[0]['referenceQuad'], changed[1]['referenceQuad'] = 1, 0
        with self.assertRaises(ValueError): verify({**pair, 'pairs': changed}, manifest)
        with self.assertRaises(ValueError): verify({**pair, 'offset': [.1,0,0]}, manifest)

    def test_reflected_matched_normal_verifier_rejects_tampering(self):
        matrix = [1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]
        inp = {'matrix': matrix, 'localNormal': [1,0,0], 'normalMask': 0}
        rows = [{'referenceQuad': i, 'nativeQuad': i, 'maxError': 0., 'nativeInput': inp, 'nativeHistoryPackedNormal': [0,0,0]} for i in range(12)]
        pairs = {'reflected': {'pairs': rows, 'maxError': 0., 'wrongUvError': .125}}
        samples = [{'referenceQuad': i, 'nativeQuad': i, 'nativeNormal': [1,0,0], 'nativeShade': .6, 'nativeHelperShade': .6, 'incorrectReconstructionShade': .7, 'nativeHistoryPackedNormal': [0,0,0], 'minecraftShade': .4} for i in range(12)]
        light = {'reflectedMatchedSamples': samples, 'reflectedGeckoSamples': [{'minecraftShade': .4, 'packed':[0,0,0]} for _ in range(12)]}
        verify = MODULE['verify_reflected_matched_normals']; verify(light, pairs)
        unchanged = [{**row, 'incorrectReconstructionShade': row['nativeShade']} for row in samples]
        with self.assertRaisesRegex(ValueError, 'negative control'): verify({**light, 'reflectedMatchedSamples': unchanged}, pairs)
        changed = [dict(row) for row in samples]; changed[0]['nativeNormal'] = [0,1,0]
        with self.assertRaises(ValueError): verify({**light, 'reflectedMatchedSamples': changed}, pairs)
        changed = [dict(row) for row in rows]; changed[0]['nativeQuad'] = 1
        with self.assertRaises(ValueError): verify(light, {'reflected': {**pairs['reflected'], 'pairs': changed}})

    def test_candidate_camera_normal_verifier_rejects_changed_inputs(self):
        angles = [(0,0,0), (0,17,0), (0,37,0), (0,70,0), (0,90,0), (0,135,0),
                  (25,17,0), (-35,70,20), (60,135,-45), (-90,0,90)]
        rows = [{'viewDegreesX': x, 'viewDegreesY': y, 'viewDegreesZ': z, 'normals': [['0', '0', '0']] * 3, 'packed': [[0, 0, 0]] * 3}
                for x,y,z in angles]
        samples = [{'viewDegreesX': row['viewDegreesX'], 'viewDegreesY': row['viewDegreesY'], 'viewDegreesZ': row['viewDegreesZ'], 'axis': axis, 'referenceRaw': [0., 0., 0.],
                    'referencePacked': [0, 0, 0], 'candidateRaw': [0., 0., 0.], 'candidatePacked': [0., 0., 0.],
                    'rawError': 0., 'packedError': 0., 'candidateShade': .4, 'nativeHistoryPacked':[0,0,0], 'nativeHistoryShade':.4, 'referenceShade':.4} for row in rows for axis in range(3)]
        manifest = {'cameraNormalLadder': {'rows': rows}}
        light = {'candidateCameraSamples': samples, 'worldDirections': [[0, 1, 0], [0, 1, 0]]}
        verify = MODULE['verify_candidate_camera_normals']; verify(light, manifest)
        self.assertIn('not a production shader', MODULE['render_camera_normal_review'](light, manifest))
        for key, value in [('candidateRaw', [.1, 0., 0.]), ('candidatePacked', [.1, 0., 0.]), ('candidateShade', .8), ('nativeHistoryPacked',[1,0,0]), ('nativeHistoryShade',.8)]:
            changed = [dict(row) for row in samples]; changed[0][key] = value
            with self.assertRaises(ValueError): verify({**light, 'candidateCameraSamples': changed}, manifest)
        with self.assertRaises(ValueError): verify({**light, 'candidateCameraSamples': samples[:-1]}, manifest)

    def test_candidate_scale_normal_verifier_rejects_changed_samples(self):
        rows = [{'name': str(i), 'scale': [1, 1, 1], 'normals': [['0', '0', '0']] * 3,
                 'packed': [[0, 0, 0]] * 3} for i in range(5)]
        rows.append({'name': 'excluded', 'scale': [-1, 1, 1], 'normals': [['0', '0', '0']] * 3, 'packed': [[0, 0, 0]] * 3})
        samples = [{'name': row['name'], 'axis': axis, 'referenceRaw': [0., 0., 0.], 'referencePacked': [0, 0, 0],
                    'candidateRaw': [0., 0., 0.], 'candidatePacked': [0., 0., 0.], 'rawError': 0., 'packedError': 0.}
                   for row in rows[:5] for axis in range(3)]
        verify = MODULE['verify_candidate_scale_normals']
        manifest = {'scaleNormalLadder': {'rows': rows}}
        verify({'candidateScaleSamples': samples}, manifest)
        for key, value in [('candidateRaw', [.01, 0., 0.]), ('candidatePacked', [.01, 0., 0.]), ('referencePacked', [1, 0, 0])]:
            changed = [dict(row) for row in samples]; changed[0][key] = value
            with self.assertRaises(ValueError): verify({'candidateScaleSamples': changed}, manifest)
        with self.assertRaises(ValueError): verify({'candidateScaleSamples': samples[:-1]}, manifest)

    def test_scale_normal_gpu_ladder_verifies_inputs_and_results(self):
        import math
        c, n = math.cos(math.radians(37)), math.sin(math.radians(37))
        matrix = [c,0,-n,0, 0,1,0,0, n,0,c,0, 0,0,0,1]
        rows = [{'name': str(i), 'scale': [1,1,1], 'normals': [['0','0','0']] * 3, 'packed': [[0,0,0]] * 3} for i in range(14)]
        native_shades = [.6*(53/90) + .8*(37/90), 1., .6*(37/90) + .8*(53/90)]
        samples = [{'name': row['name'], 'axis': axis, 'packed': [0,0,0], 'nativeMatrix': matrix,
                    'minecraftShade': .4, 'nativeShade': native_shades[axis]} for row in rows for axis in range(3)]
        manifest = {'scaleNormalLadder': {'rows': rows}, 'blockLightUniforms': {'directions': [[0,1,0],[0,1,0]]}}
        verify = MODULE['verify_scale_normal_ladder']; verify({'scaleLadderSamples': samples}, manifest)
        page = MODULE['render_scale_normal_review']({'scaleLadderSamples': samples}, manifest)
        self.assertEqual(page.count('<tr><th scope="row">'), 42)
        self.assertIn('not rendered model images', page)
        changed = [dict(row) for row in samples]; changed[0]['minecraftShade'] = .5
        with self.assertRaises(ValueError): verify({'scaleLadderSamples': changed}, manifest)
        changed = [dict(row) for row in samples]; changed[0]['nativeShade'] += .01
        with self.assertRaises(ValueError): verify({'scaleLadderSamples': changed}, manifest)
        changed = [dict(row) for row in samples]; changed[0]['nativeMatrix'] = [0]*16
        with self.assertRaises(ValueError): verify({'scaleLadderSamples': changed}, manifest)
        with self.assertRaises(ValueError): verify({'scaleLadderSamples': samples[:-1]}, manifest)
        for scale in ([1,-1,1], [0,1,1], [1,0,1], [1,1,0], [0,0,0]):
            changed_rows = [dict(row) for row in rows]; changed_rows[0]['scale'] = scale
            x,y,z = scale
            changed_matrix = [c*x,0,-n*x,0, 0,y,0,0, n*z,0,c*z,0, 0,0,0,1]
            changed = [dict(row) for row in samples]
            for axis in range(3):
                shade = native_shades[axis] if scale[axis] else 0.
                if axis == 1 and scale[axis] < 0: shade = .5
                changed[axis].update(nativeMatrix=changed_matrix, nativeShade=shade)
            verify({'scaleLadderSamples': changed}, {**manifest, 'scaleNormalLadder': {'rows': changed_rows}})
            changed[1]['nativeShade'] += .01
            with self.assertRaises(ValueError):
                verify({'scaleLadderSamples': changed}, {**manifest, 'scaleNormalLadder': {'rows': changed_rows}})

    def test_reflected_gecko_gpu_replay_binds_quads(self):
        packed = [[0,0,0] for _ in range(48)]
        samples = [{'quad': i, 'packed': [0,0,0], 'minecraftShade': .4} for i in range(12)]
        manifest = {'reflectedGeckoDraw': {'packedNormals': packed}, 'blockLightUniforms': {'directions': [[0,1,0],[0,1,0]]}}
        verify = MODULE['verify_reflected_gecko_light']; verify({'reflectedGeckoSamples': samples}, manifest)
        changed = [dict(row) for row in samples]; changed[0]['minecraftShade'] = .5
        with self.assertRaises(ValueError): verify({'reflectedGeckoSamples': changed}, manifest)
        changed = [dict(row) for row in samples]; changed[0]['packed'] = [127,0,0]
        with self.assertRaises(ValueError): verify({'reflectedGeckoSamples': changed}, manifest)

    def test_reflected_packing_gpu_replay_binds_rows_and_shades(self):
        rows = [{'stage': i // 3, 'axis': i % 3, 'raw': ['NaN','NaN','NaN'], 'packed': [127,0,0]} for i in range(9)]
        samples = [{'stage': row['stage'], 'axis': row['axis'], 'packed': row['packed'], 'minecraftShade': .4} for row in rows]
        manifest = {'reflectedNormalPacking': {'rows': rows}, 'blockLightUniforms': {'directions': [[0,1,0],[0,1,0]]}}
        verify = MODULE['verify_reflected_packing_light']; verify({'reflectedPackingSamples': samples}, manifest)
        changed = [dict(row) for row in samples]; changed[0]['packed'] = [0,0,0]
        with self.assertRaises(ValueError): verify({'reflectedPackingSamples': changed}, manifest)
        changed = [dict(row) for row in samples]; changed[0]['minecraftShade'] = 1.
        with self.assertRaises(ValueError): verify({'reflectedPackingSamples': changed}, manifest)

    def test_matched_block_normals_reject_mutated_pair_and_shader(self):
        with tempfile.TemporaryDirectory() as directory:
            manifest_path = Path(directory) / 'manifest.json'; manifest_path.write_text('{}')
            matrix = [1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]
            inp = {'matrix': matrix, 'localNormal': [1,0,0], 'normalMask': 0}
            pairs = {'schema': 1, 'worldManifestSha256': hashlib.sha256(manifest_path.read_bytes()).hexdigest(),
                     'maxError': 0, 'wrongUvError': .125,
                     'pairs': [{'referenceQuad': i, 'nativeQuad': i, 'maxError': 0, 'nativeInput': inp, 'nativeHistoryPackedNormal':[127,0,0]} for i in range(12)]}
            samples = [{'referenceQuad': i, 'nativeQuad': i, 'nativeNormal': [1,0,0], 'nativeShade': .49701425, 'nativeHelperShade': .6, 'minecraftShade': .49701425, 'nativeHistoryPackedNormal':[127,0,0], 'candidateRawNormal': [1,0,0], 'candidatePackedNormal': [1,0,0], 'candidateRawShade': .49701425, 'candidatePackedShade': .49701425} for i in range(12)]
            light = {'matchedNativeSamples': samples, 'capturedQuadSamples': [{'quad': i, 'minecraftShade': .49701425} for i in range(12)]}
            manifest = {'drawMatrices': {'columnMajor': {'IViewRotMat': [1,0,0,0,1,0,0,0,1]}}, 'placedNormals': {'normals': [[1,0,0]] * 48, 'packedNormals': [[127,0,0]] * 48}, 'blockLightUniforms': {'directions': [[.16169041,.808452,-.5659164],[-.16169041,.808452,.5659164]]}}
            verify = MODULE['verify_matched_block_normals']
            verify(light, pairs, manifest, manifest_path)
            changed = [dict(row) for row in samples]; changed[0]['nativeNormal'] = [0,1,0]
            with self.assertRaises(ValueError): verify({**light, 'matchedNativeSamples': changed}, pairs, manifest, manifest_path)
            changed = [dict(row) for row in samples]; changed[0]['nativeShade'] = .6
            with self.assertRaises(ValueError): verify({**light, 'matchedNativeSamples': changed}, pairs, manifest, manifest_path)
            changed = [dict(row) for row in samples]; changed[0]['candidateRawNormal'] = [0,1,0]
            with self.assertRaises(ValueError): verify({**light, 'matchedNativeSamples': changed}, pairs, manifest, manifest_path)
            changed = [dict(row) for row in samples]; changed[0]['minecraftShade'] = .8
            with self.assertRaises(ValueError): verify({**light, 'matchedNativeSamples': changed}, pairs, manifest, manifest_path)
            changed = [dict(row) for row in pairs['pairs']]; changed[0]['nativeQuad'] = 1
            with self.assertRaises(ValueError): verify(light, {**pairs, 'pairs': changed}, manifest, manifest_path)

    def test_block_light_quad_probes_bind_to_captured_normals(self):
        raw = [[1., 0., 0.] for _ in range(48)]
        packed = [[127, 0, 0] for _ in range(48)]
        directions = [[.16169041, .808452, -.5659164], [-.16169041, .808452, .5659164]]
        manifest = {'placedNormals': {'normals': raw, 'packedNormals': packed},
                    'drawMatrices': {'columnMajor': {'IViewRotMat': [1,0,0,0,1,0,0,0,1]}},
                    'blockLightUniforms': {'directions': directions}}
        samples = [{'quad': i, 'rawViewNormal': [1., 0., 0.], 'packedNormal': [127, 0, 0],
                    'rawMagnitude': 1., 'minecraftShade': .49701425, 'normalizedWorldShadeProxy': .6,
                    'normalizedMinecraftShade': .49701425, 'rawMinecraftShade': .49701425} for i in range(12)]
        result = {'capturedQuadSamples': samples, 'nonUnitQuadCount': 0, 'clippedQuadCount': 0,
                  'normalizationEffectQuadCount': 0, 'packingEffectQuadCount': 0, 'worldDirections': directions,
                  'syntheticClampControl': {'rawNormal': [1.4, .2, -.8], 'packedNormal': [1., 25 / 127, -101 / 127],
                                            'packedShade': .865, 'rawShade': .905}}
        verify = MODULE['verify_block_light_captured_quads']
        import math
        def shade(normal):
            return min(1., .4 + .6 * sum(max(0., sum(a*b for a,b in zip(v, normal)) / math.sqrt(sum(x*x for x in v))) for v in directions))
        control = result['syntheticClampControl']
        control['packedShade'] = shade(control['packedNormal']); control['rawShade'] = shade(control['rawNormal'])
        verify(result, manifest)
        with self.assertRaises(ValueError): verify({**result, 'syntheticClampControl': {**control, 'packedShade': control['rawShade']}}, manifest)
        changed = [dict(row) for row in samples]; changed[0]['packedNormal'] = [0, 0, 0]
        with self.assertRaises(ValueError): verify({**result, 'capturedQuadSamples': changed}, manifest)
        changed = [dict(row) for row in samples]; changed[0]['minecraftShade'] = .8
        with self.assertRaises(ValueError): verify({**result, 'capturedQuadSamples': changed}, manifest)

    def test_block_light_samples_reject_changed_values_and_totals(self):
        directions = [[.16169041, .808452, -.5659164], [-.16169041, .808452, .5659164]]
        rows = [([1,0,0], .49701425, .6, .49701425), ([-1,0,0], .49701425, .6, .49701425),
                ([0,1,0], 1., 1., .4), ([0,-1,0], .4, .5, 1.),
                ([0,0,1], .73954993, .8, .73954993), ([0,0,-1], .73954993, .8, .73954993),
                ([.57735026,.57735026,.57735026], .9601121, .94038373, .4)]
        sample = {'worldDirections': directions,
                  'samples': [{'normal': n, 'minecraft': game, 'minosoft': native, 'reversedLights': reversed_lights}
                              for n, game, native, reversed_lights in rows],
                  'differentSamples': 6, 'reversedLightControls': 3, 'maxDifference': .10298577}
        verify = MODULE['verify_block_light_samples']
        verify(sample)
        with self.assertRaises(ValueError): verify({**sample, 'differentSamples': 5})
        changed = [dict(row) for row in sample['samples']]; changed[0]['minecraft'] = .75
        with self.assertRaises(ValueError): verify({**sample, 'samples': changed})

    def test_item_feature_lane_requires_the_successful_route_replay(self):
        verify = MODULE["verify_item_feature_case"]
        verify({"cases": [{"name": "itemFeatureMatchesCapturedClock", "status": "passed"}]})
        for cases in ([], [{"name": "itemFeatureMatchesCapturedClock", "status": "skipped"}], [{"name": "other", "status": "passed"}]):
            with self.assertRaises(ValueError): verify({"cases": cases})

    def test_item_clock_lane_requires_the_successful_replay(self):
        verify = MODULE["verify_item_clock_case"]
        verify({"cases": [{"name": "itemClockTrace()", "status": "passed"}]})
        for cases in ([], [{"name": "itemClockTrace()", "status": "skipped"}], [{"name": "other", "status": "passed"}]):
            with self.assertRaises(ValueError): verify({"cases": cases})

    def test_world_clock_lane_requires_both_successful_traces(self):
        verify = MODULE["verify_world_clock_cases"]
        cases = [{"name": "native-reset-early", "status": "passed"}, {"name": "native-reset-late", "status": "passed"}]
        verify({"cases": cases})
        with self.assertRaises(ValueError): verify({"cases": cases[:1]})
        with self.assertRaises(ValueError): verify({"cases": [cases[0], {"name": "native-reset-late", "status": "skipped"}]})

    def test_flying_expression_results_require_all_reference_cases(self):
        verify = MODULE["verify_naturalist_flying_expressions"]
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); jar = root / 'naturalist.jar'; results = root / 'results'; results.mkdir()
            names = [f'query.anim_time * {index}' for index in range(321)] + [f'q.anim_time * {index}' for index in range(27)] + [f'q.target_y_rotation + {index}' for index in range(4)] + ['query.life_time - this', 'query.life_time * 2 - this']
            with zipfile.ZipFile(jar, 'w') as archive:
                for index in range(28):
                    expressions = names if index == 0 else [f'query.anim_time + q.speed * {index}']
                    archive.writestr(f'assets/naturalist/animations/model{index}.rp_anim.json', json.dumps({"values": expressions}))
            case_names = names + [f'unset this: {name}' for name in names if 'this' in name]
            xml = '<testsuite>' + ''.join(f'<testcase classname="de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest" name="{name}"/>' for name in case_names) + '</testsuite>'
            result = results / 'TEST-reference.xml'; result.write_text(xml)
            with patch.dict(verify.__globals__, {"NATURALIST_SHA512": hashlib.sha512(jar.read_bytes()).hexdigest()}):
                self.assertEqual(hashlib.sha256(result.read_bytes()).hexdigest(), verify(results, jar))
                result.write_text(xml.replace('/>', '><skipped/></testcase>', 1))
                with self.assertRaises(ValueError): verify(results, jar)

    def test_animation_corpus_requires_every_unskipped_reference_case(self):
        verify = MODULE["verify_naturalist_animation_corpus"]
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); jar = root / 'naturalist.jar'; results = root / 'results'; results.mkdir()
            names = [f'model{index}.rp_anim.json' for index in range(28)]
            with zipfile.ZipFile(jar, 'w') as archive:
                for name in names: archive.writestr('assets/naturalist/animations/' + name, '{}')
                archive.writestr('assets/naturalist/animations/0_old/ignored.rp_anim.json', '{}')
            def xml(items):
                return '<testsuite>' + ''.join(f'<testcase classname="de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest" name="{name}"/>' for name in items) + '</testsuite>'
            result = results / 'TEST-reference.xml'; result.write_text(xml(names))
            with patch.dict(verify.__globals__, {"NATURALIST_SHA512": hashlib.sha512(jar.read_bytes()).hexdigest()}):
                self.assertEqual(hashlib.sha256(result.read_bytes()).hexdigest(), verify(results, jar))
                result.write_text(xml(names[:-1]))
                with self.assertRaises(ValueError): verify(results, jar)
                result.write_text(xml(names).replace('/>', '><skipped/></testcase>', 1))
                with self.assertRaises(ValueError): verify(results, jar)

    def test_naturalist_corpus_rejects_changed_geometry_or_skipped_checks(self):
        verify = MODULE["verify_naturalist_corpus"]
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary); jar = root / "naturalist.jar"; corpus = root / "corpus"; corpus.mkdir()
            expected = {name + "()" for name in (
                "candidateRenderedCubePositions", "candidateRenderedCubeUvs", "candidateRenderedCubeNormals", "candidateRenderedCubeWinding",
                "candidateHierarchyNeutralPositions", "candidateHierarchyNeutralUvs", "candidateHierarchyNeutralNormals", "candidateHierarchyNeutralOrder",
                "candidateBakedPositions", "candidateFacingPositions", "candidateFacingUvs")}
            xml = ('<testsuite>' + ''.join(f'<testcase classname="de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest" name="{name}"/>' for name in sorted(expected)) + '</testsuite>').encode()
            rows = []
            with zipfile.ZipFile(jar, 'w') as archive:
                for index in range(29):
                    name = f"model{index}"; entry = f"assets/naturalist/geo/entity/{name}.geo.json"; payload = name.encode()
                    archive.writestr(entry, payload); model = corpus / name; model.mkdir()
                    (model / 'fixture.geo.json').write_bytes(payload); (model / 'junit.xml').write_bytes(xml)
                    rows.append({"name": name, "entry": entry, "sha256": hashlib.sha256(payload).hexdigest(), "status": "passed", "exitCode": 0,
                                 "tests": 11, "junitSha256": hashlib.sha256(xml).hexdigest()})
            jar_hash = hashlib.sha512(jar.read_bytes()).hexdigest()
            script = Path(MODULE["ROOT"]) / 'dev/gecko-naturalist-geometry-corpus.py'
            index = runpy.run_path(str(script), run_name='corpus_test')["render_index"](rows, True).encode()
            (corpus / 'index.html').write_bytes(index)
            report = {"schema": 1, "naturalistSha512": jar_hash, "selectedSourcesStable": True, "selectedSourceHashes": {"source": "hash"},
                      "corpusScriptSha256": hashlib.sha256(script.read_bytes()).hexdigest(), "indexSha256": hashlib.sha256(index).hexdigest(), "models": rows}
            (corpus / 'report.json').write_text(json.dumps(report))
            with patch.dict(verify.__globals__, {"NATURALIST_SHA512": jar_hash, "selected_source_hashes": lambda: {"source": "hash"}}):
                self.assertEqual(29, len(verify(corpus, jar)))
                (corpus / 'model0' / 'fixture.geo.json').write_bytes(b'changed')
                with self.assertRaises(ValueError): verify(corpus, jar)
                (corpus / 'model0' / 'fixture.geo.json').write_bytes(b'model0')
                (corpus / 'index.html').write_text('changed')
                with self.assertRaises(ValueError): verify(corpus, jar)
                (corpus / 'index.html').write_bytes(index)
                skipped = xml.replace(b'/>', b'><skipped/></testcase>', 1)
                (corpus / 'model0' / 'junit.xml').write_bytes(skipped)
                report['models'][0]['junitSha256'] = hashlib.sha256(skipped).hexdigest()
                (corpus / 'report.json').write_text(json.dumps(report))
                with self.assertRaises(ValueError): verify(corpus, jar)

    def test_failed_world_pose_evidence_is_bound_and_finite(self):
        check = MODULE["world_pose_failure_evidence"]
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            manifest = root / "manifest.json"; manifest.write_text('{"capture":1}')
            result = root / "pose-parity.json"
            self.assertIsNone(check(result, manifest))
            value = {"schema": 1, "worldManifestSha256": hashlib.sha256(manifest.read_bytes()).hexdigest(),
                     "runtimeMatrixMaxAbsoluteError": {"root": 0.02, "arm": 0.04}}
            result.write_text(json.dumps(value))
            self.assertEqual(value["runtimeMatrixMaxAbsoluteError"], check(result, manifest))
            value["worldManifestSha256"] = "0" * 64
            result.write_text(json.dumps(value))
            with self.assertRaises(ValueError): check(result, manifest)
            value["worldManifestSha256"] = hashlib.sha256(manifest.read_bytes()).hexdigest()
            value["runtimeMatrixMaxAbsoluteError"]["root"] = 0.02
            value["featureMatrixMaxAbsoluteError"] = {"root": 0.03, "arm": 0.05}
            result.write_text(json.dumps(value))
            self.assertEqual(value["featureMatrixMaxAbsoluteError"], check(result, manifest, "featureMatrixMaxAbsoluteError"))
            with self.assertRaises(ValueError): check(result, manifest, "unrelated")
            value["worldManifestSha256"] = hashlib.sha256(manifest.read_bytes()).hexdigest()
            value["runtimeMatrixMaxAbsoluteError"]["root"] = float("nan")
            result.write_text(json.dumps(value))
            with self.assertRaises(ValueError): check(result, manifest)

    def test_freshness_detects_source_inventory_and_candidate_changes(self):
        assess = FRESHNESS["assess"]
        digest = hashlib.sha256(b"candidate").hexdigest()
        report = {"selectedSourcesStable": True, "selectedSourceHashes": {"a": "one"},
                  "candidateInputsStable": True, "candidateSnapshotHashes": {"fixture": digest}}
        helpers = {"selected_source_hashes": lambda: {"a": "one"}, "candidate_snapshot": lambda path: {"fixture": b"candidate"}}
        with patch.dict(assess.__globals__, {"acceptance": helpers}):
            self.assertEqual("current", assess(report, Path("report"), Path("candidate"))["status"])
            self.assertEqual("stale", assess(report, Path("report"))["status"])
            helpers["selected_source_hashes"] = lambda: {"a": "one", "new": "two"}
            self.assertEqual("stale", assess(report, Path("report"), Path("candidate"))["status"])
            helpers["selected_source_hashes"] = lambda: {"a": "one"}
            helpers["candidate_snapshot"] = lambda path: {"fixture": b"changed"}
            self.assertEqual("stale", assess(report, Path("report"), Path("candidate"))["status"])
            report["candidateInputsStable"] = False
            self.assertEqual("stale", assess(report, Path("report"), Path("candidate"))["status"])

    def test_missing_minecraft_runtime_reports_all_game_lanes_as_unrun(self):
        lanes = MODULE["unrun_minecraft_lanes"]()
        self.assertEqual({"minecraftFramebuffer", "minecraftLadder", "minecraftScaleLadder", "minecraftScaleMagnified", "minecraftWorld", "minecraftRainFog"}, {lane["task"] for lane in lanes})
        self.assertTrue(all(lane["status"] == "not_run" and lane["reason"] == "No Minecraft client Java supplied" for lane in lanes))
        self.assertTrue(all(not lane["failureDetails"] and not lane["cases"] for lane in lanes))

    def test_rain_fog_lane_rejects_missing_skipped_or_wrong_tests(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            check = MODULE['verify_rain_fog_junit']
            with self.assertRaises(ValueError):
                check(root)
            result = root / 'TEST-reference.xml'
            result.write_text('<testsuite><testcase name="wrong"/></testsuite>')
            with self.assertRaises(ValueError):
                check(root)
            result.write_text('<testsuite><testcase classname="de.bixilon.minosoft.gui.rendering.camera.fog.FogColorReferenceTest" name="rainy fog color matches the retained Minecraft sample()"><skipped/></testcase></testsuite>')
            with self.assertRaises(ValueError):
                check(root)
            result.write_text('<testsuite><testcase classname="de.bixilon.minosoft.gui.rendering.camera.fog.FogColorReferenceTest" name="rainy fog color matches the retained Minecraft sample()"/></testsuite>')
            self.assertEqual(check(root), hashlib.sha256(result.read_bytes()).hexdigest())

    def test_shaded_control_checks_the_actual_neutral_crop(self):
        class Capture:
            @staticmethod
            def digest(path):
                return hashlib.sha256(path.read_bytes()).hexdigest()
            @staticmethod
            def crop_center(source, destination):
                destination.write_bytes(source.read_bytes() + b"-crop")
            @staticmethod
            def compare_renderers(game, native):
                return {"game": Capture.digest(game), "native": Capture.digest(native)}

        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            full = root / "minecraft-explicit-mirror.png"; full.write_bytes(b"neutral")
            crop = root / "minecraft-matched-view.png"; Capture.crop_center(full, crop)
            native = root / "minosoft-matched-view.png"; native.write_bytes(b"native")
            view = {"imageSha256": Capture.digest(native)}
            manifest = {"explicitMirror": {"imageSha256": Capture.digest(full)},
                        "matchedView": {"minecraftCropSha256": Capture.digest(crop),
                                        "nativeImageSha256": Capture.digest(native),
                                        "comparison": Capture.compare_renderers(crop, native)}}
            verify = MODULE["verify_minecraft_shaded_control"]
            verify(Capture, root, manifest, view)
            crop.write_bytes(b"depth-probe-crop")
            manifest["matchedView"]["minecraftCropSha256"] = Capture.digest(crop)
            manifest["matchedView"]["comparison"] = Capture.compare_renderers(crop, native)
            with self.assertRaisesRegex(ValueError, "crop differs from source"):
                verify(Capture, root, manifest, view)

    def test_framebuffer_neutral_control_rejects_forged_or_insensitive_evidence(self):
        class Capture:
            @staticmethod
            def digest(path):
                return hashlib.sha256(path.read_bytes()).hexdigest()

            @staticmethod
            def crop_center(source, destination, offset=(0, 0)):
                destination.write_bytes(source.read_bytes() + str(offset).encode())

            @staticmethod
            def compare_renderers(game, native):
                return {"different": int(game.read_bytes() != native.read_bytes())}

            @staticmethod
            def require_scoped_unshaded_parity(positive, negative):
                if positive["different"] or not negative["different"]:
                    raise ValueError("negative control did not distinguish the shifted crop")

        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            full = root / "minecraft-unshaded.png"
            repeat = root / "minecraft-unshaded-repeat.png"
            full.write_bytes(b"scene"); repeat.write_bytes(full.read_bytes())
            neutral = root / "minecraft-unshaded-matched-view.png"
            shifted = root / "minecraft-unshaded-shifted-control.png"
            native = root / "minosoft-unshaded-matched-view.png"
            Capture.crop_center(full, neutral)
            Capture.crop_center(full, shifted, offset=(1, 1))
            native.write_bytes(neutral.read_bytes())
            manifest = {"unshadedControl": {"image": full.name, "repeatImage": repeat.name,
                        "imageSha256": Capture.digest(full), "repeatSha256": Capture.digest(repeat)},
                        "matchedView": {"minecraftUnshadedCropSha256": Capture.digest(neutral),
                        "nativeUnshadedSha256": Capture.digest(native), "unshadedComparison": {"different": 0},
                        "shiftedControl": {"offsetPixels": [1, 1], "imageSha256": Capture.digest(shifted),
                                           "comparison": {"different": 1}}}}
            view = {"unshadedSha256": Capture.digest(native)}
            verify = MODULE["verify_minecraft_neutral_control"]
            verify(Capture, root, manifest, view)
            shifted.write_bytes(b"forged")
            manifest["matchedView"]["shiftedControl"]["imageSha256"] = Capture.digest(shifted)
            with self.assertRaisesRegex(ValueError, "crop differs"):
                verify(Capture, root, manifest, view)
            Capture.crop_center(full, shifted, offset=(1, 1))
            manifest["matchedView"]["shiftedControl"]["imageSha256"] = Capture.digest(shifted)
            manifest["matchedView"]["shiftedControl"]["comparison"] = {"different": 0}
            with self.assertRaisesRegex(ValueError, "comparison differs"):
                verify(Capture, root, manifest, view)
            with patch.object(Capture, "compare_renderers", return_value={"different": 0}):
                with self.assertRaisesRegex(ValueError, "negative control"):
                    verify(Capture, root, manifest, view)
            repeat.write_bytes(b"different frame")
            with self.assertRaisesRegex(ValueError, "fingerprint differs"):
                verify(Capture, root, manifest, view)

    def test_mirror_control_is_derived_from_candidate_and_hash_bound(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            export = root / "candidate-export"; export.mkdir()
            render = root / "candidate-render"; render.mkdir()
            geometry = {"minecraft:geometry": [{"bones": [{"mirror": True, "cubes": [{}, {"mirror": False}]}]}]}
            (export / "fixture.geo.json").write_text(json.dumps(geometry), encoding="utf-8")
            geometry["minecraft:geometry"][0]["bones"][0]["cubes"][0]["mirror"] = True
            derived = render / "mirror-control.geo.json"
            derived.write_text(json.dumps(geometry), encoding="utf-8")
            image = render / "mirror-control-yaw-0.png"; image.write_bytes(b"image")
            digest = lambda data: hashlib.sha256(data).hexdigest()
            metadata = {"mirrorControl": {"geometrySha256": digest(derived.read_bytes()),
                                          "changedPaths": ["geometry.models[0].bones[0].cubes[0].mirror"],
                                          "differentPixels": {"yaw-0.png": 5}}}
            images = {image.name: digest(image.read_bytes())}
            verify = MODULE["verify_mirror_control"]
            verify(root, render, metadata, images, {"yaw-0.png"})
            geometry["minecraft:geometry"][0]["bones"][0]["cubes"][1]["mirror"] = True
            derived.write_text(json.dumps(geometry), encoding="utf-8")
            metadata["mirrorControl"]["geometrySha256"] = digest(derived.read_bytes())
            with self.assertRaisesRegex(ValueError, "derivation invalid"):
                verify(root, render, metadata, images, {"yaw-0.png"})
            geometry["minecraft:geometry"][0]["bones"][0]["cubes"][1]["mirror"] = False
            derived.write_text(json.dumps(geometry), encoding="utf-8")
            metadata["mirrorControl"]["geometrySha256"] = digest(derived.read_bytes())
            image.write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "evidence invalid"):
                verify(root, render, metadata, images, {"yaw-0.png"})

    def test_selected_sources_include_texture_audit_and_fixture_bytes(self):
        selected = MODULE["SOURCE_INPUTS"]
        self.assertIn("src/integration-test/kotlin/de/bixilon/minosoft/assets/model/generation/GeckoCandidateTextureAudit.kt", selected)
        root = "src/integration-test/resources/content_fidelity"
        for fixture in ("blockbench-gecko-rotation-ladder", "blockbench-gecko-bone-rotation-ladder", "blockbench-gecko-per-face", "blockbench-gecko-inherited-mirror", "blockbench-gecko-explicit-mirror"):
            for name in ("manifest.json", "source.bbmodel", "fixture.geo.json", "fixture.animation.json", "textures/texture-01.png"):
                self.assertIn(f"{root}/{fixture}/{name}", selected)
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "fixture.png"
            path.write_bytes(b"before")
            snapshot = MODULE["selected_source_hashes"]
            with patch.dict(snapshot.__globals__, {"ROOT": Path(temporary), "SOURCE_INPUTS": ("fixture.png",)}):
                before = snapshot()
                path.write_bytes(b"after")
                self.assertNotEqual(before, snapshot())
                path.unlink()
                with self.assertRaises(ValueError):
                    snapshot()

    def test_normal_precision_inventory_rejects_unpaired_or_nonfinite_samples(self):
        sample = {"view": "clip-2-sample-1.png", "quad": 0, "referenceQuad": 1, "transform": 16,
                  "localNormalAndShade": [0, 0.70710677, 0.7071068, 0.9000001],
                  "upstreamNormalAndShade": [0, 0.70710677, 0.70710677, 0.9],
                  "inputNormal": [0, 1, 0], "inputTransform": [0] * 16,
                  "inputUpstreamNormal": [0, 0.7071067, 0.7071067], "flatMask": 0}
        second = dict(sample, quad=1, referenceQuad=0)
        data = {"normalPrecisionSamples": [sample, second]}
        verify = MODULE["verify_normal_precision_samples"]
        verify(data, 2, sample["view"], [1, 0])
        second["referenceQuad"] = 1
        with self.assertRaisesRegex(ValueError, "identity"):
            verify(data, 2, sample["view"], [1, 0])
        second["referenceQuad"] = 0
        second["inputTransform"] = [float("nan")] * 16
        with self.assertRaisesRegex(ValueError, "values"):
            verify(data, 2, sample["view"], [1, 0])

    def test_firefly_snapshot_retains_glow_texture_and_hash(self):
        with tempfile.TemporaryDirectory() as temporary:
            jar = Path(temporary) / "naturalist.jar"
            png = b"\x89PNG\r\n\x1a\n" + b"\x00" * 8 + (2).to_bytes(4, "big") + (2).to_bytes(4, "big")
            glow = b"glow texture bytes"
            with zipfile.ZipFile(jar, "w") as archive:
                archive.writestr("assets/naturalist/geo/entity/firefly.geo.json", "{}")
                archive.writestr("assets/naturalist/animations/firefly.rp_anim.json", "{}")
                archive.writestr("assets/naturalist/textures/entity/firefly/firefly.png", png)
                archive.writestr("assets/naturalist/textures/entity/firefly/glow.png", glow)
            digest = hashlib.sha512(jar.read_bytes()).hexdigest()
            with patch.dict(MODULE["naturalist_geometry_snapshot"].__globals__, {"NATURALIST_SHA512": digest}):
                snapshot = MODULE["naturalist_geometry_snapshot"](jar)
            manifest = json.loads(snapshot["manifest.json"])
            self.assertEqual(snapshot["glow.png"], glow)
            self.assertEqual(manifest["files"]["glow.png"], hashlib.sha256(glow).hexdigest())
            self.assertEqual(manifest["sourcePaths"]["glow.png"], "assets/naturalist/textures/entity/firefly/glow.png")

    def test_real_mod_audit_rejects_unpinned_jar(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            jar = root / "unrelated.jar"
            jar.write_bytes(b"not the pinned artifact")
            with self.assertRaisesRegex(ValueError, "reference hash"):
                MODULE["audit_naturalist"](jar, root)
            self.assertFalse((root / "naturalist-renderer-bytecode.txt").exists())

    def test_cutout_visual_artifact_requires_all_untampered_frames(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            directory = root / "render" / "cutout"
            directory.mkdir(parents=True)
            frames = {}
            for renderer in ("minecraft", "minosoft", "translucent-minecraft", "translucent-minosoft", "eyes-minecraft", "eyes-minosoft"):
                for alpha in (0, 1, 25, 26, 128, 255):
                    name = f"{renderer}-alpha-{alpha}.png"
                    data = name.encode()
                    (directory / name).write_bytes(data)
                    frames[name] = hashlib.sha256(data).hexdigest()
            for name in ("eyes-color-minecraft.png", "eyes-color-minosoft.png", "eyes-color-white-control.png"):
                (directory / name).write_bytes(name.encode())
                frames[name] = hashlib.sha256(name.encode()).hexdigest()
            (directory / "index.html").write_text("comparison", encoding="utf-8")
            (directory / "manifest.json").write_text(json.dumps({"schema": 1, "kind": "gecko-cutout-alpha-gpu-control", "minecraftJarSha256": "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21", "frames": frames}), encoding="utf-8")
            self.assertEqual(64, len(MODULE["verify_cutout_comparison"](root)))
            control = directory / "eyes-color-white-control.png"
            original_control = control.read_bytes()
            control.write_bytes((directory / "eyes-color-minosoft.png").read_bytes())
            original_hash = frames["eyes-color-white-control.png"]
            frames["eyes-color-white-control.png"] = frames["eyes-color-minosoft.png"]
            (directory / "manifest.json").write_text(json.dumps({"schema": 1, "kind": "gecko-cutout-alpha-gpu-control", "minecraftJarSha256": "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21", "frames": frames}), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "negative control"):
                MODULE["verify_cutout_comparison"](root)
            control.write_bytes(original_control)
            frames["eyes-color-white-control.png"] = original_hash
            (directory / "manifest.json").write_text(json.dumps({"schema": 1, "kind": "gecko-cutout-alpha-gpu-control", "minecraftJarSha256": "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21", "frames": frames}), encoding="utf-8")
            (directory / "minecraft-alpha-25.png").write_bytes(b"tampered")
            with self.assertRaisesRegex(ValueError, "hash mismatch"):
                MODULE["verify_cutout_comparison"](root)

    def test_render_lane_requires_pinned_cutout_gpu_evidence(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            result = root / "TEST-render.xml"
            result.write_text('<testsuite><testcase name="render"/></testsuite>', encoding="utf-8")
            lane = MODULE["read_lane"](root, "geckoRenderTest")
            self.assertEqual("invalid", lane["status"])
            self.assertIn("glow", lane["reason"])
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE["MINECRAFT_CUTOUT_CONTROL"] + '</system-out></testsuite>', encoding="utf-8")
            self.assertEqual("invalid", MODULE["read_lane"](root, "geckoRenderTest")["status"])
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE["MINECRAFT_CUTOUT_CONTROL"] + MODULE["MINECRAFT_TRANSLUCENT_CONTROL"] + '</system-out></testsuite>', encoding="utf-8")
            self.assertEqual("invalid", MODULE["read_lane"](root, "geckoRenderTest")["status"])
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE["MINECRAFT_CUTOUT_CONTROL"] + MODULE["MINECRAFT_TRANSLUCENT_CONTROL"] + MODULE["GLOW_DEPTH_CONTROL"] + '</system-out></testsuite>', encoding="utf-8")
            self.assertEqual("invalid", MODULE["read_lane"](root, "geckoRenderTest")["status"])
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE["MINECRAFT_CUTOUT_CONTROL"] + MODULE["MINECRAFT_TRANSLUCENT_CONTROL"] + MODULE["MINECRAFT_EYES_CONTROL"] + MODULE["GLOW_DEPTH_CONTROL"] + '</system-out></testsuite>', encoding="utf-8")
            self.assertEqual("invalid", MODULE["read_lane"](root, "geckoRenderTest")["status"])
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE["MINECRAFT_CUTOUT_CONTROL"] + MODULE["MINECRAFT_TRANSLUCENT_CONTROL"] + MODULE["MINECRAFT_EYES_CONTROL"] + MODULE["RETAINED_EYES_CONTROL"] + MODULE["GLOW_DEPTH_CONTROL"] + '</system-out></testsuite>', encoding="utf-8")
            self.assertEqual("invalid", MODULE["read_lane"](root, "geckoRenderTest")["status"])
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE["MINECRAFT_CUTOUT_CONTROL"] + MODULE["MINECRAFT_TRANSLUCENT_CONTROL"] + MODULE["MINECRAFT_EYES_CONTROL"] + MODULE["MINECRAFT_EYES_COLOR_CONTROL"] + MODULE["RETAINED_EYES_CONTROL"] + MODULE["GLOW_DEPTH_CONTROL"] + '</system-out></testsuite>', encoding="utf-8")
            self.assertEqual("invalid", MODULE["read_lane"](root, "geckoRenderTest")["status"])
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE["MINECRAFT_CUTOUT_CONTROL"] + MODULE["MINECRAFT_TRANSLUCENT_CONTROL"] + MODULE["MINECRAFT_EYES_CONTROL"] + MODULE["MINECRAFT_EYES_COLOR_CONTROL"] + MODULE["RETAINED_EYES_CONTROL"] + MODULE["RETAINED_EYES_FOG_CONTROL"] + MODULE["GLOW_DEPTH_CONTROL"] + '</system-out></testsuite>', encoding="utf-8")
            self.assertEqual("invalid", MODULE["read_lane"](root, "geckoRenderTest")["status"])
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE["MINECRAFT_CUTOUT_CONTROL"] + MODULE["MINECRAFT_TRANSLUCENT_CONTROL"] + MODULE["MINECRAFT_EYES_CONTROL"] + MODULE["MINECRAFT_EYES_COLOR_CONTROL"] + MODULE["MINECRAFT_EYES_FOG_SHAPE_REFERENCE"] + MODULE["RETAINED_EYES_CONTROL"] + MODULE["RETAINED_EYES_FOG_CONTROL"] + MODULE["GLOW_DEPTH_CONTROL"] + '</system-out></testsuite>', encoding="utf-8")
            self.assertEqual("passed", MODULE["read_lane"](root, "geckoRenderTest")["status"])

    def test_cutout_fog_lane_requires_gpu_execution_marker(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            result = directory / 'TEST-cutout.xml'
            result.write_text('<testsuite><testcase name="render"/></testsuite>', encoding='utf-8')
            self.assertEqual(MODULE['read_lane'](directory, 'geckoCutoutFogParityTest')['status'], 'invalid')
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE['CUTOUT_FOG_CONTROL'] + '</system-out></testsuite>', encoding='utf-8')
            self.assertEqual(MODULE['read_lane'](directory, 'geckoCutoutFogParityTest')['status'], 'invalid')
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE['CUTOUT_FOG_CONTROL'] + MODULE['CUTOUT_CYLINDRICAL_FOG_CONTROL'] + '</system-out></testsuite>', encoding='utf-8')
            self.assertEqual(MODULE['read_lane'](directory, 'geckoCutoutFogParityTest')['status'], 'invalid')
            result.write_text('<testsuite><testcase name="render"/><system-out>' + MODULE['CUTOUT_FOG_CONTROL'] + MODULE['CUTOUT_CYLINDRICAL_FOG_CONTROL'] + MODULE['CUTOUT_PERSPECTIVE_FOG_CONTROL'] + '</system-out></testsuite>', encoding='utf-8')
            self.assertEqual(MODULE['read_lane'](directory, 'geckoCutoutFogParityTest')['status'], 'passed')

    def test_lanes_distinguish_missing_skipped_failure_and_success(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            read = MODULE["read_lane"]
            self.assertEqual("not_run", read(root, "geckoCoreTest")["status"])
            (root / "TEST-example.xml").write_text(
                '<testsuite><testcase name="passed"/><testcase name="skip"><skipped message="not covered"/></testcase>'
                '<testcase name="bad"><failure message="bad &lt;tag&gt;"/></testcase></testsuite>', encoding="utf-8")
            lane = read(root, "geckoCoreTest")
            self.assertEqual(("failed", 3, 1, 1), (lane["status"], lane["tests"], lane["failures"], lane["skipped"]))
            self.assertEqual("bad <tag>", lane["failureDetails"][0]["message"])
            self.assertEqual(["passed", "skipped", "failed"], [case["status"] for case in lane["cases"]])
            self.assertEqual("not covered", lane["cases"][1]["reason"])
            (root / "TEST-example.xml").write_text('<testsuite><testcase name="only"/></testsuite>', encoding="utf-8")
            self.assertEqual("passed", read(root, "geckoCoreTest")["status"])
            (root / "TEST-example.xml").write_text('<testsuite><testcase name="skip"><skipped/></testcase></testsuite>', encoding="utf-8")
            self.assertEqual("not_run", read(root, "geckoCoreTest")["status"])
            (root / "TEST-example.xml").write_text('<testsuite><testcase name="both"><skipped/><failure/></testcase></testsuite>', encoding="utf-8")
            self.assertEqual("failed", read(root, "geckoCoreTest")["status"])
            (root / "TEST-example.xml").write_text('<testsuite>', encoding="utf-8")
            self.assertEqual("invalid", read(root, "geckoCoreTest")["status"])

    def test_report_never_claims_complete_and_escapes_test_content(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            lane = root / "geckoCoreTest"
            lane.mkdir()
            (lane / "TEST-one.xml").write_text(
                '<testsuite><testcase name="&lt;script&gt;"><failure message="&lt;danger&gt;"/></testcase></testsuite>', encoding="utf-8")
            coverage = [{"area": "&lt;assets&gt;", "status": "partial", "remaining": "<unsafe>"}]
            report = MODULE["build_report"](root, False, 1, coverage)
            self.assertEqual("failed", report["status"])
            self.assertEqual("incomplete", report["compatibilityAssessment"])
            candidate_lanes = [lane for lane in report["lanes"] if lane["task"] in MODULE["CANDIDATE_LANES"]]
            self.assertEqual(6, len(candidate_lanes))
            self.assertTrue(all(lane["status"] == "not_run" and lane["reason"] == "No candidate supplied" for lane in candidate_lanes))
            page = MODULE["render_report"](report, False, False)
            self.assertNotIn("<script>", page)
            self.assertNotIn("<danger>", page)
            self.assertIn("&lt;script&gt;", page)
            self.assertIn("&lt;unsafe&gt;", page)
            self.assertNotIn("candidate-render/index.html", page)
            self.assertIn("candidate-render/index.html", MODULE["render_report"](report, False, False, True))
            report['minecraftWorld'] = {'blockFacingParityAvailable': True, 'blockLightReferenceAvailable': True}
            linked = MODULE['render_report'](report, False, False)
            self.assertIn('minecraft-world/block-facing-parity.json', linked)
            self.assertIn('minecraft-world/block-light-reference.json', linked)
            self.assertEqual("incomplete", MODULE["build_report"](root / "empty", False, 0, coverage)["status"])

    def test_candidate_alpha_and_findings_are_bounded_and_escaped(self):
        candidate = {"schema": 1, "status": "preflight-needs-review", "compatibilityAssessment": "incomplete",
                     "manifestSha256": "a" * 64, "features": ["material.transparent_pixels"],
                     "featureFindings": [{"path": "<texture>", "reason": "<review>"}],
                     "textureAlpha": {"textures/texture-01.png": {"opaque": 20, "transparent": 4, "partial": 0}}}
        summary = MODULE["candidate_summary"](candidate)
        report = MODULE["build_report"](Path("/missing"), True, 0, [])
        report["candidateAssessment"] = summary
        page = MODULE["render_report"](report, False, True)
        self.assertIn("20 opaque, 4 transparent", page)
        self.assertIn("&lt;texture&gt;", page)
        self.assertNotIn("<review>", page)
        candidate["textureAlpha"]["textures/texture-01.png"]["partial"] = -1
        with self.assertRaises(ValueError):
            MODULE["candidate_summary"](candidate)

    def test_candidate_preflight_is_bound_to_retained_snapshot(self):
        with tempfile.TemporaryDirectory() as temporary:
            report = Path(temporary) / "candidate.json"
            files = {"manifest.json": b"candidate manifest", "textures/texture-01.png": b"texture"}
            candidate = {"schema": 1, "status": "preflight-incomplete", "compatibilityAssessment": "incomplete",
                         "manifestSha256": hashlib.sha256(files["manifest.json"]).hexdigest(), "features": [],
                         "featureFindings": [], "textureAlpha": {"textures/texture-01.png": {"opaque": 1, "transparent": 0, "partial": 0}}}
            verify = MODULE["verify_candidate_preflight"]
            with self.assertRaisesRegex(ValueError, "missing"):
                verify(report, files)
            report.write_text(json.dumps(candidate), encoding="utf-8")
            self.assertEqual(verify(report, files)["status"], "preflight-incomplete")
            candidate["manifestSha256"] = "a" * 64
            report.write_text(json.dumps(candidate), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "manifest hash"):
                verify(report, files)
            candidate["manifestSha256"] = hashlib.sha256(files["manifest.json"]).hexdigest()
            candidate["textureAlpha"] = {}
            report.write_text(json.dumps(candidate), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "texture inventory"):
                verify(report, files)
            candidate["textureAlpha"] = {"textures/texture-01.png": {"opaque": 0, "transparent": 1, "partial": 0}}
            report.write_text(json.dumps(candidate), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "hides review"):
                verify(report, files)
            candidate["status"] = "preflight-needs-review"
            report.write_text(json.dumps(candidate), encoding="utf-8")
            self.assertEqual(verify(report, files)["status"], "preflight-needs-review")

    def test_glow_reference_is_bound_to_inputs_and_outputs(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            directory = root / "naturalist-alligator-glow"
            directory.mkdir()
            files = {"textures/texture-01.png": b"base", "glowmask.png": b"mask"}
            png = b"\x89PNG\r\n\x1a\n" + b"\x00" * 8 + (2).to_bytes(4, "big") + (2).to_bytes(4, "big")
            for name in ("upstream-base.png", "upstream-glow.png", "minosoft-base.png", "minosoft-glow.png"):
                (directory / name).write_bytes(png)
            (directory / "index.html").write_text("glow", encoding="utf-8")
            digest = lambda value: hashlib.sha256(value).hexdigest()
            metadata = {"schema": 1, "width": 2, "height": 2, "selectedPixels": 1,
                        "baseSha256": digest(files["textures/texture-01.png"]), "maskSha256": digest(files["glowmask.png"]),
                        "upstreamBaseSha256": digest(png), "upstreamGlowSha256": digest(png),
                        "minosoftBaseSha256": digest(png), "minosoftGlowSha256": digest(png)}
            (directory / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            verify = MODULE["verify_glow_reference"]
            self.assertEqual(verify(root, files), digest((directory / "manifest.json").read_bytes()))
            files["glowmask.png"] = b"changed"
            with self.assertRaisesRegex(ValueError, "input mismatch"):
                verify(root, files)
            files["glowmask.png"] = b"mask"
            (directory / "upstream-glow.png").write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "missing or changed"):
                verify(root, files)

    def test_glow_visual_evidence_requires_visible_and_intact_frames(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            render = root / "candidate-render"; render.mkdir()
            glow = root / "naturalist-alligator-glow"; glow.mkdir()
            fixture = root / "naturalist-alligator"; fixture.mkdir()
            (glow / "manifest.json").write_bytes(b"glow manifest")
            (fixture / "glowmask.png").write_bytes(b"mask")
            source = b"vertices"
            (root / "candidate-reference-vertices.json").write_bytes(source)
            (render / "reference-vertices.json").write_bytes(source)
            frames = {name: name.encode() for name in ("yaw-0.png", "upstream-yaw-0.png", "glow-native-yaw-0.png", "glow-upstream-yaw-0.png", "glow-base-only-yaw-0.png")}
            for name, data in frames.items(): (render / name).write_bytes(data)
            digest = lambda value: hashlib.sha256(value).hexdigest()
            metadata = {"referenceVerticesSha256": digest(source), "views": [{"image": "yaw-0.png"}],
                        "gpuUniformReadback": {"frames":1,"floatsPerFrame":48,"bitExact":True,"scope":"isolated OpenGL candidate buffer readback before drawing; not live GPU capture"},
                        "images": {name: digest(data) for name, data in frames.items()},
                        "inputs": {"glowmask.png": digest(b"mask")}, "glowReferenceManifestSha256": digest(b"glow manifest"),
                        "glowVisiblePixels": {"yaw-0.png": 2}, "glowDifferentPixels": {"yaw-0.png": 0}}
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            verify = MODULE["verify_candidate_reference"]
            self.assertEqual(digest(source), verify(root, require_glow=True))
            metadata["glowVisiblePixels"]["yaw-0.png"] = 0
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "no visible"):
                verify(root, require_glow=True)
            metadata["glowVisiblePixels"]["yaw-0.png"] = 2
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            (render / "glow-native-yaw-0.png").write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "missing or changed"):
                verify(root, require_glow=True)

    def test_paired_candidate_reference_is_hash_checked(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            render = root / "candidate-render"
            render.mkdir()
            source = b"reference vertices"
            (root / "candidate-reference-vertices.json").write_bytes(source)
            (render / "reference-vertices.json").write_bytes(source)
            frames = {"yaw-0.png": b"local", "upstream-yaw-0.png": b"reference"}
            for name, data in frames.items():
                (render / name).write_bytes(data)
            metadata = {"referenceVerticesSha256": hashlib.sha256(source).hexdigest(),
                        "views": [{"image": "yaw-0.png"}],
                        "gpuUniformReadback": {"frames":1,"floatsPerFrame":48,"bitExact":True,"scope":"isolated OpenGL candidate buffer readback before drawing; not live GPU capture"},
                        "images": {name: hashlib.sha256(data).hexdigest() for name, data in frames.items()}}
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            self.assertEqual(hashlib.sha256(source).hexdigest(), MODULE["verify_candidate_reference"](root))
            metadata["experimentalGameDepth"] = {"guiScale": 4}
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Experimental game-depth shader"):
                MODULE["verify_candidate_reference"](root)
            del metadata["experimentalGameDepth"]
            metadata["experimentalLadderCamera"] = "borrowed"
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Borrowed fixture camera"):
                MODULE["verify_candidate_reference"](root)
            del metadata["experimentalLadderCamera"]
            metadata["experimentalFullViewport"] = {"width": 1708, "height": 960}
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Experimental full viewport"):
                MODULE["verify_candidate_reference"](root)
            del metadata["experimentalFullViewport"]
            metadata["experimentalWaveUvProbe"] = True
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Experimental wave UV probe"):
                MODULE["verify_candidate_reference"](root)
            del metadata["experimentalWaveUvProbe"]
            cpu = b"cpu local"
            (render / "cpu-local-yaw-0.png").write_bytes(cpu)
            metadata["images"]["cpu-local-yaw-0.png"] = hashlib.sha256(cpu).hexdigest()
            metadata["cpuLocalDiagnostics"] = {"yaw-0.png": {"nativePixels": 2, "upstreamPixels": 0, "maximumMatchedUvDifference": 0.0, "matchedQuadCount": 1, "oppositeDiagonalQuadCount": 0}}
            metadata["isolatedQuadDifferences"] = []
            metadata["isolatedSampleProbes"] = []
            metadata["isolatedVertexProbes"] = []
            metadata["isolatedProbeView"] = "yaw-0.png"
            metadata["referenceNativeOrderVsNativePixels"] = 0
            metadata["referenceNativeOrderVsUpstreamPixels"] = 0
            metadata["nativeToReferenceQuadOrder"] = [0]
            (render / "reference-native-order.png").write_bytes(b"ordered")
            metadata["images"]["reference-native-order.png"] = hashlib.sha256(b"ordered").hexdigest()
            metadata["probeTextureArrayWidth"] = 32
            metadata["probeTextureArrayHeight"] = 96
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            self.assertEqual(hashlib.sha256(source).hexdigest(), MODULE["verify_candidate_reference"](root, require_cpu_local=True))
            with self.assertRaisesRegex(ValueError, "normal precision samples missing"):
                MODULE["verify_candidate_reference"](root, require_cpu_local=True, require_candidate_normals=True)
            metadata["isolatedQuadDifferences"] = [{"nativeQuad": 0, "upstreamQuad": 0, "transformId": 1, "transformPath": "root/wing", "differentPixels": 1, "alternateDiagonalDifferentPixels": 0}]
            metadata["isolatedSampleProbes"] = [{"nativeQuad": 0, "x": 10, "y": 12, "native": [0.1, 0.2, 0.0, 1.0], "upstream": [0.1, 0.2, 1.0, 1.0]}]
            metadata["isolatedVertexProbes"] = [{"nativeQuad": 0, "vertex": i, "upstreamVertex": i, "cpuPosition": [0.0] * 3, "upstreamPosition": [0.0] * 3, "gpuWorldAndClip": [0.0] * 8} for i in range(4)]
            for name in ("isolated-native-0.png", "isolated-upstream-0.png", "isolated-alternate-diagonal-0.png"):
                (render / name).write_bytes(name.encode())
                metadata["images"][name] = hashlib.sha256(name.encode()).hexdigest()
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            self.assertEqual(hashlib.sha256(source).hexdigest(), MODULE["verify_candidate_reference"](root, require_cpu_local=True))
            metadata["isolatedSampleProbes"][0]["native"][2] = float("nan")
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "sample values"):
                MODULE["verify_candidate_reference"](root, require_cpu_local=True)
            metadata["isolatedSampleProbes"][0]["native"][2] = 0.0
            (render / "manifest.json").write_text(json.dumps(metadata), encoding="utf-8")
            (render / "isolated-native-0.png").write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "Isolated quad image"):
                MODULE["verify_candidate_reference"](root, require_cpu_local=True)
            (render / "isolated-native-0.png").write_bytes(b"isolated-native-0.png")
            (render / "cpu-local-yaw-0.png").write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "image missing or changed"):
                MODULE["verify_candidate_reference"](root, require_cpu_local=True)
            (render / "upstream-yaw-0.png").write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "image missing or changed"):
                MODULE["verify_candidate_reference"](root)
            (render / "upstream-yaw-0.png").write_bytes(frames["upstream-yaw-0.png"])
            (render / "reference-vertices.json").write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "not retained exactly"):
                MODULE["verify_candidate_reference"](root)

    def test_candidate_snapshot_checks_hashes_and_rejects_unsafe_texture_paths(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            files = {"source.bbmodel": b"source", "fixture.geo.json": b"geometry", "fixture.animation.json": b"animation"}
            for name, data in files.items():
                (root / name).write_bytes(data)
            manifest = {"schema": 1, "files": {name: hashlib.sha256(data).hexdigest() for name, data in files.items()}, "textures": []}
            (root / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
            snapshot = MODULE["candidate_snapshot"](root)
            self.assertEqual(b"geometry", snapshot["fixture.geo.json"])
            (root / "fixture.geo.json").write_bytes(b"changed")
            self.assertEqual(b"geometry", snapshot["fixture.geo.json"])
            with self.assertRaisesRegex(ValueError, "hash mismatch"):
                MODULE["candidate_snapshot"](root)
            manifest["textures"] = [{"path": "../../outside.png"}]
            (root / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "texture path"):
                MODULE["candidate_snapshot"](root)
            (root / "fixture.geo.json").write_bytes(files["fixture.geo.json"])
            external = root / "external"
            external.mkdir()
            (external / "texture-01.png").write_bytes(b"image")
            manifest["textures"] = [{"path": "textures/texture-01.png"}]
            manifest["files"]["textures/texture-01.png"] = hashlib.sha256(b"image").hexdigest()
            (root / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
            try:
                (root / "textures").symlink_to(external, target_is_directory=True)
            except OSError:
                self.skipTest("Symbolic links unavailable")
            with self.assertRaisesRegex(ValueError, "symbolic link"):
                MODULE["candidate_snapshot"](root)

    def test_coverage_is_read_from_ledger_and_unknown_status_is_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            ledger = Path(temporary) / "coverage.md"
            ledger.write_text("| Area | Status | Existing | Remaining |\n| --- | --- | --- | --- |\n| Face | Partial | old | work |\n", encoding="utf-8")
            self.assertEqual([{"area": "Face", "status": "partial", "remaining": "work"}], MODULE["read_coverage"](ledger))
            ledger.write_text("| Face | mysterious | old | work |\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                MODULE["read_coverage"](ledger)


if __name__ == "__main__":
    unittest.main()
