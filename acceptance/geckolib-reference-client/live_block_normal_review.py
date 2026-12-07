#!/usr/bin/env python3
"""Review live native block matrices against phase-matched Minecraft face inputs."""
import argparse
import html
import itertools
import json
import math
from pathlib import Path
import runpy
import xml.etree.ElementTree as ET

import capture
import live_client_evidence as live


def summarize(manifest, evidence, paired):
    matrices = {v['transformId']: v['columnMajor'] for v in evidence['animationComparison']['nativeRenderTransforms'].values()}
    inverse = manifest['drawMatrices']['columnMajor']['IViewRotMat']
    captured = manifest['placedVertices']['vertices']
    lights = manifest['blockLightUniforms']['directions']
    packed = manifest['placedNormals']['packedNormals']
    faces = []
    for pair in paired['pairs']:
        inp = pair['nativeInput']; matrix = matrices[inp['transformId']]
        native = [[sum(matrix[c*4+r]*v[c] for c in range(3)) + matrix[12+r] for r in range(3)] + v[3:5] for v in inp['vertices']]
        reference = [[sum(inverse[c*3+r]*v[c] for c in range(3)) for r in range(3)] + v[3:5]
                     for v in captured[pair['referenceQuad']*4:pair['referenceQuad']*4+4]]
        faces.append((pair, matrix, native, reference))
    offset = [sum(v[i] for _,_,_,vs in faces for v in vs)/48 - sum(v[i] for _,_,vs,_ in faces for v in vs)/48 for i in range(3)]
    def cross(a,b): return [a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]]
    def normalize(v):
        length = math.sqrt(sum(x*x for x in v))
        if not math.isfinite(length) or length < 1e-12: raise ValueError('Singular live normal input')
        return [x/length for x in v]
    def part(v,weight):
        v=abs(v)
        return 0. if v <= .003 else weight if v >= 1 else math.asin(v)/(math.pi/2)*weight
    results = []
    for pair,matrix,native,reference in faces:
        def distance(a,b): return max([abs(a[i]+offset[i]-b[i]) for i in range(3)] + [abs(a[i]-b[i]) for i in (3,4)])
        error = min(max(distance(native[i],reference[j]) for i,j in enumerate(order)) for order in itertools.permutations(range(4)))
        inp = pair['nativeInput']; local = inp['localNormal']; mask = inp['normalMask']
        columns=[matrix[:3],matrix[4:7],matrix[8:11]]; cof=[cross(columns[1],columns[2]),cross(columns[2],columns[0]),cross(columns[0],columns[1])]
        determinant=sum(a*b for a,b in zip(columns[0],cof[0]))
        if abs(determinant)<1e-12: raise ValueError('Singular live transform')
        normal=normalize([sum(cof[j][i]*local[j] for j in range(3))/determinant for i in range(3)])
        normal=[abs(v) if mask & (1<<i) else v for i,v in enumerate(normal)]
        native_shade=part(normal[0],.6)+part(normal[1],.5 if normal[1]<0 else 1.)+part(normal[2],.8)
        index=pair['referenceQuad']; byte=packed[index*4]
        if any(packed[index*4+i] != byte for i in range(4)): raise ValueError('Game face packed normals differ')
        game_normal=[v/127 for v in byte]
        game_shade=min(1.,.4+.6*sum(max(0.,sum(x*y for x,y in zip(d,game_normal))/math.sqrt(sum(x*x for x in d))) for d in lights))
        results.append({'referenceQuad':index,'nativeQuad':pair['nativeQuad'],'transformId':inp['transformId'],
                        'maxVertexUvError':error,'nativeNormal':normal,'nativeShade':native_shade,
                        'gamePackedNormal':byte,'gameShade':game_shade,'shadeDifference':native_shade-game_shade})
    return {'phaseDifferenceSeconds':evidence['animationComparison']['phaseDifferenceSeconds'], 'alignmentOffset':offset,
            'maxVertexUvError':max(v['maxVertexUvError'] for v in results),
            'maxShadeDifference':max(abs(v['shadeDifference']) for v in results),
            'facesDifferentOver005':sum(abs(v['shadeDifference'])>.005 for v in results), 'faces':results}


