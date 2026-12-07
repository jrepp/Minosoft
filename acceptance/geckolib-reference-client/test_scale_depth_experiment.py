import copy
import json
import tempfile
from pathlib import Path
import unittest
from unittest.mock import patch

import scale_depth_experiment as experiment


class DepthProbeTest(unittest.TestCase):
    def test_local_order_inventory_rejects_changed_evidence(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp); image = root/'native-local-order-pose.png'; image.write_bytes(b'local')
            (root/'upstream-pose.png').write_bytes(b'reference')
            manifest = {'views':[{'image':'pose.png'}], 'images':{image.name:experiment.capture.digest(image)},
                        'nativeLocalOrderDifferentPixels':{'pose.png':0}}
            with patch.object(experiment.capture,'image_difference',return_value={'differentPixels':0}):
                self.assertIn(('nativeLocal','native-local-order-'), experiment.comparison_sources(manifest,root))
                image.write_bytes(b'changed')
                with self.assertRaisesRegex(ValueError,'local-order image'): experiment.comparison_sources(manifest,root)

    def test_quad_matrix_replay_rejects_changed_reference_inputs(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp); reference=root/'reference.json'; junit=root/'reference.xml'; image=root/'reference-quad-matrix.png'
            vertex=[0,0,0,0,0]; matrix=[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]
            reference.write_text(json.dumps({'frames':{'clip-12-sample-3.png':[vertex]*48},'frameInfo':{'clip-12-sample-3.png':{'clip':'test','seconds':.5}}}))
            junit.write_text('<testsuite tests="1" failures="0" errors="0" skipped="0"/>'); image.write_bytes(b'image')
            sources=experiment.capture.ROOT/'src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko'
            stage={'schema':1,'view':'clip-12-sample-3.png','referenceSha256':experiment.capture.digest(reference),
                   'captureSourceSha256':experiment.capture.digest(sources/'GeckoUpstreamControllerTest.kt'),
                   'rendererObserverSha256':experiment.capture.digest(sources/'GeckoBakedGeometryReferenceTest.kt'),
                   'faces':[{'referenceQuad':i,'matrixColumnMajor':matrix,'localVertices':[vertex]*4} for i in range(12)]}
            stage_path=root/'reference-quad-inputs.json'; stage_path.write_text(json.dumps(stage))
            control={'image':image.name,'inputSha256':experiment.capture.digest(stage_path),'referencePixels':0,'cpuLocalPixels':0}
            manifest={'referenceQuadMatrixControl':control,'images':{image.name:experiment.capture.digest(image)}}
            with patch.object(experiment.capture,'pixels',return_value=(256,256,4,[])), patch.object(experiment.capture,'image_difference',return_value={'differentPixels':0}):
                self.assertEqual(experiment.quad_matrix_control(manifest,root,reference,junit)['referencePixels'],0)
                with self.assertRaises(ValueError): experiment.quad_matrix_control(manifest,root,reference,None)
                basis=[-1,0,0,0,0,1,0,0,0,0,-1,0,0,0,0,1]
                stage['faces'][6]['boneMatrixColumnMajor']=matrix
                stage['faces'][6]['boneStages']={'bone':'arm','sequentialMatrixColumnMajor':matrix}
                stage['nativeSequentialControl']={'bone':'arm','clip':'test','seconds':.5,'matrixColumnMajor':basis}
                stage_path.write_text(json.dumps(stage)); control['inputSha256']=experiment.capture.digest(stage_path)
                seq=root/'native-sequential-bone.png'; seq.write_bytes(b'sequential')
                manifest['images'][seq.name]=experiment.capture.digest(seq)
                manifest['nativeSequentialBoneControl']={'image':seq.name,'inputSha256':control['inputSha256'],'referencePixels':0,'nativePixels':0}
                manifest['isolatedVertexProbes']=[{'nativeQuad':6,'transformColumnMajor':basis}]
                self.assertEqual(experiment.quad_matrix_control(manifest,root,reference,junit)['nativeSequential']['sequentialMatrixMaxDifference'],0)
                manifest['nativeSequentialBoneControl']['referencePixels']=1
                with self.assertRaisesRegex(ValueError,'image comparison differs'): experiment.quad_matrix_control(manifest,root,reference,junit)
                manifest['nativeSequentialBoneControl']['referencePixels']=0
                stage['nativeCombinedCubeControls']=[{'firstReferenceQuad':i*6,'quadCount':6,'matrixColumnMajor':matrix} for i in range(2)]
                stage_path.write_text(json.dumps(stage)); control['inputSha256']=experiment.capture.digest(stage_path)
                manifest['nativeSequentialBoneControl']['inputSha256']=control['inputSha256']
                cube=root/'native-generated-cube-matrices.png'; cube.write_bytes(b'cube')
                manifest['images'][cube.name]=experiment.capture.digest(cube)
                manifest['nativeCombinedCubeControl']={'image':cube.name,'inputSha256':control['inputSha256'],'referencePixels':0,'nativePixels':0}
                manifest['nativeCubeTranslationControls']=[]
                for axes in ('x','y','z','xyz'):
                    path=root/f'native-cube-translation-{axes}.png';path.write_bytes(axes.encode())
                    manifest['images'][path.name]=experiment.capture.digest(path)
                    manifest['nativeCubeTranslationControls'].append({'axes':axes,'image':path.name,'referencePixels':0,'nativePixels':0})
                self.assertEqual(len(experiment.quad_matrix_control(manifest,root,reference,junit)['nativeCombinedCube']['translationControls']),4)
                manifest['nativeCubeTranslationControls'][2]['nativePixels']=1
                with self.assertRaisesRegex(ValueError,'translation control comparison'): experiment.quad_matrix_control(manifest,root,reference,junit)
                manifest['nativeCubeTranslationControls'][2]['nativePixels']=0
                stage['faces'][0]['matrixColumnMajor']=[0]*16; stage['faces'][0]['matrixColumnMajor'][12]=1
                stage_path.write_text(json.dumps(stage)); control['inputSha256']=experiment.capture.digest(stage_path)
                with self.assertRaisesRegex(ValueError,'vertex differs'): experiment.quad_matrix_control(manifest,root,reference,junit)

    def test_hybrid_checks_inventory_hash_and_pixel_counts(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp); names=[f'hybrid-reference-face-{i}.png' for i in range(12)] + ['hybrid-reference-faces-6-8.png']
            for name in names: (root/name).write_bytes(name.encode())
            images={name:experiment.capture.digest(root/name) for name in names}
            rows=[{'referenceQuad':i,'referencePixels':2,'cpuLocalPixels':2} for i in range(12)]
            data={'images':images,'hybridReferenceFaces':rows,'hybridCombinedFaces':{'referenceQuads':[6,8],'referencePixels':2,'cpuLocalPixels':2}}
            with patch.object(experiment.capture,'pixels',return_value=(256,256,4,[])), patch.object(experiment.capture,'image_difference',return_value={'differentPixels':2}):
                self.assertEqual(len(experiment.hybrid_faces(data,root)),12)
                self.assertEqual(experiment.hybrid_combined(data,root)['referencePixels'],2)
                rows[0]['referencePixels']=3
                with self.assertRaises(ValueError): experiment.hybrid_faces(data,root)
                rows[0]['referencePixels']=2
                (root/names[-1]).write_bytes(b'changed')
                with self.assertRaises(ValueError): experiment.hybrid_combined(data,root)

    def setUp(self):
        self.probes = []
        for face in range(12):
            self.probes.append({'nativeQuad':face, 'x':0, 'y':0,
                                'nativeDepth':0.2 if face == 2 else 1.0,
                                'referenceDepth':0.3 if face == 3 else 1.0,
                                'nativeColor':-65536 if face == 2 else -16777216,
                                'referenceColor':-16711936 if face == 3 else -16777216})
        self.manifest = {'isolatedCompositeDepthProbes':self.probes}

    @staticmethod
    def pixels(path):
        name = path.name
        red, green, black = (255,0,0,255), (0,255,0,255), (0,0,0,255)
        value = black
        if name == 'clip-12-sample-3.png' or name == 'isolated-native-2.png': value = red
        if name == 'upstream-clip-12-sample-3.png' or name == 'isolated-upstream-3.png': value = green
        return 256,256,4,[bytes(value + black*255)] + [bytes(black*256)]*255

    def run_probe(self, manifest):
        with patch.object(experiment.capture,'pixels',side_effect=self.pixels):
            return experiment.depth_probes(manifest,Path('/unused'))

    def test_reconstructs_composite_winners(self):
        self.assertEqual(self.run_probe(self.manifest), {'differentCompositePixels':1,
                         'reconstructed':{'native':1,'reference':1},
                         'winners':[{'nativeQuad':2,'referenceQuad':3,'pixels':1}]})

    def test_missing_or_duplicate_face_fails_closed(self):
        for probes in (self.probes[:-1], self.probes + self.probes[:1]):
            with self.subTest(probes=len(probes)), self.assertRaises(ValueError):
                self.run_probe({'isolatedCompositeDepthProbes':probes})

    def test_changed_color_and_invalid_depth_fail_closed(self):
        for key,value in (('nativeColor',0),('referenceDepth',float('nan'))):
            manifest = copy.deepcopy(self.manifest)
            manifest['isolatedCompositeDepthProbes'][2][key] = value
            with self.subTest(key=key), self.assertRaises(ValueError): self.run_probe(manifest)


if __name__ == '__main__': unittest.main()
