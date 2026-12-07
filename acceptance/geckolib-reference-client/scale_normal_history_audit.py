#!/usr/bin/env python3
# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
"""Audit a final-matrix normal candidate against the layered scale fixture.

This is a reference-input diagnostic, not a production shader or pixel gate.
"""
import argparse
import html
import json
import math
import struct
from pathlib import Path
import xml.etree.ElementTree as ET

import scale_cube_stage_audit as stages
import scale_normal_matrix_audit as normal_matrices

AXES = ((-1,0,0),(1,0,0),(0,0,-1),(0,0,1),(0,1,0),(0,-1,0))


def cross(a, b):
    return (a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])


def evaluate_normal(matrix, normal):
    columns = [matrix[0:3], matrix[4:7], matrix[8:11]]
    cofactors = [cross(columns[1], columns[2]), cross(columns[2], columns[0]), cross(columns[0], columns[1])]
    determinant = sum(a*b for a,b in zip(columns[0], cofactors[0]))
    if determinant <= 1e-12:
        return determinant, None
    factor = determinant ** (1/3) / determinant
    return determinant, [factor * sum(cofactors[j][i] * normal[j] for j in range(3)) for i in range(3)]


def reference_light(normal):
    directions = ((.2, 1., -.7), (-.2, 1., .7))
    return min(1., .4 + .6 * sum(max(0., sum(a*b for a,b in zip(direction, normal)) /
        math.sqrt(sum(a*a for a in direction))) for direction in directions))


def require_test_passed(path, classname, name, label):
    suite=ET.fromstring(path.read_bytes()); cases=suite.findall('testcase')
    if (suite.tag != 'testsuite' or suite.get('name') != classname
        or any(suite.get(k) != v for k,v in {'tests':'1','failures':'0','errors':'0','skipped':'0'}.items())
        or len(cases)!=1 or cases[0].get('classname')!=classname or cases[0].get('name')!=name
        or any(cases[0].find(tag) is not None for tag in ('failure','error','skipped'))):
        raise ValueError(label+' did not pass')


