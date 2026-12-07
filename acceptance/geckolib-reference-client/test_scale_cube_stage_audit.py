import json
from pathlib import Path
import tempfile
import unittest

import scale_cube_stage_audit as audit


class ScaleCubeStageAuditTest(unittest.TestCase):
    def test_complete_capture_and_mutations(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            reference_path = directory / 'reference.json'; stage_path = directory / 'stages.json'
            frames = {f'view-{i}': [] for i in range(68)}
            reference_path.write_text(json.dumps({'frames': frames, 'geometrySha256': audit.digest(audit.FIXTURE),
                                                   'animationSha256': audit.digest(audit.FIXTURE.parent / 'fixture.animation.json')}))
            bones = json.loads(audit.FIXTURE.read_text())['minecraft:geometry'][0]['bones']
            identity = [1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1.]
            records = []
            for name in frames:
                for cube in (0, 1):
                    pivot = bones[cube]['cubes'][0]['pivot']
                    away = [audit.f32(pivot[0] / 16), audit.f32(-pivot[1] / 16), audit.f32(-pivot[2] / 16)]
                    after = identity[:12] + audit.translation(identity, away, True)
                    records.append({'view': name, 'cube': cube, 'stages': {'afterRotation': identity, 'afterAway': after}})
            stage = {'schema': 1, 'referenceSha256': audit.digest(reference_path),
                     'captureSourceSha256': audit.digest(audit.SOURCES / 'GeckoUpstreamControllerTest.kt'),
                     'rendererObserverSha256': audit.digest(audit.SOURCES / 'GeckoBakedGeometryReferenceTest.kt'), 'cubes': records}
            def write(): stage_path.write_text(json.dumps(stage))
            write(); result = audit.audit(stage_path, reference_path)
            self.assertEqual((result['cubeSamples'], result['reassociatedMatches']), (136, 136))
            stage['nativeSourceSha256'] = {path: audit.digest(audit.ROOT / path) for path in audit.NATIVE_SOURCES}
            stage['nativeCubes'] = [{'view': r['view'], 'cube': r['cube'],
                'stages': {'before': r['stages']['afterRotation'], 'afterPivot': r['stages']['afterRotation'],
                           'afterRotation': r['stages']['afterRotation'], 'afterAway': r['stages']['afterAway']},
                'reassociatedMatrixColumnMajor': r['stages']['afterAway']} for r in records]
            for record in records:
                record['stages']['before'] = record['stages']['afterRotation']
                record['stages']['afterPivot'] = record['stages']['afterRotation']
            write(); self.assertEqual(audit.audit(stage_path, reference_path)['native']['stages']['reassociated']['exact'], 136)
            for record in stage['nativeCubes']:
                record['sequentialBoneMatrixColumnMajor'] = record['stages']['before']
            write(); self.assertEqual(audit.audit(stage_path, reference_path)['native']['sequentialBoneControl']['1']['sequentialExact'], 68)
            for record in stage['nativeCubes']: record['nativeTreeSequentialBoneColumnMajor'] = record['sequentialBoneMatrixColumnMajor'].copy()
            write(); self.assertEqual(audit.audit(stage_path, reference_path)['native']['nativePositionTree']['exact'], 136)
            stage['nativeCubes'][0]['nativeTreeSequentialBoneColumnMajor'][0] = .5
            write()
            with self.assertRaisesRegex(ValueError, 'Native position tree differs'): audit.audit(stage_path, reference_path)
            stage['nativeCubes'][0]['nativeTreeSequentialBoneColumnMajor'][0] = 1.
            for record in stage['nativeCubes']: del record['nativeTreeSequentialBoneColumnMajor']
            del stage['nativeCubes'][0]['sequentialBoneMatrixColumnMajor']
            write()
            with self.assertRaisesRegex(ValueError, 'Incomplete sequential'): audit.audit(stage_path, reference_path)
            stage['nativeCubes'][0]['sequentialBoneMatrixColumnMajor'] = stage['nativeCubes'][0]['stages']['before']
            for record in stage['nativeCubes']:
                record['referenceScale'] = [1., 1., 1.]; record['nativeScale'] = [1., 1., 1.]
            stage['nativeCubes'][0]['nativeScale'][0] = .5
            write(); self.assertEqual(audit.audit(stage_path, reference_path)['native']['scaleComparison']['0']['exact'], 67)
            del stage['nativeCubes'][0]['referenceScale']
            write()
            with self.assertRaisesRegex(ValueError, 'Incomplete sampled scale'): audit.audit(stage_path, reference_path)
            stage['nativeCubes'][0]['referenceScale'] = [1., 1., 1.]
            for record in stage['nativeCubes']:
                pivot = bones[record['cube']]['cubes'][0]['pivot']
                away = [audit.f32(pivot[0] / 16), audit.f32(-pivot[1] / 16), audit.f32(-pivot[2] / 16)]
                moved = identity[:12] + audit.translation(identity, [-value for value in away], True)
                record['sequentialCubeStages'] = {'before': identity, 'afterPivot': moved, 'afterRotation': moved, 'afterAway': identity}
                record['sequentialReassociatedMatrixColumnMajor'] = identity.copy()
            write(); self.assertEqual(audit.audit(stage_path, reference_path)['native']['sequentialCubeControl']['1']['exact'], 0)
            for record in stage['nativeCubes']: record['nativeTreeSequentialCubeColumnMajor'] = record['sequentialReassociatedMatrixColumnMajor'].copy()
            write(); self.assertEqual(audit.audit(stage_path, reference_path)['native']['nativePositionTreeCubes']['samples'], 136)
            stage['nativeCubes'][0]['nativeTreeSequentialCubeColumnMajor'][0] = .5
            write()
            with self.assertRaisesRegex(ValueError, 'Native position tree cube differs'): audit.audit(stage_path, reference_path)
            for record in stage['nativeCubes']: del record['nativeTreeSequentialCubeColumnMajor']
            stage['nativeCubes'][0]['sequentialReassociatedMatrixColumnMajor'][12] += .25
            write()
            with self.assertRaisesRegex(ValueError, 'reassociation'): audit.audit(stage_path, reference_path)
            stage['nativeCubes'][0]['sequentialReassociatedMatrixColumnMajor'][12] -= .25
            stage['nativeCubes'][0]['reassociatedMatrixColumnMajor'] = identity
            write(); self.assertEqual(audit.audit(stage_path, reference_path)['native']['stages']['reassociated']['exact'], 135)
            del stage['nativeCubes']; del stage['nativeSourceSha256']
            records[0]['stages']['afterAway'][12] += .25
            write(); self.assertEqual(len(audit.audit(stage_path, reference_path)['reassociatedDifferences']), 1)
            records.pop(); write()
            with self.assertRaisesRegex(ValueError, 'Incomplete'): audit.audit(stage_path, reference_path)
            reference_path.write_text('{}')
            with self.assertRaisesRegex(ValueError, 'provenance'): audit.audit(stage_path, reference_path)


if __name__ == '__main__': unittest.main()
