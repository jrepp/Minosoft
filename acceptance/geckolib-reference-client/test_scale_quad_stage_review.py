import copy
import unittest

import scale_quad_stage_review as review


class QuadStageReviewTest(unittest.TestCase):
    def test_reconstructs_affine_stages_and_rejects_changed_outputs(self):
        matrix=[1,0,0,0,0,1,0,0,0,0,1,0,2,3,4,1]
        local=[[0,0,0,0,0],[1,0,0,1,0],[0,1,0,0,1],[0,0,1,1,1]]
        emitted=[[v[0]+2,v[1]+3,v[2]+4,v[3],v[4],0,1,0] for v in local]
        reference_bone=[-1,0,0,0,0,1,0,0,0,0,-1,0,2,3,4,1]
        faces=[{'referenceQuad':i,'matrixColumnMajor':matrix,'boneMatrixColumnMajor':reference_bone,'localVertices':local} for i in range(12)]
        probes=[]
        for q in range(12):
            for i in range(4):
                position=emitted[i][:3]
                probes.append({'nativeQuad':q,'vertex':i,'upstreamVertex':i,'localPosition':local[i][:3],
                               'transformColumnMajor':matrix,'cpuPosition':position,'upstreamPosition':position,
                               'gpuWorldAndClip':position+[1,0,0,0,1]})
        ref={'frames':{'clip-12-sample-3.png':emitted*12}}
        upstream={'view':'clip-12-sample-3.png','faces':faces}; manifest={'isolatedVertexProbes':probes}
        result=review.assess(ref,upstream,manifest)
        self.assertEqual(result['vertices'],48)
        self.assertEqual(result['groups'][1]['maxBoneMatrixDifference'],0)
        self.assertLess(result['groups'][1]['maxCombinedMatrixDifference'],1e-10)
        changed=copy.deepcopy(manifest); changed['isolatedVertexProbes'][0]['cpuPosition'][0]+=.1
        with self.assertRaises(ValueError): review.assess(ref,upstream,changed)
        changed=copy.deepcopy(upstream); changed['faces'][0]['localVertices'][0][3]=.5
        with self.assertRaises(ValueError): review.assess(ref,changed,manifest)

    def test_rejects_singular_affine_fit(self):
        with self.assertRaises(ValueError): review.solve([[0]*4 for _ in range(4)],[0]*4)


if __name__=='__main__': unittest.main()
