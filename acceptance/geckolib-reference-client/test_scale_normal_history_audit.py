# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import scale_normal_history_audit as audit


class ScaleNormalHistoryAuditTest(unittest.TestCase):
    def test_gpu_verifier_rejects_changed_or_missing_faces(self):
        with TemporaryDirectory() as temporary:
            root=Path(temporary); ref=root/'ref'; stage=root/'stage'; junit=root/'junit'; light=root/'light'; gpu=root/'gpu'
            for path in (ref,stage,light): path.write_text('{}')
            junit.write_text('<testsuite name="de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoScaleNormalHistoryGpuTest" tests="1" failures="0" errors="0" skipped="0"><testcase classname="de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoScaleNormalHistoryGpuTest" name="replayLayeredScaleNormals"/></testsuite>')
            frames={}; packed={}; rows=[]; samples=[]; packed_samples=[]
            for frame_index in range(68):
                name=f'f{frame_index}'; frames[name]=[]; packed[name]=[]
                for quad in range(12):
                    normal=list(audit.AXES[quad%6]); frames[name].extend([[0,0,0,0,0]+normal for _ in range(4)])
                    packed[name].extend([[127*x for x in normal] for _ in range(4)])
                    history='positive scale' if frame_index<45 else 'zero scale' if frame_index<57 else 'reflected scale'
                    rows.append({'frame':name,'quad':quad,'history':history,'reconstructionEligible':frame_index<45 or frame_index==57,'nativeStatus':'compared'})
                    if frame_index<45 or frame_index==57: samples.append({'frame':name,'quad':quad,'raw':normal.copy(),'packed':normal.copy(),'maxRawError':0.,'maxPackedError':0.})
                    packed_samples.append({'frame':name,'quad':quad,'packedNormal':[127*x for x in normal],'shade':audit.reference_light(normal),'productionShade':.5,'nativeStreamShade':audit.reference_light(normal),'nativeCubeMatrixPacked':normal.copy(),'nativeCubeMatrixShade':audit.reference_light(normal)})
            native_rows=[{'view':f'f{i}','cube':cube,'nativeAppliedScale':[1,1,1]} for i in range(68) for cube in (0,1)]
            bones=[{'view':f'f{i}','bone':bone,'isolatedScale':[1,0,0,0,1,0,0,0,1]} for i in range(68) for bone in ('root','arm')]
            stage.write_text(json.dumps({'nativeCubes':native_rows,'boneNormals':bones}))
            source=audit.stages.ROOT/'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko'
            shader_root=audit.stages.ROOT/'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal'
            data={'productionProbeSourceSha256':audit.stages.digest(source/'GeckoSkeletalVertexShadeProbe.kt'),
                  **{'production'+name+'Sha256':audit.stages.digest(shader_root/file) for name,file in [('Vertex','vertex.glsl'),('Buffer','buffer.glsl'),('Shade','shade.glsl')]},
                  'referenceSha256':audit.stages.digest(ref),'stagesSha256':audit.stages.digest(stage),'lightSha256':audit.stages.digest(light),
                  'testSourceSha256':audit.stages.digest(source/'GeckoScaleNormalHistoryGpuTest.kt'),
                  'candidateSourceSha256':audit.stages.digest(source/'GeckoWorldNormalCandidateProbe.kt'),
                  'packedLightProbeSourceSha256':audit.stages.digest(source/'GeckoCapturedNormalLightProbe.kt'),
                  'matrixProbeSourceSha256':audit.stages.digest(source/'GeckoCapturedMatrixLightProbe.kt'),
                  'operationSourceSha256':audit.stages.digest(audit.stages.ROOT/'src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoNormalMatrix.kt'),
                  'nativeRotationSourceSha256':audit.stages.digest(audit.stages.ROOT/'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt'),
                  'normalPackingSourceSha256':audit.stages.digest(audit.stages.ROOT/'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLocalPositionDraw.kt'),
                  'operationSamples':[{'frame':f'f{i}','bone':bone,'parentSource':'native-hierarchy','treeSource':'evaluated-transform-tree','scaleSource':'native','scaleFactors':[1,1,1]} for i in range(68) for index,bone in enumerate(('root','arm'))],
                  'packedLightSamples':packed_samples, 'packedLightControls':[audit.reference_light([0,1,0]),audit.reference_light([0,-1,0])],
                  'comparedFaces':552,'ineligibleFaces':264,'negativeControls':1,'samples':samples}
            reference={'frames':frames,'packedNormals':packed}; gpu.write_text(json.dumps(data))
            self.assertEqual(audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)['comparedFaces'],552)
            data['packedLightSamples'][0]['nativeStreamShade']=0.; gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'normal stream shader differs'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['packedLightSamples'][0]['nativeStreamShade']=audit.reference_light([-1,0,0])
            data['operationSamples'][0]['scaleFactors'][0]=.5; gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'scale factor bits differ'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['operationSamples'][0]['scaleFactors'][0]=1
            data['operationSamples'][0]['treeSource']='reference'; gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'operation replay inventory'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['operationSamples'][0]['treeSource']='evaluated-transform-tree'
            data['operationSamples'][0]['parentSource']='reference'; gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'operation replay inventory'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['operationSamples'][0]['parentSource']='native-hierarchy'
            data['operationSamples'].pop(); gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'operation replay inventory'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['operationSamples'].append({'frame':'f67','bone':'arm','parentSource':'native-hierarchy','treeSource':'evaluated-transform-tree','scaleSource':'native','scaleFactors':[1,1,1]})
            junit.write_text('<testsuite tests="1" failures="0" errors="0" skipped="0"/>')
            with self.assertRaisesRegex(ValueError,'did not pass'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            junit.write_text('<testsuite name="de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoScaleNormalHistoryGpuTest" tests="1" failures="0" errors="0" skipped="0"><testcase classname="de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoScaleNormalHistoryGpuTest" name="replayLayeredScaleNormals"/></testsuite>')
            data['packedLightSamples'][0]['nativeCubeMatrixPacked']=[0,0,0]; gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'Native cube matrix GPU replay differs'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['packedLightSamples'][0]['nativeCubeMatrixPacked']=[-1,0,0]
            data['packedLightSamples'][0]['productionShade']=None; gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'Malformed production shade'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['packedLightSamples'][0]['productionShade']=.5
            data['packedLightSamples'][0]['shade']=.123; gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'Packed light result differs'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['packedLightSamples'][0]['shade']=audit.reference_light([-1,0,0])
            data['samples'][0]['raw'][0]=.25; gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'differs from reference'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)
            data['samples'].pop(); gpu.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'inventory'): audit.verify_gpu(gpu,junit,light,stage,ref,reference,rows)

    def test_normal_transform_and_unsupported_determinants(self):
        identity=[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]
        determinant, normal=audit.evaluate_normal(identity,(0,1,0))
        self.assertEqual(determinant,1)
        self.assertEqual(normal,[0,1,0])
        negative=identity.copy(); negative[0]=-1
        self.assertIsNone(audit.evaluate_normal(negative,(1,0,0))[1])
        singular=identity.copy(); singular[0]=0
        self.assertIsNone(audit.evaluate_normal(singular,(1,0,0))[1])

    def test_audit_checks_face_completeness_and_marks_singular_unassessed(self):
        with TemporaryDirectory() as temporary:
            root=Path(temporary); ref=root/'ref.json'; stage=root/'stage.json'; junit=root/'junit.xml'
            identity=[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]
            names=['yaw-0.png']+[f'frame-{i}.png' for i in range(67)]
            faces=[]; bytes_=[]
            for quad in range(12):
                normal=list(audit.AXES[quad%6]); faces.extend([[0,0,0,0,0]+normal for _ in range(4)])
                bytes_.extend([[v*127 for v in normal] for _ in range(4)])
            data={'frames':{name:faces for name in names},'frameInfo':{name:{} for name in names},'packedNormals':{name:bytes_ for name in names}}
            records=[{'view':name,'cube':cube,'stages':{'afterRotation':identity}} for name in names for cube in (0,1)]
            native=[{'view':name,'cube':cube,'referenceScale':([0,1,1] if name=='frame-0.png' and cube==0 else [1,1,1]),'stages':{'afterRotation':identity}} for name in names for cube in (0,1)]
            ref.write_text(json.dumps(data)); stage.write_text(json.dumps({'cubes':records,'nativeCubes':native})); junit.write_text('<testsuite name="de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest" tests="1" failures="0" errors="0" skipped="0"><testcase classname="de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest" name="scaleLadderReferenceVertices()"/></testsuite>')
            with patch.object(audit.stages,'audit',return_value={'native':{name:{'samples':136,'exact':136,'maxAbsoluteDifference':0} for name in ('nativePositionTree','nativePositionTreeCubes')}}), patch.object(audit.normal_matrices,'audit',return_value={'counts':{}}):
                result=audit.audit(stage,ref,junit)
                self.assertEqual(result['counts']['zero scale: zero scale not evaluated']['faces'],12)
                self.assertIsNone(result['counts']['zero scale: zero scale not evaluated']['maxRawError'])
                self.assertEqual(result['counts']['native matrices / positive scale: compared']['faces'],804)
                altered=json.loads(ref.read_text()); altered['frames']['frame-1.png'][1][5]=.5; ref.write_text(json.dumps(altered))
                with self.assertRaisesRegex(ValueError,'across its vertices'): audit.audit(stage,ref,junit)
                junit.write_text('<testsuite tests="1" failures="1" errors="0" skipped="0"/>')
                with self.assertRaisesRegex(ValueError,'did not pass'): audit.audit(stage,ref,junit)


if __name__ == '__main__': unittest.main()
