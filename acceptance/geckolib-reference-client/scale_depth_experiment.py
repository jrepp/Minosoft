#!/usr/bin/env python3
"""Compare an experimental GUI-depth scale capture with retained Minecraft frames."""
import argparse
import collections
import html
import json
import math
from pathlib import Path
import runpy
import struct
import sys
import xml.etree.ElementTree as ET

import capture
import scale_ladder_capture as scale


def isolated_faces(manifest, experiment):
    faces = manifest.get('isolatedQuadDifferences')
    if (manifest.get('isolatedProbeView') != 'clip-12-sample-3.png' or not isinstance(faces,list)
        or len(faces) != 12 or {f.get('nativeQuad') for f in faces} != set(range(12))
        or {f.get('upstreamQuad') for f in faces} != set(range(12))):
        raise ValueError('Isolated face inventory differs')
    result = []
    for face in faces:
        index = face['nativeQuad']; images = {}
        for kind in ('native','upstream','alternate-diagonal'):
            name = f'isolated-{kind}-{index}.png'; path = experiment/name
            if (not path.is_file() or path.is_symlink() or manifest['images'].get(name) != capture.digest(path)
                or capture.pixels(path)[:2] != (256,256)):
                raise ValueError('Isolated face image missing or changed')
            images[kind] = capture.digest(path)
        reference = experiment/f'isolated-upstream-{index}.png'
        for kind,key in (('native','differentPixels'),('alternate-diagonal','alternateDiagonalDifferentPixels')):
            if (type(face.get(key)) is not int or face[key] != capture.image_difference(experiment/f'isolated-{kind}-{index}.png',reference)['differentPixels']):
                raise ValueError('Isolated face comparison differs')
        result.append({'nativeQuad':index,'upstreamQuad':face['upstreamQuad'],
                       'differentPixels':face['differentPixels'],
                       'alternateDiagonalDifferentPixels':face['alternateDiagonalDifferentPixels'],'images':images})
    return result


def depth_probes(manifest, experiment):
    """Reconstruct the LEQUAL winner from isolated depth and color samples."""
    probes = manifest.get('isolatedCompositeDepthProbes')
    if not isinstance(probes,list): raise ValueError('Composite depth probes missing')
    def decode(name):
        w,h,c,rows = capture.pixels(experiment/name)
        if (w,h) != (256,256) or c not in (3,4): raise ValueError('Composite probe dimensions differ')
        def pixel(x,y):
            v = rows[y][x*c:(x+1)*c]
            return int.from_bytes(bytes(([v[3]] if c == 4 else [255])+list(v[:3])),'big',signed=True)
        return pixel
    images = {kind:decode(prefix+'clip-12-sample-3.png') for kind,prefix in (('native',''),('reference','upstream-'))}
    faces = {(kind,index):decode(f'isolated-{prefix}-{index}.png') for kind,prefix in (('native','native'),('reference','upstream')) for index in range(12)}
    coordinates = {(x,y) for y in range(256) for x in range(256) if images['native'](x,y) != images['reference'](x,y)}
    grouped = collections.defaultdict(dict)
    for probe in probes:
        if not isinstance(probe,dict): raise ValueError('Invalid composite depth probe')
        x,y,index = probe.get('x'),probe.get('y'),probe.get('nativeQuad')
        if type(x) is not int or type(y) is not int or type(index) is not int or (x,y) not in coordinates or index not in range(12) or index in grouped[x,y]:
            raise ValueError('Composite depth probe inventory differs')
        for kind in ('native','reference'):
            depth,color = probe.get(kind+'Depth'),probe.get(kind+'Color')
            if (type(depth) not in (int,float) or not math.isfinite(depth) or not 0 <= depth <= 1
                or type(color) is not int or color != faces[kind,index](x,y)):
                raise ValueError('Composite depth probe sample differs')
        grouped[x,y][index] = probe
    if set(grouped) != coordinates or any(set(group) != set(range(12)) for group in grouped.values()):
        raise ValueError('Composite depth probe inventory differs')
    winners = collections.Counter(); reconstructed = collections.Counter()
    for (x,y),group in grouped.items():
        selected = {}
        for kind in ('native','reference'):
            covered = [p for p in group.values() if p[kind+'Depth'] < 1]
            if not covered: raise ValueError('Composite depth probe has no visible face')
            nearest = min(p[kind+'Depth'] for p in covered)
            winner = max((p for p in covered if p[kind+'Depth'] == nearest),key=lambda p:p['nativeQuad'])
            selected[kind] = winner['nativeQuad']
            reconstructed[kind] += winner[kind+'Color'] == images[kind](x,y)
        winners[selected['native'],selected['reference']] += 1
    return {'differentCompositePixels':len(coordinates),'reconstructed':dict(reconstructed),
            'winners':[{'nativeQuad':n,'referenceQuad':r,'pixels':count} for (n,r),count in sorted(winners.items())]}