def verify_gpu(path, junit, light, stage_path, reference_path, reference, rows):
    require_test_passed(junit,'de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoScaleNormalHistoryGpuTest',
                        'replayLayeredScaleNormals','Scale normal GPU test')
    data=json.loads(path.read_text())
    test_source=stages.ROOT/'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoScaleNormalHistoryGpuTest.kt'
    candidate_source=stages.ROOT/'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoWorldNormalCandidateProbe.kt'
    light_probe_source=stages.ROOT/'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCapturedNormalLightProbe.kt'
    shader_root=stages.ROOT/'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal'
    production_probe=stages.ROOT/'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoSkeletalVertexShadeProbe.kt'
    matrix_probe=stages.ROOT/'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCapturedMatrixLightProbe.kt'
    operation_source=stages.ROOT/'src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoNormalMatrix.kt'
    native_rotation_source=stages.ROOT/'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt'
    normal_packing_source=stages.ROOT/'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLocalPositionDraw.kt'
    if (data.get('normalPackingSourceSha256') != stages.digest(normal_packing_source) or data.get('nativeRotationSourceSha256') != stages.digest(native_rotation_source) or data.get('operationSourceSha256') != stages.digest(operation_source) or data.get('matrixProbeSourceSha256') != stages.digest(matrix_probe) or data.get('productionProbeSourceSha256') != stages.digest(production_probe) or any(data.get('production'+name+'Sha256') != stages.digest(shader_root/file) for name,file in [('Vertex','vertex.glsl'),('Buffer','buffer.glsl'),('Shade','shade.glsl')])
        or data.get('packedLightProbeSourceSha256') != stages.digest(light_probe_source) or data.get('referenceSha256') != stages.digest(reference_path) or data.get('stagesSha256') != stages.digest(stage_path)
        or data.get('lightSha256') != stages.digest(light) or data.get('testSourceSha256') != stages.digest(test_source)
        or data.get('candidateSourceSha256') != stages.digest(candidate_source)):
        raise ValueError('Scale normal GPU provenance differs')
    expected={(row['frame'],row['quad']) for row in rows if row['reconstructionEligible'] and row['nativeStatus']=='compared'}
    samples=data.get('samples')
    if (len(expected)!=552 or data.get('comparedFaces')!=552 or data.get('ineligibleFaces')!=264
        or type(data.get('negativeControls')) is not int or data['negativeControls'] <= 0
        or not isinstance(samples,list) or len(samples)!=552):
        raise ValueError('Scale normal GPU inventory differs')
    seen=set(); raw_errors=[]; packed_errors=[]
    for sample in samples:
        key=(sample.get('frame'),sample.get('quad'))
        if key not in expected or key in seen: raise ValueError('Duplicate or unexpected GPU sample')
        seen.add(key); frame,quad=key
        raw=sample.get('raw'); packed=sample.get('packed')
        if (not isinstance(raw,list) or len(raw)!=3 or not isinstance(packed,list) or len(packed)!=3
            or any(type(v) not in (int,float) or not math.isfinite(v) for v in raw+packed)):
            raise ValueError('Malformed GPU normal sample')
        expected_raw=reference['frames'][frame][quad*4][5:8]; expected_bytes=reference['packedNormals'][frame][quad*4]
        raw_error=max(abs(a-b) for a,b in zip(raw,expected_raw))
        packed_error=max(abs(a-b/127) for a,b in zip(packed,expected_bytes))
        if (raw_error >= .00002 or packed_error > 1.01/127
            or abs(raw_error-sample.get('maxRawError',float('inf'))) > 1e-6
            or abs(packed_error-sample.get('maxPackedError',float('inf'))) > 1e-6):
            raise ValueError('GPU normal differs from reference')
        raw_errors.append(raw_error); packed_errors.append(packed_error)
    if seen != expected: raise ValueError('Scale normal GPU samples incomplete')
    expected_operations={(row['frame'],bone) for row in rows for bone in ('root','arm')}
    operations=data.get('operationSamples')
    stage=json.loads(stage_path.read_text()); native_rows=stage.get('nativeCubes',[]); bone_rows=stage.get('boneNormals',[])
    native_keys={(row['view'],'root' if row['cube']==0 else 'arm') for row in native_rows}
    reference_factors={(row['view'],row['bone']):[float(row['isolatedScale'][i]) for i in (0,4,8)] for row in bone_rows}
    if (not isinstance(operations,list) or len(operations)!=136 or len(native_keys)!=136 or set(reference_factors)!=expected_operations
        or {(item.get('frame'),item.get('bone')) for item in operations}!=expected_operations
        or any(item.get('parentSource')!='native-hierarchy' or item.get('treeSource')!='evaluated-transform-tree' or item.get('scaleSource')!='native' for item in operations)):
        raise ValueError('Normal operation replay inventory differs')
    for item in operations:
        key=(item['frame'],item['bone']); raw=item.get('scaleFactors')
        if not isinstance(raw,list) or len(raw)!=3 or any(not (type(value) in (int,float) and math.isfinite(value) or type(value) is str and value in ('NaN','Infinity','-Infinity')) for value in raw):
            raise ValueError('Malformed native normal scale factors')
        actual=[float(value) for value in raw]
        for actual_value,expected_value in zip(actual,reference_factors[key]):
            if not (math.isnan(actual_value) and math.isnan(expected_value)) and struct.pack('>f',actual_value)!=struct.pack('>f',expected_value):
                raise ValueError('Native normal scale factor bits differ')
    packed_samples=data.get('packedLightSamples'); all_faces={(row['frame'],row['quad']) for row in rows}
    if len(all_faces)!=816 or not isinstance(packed_samples,list) or len(packed_samples)!=816:
        raise ValueError('Packed light inventory differs')
    packed_seen=set(); shade_errors=[]; production_differences={}; stream_histories={}
    eligible_production={'faces':0,'outsideTolerance':0,'maxDifference':0.}
    row_by_face={(row['frame'],row['quad']):row for row in rows}
    for sample in packed_samples:
        key=(sample.get('frame'),sample.get('quad'))
        if key not in all_faces or key in packed_seen: raise ValueError('Duplicate or unexpected packed light sample')
        packed_seen.add(key); frame,quad=key
        expected_bytes=reference['packedNormals'][frame][quad*4]
        if sample.get('packedNormal') != expected_bytes: raise ValueError('Packed light input differs')
        shade=sample.get('shade')
        if type(shade) not in (int,float) or not math.isfinite(shade): raise ValueError('Malformed packed light sample')
        error=abs(shade-reference_light([v/127 for v in expected_bytes]))
        if error > .00001: raise ValueError('Packed light result differs')
        shade_errors.append(error)
        matrix_packed=sample.get('nativeCubeMatrixPacked'); matrix_shade=sample.get('nativeCubeMatrixShade')
        if (not isinstance(matrix_packed,list) or len(matrix_packed)!=3
            or any(type(v) not in (int,float) or not math.isfinite(v) for v in matrix_packed)
            or any(abs(a-b/127)>.00001 for a,b in zip(matrix_packed,expected_bytes))
            or type(matrix_shade) not in (int,float) or not math.isfinite(matrix_shade) or abs(matrix_shade-shade)>.00001):
            raise ValueError('Native cube matrix GPU replay differs')
        stream_shade=sample.get('nativeStreamShade')
        if type(stream_shade) not in (int,float) or not math.isfinite(stream_shade) or abs(stream_shade-shade)>.00001:
            raise ValueError('Native normal stream shader differs')
        stream_bucket=stream_histories.setdefault(row_by_face[key]['history'], {'faces':0,'maxDifference':0.})
        stream_bucket['faces']+=1
        stream_bucket['maxDifference']=max(stream_bucket['maxDifference'],abs(stream_shade-shade))
        production=sample.get('productionShade')
        if type(production) not in (int,float) or not math.isfinite(production) or not 0 <= production <= 3.1:
            raise ValueError('Malformed production shade sample')
        bucket=production_differences.setdefault(row_by_face[key]['history'], {'faces':0,'outsideTolerance':0,'maxDifference':0.})
        difference=abs(shade-production); bucket['faces']+=1
        row_by_face[key].update(referenceShade=shade,productionShade=production,shadeDifference=difference)
        bucket['outsideTolerance']+=difference>.005; bucket['maxDifference']=max(bucket['maxDifference'],difference)
        if key in expected:
            eligible_production['faces']+=1; eligible_production['outsideTolerance']+=difference>.005
            eligible_production['maxDifference']=max(eligible_production['maxDifference'],difference)
    controls=data.get('packedLightControls')
    expected_controls=[reference_light([0,1,0]),reference_light([0,-1,0])]
    if (not isinstance(controls,list) or len(controls)!=2 or any(type(v) not in (int,float) or not math.isfinite(v) for v in controls)
        or any(abs(a-b)>.00001 for a,b in zip(controls,expected_controls)) or abs(controls[0]-controls[1])<.01):
        raise ValueError('Packed light controls differ')
    histories={history:sum(row['history']==history for row in rows) for history in ('positive scale','zero scale','reflected scale')}
    if histories != {'positive scale':540,'zero scale':144,'reflected scale':132}: raise ValueError('Packed light histories differ')
    return {'packedLight':{'faces':len(packed_seen),'nativeCubeMatrixGpuFaces':len(packed_seen),'nativeStreamShaderFaces':len(packed_seen),'histories':histories,'maxShadeError':max(shade_errors),
                           'nativeStreamComparison':{'tolerance':.00001,'histories':stream_histories,
                               'scope':'Native normal replay and production byte packing supplied to the production shader normal-stream input with synthetic lighting; not a live draw or framebuffer comparison'},
                           'scope':'Captured game-packed normals and synthetic light directions; not live world lighting',
                           'productionComparison':{'tolerance':.005,'histories':production_differences,'eligible':eligible_production,
                               'scope':'Actual production vertex shader with model-derived cube matrices and reference packed-light replay in a shared synthetic basis; not framebuffer or live world parity'}},
            'gpuSha256':stages.digest(path),'junitSha256':stages.digest(junit),'lightSha256':stages.digest(light),
            'operationReplayBones':len(operations),'nativeHierarchyParents':len(operations),'nativeTransformTreeBones':len(operations),'nativeScaleOperations':136,'referenceScaleOperations':0,'comparedFaces':len(seen),'ineligibleFaces':data['ineligibleFaces'],'negativeControls':data['negativeControls'],
            'maxRawError':max(raw_errors),'maxPackedError':max(packed_errors)}