def verify_gpu(gpu, gpu_junit, root, paired_path, comparison):
    suite=ET.fromstring(gpu_junit.read_bytes())
    if suite.tag != 'testsuite' or any(suite.get(k)!=v for k,v in {'tests':'1','failures':'0','errors':'0','skipped':'0'}.items()):
        raise ValueError('Live draw matrix GPU replay did not pass')
    data=json.loads(gpu.read_text()); probe=data.get('liveDrawMatrixProbe',{})
    paths={'vertexShaderSha256':'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/vertex.glsl',
           'shadeShaderSha256':'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/shade.glsl',
           'bufferShaderSha256':'src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/buffer.glsl',
           'testSourceSha256':'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoBlockLightReferenceTest.kt',
           'probeSourceSha256':'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoSkeletalVertexShadeProbe.kt',
           'candidateSourceSha256':'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoWorldNormalCandidateProbe.kt'}
    if (data.get('worldManifestSha256') != capture.digest(root/'manifest.json')
        or probe.get('liveResultSha256') != capture.digest(root/'live-block-result.json')
        or probe.get('pairSha256') != capture.digest(paired_path)
        or any(probe.get(key) != capture.digest(capture.ROOT/path) for key,path in paths.items())):
        raise ValueError('Live draw matrix GPU replay provenance differs')
    samples=probe.get('samples'); faces={f['referenceQuad']:f for f in comparison['faces']}
    if not isinstance(samples,list) or len(samples)!=12 or {s.get('referenceQuad') for s in samples} != set(faces):
        raise ValueError('Live draw matrix GPU replay samples incomplete')
    differences=[]; candidate_differences=[]; normal_differences=[]
    lights=json.loads((root/'manifest.json').read_text())['blockLightUniforms']['directions']
    for sample in samples:
        face=faces[sample['referenceQuad']]
        shade=sample.get('nativeShade'); control=sample.get('unshadedControl')
        if (sample.get('nativeQuad') != face['nativeQuad'] or sample.get('transformId') != face['transformId']
            or type(shade) not in (int,float) or not math.isfinite(shade)
            or type(control) not in (int,float) or not math.isfinite(control) or abs(control-1.)>1e-5
            or abs(shade-face['nativeShade'])>2e-5):
            raise ValueError('Live draw matrix GPU replay differs from CPU control')
        differences.append(abs(shade-face['nativeShade']))
        raw=sample.get('candidateRawNormal'); packed=sample.get('candidatePackedNormal'); candidate=sample.get('candidateShade')
        if (not isinstance(raw,list) or len(raw)!=3 or not isinstance(packed,list) or len(packed)!=3
            or any(type(x) not in (int,float) or not math.isfinite(x) for x in raw+packed)
            or type(candidate) not in (int,float) or not math.isfinite(candidate)):
            raise ValueError('Invalid experimental candidate output')
        if any(abs(p - math.trunc(max(-1.,min(1.,v))*127)/127)>1e-5 for v,p in zip(raw,packed)):
            raise ValueError('Experimental candidate packed normal differs')
        predicted=min(1.,.4+.6*sum(max(0.,sum(x*y for x,y in zip(d,packed))/math.sqrt(sum(x*x for x in d))) for d in lights))
        if abs(candidate-predicted)>2e-5:
            raise ValueError('Experimental candidate shade differs from light control')
        candidate_differences.append(abs(candidate-face['gameShade']))
        normal_differences.append(max(abs(p-b/127) for p,b in zip(packed,face['gamePackedNormal'])))
    return {'gpuSha256':capture.digest(gpu),'junitSha256':capture.digest(gpu_junit),
            'comparedFaces':len(samples),'maxCpuDifference':max(differences),
            'candidateMaxShadeDifference':max(candidate_differences),
            'candidateFacesDifferentOver005':sum(v>.005 for v in candidate_differences),
            'candidateMaxPackedNormalDifference':max(normal_differences)}