def hybrid_faces(manifest, experiment):
    rows=manifest.get('hybridReferenceFaces')
    if not isinstance(rows,list) or len(rows)!=12 or {r.get('referenceQuad') for r in rows} != set(range(12)):
        raise ValueError('Hybrid face inventory differs')
    result=[]
    for row in rows:
        index=row['referenceQuad']; name=f'hybrid-reference-face-{index}.png'; path=experiment/name
        if (not path.is_file() or path.is_symlink() or manifest['images'].get(name) != capture.digest(path)
            or capture.pixels(path)[:2] != (256,256)):
            raise ValueError('Hybrid face image missing or changed')
        for key,target in (('referencePixels','upstream-clip-12-sample-3.png'),('cpuLocalPixels','cpu-local-clip-12-sample-3.png')):
            if type(row.get(key)) is not int or row[key] != capture.image_difference(path,experiment/target)['differentPixels']:
                raise ValueError('Hybrid face pixel comparison differs')
        result.append({'referenceQuad':index,'referencePixels':row['referencePixels'],
                       'cpuLocalPixels':row['cpuLocalPixels'],'sha256':capture.digest(path)})
    return result


def hybrid_combined(manifest, experiment):
    row=manifest.get('hybridCombinedFaces'); name='hybrid-reference-faces-6-8.png'; path=experiment/name
    if (not isinstance(row,dict) or row.get('referenceQuads') != [6,8] or not path.is_file() or path.is_symlink()
        or manifest['images'].get(name) != capture.digest(path) or capture.pixels(path)[:2] != (256,256)):
        raise ValueError('Combined hybrid evidence differs')
    for key,target in (('referencePixels','upstream-clip-12-sample-3.png'),('cpuLocalPixels','cpu-local-clip-12-sample-3.png')):
        if type(row.get(key)) is not int or row[key] != capture.image_difference(path,experiment/target)['differentPixels']:
            raise ValueError('Combined hybrid comparison differs')
    return {**row,'sha256':capture.digest(path)}


