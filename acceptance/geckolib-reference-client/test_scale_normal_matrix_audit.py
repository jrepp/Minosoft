# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
import copy
import unittest

import scale_normal_matrix_audit as audit


class ScaleNormalMatrixAuditTest(unittest.TestCase):
    def test_all_faces_and_stage_integrity(self):
        identity=[1,0,0,0,1,0,0,0,1]
        frames={}; packed={}; records=[]; bones=[]; native=[]
        for i in range(68):
            name=f'frame-{i}'; faces=[]; bytes_=[]
            for quad in range(12):
                normal=list(audit.AXES[quad%6])
                faces.extend([[0,0,0,0,0]+normal for _ in range(4)])
                bytes_.extend([[component*127 for component in normal] for _ in range(4)])
            frames[name]=faces; packed[name]=bytes_
            for bone in ('root','arm'):
                bones.append({'view':name,'bone':bone,**{stage:identity.copy() for stage in ('before','local','after','afterRotation','afterScale','isolatedRotation','isolatedScale')}, **{field:{axis:identity.copy() for axis in ('x','y','z')} for field in ('axisStages','isolatedAxes')}})
            for cube in (0,1):
                records.append({'view':name,'cube':cube,'isolatedNormalRotation':identity.copy(),'normalStages':{stage:identity.copy() for stage in audit.STAGES}})
                native.append({'view':name,'cube':cube,'nativeRotationRadians':[0.,0.,0.],'referenceRotationRadians':[0.,0.,0.],'nativeBoneNormalAfter':identity.copy(),'nativeCubeNormalAfter':identity.copy(),'nativeCubeRotationRadians':[0.,0.,0.],'nativeAppliedScale':([1.,1.,1.] if len(native)<113 else [0.,1.,1.]),'referenceScale':([1.,1.,1.] if len(native)<113 else [0.,1.,1.])})
        capture={'cubes':records,'boneNormals':bones,'nativeCubes':native}; reference={'frames':frames,'packedNormals':packed}
        samples=[]
        for name in frames:
            for quad in range(12):
                normal=audit.AXES[quad%6]
                samples.append({'view':name,'referenceQuad':quad,'quad':quad,'transform':quad//6+1,'inputNormal':[-normal[0],normal[1],-normal[2]],'flatMask':0})
        geometry={'experimentalScaleGeometryOnly':True,'referenceVerticesSha256':'reference',
                  'normalPrecisionSamples':samples,'scaleFaceCorrespondenceAmbiguity':{name:0 for name in frames},
                  'geckoFaceNormalSources':[{'firstVertex':quad*4,'transform':quad//6+1,'path':'cube','normalMask':0,'referenceFaceNormal':list(audit.AXES[quad%6]),'cubeRotationRadians':[0,0,0]} for quad in range(12)]}
        actual=audit.audit_native_mesh(capture,reference,geometry,'reference')
        self.assertEqual(sum(item['matches'] for item in actual['counts'].values()),816)
        changed=copy.deepcopy(geometry); changed['geckoFaceNormalSources'][0]['cubeRotationRadians'][0]=.5
        with self.assertRaisesRegex(ValueError,'face normal source differs'): audit.audit_native_mesh(capture,reference,changed,'reference')
        changed=copy.deepcopy(geometry); changed['normalPrecisionSamples'][0]['inputNormal'][0]=0
        with self.assertRaisesRegex(ValueError,'Native face normal differs'): audit.audit_native_mesh(capture,reference,changed,'reference')
        changed=copy.deepcopy(geometry); changed['normalPrecisionSamples'][1]=changed['normalPrecisionSamples'][0]
        with self.assertRaisesRegex(ValueError,'Unexpected native mesh'): audit.audit_native_mesh(capture,reference,changed,'reference')
        with self.assertRaisesRegex(ValueError,'does not match'): audit.audit_native_mesh(capture,reference,geometry,'wrong')
        result=audit.audit(capture,reference)
        self.assertEqual(result['counts']['packedMatches'],816)
        self.assertEqual(sum(row['differences'] for row in result['reassociatedRotation']['counts'].values()),0)
        changed=copy.deepcopy(capture); changed['cubes'][0]['isolatedNormalRotation'][0]=.5
        self.assertGreater(audit.audit(changed,reference)['reassociatedRotation']['counts']['positive']['differences'],0)
        changed=copy.deepcopy(capture); changed['cubes'][0]['isolatedNormalRotation']=[1]
        with self.assertRaisesRegex(ValueError,'nine components'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); changed['nativeCubes'][0]['nativeCubeNormalAfter'][0]=.5
        with self.assertRaisesRegex(ValueError,'Native cube normal matrix differs'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); changed['nativeCubes'][0]['nativeBoneNormalAfter'][0]=.5
        with self.assertRaisesRegex(ValueError,'Native transform tree normal differs'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); changed['nativeCubes'][0]['nativeAppliedScale'][0]=.5
        with self.assertRaisesRegex(ValueError,'Native bone scale differs'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); changed['nativeCubes'][0]['nativeRotationRadians'][0]=.5
        with self.assertRaisesRegex(ValueError,'Native bone rotation differs'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); changed['boneNormals'][0]['axisStages']['z'][0]=.5
        with self.assertRaisesRegex(ValueError,'rotation replay differs'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); arm=changed['boneNormals'][1]; arm['before'][0]=.5
        for key in ('afterRotation','afterScale','after'): arm[key][0]=.5
        for axis in ('x','y','z'): arm['axisStages'][axis][0]=.5
        with self.assertRaisesRegex(ValueError,'Child bone'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); changed['cubes'][0]['normalStages']['before'][0]=.5; changed['cubes'][0]['normalStages']['afterPivot'][0]=.5
        with self.assertRaisesRegex(ValueError,'differs from its bone'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); changed['cubes'][0]['normalStages']['afterAway'][0]=.5
        with self.assertRaisesRegex(ValueError,'translation changed'): audit.audit(changed,reference)
        changed=copy.deepcopy(capture); changed['cubes'][0]['normalStages']['afterRotation'][0]=.5; changed['cubes'][0]['normalStages']['afterAway'][0]=.5; changed['nativeCubes'][0]['nativeCubeNormalAfter'][0]=.5
        with self.assertRaisesRegex(ValueError,'Native cube normal matrix packed output differs|does not reproduce emitted'): audit.audit(changed,reference)
        changed=copy.deepcopy(reference); changed['packedNormals']['frame-0'][0]=[0,0,0]
        with self.assertRaisesRegex(ValueError,'packed output differs|does not reproduce packed'): audit.audit(capture,changed)
        changed=copy.deepcopy(capture); changed['cubes'][0]['normalStages']['before'][0]='bogus'
        with self.assertRaisesRegex(ValueError,'Invalid reference'): audit.audit(changed,reference)

    def test_history_classification_retains_each_reflection(self):
        self.assertEqual(audit.history_kind([[1,2,3], [2,3,4]]), 'positive')
        self.assertEqual(audit.history_kind([[-1,2,3], [-2,3,4]]), 'reflected')
        self.assertEqual(audit.history_kind([[-1,-2,3]]), 'positive')
        self.assertEqual(audit.history_kind([[-1,2,3], [0,1,1]]), 'zero')

    def test_nonfinite_packing(self):
        self.assertEqual(audit.pack(float('nan')),0)
        self.assertEqual(audit.pack(float('inf')),127)
        self.assertEqual(audit.pack(float('-inf')),-127)
        self.assertTrue(audit.equivalent(float('nan'),float('nan')))
        self.assertFalse(audit.equivalent(float('nan'),0.))


if __name__=='__main__': unittest.main()
