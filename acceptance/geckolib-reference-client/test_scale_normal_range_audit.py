# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
import itertools
import json
import math
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

import scale_normal_range_audit as audit


class ScaleNormalRangeAuditTest(unittest.TestCase):
    def test_inventory_packing_and_junit_verdict(self):
        rows=[]
        for values in audit.inputs():
            scale=list(values)
            factor=math.prod(scale)**(1/3)
            result=[audit.f32(factor/value) for value in scale]
            rows.append({'scale':scale,'native':result,'reference':result.copy()})
        data={'schema':1,'geckoSha512':audit.GECKO,'minecraftSha256':audit.MINECRAFT,
              'testSourceSha256':audit.digest(audit.ROOT/'src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerTest.kt'),
              'nativeSourceSha256':audit.digest(audit.ROOT/'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt'),
              'observations':rows}
        with TemporaryDirectory() as temporary:
            root=Path(temporary); evidence=root/'range.json'; junit=root/'junit.xml'
            junit.write_text(f'<testsuite name="{audit.CLASS}" tests="1" failures="0" errors="0" skipped="0"><testcase classname="{audit.CLASS}" name="{audit.CASE}"/></testsuite>')
            evidence.write_text(json.dumps(data)); result=audit.audit(evidence,junit)
            self.assertEqual((result['status'],result['inputs'],result['packedDifferences']),('passed',16036,0))
            data['observations'][0]['native'][0]=.99999994; data['observations'][0]['reference'][0]=1.000001
            evidence.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'JUnit verdict'): audit.audit(evidence,junit)
            junit.write_text(f'<testsuite name="{audit.CLASS}" tests="1" failures="1" errors="0" skipped="0"><testcase classname="{audit.CLASS}" name="{audit.CASE}"><failure message="different"/></testcase></testsuite>')
            failed=audit.audit(evidence,junit); self.assertEqual(failed['packedDifferences'],1)
            gpu=root/'gpu.json'; game=.4+.6*.2/math.sqrt(1.53)
            gpu_data={'rangeProbe':{'inputSha256':audit.digest(evidence),'samples':[{'index':0,'axis':0,'referenceByte':127,'nativeByte':126,'referenceShade':game,'productionShade':game}]}}
            gpu.write_text(json.dumps(gpu_data)); self.assertEqual(audit.verify_gpu(failed,evidence,gpu)['outsideTolerance'],0)
            gpu_data['rangeProbe']['samples'][0]['referenceShade']=.9; gpu.write_text(json.dumps(gpu_data))
            with self.assertRaisesRegex(ValueError,'Reference normal scale GPU shade differs'): audit.verify_gpu(failed,evidence,gpu)
            gpu_data['rangeProbe']['samples']=[]; gpu.write_text(json.dumps(gpu_data))
            with self.assertRaisesRegex(ValueError,'GPU range inventory'): audit.verify_gpu(failed,evidence,gpu)
            data['observations'][0]['native'][0]=1.; data['observations'][0]['reference'][0]=1.
            junit.write_text(f'<testsuite name="{audit.CLASS}" tests="1" failures="0" errors="0" skipped="0"><testcase classname="{audit.CLASS}" name="{audit.CASE}"/></testsuite>')
            data['observations'].pop(); evidence.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'inventory'): audit.audit(evidence,junit)
            data['observations'].append(rows[-1]); data['observations'][0]['native'][0]=.5; evidence.write_text(json.dumps(data))
            with self.assertRaisesRegex(ValueError,'Native normal scale'): audit.audit(evidence,junit)
            junit.write_text('<testsuite tests="1" failures="0" errors="0" skipped="0"/>')
            with self.assertRaisesRegex(ValueError,'JUnit inventory'): audit.audit(evidence,junit)


if __name__=='__main__': unittest.main()
