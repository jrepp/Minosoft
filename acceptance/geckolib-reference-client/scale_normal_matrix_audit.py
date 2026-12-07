#!/usr/bin/env python3
# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
"""Verify captured reference normal-matrix stages against emitted face normals."""
import math
import ctypes

AXES = ((-1,0,0),(1,0,0),(0,0,-1),(0,0,1),(0,1,0),(0,-1,0))
STAGES = ('before','afterPivot','afterRotation','afterAway')


def matrix_values(raw):
    if not isinstance(raw,list) or len(raw)!=9:
        raise ValueError('Reference normal matrix must have nine components')
    result=[]
    for value in raw:
        if type(value) in (int,float) and math.isfinite(value): result.append(float(value))
        elif type(value) is str and value in ('NaN','Infinity','-Infinity'): result.append(float(value))
        else: raise ValueError('Invalid reference normal matrix component')
    return result


def equivalent(a,b):
    return math.isnan(a) and math.isnan(b) or a==b or math.isfinite(a) and math.isfinite(b) and math.isclose(a,b,rel_tol=3e-6,abs_tol=4e-6)


def pack(value):
    return 0 if math.isnan(value) else math.trunc(max(-1.,min(1.,value))*127)


def float32(value):
    return ctypes.c_float(value).value


def multiply(a, b):
    return [float32(float32(float32(a[row]*b[column*3]) + float32(a[3+row]*b[column*3+1])) +
                    float32(a[6+row]*b[column*3+2])) for column in range(3) for row in range(3)]


def transform(matrix, vector):
    return [float32(float32(float32(matrix[row]*vector[0]) + float32(matrix[3+row]*vector[1])) +
                    float32(matrix[6+row]*vector[2])) for row in range(3)]


def history_kind(scales):
    """Classify individual operations; even reflections do not erase history."""
    if any(value == 0 for operation in scales for value in operation): return 'zero'
    if any(sum(value < 0 for value in operation) % 2 for operation in scales): return 'reflected'
    return 'positive'


def operation_equivalent(a,b):
    return math.isnan(a) and math.isnan(b) or a==b or math.isfinite(a) and math.isfinite(b) and math.isclose(a,b,rel_tol=1e-5,abs_tol=1e-5)