def compare_candidate_phases(gpu):
    """Compare independently evaluated game-phase transforms with retained live transforms."""
    matched=gpu['matchedNativeSamples']; live_samples=gpu['liveDrawMatrixProbe']['samples']
    if (len(matched)!=12 or len(live_samples)!=12
        or {v.get('referenceQuad') for v in matched} != set(range(12))
        or {v.get('referenceQuad') for v in live_samples} != set(range(12))):
        raise ValueError('Candidate phase comparison is incomplete')
    by_quad={v['referenceQuad']:v for v in matched}
    baseline=[]; phase_effect=[]; rows=[]
    for sample in live_samples:
        reference=by_quad[sample['referenceQuad']]
        values=[reference.get('minecraftShade'),reference.get('candidatePackedShade'),sample.get('candidateShade')]
        if any(type(v) not in (int,float) or not math.isfinite(v) for v in values):
            raise ValueError('Invalid candidate phase comparison')
        baseline.append(abs(values[1]-values[0]))
        phase_effect.append(abs(values[2]-values[1]))
        rows.append({'referenceQuad':sample['referenceQuad'], 'gameShade':values[0],
                     'candidateGamePhaseShade':values[1], 'candidateLivePhaseShade':values[2],
                     'liveMinusGamePhase':values[2]-values[1]})
    return {'comparedFaces':12,'gamePhaseMaxShadeDifference':max(baseline),
            'gamePhaseFacesDifferentOver005':sum(v>.005 for v in baseline),
            'liveVsGamePhaseMaxShadeDifference':max(phase_effect),
            'faces':sorted(rows,key=lambda row:row['referenceQuad']),
            'scope':'Same fixture at two evaluated poses; not a production shader or framebuffer parity test'}


def evaluate(root, paired_path, junit, gpu=None, gpu_junit=None):
    root=root.resolve(strict=True); paired_path=paired_path.resolve(strict=True); junit=junit.resolve(strict=True)
    evidence=live.verify_block_report(root); manifest=json.loads((root/'manifest.json').read_text()); pairs=json.loads(paired_path.read_text())
    suite=ET.fromstring(junit.read_bytes())
    if suite.tag != 'testsuite' or any(suite.get(k)!=v for k,v in {'tests':'1','failures':'0','errors':'0','skipped':'0'}.items()):
        raise ValueError('Evaluated face pairing test did not pass')
    if pairs.get('worldManifestSha256') != capture.digest(root/'manifest.json'): raise ValueError('Face pairing manifest differs')
    acceptance=runpy.run_path(str(capture.ROOT/'dev/gecko-acceptance.py'),run_name='live_matrix_face_verifier')
    acceptance['verify_face_pair_geometry'](pairs,manifest)
    comparison=summarize(manifest,evidence,pairs)
    if (gpu is None) != (gpu_junit is None): raise ValueError('GPU output and test result must be supplied together')
    gpu_summary=verify_gpu(gpu.resolve(strict=True),gpu_junit.resolve(strict=True),root,paired_path,comparison) if gpu else None
    phase_comparison=None
    if gpu:
        gpu_data=json.loads(gpu.read_text())
        acceptance['verify_block_light_captured_quads'](gpu_data,manifest)
        acceptance['verify_matched_block_normals'](gpu_data,pairs,manifest,root/'manifest.json')
        phase_comparison=compare_candidate_phases(gpu_data)
    return {'schema':1,'diagnosticOnly':True,'scope':'Reconstruction using retained live draw matrices and paired fixture normals; asynchronous poses, not live GPU capture or parity',
            'liveResultSha256':capture.digest(root/'live-block-result.json'),'worldManifestSha256':capture.digest(root/'manifest.json'),
            'pairSha256':capture.digest(paired_path),'pairJUnitSha256':capture.digest(junit),'scriptSha256':capture.digest(Path(__file__)),
            'comparison':comparison,'gpuReplay':gpu_summary,'candidatePhaseComparison':phase_comparison}