def audit(stage_path, reference_path, junit_path, gpu_path=None, gpu_junit=None, light=None, mesh_path=None, mesh_junit=None):
    position_stages=stages.audit(stage_path, reference_path)
    native_position=(position_stages.get('native') or {})
    for name in ('nativePositionTree','nativePositionTreeCubes'):
        value=native_position.get(name)
        if not isinstance(value,dict) or value.get('samples') != 136 or value.get('exact') != 136 or value.get('maxAbsoluteDifference') != 0:
            raise ValueError('Native sequential position evidence differs')
    require_test_passed(junit_path,'de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest',
                        'scaleLadderReferenceVertices()','Reference capture test')
    data = json.loads(reference_path.read_text()); capture = json.loads(stage_path.read_text())
    matrices=normal_matrices.audit(capture,data)
    if (mesh_path is None) != (mesh_junit is None): raise ValueError('Native mesh capture and JUnit must be supplied together')
    native_mesh=None
    if mesh_path is not None:
        require_test_passed(mesh_junit,'de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest',
                            'candidate neutral views use the native skeletal shader','Native mesh capture test')
        native_mesh=normal_matrices.audit_native_mesh(capture,data,json.loads(mesh_path.read_text()),stages.digest(reference_path))
        native_mesh['geometrySha256']=stages.digest(mesh_path); native_mesh['junitSha256']=stages.digest(mesh_junit)
    frames = data['frames']; info = data['frameInfo']; packed = data['packedNormals']
    if set(frames) != set(info) or set(frames) != set(packed) or len(frames) != 68:
        raise ValueError('Scale frame inventory differs')
    ref = {(row['view'],row['cube']):row['stages']['afterRotation'] for row in capture['cubes']}
    native = {(row['view'],row['cube']):row for row in capture['nativeCubes']}
    if set(ref) != set(native): raise ValueError('Scale-history inventory differs')
    # The neutral pose is a unit-scale control for identifying the six local
    # face normals. Check, rather than assume, that this fixture has that basis.
    for quad in range(12):
        matrix = ref[('yaw-0.png',quad//6)]; observed = frames['yaw-0.png'][quad*4][5:8]
        local = [sum(matrix[c*4+r]*observed[r] for r in range(3)) for c in range(3)]
        if any(abs(a-b)>1e-5 for a,b in zip(local,AXES[quad%6])):
            raise ValueError('Neutral reference face basis differs')
    counts = {}; rows = []
    for name, vertices in frames.items():
        if len(vertices) != 48 or len(packed[name]) != 48: raise ValueError('Incomplete reference vertex stream')
        for quad in range(12):
            cube = quad//6; scale = native[(name,0)]['referenceScale'] + (native[(name,1)]['referenceScale'] if cube else [])
            if any(not isinstance(x,(int,float)) or not math.isfinite(x) for x in scale): raise ValueError('Invalid sampled scale')
            history = 'zero scale' if 0 in scale else 'reflected scale' if any(x<0 for x in scale) else 'positive scale'
            eligible = all(all(x!=0 for x in scale[i:i+3]) and sum(x<0 for x in scale[i:i+3])%2==0 for i in range(0,len(scale),3))
            normal = vertices[quad*4][5:8]; bytes_ = packed[name][quad*4]
            if any(vertices[quad*4+j][5:8] != normal or packed[name][quad*4+j] != bytes_ for j in range(4)):
                raise ValueError('Reference face normal differs across its vertices')
            determinant, candidate = evaluate_normal(ref[(name,cube)],AXES[quad%6])
            finite = all(type(v) in (int,float) and math.isfinite(v) for v in normal)
            if history == 'zero scale': status = 'zero scale not evaluated'
            elif candidate is None: status = 'nonpositive or near-zero determinant not evaluated'
            elif not finite: status = 'nonfinite reference not evaluated'
            else: status = 'compared'
            error = max(abs(a-b) for a,b in zip(candidate,normal)) if status == 'compared' else None
            packed_error = max(abs(math.trunc(max(-1.,min(1.,a))*127)-b) for a,b in zip(candidate,bytes_)) if error is not None else None
            native_determinant, native_candidate = evaluate_normal(native[(name,cube)]['stages']['afterRotation'],AXES[quad%6])
            if history == 'zero scale': native_status = 'zero scale not evaluated'
            elif native_candidate is None: native_status = 'nonpositive or near-zero determinant not evaluated'
            elif not finite: native_status = 'nonfinite reference not evaluated'
            else: native_status = 'compared'
            native_error = max(abs(a-b) for a,b in zip(native_candidate,normal)) if native_status == 'compared' else None
            native_packed_error = max(abs(math.trunc(max(-1.,min(1.,a))*127)-b) for a,b in zip(native_candidate,bytes_)) if native_error is not None else None
            key = history + ': ' + status
            bucket = counts.setdefault(key,{'faces':0,'maxRawError':None,'maxPackedByteError':None})
            bucket['faces'] += 1
            if error is not None:
                bucket['maxRawError'] = max(bucket['maxRawError'] or 0.,error)
                bucket['maxPackedByteError'] = max(bucket['maxPackedByteError'] or 0,packed_error)
            native_key = 'native matrices / ' + history + ': ' + native_status
            native_bucket = counts.setdefault(native_key,{'faces':0,'maxRawError':None,'maxPackedByteError':None})
            native_bucket['faces'] += 1
            if native_error is not None:
                native_bucket['maxRawError'] = max(native_bucket['maxRawError'] or 0.,native_error)
                native_bucket['maxPackedByteError'] = max(native_bucket['maxPackedByteError'] or 0,native_packed_error)
            rows.append({'frame':name,'cube':cube,'quad':quad,'history':history,'status':status,
                         'maxRawError':error,'maxPackedByteError':packed_error,'reconstructionEligible':eligible,'nativeStatus':native_status,
                         'nativeMaxRawError':native_error,'nativeMaxPackedByteError':native_packed_error})
    if any(x is not None for x in (gpu_path,gpu_junit,light)) and not all(x is not None for x in (gpu_path,gpu_junit,light)):
        raise ValueError('GPU result, JUnit and light source must be supplied together')
    gpu=verify_gpu(gpu_path,gpu_junit,light,stage_path,reference_path,data,rows) if gpu_path else None
    return {'schema':1,'diagnosticOnly':True,'scope':'CPU reconstruction and optional experimental GPU replay from captured reference and model-derived native cube matrices; no production shader or framebuffer parity',
            'referenceSha256':stages.digest(reference_path),'stagesSha256':stages.digest(stage_path),'junitSha256':stages.digest(junit_path),
            'scriptSha256':stages.digest(Path(__file__)),'normalMatrixScriptSha256':stages.digest(Path(normal_matrices.__file__)),'positionStages':position_stages,'normalMatrices':matrices,'nativeMesh':native_mesh,'counts':counts,'gpu':gpu,'faces':rows}


def page(report):
    summary = ''.join('<tr>'+''.join('<td>'+html.escape(str(value))+'</td>' for value in (name,data['faces'],data['maxRawError'],data['maxPackedByteError']))+'</tr>' for name,data in sorted(report['counts'].items()))
    bone_rows = ''.join('<tr>'+''.join('<td>'+html.escape(str(row[key]))+'</td>' for key in ('view','bone','before','isolatedAxes','axisStages','isolatedScale','afterScale','after'))+'</tr>' for row in report['normalMatrices'].get('boneStages',[]))
    matrix_rows = ''.join('<tr>'+''.join('<td>'+html.escape(str(value))+'</td>' for value in (row['frame'],row['cube'],row['normalStages']['before'],row['normalStages']['afterRotation']))+'</tr>' for row in report['normalMatrices'].get('cubeStages',[]))
    reassociated = report['normalMatrices']['reassociatedRotation']
    differences = ''.join('<tr>'+''.join('<td>'+html.escape(str(row[key]))+'</td>' for key in ('frame','cube','quad','history','referencePacked','candidatePacked'))+'</tr>' for row in reassociated['faces'] if not row['matches'])
    mesh = report.get('nativeMesh')
    mesh_rows = '' if mesh is None else ''.join('<tr>'+''.join('<td>'+html.escape(str(row[key]))+'</td>' for key in ('frame','quad','history','referencePacked','nativeMeshPacked','frameHasAmbiguousCorrespondence'))+'</tr>' for row in mesh['faces'] if not row['matches'])
    mesh_html = '' if mesh is None else '<h2>Actual baked mesh normal diagnostic</h2><p>'+html.escape(mesh['scope'])+'</p><p>'+html.escape(str(mesh['counts']))+'; maximum local basis error '+html.escape(str(mesh['maxLocalBasisError']))+'</p><details><summary>Different packed face normals</summary><table><tr><th>Frame</th><th>Quad</th><th>History</th><th>Reference</th><th>Native mesh</th><th>Ambiguous frame</th></tr>'+mesh_rows+'</table></details>'
    rows = ''.join('<tr>'+''.join('<td>'+html.escape(str(row.get(key)))+'</td>' for key in ('frame','cube','quad','history','status','maxRawError','maxPackedByteError','nativeStatus','nativeMaxRawError','nativeMaxPackedByteError','referenceShade','productionShade','shadeDifference'))+'</tr>' for row in report['faces'])
    return ('<!doctype html><meta charset="utf-8"><title>Scale normal history audit</title><h1>Scale normal history audit</h1>'
        '<p>CPU reconstruction and synthetic GPU comparisons, including the production vertex shader. Unassessed normal reconstruction cases are not passes. This does not establish live world lighting or framebuffer parity.</p>'
        '<p>Sequential native position tree: '+html.escape(str((report.get('positionStages') or {}).get('native',{}).get('nativePositionTree')))+'; cubes: '+html.escape(str((report.get('positionStages') or {}).get('native',{}).get('nativePositionTreeCubes')))+'. Controlled matrix replay, not production position or framebuffer parity.</p>'
        '<p>Reference normal matrix replay: '+html.escape(str(report['normalMatrices']['counts']))+'</p><p>Experimental GPU replay: '+html.escape(str(report['gpu']))+'</p><p><a href="manifest.json">Evidence manifest</a></p><table><tr><th>History and status</th><th>Faces</th><th>Max raw error</th><th>Max packed-byte error</th></tr>'+summary+'</table>'+
        mesh_html+
        '<h2>Pre-rotated normal operation-order diagnostic</h2><p>'+html.escape(reassociated['scope'])+'</p><p>'+html.escape(str(reassociated['counts']))+'</p><details><summary>Different packed face normals</summary><table><tr><th>Frame</th><th>Cube</th><th>Quad</th><th>History</th><th>Reference</th><th>Reassociated</th></tr>'+differences+'</table></details>'
        '<details><summary>Reference normal matrices for all bone stages</summary><p>Column-major matrices at each bone: incoming parent, isolated local operation and combined result.</p><table><tr><th>Frame</th><th>Bone</th><th>Parent</th><th>Isolated axes</th><th>Axis stages</th><th>Isolated scale</th><th>After scale</th><th>After</th></tr>'+bone_rows+'</table></details>'
        '<details><summary>Reference normal matrices for all cube stages</summary><p>Column-major matrices, before and after cube rotation; translation stages are checked for equality.</p><table><tr><th>Frame</th><th>Cube</th><th>Before rotation</th><th>After rotation</th></tr>'+matrix_rows+'</table></details>'
        '<h2>All face samples</h2><table><tr><th>Frame</th><th>Cube</th><th>Quad</th><th>History</th><th>Reference matrix status</th><th>Reference matrix raw error</th><th>Reference matrix packed-byte error</th><th>Native matrix status</th><th>Native matrix raw error</th><th>Native matrix packed-byte error</th><th>Reference packed shade</th><th>Production shade</th><th>Shade difference</th></tr>'+rows+'</table>')


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for name in ('stages','reference','junit','output'): parser.add_argument('--'+name,type=Path,required=True)
    for name in ('gpu','gpu-junit','light','mesh','mesh-junit'): parser.add_argument('--'+name,type=Path)
    parser.add_argument('--verify',action='store_true'); args=parser.parse_args()
    report=audit(args.stages,args.reference,args.junit,args.gpu,args.gpu_junit,args.light,args.mesh,args.mesh_junit); content=page(report)
    if args.verify:
        if json.loads((args.output/'manifest.json').read_text()) != report or (args.output/'index.html').read_text() != content:
            raise ValueError('Scale normal history report differs')
    else:
        args.output.mkdir(parents=False,exist_ok=False)
        (args.output/'manifest.json').write_text(json.dumps(report,indent=2)+'\n')
        (args.output/'index.html').write_text(content)
    print(json.dumps(report['counts'],indent=2))


if __name__ == '__main__': main()