def audit_native_mesh(capture, reference, geometry, reference_sha256):
    """Compare actual baked vertex normals in the reference basis; CPU diagnostic only."""
    if geometry.get('referenceVerticesSha256') != reference_sha256 or geometry.get('experimentalScaleGeometryOnly') is not True:
        raise ValueError('Native geometry capture does not match scale reference')
    samples=geometry.get('normalPrecisionSamples'); ambiguities=geometry.get('scaleFaceCorrespondenceAmbiguity')
    retained=geometry.get('geckoFaceNormalSources')
    if not isinstance(retained,list) or len(retained)!=12: raise ValueError('Native mesh normal sources incomplete')
    sources={row.get('firstVertex'):row for row in retained}
    if set(sources)!={quad*4 for quad in range(12)}: raise ValueError('Native mesh normal source offsets differ')
    if not isinstance(samples,list) or len(samples)!=816 or not isinstance(ambiguities,dict):
        raise ValueError('Native mesh normal sample inventory differs')
    native={(row['view'],row['cube']):row for row in capture['nativeCubes']}
    cubes={(row['view'],row['cube']):row for row in capture['cubes']}
    frames=reference['frames']; packed=reference['packedNormals']; seen=set(); counts={}; rows=[]; max_basis_error=0.
    if set(ambiguities)!=set(frames) or any(type(x) is not int or x<0 for x in ambiguities.values()):
        raise ValueError('Native face correspondence inventory differs')
    for sample in samples:
        name=sample.get('view'); quad=sample.get('referenceQuad'); key=(name,quad)
        if name not in frames or type(quad) is not int or quad not in range(12) or key in seen:
            raise ValueError('Unexpected native mesh normal sample')
        seen.add(key); cube=quad//6; local=sample.get('inputNormal')
        native_quad=sample.get('quad')
        if type(native_quad) is not int or native_quad not in range(12): raise ValueError('Invalid native mesh face index')
        source=sources[native_quad*4]; axis=source.get('referenceFaceNormal'); rotation=source.get('cubeRotationRadians')
        if (source.get('transform')!=sample.get('transform') or source.get('normalMask')!=sample.get('flatMask')
            or not isinstance(source.get('path'),str) or not source['path']
            or not isinstance(axis,list) or len(axis)!=3 or not isinstance(rotation,list) or len(rotation)!=3
            or any(type(v) not in (int,float) or not math.isfinite(v) for v in axis+rotation)
            or any(abs(a-b)>1e-6 for a,b in zip(axis,AXES[quad%6]))
            or any(abs(a-b)>1e-6 for a,b in zip(rotation,native[name,cube]['nativeCubeRotationRadians']))):
            raise ValueError('Native mesh face normal source differs')
        if (not isinstance(local,list) or len(local)!=3 or any(type(v) not in (int,float) or not math.isfinite(v) for v in local)
            or sample.get('flatMask')!=0): raise ValueError('Invalid native mesh normal input')
        local_reference=[-local[0],local[1],-local[2]]
        rotation=matrix_values(cubes[name,cube]['isolatedNormalRotation'])
        control=transform(rotation,AXES[quad%6]); basis_error=max(abs(a-b) for a,b in zip(control,local_reference))
        if basis_error>1e-5: raise ValueError('Native face normal differs from reference cube rotation')
        max_basis_error=max(max_basis_error,basis_error)
        result=[pack(value) for value in transform(matrix_values(native[name,cube]['nativeBoneNormalAfter']),local_reference)]
        expected=packed[name][quad*4]
        history=history_kind([native[name,0]['referenceScale']] + ([native[name,1]['referenceScale']] if cube else []))
        bucket=counts.setdefault(history,{'faces':0,'matches':0,'differences':0,'ambiguousFaces':0})
        matches=result==expected; bucket['faces']+=1; bucket['matches' if matches else 'differences']+=1
        bucket['ambiguousFaces']+=int(ambiguities[name]>0)
        rows.append({'frame':name,'quad':quad,'history':history,'referencePacked':expected,'nativeMeshPacked':result,
                     'matches':matches,'frameHasAmbiguousCorrespondence':ambiguities[name]>0})
    if seen!={(name,quad) for name in frames for quad in range(12)}: raise ValueError('Native mesh normal samples incomplete')
    return {'scope':'CPU float32 diagnostic using actual captured baked vertex normals, reference-basis native bone tree and paired faces; not production shader or framebuffer parity',
            'counts':counts,'retainedNormalSources':len(sources),'maxLocalBasisError':max_basis_error,'faces':rows}


