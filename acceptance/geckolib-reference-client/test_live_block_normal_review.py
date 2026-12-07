import copy
import unittest
import json
import tempfile
from pathlib import Path

import live_block_normal_review as review


class LiveBlockNormalReviewTest(unittest.TestCase):
    def test_candidate_phase_comparison_rejects_incomplete_or_invalid_samples(self):
        gpu={'matchedNativeSamples':[{'referenceQuad':i,'minecraftShade':.5,'candidatePackedShade':.5} for i in range(12)],
             'liveDrawMatrixProbe':{'samples':[{'referenceQuad':i,'candidateShade':.6} for i in range(12)]}}
        result=review.compare_candidate_phases(gpu)
        self.assertEqual(result['gamePhaseFacesDifferentOver005'],0)
        self.assertAlmostEqual(result['liveVsGamePhaseMaxShadeDifference'],.1)
        self.assertEqual(len(result['faces']),12)
        self.assertEqual(result['faces'][0]['candidateGamePhaseShade'],.5)
        self.assertAlmostEqual(result['faces'][0]['liveMinusGamePhase'],.1)
        gpu['liveDrawMatrixProbe']['samples'][0]['candidateShade']=float('nan')
        with self.assertRaises(ValueError): review.compare_candidate_phases(gpu)
        gpu['liveDrawMatrixProbe']['samples'].pop()
        with self.assertRaises(ValueError): review.compare_candidate_phases(gpu)

    def test_gpu_replay_checks_samples_and_input_hashes(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp); (root/'manifest.json').write_text(json.dumps({'blockLightUniforms':{'directions':[[1,0,0],[-1,0,0]]}})); (root/'live-block-result.json').write_text('{}')
            pair=root/'pairs.json'; pair.write_text('{}'); junit=root/'junit.xml'
            junit.write_text('<testsuite tests="1" failures="0" errors="0" skipped="0"/>')
            paths={'vertexShaderSha256':'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/vertex.glsl',
                   'shadeShaderSha256':'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/shade.glsl',
                   'bufferShaderSha256':'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/buffer.glsl',
                   'testSourceSha256':'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoBlockLightReferenceTest.kt',
                   'probeSourceSha256':'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoSkeletalVertexShadeProbe.kt',
                   'candidateSourceSha256':'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoWorldNormalCandidateProbe.kt'}
            faces=[{'referenceQuad':i,'nativeQuad':i,'transformId':1,'nativeShade':.6,'gameShade':.4,'gamePackedNormal':[0,127,0]} for i in range(12)]
            samples=[{**face,'unshadedControl':1.,'candidateRawNormal':[0,1,0],'candidatePackedNormal':[0,1,0],'candidateShade':.4} for face in faces]
            probe={key:review.capture.digest(review.capture.ROOT/path) for key,path in paths.items()}
            probe.update(liveResultSha256=review.capture.digest(root/'live-block-result.json'),pairSha256=review.capture.digest(pair),samples=samples)
            data={'worldManifestSha256':review.capture.digest(root/'manifest.json'),'liveDrawMatrixProbe':probe}
            gpu=root/'gpu.json'; gpu.write_text(json.dumps(data))
            self.assertEqual(review.verify_gpu(gpu,junit,root,pair,{'faces':faces})['comparedFaces'],12)
            samples[0]['candidateShade']=.6; gpu.write_text(json.dumps(data))
            with self.assertRaises(ValueError): review.verify_gpu(gpu,junit,root,pair,{'faces':faces})
            samples[0]['candidateShade']=.4
            samples[0]['nativeShade']=.7; gpu.write_text(json.dumps(data))
            with self.assertRaises(ValueError): review.verify_gpu(gpu,junit,root,pair,{'faces':faces})
            samples[0]['nativeShade']=.6; probe['shadeShaderSha256']='changed'; gpu.write_text(json.dumps(data))
            with self.assertRaises(ValueError): review.verify_gpu(gpu,junit,root,pair,{'faces':faces})

    def test_replays_matrices_and_reports_shading_difference(self):
        matrix = [1,0,0,0, 0,1,0,0, 0,0,1,0, 2,3,4,1]
        vertices = [[0,0,0,0,0], [1,0,0,1,0], [1,1,0,1,1], [0,1,0,0,1]]
        pairs = {'pairs':[{'referenceQuad':i,'nativeQuad':i,'nativeInput':{'transformId':1,'vertices':vertices,
                          'localNormal':[0,1,0],'normalMask':0}} for i in range(12)]}
        manifest = {'drawMatrices':{'columnMajor':{'IViewRotMat':[1,0,0,0,1,0,0,0,1]}},
                    'placedVertices':{'vertices':vertices*12}, 'placedNormals':{'packedNormals':[[0,127,0]]*48},
                    'blockLightUniforms':{'directions':[[1,0,0],[-1,0,0]]}}
        evidence = {'animationComparison':{'phaseDifferenceSeconds':.01,
                    'nativeRenderTransforms':{'root':{'transformId':1,'columnMajor':matrix}}}}
        result = review.summarize(manifest,evidence,pairs)
        self.assertEqual(result['maxVertexUvError'],0)
        self.assertEqual(result['facesDifferentOver005'],12)
        self.assertAlmostEqual(result['faces'][0]['nativeShade'],1.)
        self.assertAlmostEqual(result['faces'][0]['gameShade'],.4)
        changed=copy.deepcopy(evidence); changed['animationComparison']['nativeRenderTransforms']['root']['columnMajor'][5]=0
        with self.assertRaisesRegex(ValueError,'Singular'): review.summarize(manifest,changed,pairs)


if __name__ == '__main__': unittest.main()
