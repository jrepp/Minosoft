#!/usr/bin/env python3
"""Check a captured scale-ladder cube translation against float32 associations.

This checks reference intermediate matrices, not Minosoft production rendering.
"""
import argparse
import hashlib
import json
import math
from pathlib import Path
import struct

ROOT = Path(__file__).resolve().parents[2]
FIXTURE = ROOT / 'src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder/fixture.geo.json'
SOURCES = ROOT / 'src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko'
NATIVE_SOURCES = (
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/SkeletalManager.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/SkeletalInstance.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/shader/LightmapSkeletalShader.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/system/base/buffer/vertex/VertexBuffer.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/system/opengl/buffer/vertex/OpenGlVertexBuffer.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/util/mesh/Mesh.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/models/loader/SkeletalLoader.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/SkeletalQuadConsumer.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/AbstractSkeletalMeshBuilder.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/SkeletalMesh.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/model/elements/SkeletalFace.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/model/SkeletalModel.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/baked/SkeletalBakeContext.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/baked/BakedSkeletalModel.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/TransformInstance.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLocalPositionDraw.kt',
    'src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoNormalMatrix.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/NeutralAnimationManager.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/SkeletalRotationMath.kt',
    'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/binding/SkeletalModelBinder.kt',
    'src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationEvaluator.kt',
    'src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationController.kt',
    'src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibControllerApi.kt',
    'src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoLibParser.kt',
    'src/main/java/de/bixilon/minosoft/assets/model/skeletal/SkeletalContent.kt',
)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def f32(value):
    return struct.unpack('>f', struct.pack('>f', value))[0]


def translation(matrix, away, reverse):
    results = []
    for row in range(4):
        terms = [f32(f32(matrix[column * 4 + row]) * away[column]) for column in range(3)]
        base = f32(matrix[12 + row])
        if reverse:
            value = f32(terms[0] + f32(terms[1] + f32(terms[2] + base)))
        else:
            value = f32(f32(f32(terms[0] + terms[1]) + terms[2]) + base)
        results.append(value)
    return results