def page(report):
    result=report['comparison']; rows=[]
    for face in result['faces']:
        rows.append('<tr>'+''.join(f'<td>{html.escape(str(face[k]))}</td>' for k in ('referenceQuad','nativeQuad','transformId','maxVertexUvError','nativeShade','gameShade','shadeDifference'))+'</tr>')
    phase=report['candidatePhaseComparison']; phase_rows=[]
    if phase is not None:
        for face in phase['faces']:
            phase_rows.append('<tr>'+''.join(f'<td>{html.escape(str(face[k]))}</td>' for k in
                ('referenceQuad','gameShade','candidateGamePhaseShade','candidateLivePhaseShade','liveMinusGamePhase'))+'</tr>')
    phase_table=('<h2>Experimental candidate by face and animation phase</h2>'
        '<p>The game-phase values use a separately evaluated native pose at the captured game phase; live-phase values use the retained Minosoft draw matrices. The candidate is experimental.</p>'
        '<table><tr><th>Game face</th><th>Game shade</th><th>Candidate at game phase</th><th>Candidate at live phase</th><th>Live minus game phase</th></tr>'
        + ''.join(phase_rows) + '</table>') if phase_rows else ''
    phase_summary={k:v for k,v in phase.items() if k != 'faces'} if phase else None
    return ('<!doctype html><meta charset="utf-8"><title>Live block normal replay</title><h1>Live block normal replay</h1>'
            '<p>CPU reconstruction from retained live native draw matrices and paired fixture face normals. Any GPU replay executes the production shader with those retained inputs; neither is a live GPU capture or framebuffer comparison. The poses are asynchronous. The experimental candidate uses a positive-determinant normal reconstruction and does not cover singular transforms, arbitrary reflection history, or flat-normal correction; it is not a production shader.</p>'
            f'<p>GPU replay: {html.escape(str(report["gpuReplay"]))}</p>'
            f'<p>Candidate phase comparison: {html.escape(str(phase_summary))}</p>'
            f'<p>Phase difference {result["phaseDifferenceSeconds"]:.6f}s; max aligned vertex/UV difference {result["maxVertexUvError"]:.6f}; '
            f'{result["facesDifferentOver005"]}/12 face shades differ by more than 0.005.</p><p><a href="manifest.json">Evidence manifest</a></p>'
            '<table><tr><th>Game face</th><th>Native face</th><th>Transform</th><th>Vertex/UV error</th><th>Native shade</th><th>Game shade</th><th>Difference</th></tr>' + ''.join(rows)+'</table>'+phase_table)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for name in ('live','pairs','junit','output'): parser.add_argument('--'+name,type=Path,required=True)
    parser.add_argument('--gpu',type=Path); parser.add_argument('--gpu-junit',type=Path)
    parser.add_argument('--verify',action='store_true'); args=parser.parse_args()
    report=evaluate(args.live,args.pairs,args.junit,args.gpu,args.gpu_junit); content=page(report)
    if args.verify:
        stored=json.loads((args.output/'manifest.json').read_text())
        if stored != report or (args.output/'index.html').read_text() != content: raise ValueError('Live block normal report differs')
    else:
        args.output.mkdir(parents=False,exist_ok=False)
        (args.output/'manifest.json').write_text(json.dumps(report,indent=2)+'\n'); (args.output/'index.html').write_text(content)
    print(json.dumps({k:v for k,v in report['comparison'].items() if k != 'faces'},indent=2))


if __name__=='__main__': main()