def quad_matrix_control(manifest, experiment, reference, junit):
    control=manifest.get('referenceQuadMatrixControl')
    if control is None:
        if junit is not None: raise ValueError('Quad matrix test supplied without a replay')
        return None
    if junit is None: raise ValueError('Quad matrix replay requires reference capture test evidence')
    suite=ET.fromstring(junit.read_bytes())
    stage_path=experiment/'reference-quad-inputs.json'; image=experiment/'reference-quad-matrix.png'
    sources=capture.ROOT/'src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko'
    if (suite.tag!='testsuite' or any(suite.get(k)!=v for k,v in {'tests':'1','failures':'0','errors':'0','skipped':'0'}.items())
        or not stage_path.is_file() or stage_path.is_symlink() or not image.is_file() or image.is_symlink()
        or control.get('image') != image.name or control.get('inputSha256') != capture.digest(stage_path)
        or manifest['images'].get(image.name) != capture.digest(image) or capture.pixels(image)[:2] != (256,256)):
        raise ValueError('Quad matrix replay evidence differs')
    stage=json.loads(stage_path.read_text()); faces=stage.get('faces'); rows=json.loads(reference.read_text())['frames']['clip-12-sample-3.png']
    if (stage.get('schema') != 1 or stage.get('view') != 'clip-12-sample-3.png' or stage.get('referenceSha256') != capture.digest(reference)
        or stage.get('captureSourceSha256') != capture.digest(sources/'GeckoUpstreamControllerTest.kt')
        or stage.get('rendererObserverSha256') != capture.digest(sources/'GeckoBakedGeometryReferenceTest.kt')
        or not isinstance(faces,list) or len(faces)!=12 or [f.get('referenceQuad') for f in faces] != list(range(12))):
        raise ValueError('Quad matrix replay reference provenance differs')
    for i,face in enumerate(faces):
        matrix,vertices=face.get('matrixColumnMajor'),face.get('localVertices')
        if (not isinstance(matrix,list) or len(matrix)!=16 or any(type(v) not in (int,float) or not math.isfinite(v) for v in matrix)
            or not isinstance(vertices,list) or len(vertices)!=4): raise ValueError('Quad matrix replay face invalid')
        for j,vertex in enumerate(vertices):
            if not isinstance(vertex,list) or len(vertex)!=5 or any(type(v) not in (int,float) or not math.isfinite(v) for v in vertex):
                raise ValueError('Quad matrix replay vertex invalid')
            expected=rows[i*4+j]; xyz=[sum(matrix[c*4+r]*vertex[c] for c in range(3))+matrix[12+r] for r in range(3)]
            if any(abs(a-b)>1e-6 for a,b in zip(xyz+vertex[3:],expected[:5])): raise ValueError('Quad matrix replay vertex differs')
    for key,target in (('referencePixels','upstream-clip-12-sample-3.png'),('cpuLocalPixels','cpu-local-clip-12-sample-3.png')):
        if type(control.get(key)) is not int or control[key] != capture.image_difference(image,experiment/target)['differentPixels']:
            raise ValueError('Quad matrix replay comparison differs')
    sequential=manifest.get('nativeSequentialBoneControl'); sequential_result=None
    if sequential is not None:
        raw=stage.get('nativeSequentialControl'); seq_image=experiment/'native-sequential-bone.png'
        if (not isinstance(raw,dict) or raw.get('bone')!='arm' or raw.get('clip') != json.loads(reference.read_text())['frameInfo']['clip-12-sample-3.png']['clip']
            or abs(raw.get('seconds',-1)-json.loads(reference.read_text())['frameInfo']['clip-12-sample-3.png']['seconds'])>1e-6
            or not isinstance(raw.get('matrixColumnMajor'),list) or len(raw['matrixColumnMajor'])!=16
            or any(type(v) not in (int,float) or not math.isfinite(v) for v in raw['matrixColumnMajor'])
            or sequential.get('inputSha256') != capture.digest(stage_path) or sequential.get('image') != seq_image.name
            or not seq_image.is_file() or seq_image.is_symlink() or manifest['images'].get(seq_image.name) != capture.digest(seq_image)
            or capture.pixels(seq_image)[:2] != (256,256)):
            raise ValueError('Sequential bone control evidence differs')
        ref_bone=faces[6].get('boneMatrixColumnMajor'); stages=faces[6].get('boneStages')
        if (not isinstance(ref_bone,list) or len(ref_bone)!=16 or not isinstance(stages,dict)
            or stages.get('bone')!='arm' or stages.get('sequentialMatrixColumnMajor')!=ref_bone
            or any(type(v) not in (int,float) or not math.isfinite(v) for v in ref_bone)):
            raise ValueError('Sequential bone reference stages differ')
        reference_basis=[v*(-1 if i//4 in (0,2) else 1) for i,v in enumerate(ref_bone)]
        probes=manifest.get('isolatedVertexProbes',[]); baseline=next((p.get('transformColumnMajor') for p in probes if p.get('nativeQuad')==6),None)
        if not isinstance(baseline,list) or len(baseline)!=16: raise ValueError('Sequential bone baseline matrix missing')
        for key,target in (('referencePixels','upstream-clip-12-sample-3.png'),('nativePixels','clip-12-sample-3.png')):
            if type(sequential.get(key)) is not int or sequential[key] != capture.image_difference(seq_image,experiment/target)['differentPixels']:
                raise ValueError('Sequential bone image comparison differs')
        sequential_result={'imageSha256':capture.digest(seq_image),'referencePixels':sequential['referencePixels'],'nativePixels':sequential['nativePixels'],
                           'baselineMatrixMaxDifference':max(abs(a-b) for a,b in zip(baseline,reference_basis)),
                           'sequentialMatrixMaxDifference':max(abs(a-b) for a,b in zip(raw['matrixColumnMajor'],reference_basis))}
    native_control=manifest.get('nativeCombinedCubeControl'); native_result=None
    if native_control is not None:
        cubes=stage.get('nativeCombinedCubeControls'); native_image=experiment/'native-generated-cube-matrices.png'
        if (not isinstance(cubes,list) or len(cubes)!=2 or not isinstance(native_control,dict)
            or native_control.get('inputSha256') != capture.digest(stage_path) or native_control.get('image') != native_image.name
            or not native_image.is_file() or native_image.is_symlink() or manifest['images'].get(native_image.name) != capture.digest(native_image)
            or capture.pixels(native_image)[:2] != (256,256)):
            raise ValueError('Native cube matrix control evidence differs')
        deltas=[]
        for i,cube in enumerate(cubes):
            matrix=cube.get('matrixColumnMajor')
            if (cube.get('firstReferenceQuad')!=i*6 or cube.get('quadCount')!=6 or not isinstance(matrix,list) or len(matrix)!=16
                or any(type(v) not in (int,float) or not math.isfinite(v) for v in matrix)):
                raise ValueError('Native cube matrix input differs')
            deltas.append(max(abs(a-b) for a,b in zip(matrix,faces[i*6]['matrixColumnMajor'])))
        for key,target in (('referencePixels','upstream-clip-12-sample-3.png'),('nativePixels','clip-12-sample-3.png')):
            if type(native_control.get(key)) is not int or native_control[key] != capture.image_difference(native_image,experiment/target)['differentPixels']:
                raise ValueError('Native cube matrix image comparison differs')
        controls=manifest.get('nativeCubeTranslationControls')
        if not isinstance(controls,list) or len(controls)!=4 or [row.get('axes') for row in controls] != ['x','y','z','xyz']:
            raise ValueError('Native cube translation control inventory differs')
        translation=[]
        for row in controls:
            name=f'native-cube-translation-{row["axes"]}.png'; path=experiment/name
            if (row.get('image') != name or not path.is_file() or path.is_symlink() or manifest['images'].get(name)!=capture.digest(path)
                or capture.pixels(path)[:2] != (256,256)):
                raise ValueError('Native cube translation control image differs')
            for key,target in (('referencePixels','upstream-clip-12-sample-3.png'),('nativePixels','native-generated-cube-matrices.png')):
                if type(row.get(key)) is not int or row[key] != capture.image_difference(path,experiment/target)['differentPixels']:
                    raise ValueError('Native cube translation control comparison differs')
            translation.append({'axes':row['axes'],'imageSha256':capture.digest(path),
                                'referencePixels':row['referencePixels'],'nativePixels':row['nativePixels']})
        reassociated_control=manifest.get('nativeReassociatedCubeControl'); reassociated_result=None
        if reassociated_control is not None:
            reassociated_image=experiment/'native-reassociated-cube-matrices.png'
            if (not isinstance(reassociated_control,dict) or reassociated_control.get('inputSha256')!=capture.digest(stage_path)
                or reassociated_control.get('image')!=reassociated_image.name or not reassociated_image.is_file() or reassociated_image.is_symlink()
                or manifest['images'].get(reassociated_image.name)!=capture.digest(reassociated_image) or capture.pixels(reassociated_image)[:2]!=(256,256)):
                raise ValueError('Reassociated cube matrix control differs')
            geometry=json.loads((scale.FIXTURE/'fixture.geo.json').read_text())['minecraft:geometry'][0]['bones']
            f32=lambda value:struct.unpack('>f',struct.pack('>f',value))[0]
            reassociated_deltas=[]
            for index,cube in enumerate(cubes):
                matrix=cube.get('reassociatedMatrixColumnMajor'); stages=cube.get('cubeStages',{}); before=stages.get('afterRotation'); pivot=geometry[index]['cubes'][0]['pivot']
                if (not isinstance(matrix,list) or len(matrix)!=16 or not isinstance(before,list) or len(before)!=16
                    or any(type(v) not in (int,float) or not math.isfinite(v) for v in matrix+before)
                    or not isinstance(pivot,list) or len(pivot)!=3): raise ValueError('Reassociated cube matrix input differs')
                away=[f32(pivot[0]/16),f32(-pivot[1]/16),f32(-pivot[2]/16)]
                for row in range(4):
                    z=f32(f32(f32(before[8+row])*away[2])+f32(before[12+row]))
                    y=f32(f32(f32(before[4+row])*away[1])+z)
                    expected=f32(f32(f32(before[row])*away[0])+y)
                    if f32(matrix[12+row])!=expected: raise ValueError('Reassociated cube translation differs')
                if any(f32(matrix[j])!=f32(before[j]) for j in range(12)): raise ValueError('Reassociated cube rotation differs')
                reassociated_deltas.append(max(abs(a-b) for a,b in zip(matrix,faces[index*6]['matrixColumnMajor'])))
            for key,target in (('referencePixels','upstream-clip-12-sample-3.png'),('nativePixels','native-generated-cube-matrices.png')):
                if type(reassociated_control.get(key)) is not int or reassociated_control[key]!=capture.image_difference(reassociated_image,experiment/target)['differentPixels']:
                    raise ValueError('Reassociated cube image comparison differs')
            reassociated_result={'imageSha256':capture.digest(reassociated_image),'referencePixels':reassociated_control['referencePixels'],
                                 'nativePixels':reassociated_control['nativePixels'],'cubeMatrixMaxDifferences':reassociated_deltas}
        native_result={'imageSha256':capture.digest(native_image),'referencePixels':native_control['referencePixels'],
                       'nativePixels':native_control['nativePixels'],'cubeMatrixMaxDifferences':deltas,'translationControls':translation,'reassociated':reassociated_result}
    return {'inputSha256':capture.digest(stage_path),'junitSha256':capture.digest(junit),'imageSha256':capture.digest(image),
            'referencePixels':control['referencePixels'],'cpuLocalPixels':control['cpuLocalPixels'],'nativeSequential':sequential_result,'nativeCombinedCube':native_result}


def comparison_sources(manifest, experiment):
    sources = [('native',''), ('reference','upstream-'), ('cpuLocal','cpu-local-')]
    counts = manifest.get('nativeLocalOrderDifferentPixels')
    if counts is None:
        return sources
    views = manifest.get('views')
    if not isinstance(views,list) or not isinstance(counts,dict) or set(counts) != {v['image'] for v in views}:
        raise ValueError('Native local-order inventory differs')
    for view in views:
        name = view['image']; image = experiment/('native-local-order-'+name); reference = experiment/('upstream-'+name)
        if (not image.is_file() or image.is_symlink() or manifest.get('images',{}).get(image.name) != capture.digest(image)
            or type(counts[name]) is not int or counts[name] != capture.image_difference(image,reference)['differentPixels']):
            raise ValueError('Native local-order image or comparison differs')
    return sources + [('nativeLocal','native-local-order-')]


def experiment_info(game, native, reference, experiment_root):
    """Validate the retained game evidence and the explicitly experimental capture."""
    game_result = scale.verify_capture(game,native,reference)
    game_data = json.loads((game/'manifest.json').read_text())
    experiment = experiment_root/'experiment'; manifest = json.loads((experiment/'manifest.json').read_text())
    experiment_reference = experiment_root/'reference.json'
    junit = experiment_root/'junit/geckoScaleLadderGeometryDiagnosticTest/TEST-de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest.xml'
    suite = ET.fromstring(junit.read_bytes())
    if suite.tag != 'testsuite' or any(suite.get(k) != v for k,v in {'tests':'1','failures':'0','errors':'0','skipped':'0'}.items()):
        raise ValueError('Experimental render test did not pass without skips')
    if capture.digest(experiment_reference) != capture.digest(reference) or capture.digest(experiment/'reference-vertices.json') != capture.digest(reference):
        raise ValueError('Experimental reference vertices differ')
    depth = manifest.get('experimentalGameDepth',{}); viewport = manifest.get('experimentalFullViewport',{}); state = manifest.get('experimentalScaleDepthExperiment',{})
    game_viewport = game_data['gameDepthState']['viewport']
    native_manifest = json.loads((native/'manifest.json').read_text())
    camera = scale.camera_for_bounds(manifest.get('bounds'))
    gui_scale = float(depth.get('guiScale',0)); model_scale = float(depth.get('guiModelScale',0))
    source = capture.ROOT/'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko'
    capture.validate_capture_source_hashes(manifest)
    if (manifest.get('schema') != 1 or manifest.get('experimentalScaleGeometryOnly') is not True
        or not isinstance(depth,dict) or not isinstance(viewport,dict) or not isinstance(state,dict)
        or [0,0,viewport.get('width'),viewport.get('height')] != game_viewport or viewport.get('cropSize') != 256
        or viewport.get('sourceSha256') != capture.digest(source/'GeckoViewportControl.kt')
        or depth.get('vertexProbeSourceSha256') != capture.digest(source/'GeckoVertexPrecisionProbe.kt')
        or (state.get('framebufferDepthBits'),state.get('framebufferDepthComponentType'),state.get('depthFunction')) != (32,0x1406,0x0203)
        or not math.isfinite(gui_scale) or gui_scale <= 0 or not math.isfinite(model_scale)
        or depth.get('guiUlpBias') != 0 or abs(model_scale - 128*camera['scale']/gui_scale) > .0001
        or camera != game_data['camera'] or manifest.get('candidateManifestSha256') != capture.digest(scale.FIXTURE/'manifest.json')
        or manifest.get('inputs') != native_manifest.get('inputs') or manifest.get('referenceVerticesSha256') != capture.digest(reference)):
        raise ValueError('Experimental GUI depth or viewport provenance differs')
    game_state = scale.validate_depth((game/'client.log').read_text())
    if game_state['viewport'] != game_viewport or game_state['function'] != 0x0203 or game_state['componentType'] != 0x1406:
        raise ValueError('Game depth state differs')
    reference_data = json.loads(reference.read_text()); frame_info = reference_data['frameInfo']
    views = manifest.get('views')
    if not isinstance(views,list) or len(views) != len(frame_info) or {v.get('image') for v in views} != set(frame_info):
        raise ValueError('Experimental frame inventory differs')
    acceptance = runpy.run_path(str(capture.ROOT/'dev/gecko-acceptance.py'),run_name='scale_experiment_readback_verifier')
    readback = acceptance['verify_gpu_uniform_readback'](manifest,len(views))
    if readback['floatsPerFrame'] != 48: raise ValueError('Experimental scale transform inventory differs')
    if not isinstance(manifest.get('images'),dict): raise ValueError('Experimental image inventory missing')
    comparison_sources(manifest,experiment)
    isolated_faces(manifest,experiment)
    depth_probes(manifest,experiment)
    hybrid_faces(manifest,experiment)
    hybrid_combined(manifest,experiment)
    diagnostics = manifest.get('cpuLocalDiagnostics')
    if not isinstance(diagnostics,dict) or set(diagnostics) != set(frame_info): raise ValueError('Experimental CPU control inventory differs')
    for view in views:
        name = view['image']; info = frame_info[name]
        if (view.get('clip') != info['clip'] or abs(math.radians(view['yawDegrees'])-info['yawRadians']) > 1e-6
            or (info['clip'] is not None and abs(view['seconds']-info['seconds']) > 1e-6)):
            raise ValueError('Experimental frame timing differs')
        for prefix in ('','upstream-','cpu-local-'):
            path = experiment/(prefix+name)
            if not path.is_file() or path.is_symlink() or manifest['images'].get(prefix+name) != capture.digest(path) or capture.pixels(path)[:2] != (256,256):
                raise ValueError('Experimental image missing or changed')
        entry = diagnostics[name]
        cpu = experiment/('cpu-local-'+name)
        if (not isinstance(entry,dict) or entry.get('matchedQuadCount') != 12
            or type(entry.get('maximumMatchedUvDifference')) not in (int,float)
            or not 0 <= entry['maximumMatchedUvDifference'] <= 1e-6
            or entry.get('nativePixels') != capture.image_difference(cpu,experiment/name)['differentPixels']
            or entry.get('upstreamPixels') != capture.image_difference(cpu,experiment/('upstream-'+name))['differentPixels']):
            raise ValueError('Experimental CPU position control differs')
    return game_result,game_data,manifest,junit


def build_report(game, native, reference, experiment_root, output, quad_junit=None):
    game,native,reference,experiment_root = (p.resolve(strict=True) for p in (game,native,reference,experiment_root))
    game_result,game_data,manifest,junit = experiment_info(game,native,reference,experiment_root)
    output.mkdir(parents=False,exist_ok=False); experiment = experiment_root/'experiment'
    sources = comparison_sources(manifest,experiment)
    rows = []; cards = []; totals = {name:{'matched':0,'different':0,'unassessed':0} for name,_ in sources}
    faces = isolated_faces(manifest,experiment); depth_summary = depth_probes(manifest,experiment); hybrids = hybrid_faces(manifest,experiment); combined=hybrid_combined(manifest,experiment); quad_control=quad_matrix_control(manifest,experiment,reference,quad_junit); face_cards = []; hybrid_cards = []
    if quad_control is not None:
        (output/'reference-quad-matrix.png').write_bytes((experiment/'reference-quad-matrix.png').read_bytes())
        hybrid_cards.append(f'<section><h3>Reference quad positions and combined matrix on GPU</h3><img src="reference-quad-matrix.png" alt="Reference combined matrix replay"><p>Versus reference vertices: {quad_control["referencePixels"]} pixels; versus CPU-local: {quad_control["cpuLocalPixels"]} pixels.</p></section>')
        if quad_control['nativeSequential'] is not None:
            seq=quad_control['nativeSequential']; (output/'native-sequential-bone.png').write_bytes((experiment/'native-sequential-bone.png').read_bytes())
            hybrid_cards.append(f'<section><h3>Native sequential child-bone control</h3><img src="native-sequential-bone.png" alt="Sequential child-bone replay"><p>Versus reference: {seq["referencePixels"]} pixels; versus native baseline: {seq["nativePixels"]}. Matrix max difference from reference: {seq["sequentialMatrixMaxDifference"]}; baseline difference: {seq["baselineMatrixMaxDifference"]}.</p></section>')
        if quad_control['nativeCombinedCube'] is not None:
            cube=quad_control['nativeCombinedCube']; (output/'native-generated-cube-matrices.png').write_bytes((experiment/'native-generated-cube-matrices.png').read_bytes())
            hybrid_cards.append(f'<section><h3>Model-derived cube matrices with reference raw vertices</h3><img src="native-generated-cube-matrices.png" alt="Native generated cube matrix replay"><p>Versus reference: {cube["referencePixels"]} pixels; versus native baseline: {cube["nativePixels"]}. Matrix maximum differences: {html.escape(str(cube["cubeMatrixMaxDifferences"]))}.</p></section>')
            for row in cube['translationControls']:
                name=f'native-cube-translation-{row["axes"]}.png'; (output/name).write_bytes((experiment/name).read_bytes())
                hybrid_cards.append(f'<section><h3>Reference child translation {row["axes"]}</h3><img src="{name}" alt="Translation control {row["axes"]}"><p>Versus reference: {row["referencePixels"]} pixels; versus model-derived baseline: {row["nativePixels"]} pixels.</p></section>')
            if cube['reassociated'] is not None:
                reassoc=cube['reassociated']; (output/'native-reassociated-cube-matrices.png').write_bytes((experiment/'native-reassociated-cube-matrices.png').read_bytes())
                hybrid_cards.append(f'<section><h3>Reassociated model-derived cube translation</h3><img src="native-reassociated-cube-matrices.png" alt="Reassociated cube matrix replay"><p>Versus reference: {reassoc["referencePixels"]} pixels; versus model-derived baseline: {reassoc["nativePixels"]} pixels. Matrix maximum differences: {html.escape(str(reassoc["cubeMatrixMaxDifferences"]))}.</p></section>')
    combined_name='hybrid-reference-faces-6-8.png'; (output/combined_name).write_bytes((experiment/combined_name).read_bytes())
    hybrid_cards.append(f'<section><h3>Reference positions for faces 6 and 8 together</h3><img loading="lazy" src="{combined_name}" alt="Combined hybrid faces"><p>Versus reference: {combined["referencePixels"]} pixels; versus CPU-local baseline: {combined["cpuLocalPixels"]} pixels.</p></section>')
    for hybrid in hybrids:
        index=hybrid['referenceQuad']; name=f'hybrid-reference-face-{index}.png'; (output/name).write_bytes((experiment/name).read_bytes())
        hybrid_cards.append(f'<section><h3>Reference positions for face {index}</h3><img loading="lazy" src="{name}" alt="Hybrid face {index}"><p>Versus reference: {hybrid["referencePixels"]} pixels; versus CPU-local baseline: {hybrid["cpuLocalPixels"]} pixels.</p></section>')
    for face in faces:
        index = face['nativeQuad']
        for kind in face['images']:
            name = f'isolated-{kind}-{index}.png'; (output/name).write_bytes((experiment/name).read_bytes())
        face_cards.append(f'<section><h3>Face {index}</h3><p>Native vs reference: {face["differentPixels"]} differing pixels; alternate diagonal vs reference: {face["alternateDiagonalDifferentPixels"]}.</p>'
                          + ''.join(f'<img loading="lazy" src="isolated-{kind}-{index}.png" alt="Face {index}: {kind}">' for kind in face['images']) + '</section>')
    for view in manifest['views']:
        name = view['image']; game_crop = game/('crop-'+name); comparisons = {}
        for label,prefix in sources:
            source = experiment/(prefix+name); comparison,error = scale.compare_samples(game_crop,source)
            comparisons[label] = {'comparison':comparison,'comparisonError':error,'sha256':capture.digest(source)}
            if comparison is None: totals[label]['unassessed'] += 1
            else:
                difference = sum(comparison[k] for k in ('gameOnlyForeground','nativeOnlyForeground','overlapDifferentRgb'))
                totals[label]['different' if difference else 'matched'] += 1
            (output/(label+'-'+name)).write_bytes(source.read_bytes())
        (output/('game-'+name)).write_bytes(game_crop.read_bytes())
        rows.append({'image':name,'gameSha256':capture.digest(game_crop),'comparisons':comparisons,
                     'cpuLocalVsNativePixels':manifest['cpuLocalDiagnostics'][name]['nativePixels'],
                     'cpuLocalVsReferencePixels':manifest['cpuLocalDiagnostics'][name]['upstreamPixels']})
        label = html.escape(view['label']); summary = html.escape(str({key:value['comparison'] or value['comparisonError'] for key,value in comparisons.items()}))
        cards.append(f'<section><h2>{label}</h2><img loading="lazy" src="game-{name}" alt="Minecraft {label}">'
                     f'<img loading="lazy" src="native-{name}" alt="Experimental native {label}">'
                     f'<img loading="lazy" src="reference-{name}" alt="Experimental reference vertices {label}">'
                     f'<img loading="lazy" src="cpuLocal-{name}" alt="Experimental CPU positions {label}">'
                     + (f'<img loading="lazy" src="nativeLocal-{name}" alt="Native local geometry {label}">' if 'nativeLocal' in comparisons else '') + f'<p>{summary}</p>'
                     f'<p>CPU-local versus native: {manifest["cpuLocalDiagnostics"][name]["nativePixels"]} pixels; '
                     f'CPU-local versus reference vertices: {manifest["cpuLocalDiagnostics"][name]["upstreamPixels"]} pixels.</p></section>')
    report = {'schema':1,'diagnosticOnly':True,'scope':'Test-only reconstructed GUI depth, full-size float-depth framebuffer and shared fitted camera; not production parity',
              'gameManifestSha256':capture.digest(game/'manifest.json'),'nativeManifestSha256':capture.digest(native/'manifest.json'),
              'referenceSha256':capture.digest(reference),'experimentManifestSha256':capture.digest(experiment/'manifest.json'),
              'experimentJUnitSha256':capture.digest(junit),'scriptSha256':capture.digest(Path(__file__)),
              'helperSha256':capture.digest(Path(scale.__file__)),'gameVerification':game_result,'totals':totals,'frames':rows,'isolatedFaces':faces,'depthProbeSummary':depth_summary,'hybridFaces':hybrids,'hybridCombined':combined,'quadMatrixControl':quad_control}
    page = '<!doctype html><html lang="en"><meta charset="utf-8"><title>Scale GUI depth experiment</title><style>body{font:16px system-ui;background:#1b2028;color:white}img{width:256px;image-rendering:pixelated}section{margin:1.5em 0}p{overflow-wrap:anywhere}</style><h1>Scale ladder: experimental GUI depth</h1><p>Left to right: Minecraft, experimental native, GeckoLib vertices through the experimental shader, and CPU-transformed native positions. This is a test-only reconstructed shader and framebuffer, not production parity.</p><p>'+html.escape(str(totals))+'</p><p><a href="manifest.json">Manifest</a></p><h2>Hybrid positions: zero X scale midpoint</h2><p>Each image substitutes reference positions for one face, keeping all others at CPU-local positions, in reference face order. The control is diagnostic only.</p>'+''.join(hybrid_cards)+'<h2>Isolated faces: zero X scale midpoint</h2><p>For differing composite pixels, isolated depth samples reconstruct the LEQUAL winner in submission order. '+html.escape(str(depth_summary))+'</p><p>Left to right: native, reference vertices, alternate diagonal.</p>'+''.join(face_cards)+''.join(cards)+'</html>'
    (output/'index.html').write_text(page); report['indexSha256'] = capture.digest(output/'index.html')
    (output/'manifest.json').write_text(json.dumps(report,indent=2)+'\n')
    return totals


def verify_report(report_dir, game, native, reference, experiment_root, quad_junit=None):
    report_dir,game,native,reference,experiment_root = (p.resolve(strict=True) for p in (report_dir,game,native,reference,experiment_root))
    game_result,_,manifest,junit = experiment_info(game,native,reference,experiment_root)
    report = json.loads((report_dir/'manifest.json').read_text()); experiment = experiment_root/'experiment'
    if (report.get('schema') != 1 or report.get('diagnosticOnly') is not True
        or report.get('gameManifestSha256') != capture.digest(game/'manifest.json')
        or report.get('nativeManifestSha256') != capture.digest(native/'manifest.json')
        or report.get('referenceSha256') != capture.digest(reference)
        or report.get('experimentManifestSha256') != capture.digest(experiment/'manifest.json')
        or report.get('experimentJUnitSha256') != capture.digest(junit)
        or report.get('scriptSha256') != capture.digest(Path(__file__)) or report.get('helperSha256') != capture.digest(Path(scale.__file__))
        or report.get('gameVerification') != game_result or report.get('indexSha256') != capture.digest(report_dir/'index.html')):
        raise ValueError('Scale GUI-depth report provenance differs')
    rows = report.get('frames'); expected = {v['image'] for v in manifest['views']}
    faces = isolated_faces(manifest,experiment)
    quad_control=quad_matrix_control(manifest,experiment,reference,quad_junit)
    if report.get('quadMatrixControl') != quad_control: raise ValueError('Scale GUI-depth quad matrix control differs')
    if quad_control is not None:
        copied=report_dir/'reference-quad-matrix.png'
        if not copied.is_file() or copied.is_symlink() or capture.digest(copied) != quad_control['imageSha256']:
            raise ValueError('Scale GUI-depth quad matrix image differs')
        if quad_control['nativeSequential'] is not None:
            copied=report_dir/'native-sequential-bone.png'
            if not copied.is_file() or copied.is_symlink() or capture.digest(copied) != quad_control['nativeSequential']['imageSha256']:
                raise ValueError('Scale GUI-depth sequential bone image differs')
        if quad_control['nativeCombinedCube'] is not None:
            copied=report_dir/'native-generated-cube-matrices.png'
            if not copied.is_file() or copied.is_symlink() or capture.digest(copied) != quad_control['nativeCombinedCube']['imageSha256']:
                raise ValueError('Scale GUI-depth native cube matrix image differs')
            for row in quad_control['nativeCombinedCube']['translationControls']:
                copied=report_dir/f'native-cube-translation-{row["axes"]}.png'
                if not copied.is_file() or copied.is_symlink() or capture.digest(copied)!=row['imageSha256']:
                    raise ValueError('Scale GUI-depth cube translation image differs')
            reassociated=quad_control['nativeCombinedCube']['reassociated']
            if reassociated is not None:
                copied=report_dir/'native-reassociated-cube-matrices.png'
                if not copied.is_file() or copied.is_symlink() or capture.digest(copied)!=reassociated['imageSha256']:
                    raise ValueError('Scale GUI-depth reassociated cube image differs')
    if report.get('depthProbeSummary') != depth_probes(manifest,experiment): raise ValueError('Scale GUI-depth probe summary differs')
    hybrids=hybrid_faces(manifest,experiment)
    if report.get('hybridFaces') != hybrids: raise ValueError('Scale GUI-depth hybrid inventory differs')
    combined=hybrid_combined(manifest,experiment); combined_copy=report_dir/'hybrid-reference-faces-6-8.png'
    if (report.get('hybridCombined') != combined or not combined_copy.is_file() or combined_copy.is_symlink()
        or capture.digest(combined_copy) != combined['sha256']): raise ValueError('Scale GUI-depth combined hybrid differs')
    for hybrid in hybrids:
        copied=report_dir/f'hybrid-reference-face-{hybrid["referenceQuad"]}.png'
        if not copied.is_file() or copied.is_symlink() or capture.digest(copied) != hybrid['sha256']:
            raise ValueError('Scale GUI-depth hybrid image differs')
    if report.get('isolatedFaces') != faces: raise ValueError('Scale GUI-depth isolated face inventory differs')
    for face in faces:
        for kind,digest in face['images'].items():
            copied = report_dir/f'isolated-{kind}-{face["nativeQuad"]}.png'
            if not copied.is_file() or copied.is_symlink() or capture.digest(copied) != digest:
                raise ValueError('Scale GUI-depth isolated face image differs')
    if not isinstance(rows,list) or len(rows) != len(expected) or {r.get('image') for r in rows} != expected:
        raise ValueError('Scale GUI-depth report frame inventory differs')
    sources = comparison_sources(manifest,experiment)
    totals = {name:{'matched':0,'different':0,'unassessed':0} for name,_ in sources}
    for row in rows:
        name = row['image']; game_crop = game/('crop-'+name); copy = report_dir/('game-'+name)
        if (row.get('cpuLocalVsNativePixels') != manifest['cpuLocalDiagnostics'][name]['nativePixels']
            or row.get('cpuLocalVsReferencePixels') != manifest['cpuLocalDiagnostics'][name]['upstreamPixels']):
            raise ValueError('Scale GUI-depth CPU control differs')
        if not copy.is_file() or copy.is_symlink() or row.get('gameSha256') != capture.digest(game_crop) or capture.digest(copy) != row['gameSha256']:
            raise ValueError('Scale GUI-depth game image differs')
        comparisons = row.get('comparisons')
        if not isinstance(comparisons,dict) or set(comparisons) != set(totals): raise ValueError('Scale GUI-depth comparisons missing')
        for label,prefix in sources:
            source = experiment/(prefix+name); copied = report_dir/(label+'-'+name); entry = comparisons[label]
            if (not isinstance(entry,dict) or not copied.is_file() or copied.is_symlink()
                or entry.get('sha256') != capture.digest(source) or capture.digest(copied) != entry['sha256']):
                raise ValueError('Scale GUI-depth experimental image differs')
            comparison,error = scale.compare_samples(game_crop,source)
            if comparison != entry.get('comparison') or error != entry.get('comparisonError'):
                raise ValueError('Scale GUI-depth comparison differs')
            if comparison is None: totals[label]['unassessed'] += 1
            else:
                difference = sum(comparison[k] for k in ('gameOnlyForeground','nativeOnlyForeground','overlapDifferentRgb'))
                totals[label]['different' if difference else 'matched'] += 1
    if totals != report.get('totals'): raise ValueError('Scale GUI-depth totals differ')
    return totals


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('game','native','reference','experiment-root','output'): parser.add_argument('--'+name,type=Path,required=True)
    parser.add_argument('--verify',action='store_true',help='Verify an existing report instead of creating one')
    parser.add_argument('--quad-junit',type=Path,help='Test result for the observed reference quad inputs')
    args = parser.parse_args()
    totals = verify_report(args.output,args.game,args.native,args.reference,args.experiment_root,args.quad_junit) if args.verify else build_report(args.game,args.native,args.reference,args.experiment_root,args.output,args.quad_junit)
    print(json.dumps(totals,indent=2))


if __name__ == '__main__':
    try: main()
    except (OSError,ValueError,KeyError,TypeError,ET.ParseError) as error:
        print(f'Scale GUI depth experiment failed: {error}',file=sys.stderr); sys.exit(1)