def audit(stages_path, reference_path):
    stage = json.loads(stages_path.read_text()); reference = json.loads(reference_path.read_text())
    if (stage.get('schema') != 1 or stage.get('referenceSha256') != digest(reference_path)
        or stage.get('captureSourceSha256') != digest(SOURCES / 'GeckoUpstreamControllerTest.kt')
        or stage.get('rendererObserverSha256') != digest(SOURCES / 'GeckoBakedGeometryReferenceTest.kt')
        or reference.get('geometrySha256') != digest(FIXTURE)):
        raise ValueError('Capture inputs or provenance differ')
    bones = json.loads(FIXTURE.read_text())['minecraft:geometry'][0]['bones']
    pivots = [bone['cubes'][0]['pivot'] for bone in bones]
    if len(pivots) != 2: raise ValueError('Unexpected ladder geometry')
    frames = reference['frames']; records = stage['cubes']; seen = set(); counts = {'reassociatedMatches': 0, 'ordinaryMatches': 0}
    differences = []
    for record in records:
        name, cube = record['view'], record['cube']; key = (name, cube)
        if name not in frames or type(cube) is not int or cube not in (0, 1) or key in seen: raise ValueError('Unexpected cube or view')
        seen.add(key)
        before = record['stages']['afterRotation']; after = record['stages']['afterAway']
        if len(before) != 16 or len(after) != 16 or not all(math.isfinite(x) for x in before + after): raise ValueError('Invalid matrix')
        if any(f32(before[i]) != f32(after[i]) for i in range(12)): raise ValueError('Translation changed the rotation')
        pivot = pivots[cube]; away = [f32(pivot[0] / 16), f32(-pivot[1] / 16), f32(-pivot[2] / 16)]
        target = [f32(value) for value in after[12:16]]
        reverse = translation(before, away, True); ordinary = translation(before, away, False)
        counts['reassociatedMatches'] += reverse == target
        counts['ordinaryMatches'] += ordinary == target
        if reverse != target: differences.append({'view': name, 'cube': cube, 'expected': target, 'actual': reverse})
    if len(frames) != 68 or seen != {(name, cube) for name in frames for cube in (0, 1)}: raise ValueError('Incomplete scale ladder')
    native_result = None
    if 'nativeCubes' in stage:
        if stage.get('nativeSourceSha256') != {path: digest(ROOT / path) for path in NATIVE_SOURCES}:
            raise ValueError('Native source provenance differs')
        if reference.get('animationSha256') != digest(FIXTURE.parent / 'fixture.animation.json'):
            raise ValueError('Animation input differs')
        reference_cubes = {(record['view'], record['cube']): record for record in records}
        native_seen = set(); summary = {name: {'exact': 0, 'maxAbsoluteDifference': 0.0} for name in ('before', 'afterPivot', 'afterRotation', 'afterAway', 'reassociated')}
        sequential = {str(cube): {'samples': 0, 'baselineExact': 0, 'sequentialExact': 0, 'baselineMaxDifference': 0.0, 'sequentialMaxDifference': 0.0} for cube in (0, 1)}
        sequential_count = 0
        sequential_cube = {str(cube): {'samples': 0, 'exact': 0, 'maxAbsoluteDifference': 0.0, 'differences': []} for cube in (0, 1)}
        sequential_cube_count = 0
        scale_values = {str(cube): {'samples': 0, 'exact': 0, 'maxAbsoluteDifference': 0.0, 'differences': []} for cube in (0, 1)}
        scale_count = 0
        tree_position_count=0; tree_position_exact=0; tree_position_max=0.
        tree_cube_count=0; tree_cube_exact=0; tree_cube_max=0.
        for record in stage['nativeCubes']:
            key = (record['view'], record['cube'])
            if key not in reference_cubes or key in native_seen: raise ValueError('Unexpected native cube or view')
            native_seen.add(key); captured = reference_cubes[key]
            if 'referenceScale' in record:
                reference_scale = record['referenceScale']; native_scale = record['nativeScale']
                if any(len(values) != 3 or not all(math.isfinite(value) for value in values) for values in (reference_scale, native_scale)):
                    raise ValueError('Invalid sampled scale')
                difference = max(abs(f32(a) - f32(b)) for a, b in zip(reference_scale, native_scale))
                stats = scale_values[str(record['cube'])]; stats['samples'] += 1; scale_count += 1
                stats['exact'] += difference == 0; stats['maxAbsoluteDifference'] = max(stats['maxAbsoluteDifference'], difference)
                if difference: stats['differences'].append({'view': record['view'], 'reference': reference_scale, 'native': native_scale})
            for name, stats in summary.items():
                native = record['reassociatedMatrixColumnMajor'] if name == 'reassociated' else record['stages'][name]
                target = captured['stages']['afterAway' if name == 'reassociated' else name]
                if len(native) != 16 or not all(math.isfinite(value) for value in native): raise ValueError('Invalid native matrix')
                difference = max(abs(f32(a) - f32(b)) for a, b in zip(native, target))
                stats['exact'] += difference == 0
                stats['maxAbsoluteDifference'] = max(stats['maxAbsoluteDifference'], difference)
            if 'sequentialBoneMatrixColumnMajor' in record:
                matrix = record['sequentialBoneMatrixColumnMajor']; target = captured['stages']['before']
                if len(matrix) != 16 or not all(math.isfinite(value) for value in matrix): raise ValueError('Invalid sequential bone matrix')
                baseline = record['stages']['before']
                base_difference = max(abs(f32(a) - f32(b)) for a, b in zip(baseline, target))
                sequential_difference = max(abs(f32(a) - f32(b)) for a, b in zip(matrix, target))
                stats = sequential[str(record['cube'])]; stats['samples'] += 1; sequential_count += 1
                stats['baselineExact'] += base_difference == 0; stats['sequentialExact'] += sequential_difference == 0
                stats['baselineMaxDifference'] = max(stats['baselineMaxDifference'], base_difference)
                stats['sequentialMaxDifference'] = max(stats['sequentialMaxDifference'], sequential_difference)
            if 'nativeTreeSequentialBoneColumnMajor' in record:
                tree_position=record['nativeTreeSequentialBoneColumnMajor']
                expected=record.get('sequentialBoneMatrixColumnMajor')
                if (not isinstance(tree_position,list) or len(tree_position)!=16 or not isinstance(expected,list) or len(expected)!=16
                    or any(type(v) not in (int,float) or not math.isfinite(v) for v in tree_position+expected)
                    or [f32(v) for v in tree_position] != [f32(v) for v in expected]):
                    raise ValueError('Native position tree differs from sequential control')
                target=captured['stages']['before']
                error=max(abs(f32(a)-f32(b)) for a,b in zip(tree_position,target))
                tree_position_count+=1; tree_position_exact+=error==0; tree_position_max=max(tree_position_max,error)
            if 'sequentialCubeStages' in record:
                cube_stages = record['sequentialCubeStages']; rotation = cube_stages['afterRotation']
                result = record['sequentialReassociatedMatrixColumnMajor']; target = captured['stages']['afterAway']
                if any(len(matrix) != 16 or not all(math.isfinite(value) for value in matrix) for matrix in (rotation, result)):
                    raise ValueError('Invalid sequential cube matrix')
                pivot = pivots[record['cube']]; away = [f32(pivot[0] / 16), f32(-pivot[1] / 16), f32(-pivot[2] / 16)]
                before_pivot = cube_stages['before']; after_pivot = cube_stages['afterPivot']
                if (len(before_pivot) != 16 or len(after_pivot) != 16
                    or [f32(value) for value in after_pivot[12:]] != translation(before_pivot, [-value for value in away], True)
                    or any(f32(a) != f32(b) for a, b in zip(before_pivot[:12], after_pivot[:12]))):
                    raise ValueError('Sequential cube pivot translation differs')
                if ([f32(value) for value in result[12:]] != translation(rotation, away, True)
                    or any(f32(a) != f32(b) for a, b in zip(rotation[:12], result[:12]))):
                    raise ValueError('Sequential cube reassociation differs')
                if ([f32(value) for value in cube_stages['before']] != [f32(value) for value in record['sequentialBoneMatrixColumnMajor']]):
                    raise ValueError('Sequential cube parent differs')
                if 'nativeTreeSequentialCubeColumnMajor' in record:
                    tree_cube=record['nativeTreeSequentialCubeColumnMajor']
                    if (not isinstance(tree_cube,list) or len(tree_cube)!=16
                        or any(type(v) not in (int,float) or not math.isfinite(v) for v in tree_cube)
                        or [f32(v) for v in tree_cube] != [f32(v) for v in result]):
                        raise ValueError('Native position tree cube differs from sequential control')
                    tree_error=max(abs(f32(a)-f32(b)) for a,b in zip(tree_cube,target))
                    tree_cube_count+=1; tree_cube_exact+=tree_error==0; tree_cube_max=max(tree_cube_max,tree_error)
                difference = max(abs(f32(a) - f32(b)) for a, b in zip(result, target))
                stats = sequential_cube[str(record['cube'])]; stats['samples'] += 1; sequential_cube_count += 1
                stats['exact'] += difference == 0; stats['maxAbsoluteDifference'] = max(stats['maxAbsoluteDifference'], difference)
                if difference: stats['differences'].append({'view': record['view'], 'maxAbsoluteDifference': difference})
        if native_seen != seen: raise ValueError('Incomplete native scale ladder')
        if sequential_count not in (0, len(native_seen)): raise ValueError('Incomplete sequential bone control')
        if sequential_cube_count not in (0, len(native_seen)): raise ValueError('Incomplete sequential cube control')
        if tree_position_count not in (0, len(native_seen)): raise ValueError('Incomplete native position tree')
        if tree_cube_count not in (0, len(native_seen)): raise ValueError('Incomplete native position tree cubes')
        if scale_count not in (0, len(native_seen)): raise ValueError('Incomplete sampled scale comparison')
        native_result = {'cubeSamples': len(native_seen), 'stages': summary,
                         'sequentialBoneControl': sequential if sequential_count else None,
                         'sequentialCubeControl': sequential_cube if sequential_cube_count else None,
                         'scaleComparison': scale_values if scale_count else None,
                         'nativePositionTree': {'samples':tree_position_count,'exact':tree_position_exact,'maxAbsoluteDifference':tree_position_max} if tree_position_count else None,
                         'nativePositionTreeCubes': {'samples':tree_cube_count,'exact':tree_cube_exact,'maxAbsoluteDifference':tree_cube_max} if tree_cube_count else None,
                         'scope': 'Model-derived bone matrices and diagnostic cube transforms; no native GPU or framebuffer comparison'}
    return {'schema': 1, 'scope': 'Reference-stage arithmetic and optional native matrix comparison; not framebuffer parity',
            'stageSha256': digest(stages_path), 'referenceSha256': digest(reference_path),
            'cubeSamples': len(records), **counts, 'reassociatedDifferences': differences, 'native': native_result}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--stages', type=Path, required=True); parser.add_argument('--reference', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args(); result = audit(args.stages, args.reference)
    with args.output.open('x') as output: json.dump(result, output, indent=2); output.write('\n')
    print(json.dumps(result, indent=2))


if __name__ == '__main__': main()