def audit(capture, reference):
    frames=reference['frames']; packed=reference['packedNormals']; records=capture['cubes']
    if len(frames)!=68 or set(frames)!=set(packed) or len(records)!=136:
        raise ValueError('Normal matrix capture inventory differs')
    bone_rows=capture.get('boneNormals')
    if not isinstance(bone_rows,list) or len(bone_rows)!=136: raise ValueError('Bone normal matrix inventory differs')
    bones={}
    for bone in bone_rows:
        key=(bone.get('view'),bone.get('bone'))
        if key[0] not in frames or key[1] not in ('root','arm') or key in bones: raise ValueError('Unexpected bone normal matrix')
        for stage in ('before','local','after','afterRotation','afterScale','isolatedRotation','isolatedScale'): matrix_values(bone.get(stage))
        axis_stages=bone.get('axisStages'); isolated_axes=bone.get('isolatedAxes')
        if not isinstance(axis_stages,dict) or set(axis_stages)!={'x','y','z'} or not isinstance(isolated_axes,dict) or set(isolated_axes)!={'x','y','z'}:
            raise ValueError('Bone normal rotation stages incomplete')
        replay=matrix_values(bone['before'])
        for axis in ('z','y','x'):
            replay=multiply(replay,matrix_values(isolated_axes[axis]))
            if any(not operation_equivalent(a,b) for a,b in zip(replay,matrix_values(axis_stages[axis]))):
                raise ValueError('Bone normal rotation replay differs')
        if any(not equivalent(a,b) for a,b in zip(matrix_values(axis_stages['x']),matrix_values(bone['afterRotation']))):
            raise ValueError('Bone normal combined rotation differs')
        scale=matrix_values(bone['isolatedScale'])
        replay=[float32(replay[column*3+row]*scale[column*3+column]) for column in range(3) for row in range(3)]
        if any(not operation_equivalent(a,b) for a,b in zip(replay,matrix_values(bone['afterScale']))):
            raise ValueError('Bone normal scale replay differs')
        if any(not equivalent(a,b) for a,b in zip(matrix_values(bone['afterScale']),matrix_values(bone['after']))):
            raise ValueError('Bone translation changed normal matrix')
        bones[key]=bone
    if set(bones)!={(name,bone) for name in frames for bone in ('root','arm')}: raise ValueError('Bone normal matrices incomplete')
    for name in frames:
        if any(not equivalent(a,b) for a,b in zip(matrix_values(bones[name,'root']['after']),matrix_values(bones[name,'arm']['before']))):
            raise ValueError('Child bone normal matrix differs from parent')
    native_rows=capture.get('nativeCubes')
    if not isinstance(native_rows,list) or len(native_rows)!=136: raise ValueError('Native rotation inventory differs')
    native={}; native_scale_count=0
    for row in native_rows:
        key=(row.get('view'),row.get('cube'))
        if key[0] not in frames or type(key[1]) is not int or key[1] not in (0,1) or key in native: raise ValueError('Unexpected native rotation')
        angles=row.get('nativeRotationRadians'); reference_angles=row.get('referenceRotationRadians')
        if (not isinstance(angles,list) or len(angles)!=3 or not isinstance(reference_angles,list) or len(reference_angles)!=3
            or any(type(x) not in (int,float) or not math.isfinite(x) for x in angles+reference_angles)):
            raise ValueError('Malformed native bone rotation')
        scales=row.get('nativeAppliedScale'); reference_scale=row.get('referenceScale')
        if (not isinstance(scales,list) or len(scales)!=3 or not isinstance(reference_scale,list) or len(reference_scale)!=3
            or any(type(x) not in (int,float) or not math.isfinite(x) for x in scales+reference_scale)
            or any(abs(a-b)>1e-6 for a,b in zip(scales,reference_scale))):
            raise ValueError('Native bone scale differs')
        eligible=all(x!=0 for x in scales) and sum(x<0 for x in scales)%2==0
        if eligible:
            magnitude=math.prod(scales)**(1/3)
            scale_matrix=matrix_values(bones[key[0],'root' if key[1]==0 else 'arm']['isolatedScale'])
            if any(abs(magnitude/scales[i]-scale_matrix[i*4])>max(1e-5,abs(scale_matrix[i*4])*1e-5) for i in range(3)):
                raise ValueError('Native normal scale factors differ')
            native_scale_count+=1
        native_tree=matrix_values(row.get('nativeBoneNormalAfter'))
        reference_tree=matrix_values(bones[key[0],'root' if key[1]==0 else 'arm']['after'])
        if any(not operation_equivalent(a,b) for a,b in zip(native_tree,reference_tree)):
            raise ValueError('Native transform tree normal differs')
        converted=(-angles[0],angles[1],-angles[2])
        if any(abs(a-b)>1e-6 for a,b in zip(converted,reference_angles)): raise ValueError('Native bone rotation differs')
        for axis,angle in zip(('x','y','z'),converted):
            c=math.cos(angle); q=math.sin(angle)
            expected={'x':[1,0,0,0,c,q,0,-q,c], 'y':[c,0,-q,0,1,0,q,0,c], 'z':[c,q,0,-q,c,0,0,0,1]}[axis]
            captured=matrix_values(bones[key[0],'root' if key[1]==0 else 'arm']['isolatedAxes'][axis])
            if any(abs(a-b)>2e-6 for a,b in zip(expected,captured)): raise ValueError('Native bone rotation axis differs')
        native[key]=row
    if set(native)!={(name,cube) for name in frames for cube in (0,1)}: raise ValueError('Native rotations incomplete')
    if native_scale_count != 113: raise ValueError('Native normal scale inventory differs')
    seen=set(); counts={'bones':len(bones),'nativeTransformTreeBones':len(native),'nativeCubeMatrices':0,'nativeCubePackedMatches':0,'nativeScaleOperations':len(native),'referenceScaleOperations':0,'positiveDeterminantScaleOperations':native_scale_count,'nativeRotationAxes':len(native)*3,'rotationSteps':len(bones)*3,'scaleSteps':len(bones),'faces':0,'finiteFaces':0,'extremeFaces':0,'nonfiniteFaces':0,'packedMatches':0}; details=[]; cube_stages=[]; reassociated=[]; reassociated_counts={}
    for row in records:
        key=(row.get('view'),row.get('cube')); name,cube=key
        if name not in frames or type(cube) is not int or cube not in (0,1) or key in seen:
            raise ValueError('Unexpected normal matrix cube')
        seen.add(key); raw=row.get('normalStages')
        if not isinstance(raw,dict) or set(raw)!=set(STAGES): raise ValueError('Normal matrix stages incomplete')
        matrices={stage:matrix_values(raw[stage]) for stage in STAGES}
        isolated_rotation=matrix_values(row.get('isolatedNormalRotation'))
        if any(not math.isfinite(value) for value in isolated_rotation): raise ValueError('Nonfinite isolated cube rotation')
        history_scales=[native[name,0]['referenceScale']] + ([native[name,1]['referenceScale']] if cube else [])
        history=history_kind(history_scales)
        if any(not equivalent(x,y) for x,y in zip(matrices['before'],matrices['afterPivot'])) or any(not equivalent(x,y) for x,y in zip(matrices['afterRotation'],matrices['afterAway'])):
            raise ValueError('Cube translation changed the normal matrix')
        cube_stages.append({'frame':name,'cube':cube,'normalStages':raw})
        bone=bones[name,'root' if cube==0 else 'arm']
        if any(not equivalent(a,b) for a,b in zip(matrices['before'],matrix_values(bone['after']))):
            raise ValueError('Cube normal matrix differs from its bone')
        matrix=matrices['afterRotation']
        native_cube=matrix_values(native[name,cube].get('nativeCubeNormalAfter'))
        cube_angles=native[name,cube].get('nativeCubeRotationRadians')
        if not isinstance(cube_angles,list) or len(cube_angles)!=3 or any(type(v) not in (int,float) or not math.isfinite(v) for v in cube_angles):
            raise ValueError('Invalid native cube rotation')
        if any(not operation_equivalent(a,b) for a,b in zip(native_cube,matrix)):
            raise ValueError('Native cube normal matrix differs')
        counts['nativeCubeMatrices']+=1
        if len(frames[name])!=48 or len(packed[name])!=48: raise ValueError('Incomplete face vertex stream')
        for face,axis in enumerate(AXES):
            quad=cube*6+face
            actual=[sum(matrix[column*3+component]*axis[column] for column in range(3)) for component in range(3)]
            reference_normal=[float(x) for x in frames[name][quad*4][5:8]]
            reference_packed=packed[name][quad*4]
            if [pack(v) for v in transform(native_cube,axis)] != reference_packed:
                raise ValueError('Native cube normal matrix packed output differs')
            counts['nativeCubePackedMatches']+=1
            candidate=transform(matrix_values(native[name,cube]['nativeBoneNormalAfter']),transform(isolated_rotation,axis))
            candidate_packed=[pack(value) for value in candidate]
            matches=candidate_packed==reference_packed
            bucket=reassociated_counts.setdefault(history,{'faces':0,'matches':0,'differences':0})
            bucket['faces']+=1; bucket['matches' if matches else 'differences']+=1
            reassociated.append({'frame':name,'cube':cube,'quad':quad,'history':history,'referencePacked':reference_packed,'candidatePacked':candidate_packed,'matches':matches})
            if any(not equivalent(a,b) for a,b in zip(actual,reference_normal)):
                raise ValueError('Normal matrix does not reproduce emitted normal')
            if [pack(x) for x in actual]!=reference_packed:
                raise ValueError('Normal matrix does not reproduce packed normal')
            kind='nonfiniteFaces' if any(not math.isfinite(x) for x in actual) else 'extremeFaces' if any(abs(x)>1e6 for x in actual) else 'finiteFaces'
            counts['faces']+=1; counts[kind]+=1; counts['packedMatches']+=1
            details.append({'frame':name,'cube':cube,'quad':quad,'classification':kind})
    if seen!={(name,cube) for name in frames for cube in (0,1)} or counts['faces']!=816:
        raise ValueError('Normal matrix capture is incomplete')
    return {'counts':counts,'scope':'Reference cube-stage normal matrices replayed against captured GeckoLib face normals and game packing; not production shader parity', 'faces':details,'reassociatedRotation':{'scope':'Float32 reference-basis diagnostic using isolated reference cube rotation and native bone tree; not actual native mesh normals or production shader','counts':reassociated_counts,'faces':reassociated},'cubeStages':cube_stages,'boneStages':bone_rows}
