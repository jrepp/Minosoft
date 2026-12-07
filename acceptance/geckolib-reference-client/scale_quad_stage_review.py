#!/usr/bin/env python3
"""Compare recorded GeckoLib and Minosoft quad transform stages."""
import argparse
import html
import json
import math
from pathlib import Path
import xml.etree.ElementTree as ET

import capture
import scale_depth_experiment as depth


def solve(matrix, vector):
    rows=[row[:] + [value] for row,value in zip(matrix,vector)]
    for i in range(4):
        pivot=max(range(i,4),key=lambda j:abs(rows[j][i])); rows[i],rows[pivot]=rows[pivot],rows[i]
        divisor=rows[i][i]
        if abs(divisor)<1e-12: raise ValueError('Degenerate cube-stage fit')
        rows[i]=[value/divisor for value in rows[i]]
        for j in range(4):
            if i != j:
                factor=rows[j][i]; rows[j]=[x-factor*y for x,y in zip(rows[j],rows[i])]
    return [row[-1] for row in rows]


def assess(reference, upstream, manifest):
    faces=upstream.get('faces'); probes=manifest.get('isolatedVertexProbes'); vertices=reference['frames']['clip-12-sample-3.png']
    if (upstream.get('view') != 'clip-12-sample-3.png' or not isinstance(faces,list) or len(faces)!=12
        or [f.get('referenceQuad') for f in faces] != list(range(12)) or not isinstance(probes,list) or len(probes)!=48):
        raise ValueError('Quad transform stage inventory differs')
    by_quad={i:[] for i in range(12)}
    def vector(value,n): return isinstance(value,list) and len(value)==n and all(type(v) in (int,float) and math.isfinite(v) for v in value)
    def transform(matrix,point): return [sum(matrix[4*c+r]*point[c] for c in range(3))+matrix[12+r] for r in range(3)]
    for probe in probes:
        i=probe.get('nativeQuad'); vi=probe.get('vertex'); ri=probe.get('upstreamVertex')
        if type(i) is not int or i not in by_quad or type(vi) is not int or vi not in range(4) or type(ri) is not int or ri not in range(4): raise ValueError('Quad vertex index invalid')
        face=faces[i]; matrix=face.get('matrixColumnMajor'); ref_bone=face.get('boneMatrixColumnMajor'); local=face.get('localVertices'); native=probe.get('localPosition'); bone=probe.get('transformColumnMajor')
        if (not vector(matrix,16) or not vector(ref_bone,16) or not isinstance(local,list) or len(local)!=4 or not all(vector(v,5) for v in local)
            or not vector(native,3) or not vector(bone,16) or not vector(probe.get('cpuPosition'),3)
            or not vector(probe.get('upstreamPosition'),3) or not vector(probe.get('gpuWorldAndClip'),8)):
            raise ValueError('Quad transform stage input invalid')
        upstream_vertex=vertices[i*4+ri]
        if (any(abs(a-b)>1e-7 for a,b in zip(probe['upstreamPosition'],upstream_vertex[:3]))
            or any(abs(a-b)>1e-7 for a,b in zip(local[ri][3:],upstream_vertex[3:5]))
            or any(abs(a-b)>1e-6 for a,b in zip(transform(matrix,local[ri]),upstream_vertex[:3]))
            or any(abs(a-b)>1e-6 for a,b in zip(transform(bone,native),probe['cpuPosition']))
            or any(abs(a-b)>1e-6 for a,b in zip(probe['gpuWorldAndClip'][:3],probe['cpuPosition']))):
            raise ValueError('Quad transform stage output differs')
        by_quad[i].append(probe)
    for rows in by_quad.values():
        if len(rows)!=4 or {r['vertex'] for r in rows} != set(range(4)) or {r['upstreamVertex'] for r in rows} != set(range(4)):
            raise ValueError('Quad transform vertex correspondence differs')
    groups=[]
    for start in (0,6):
        rows=[p for i in range(start,start+6) for p in by_quad[i]]
        inputs=[faces[p['nativeQuad']]['localVertices'][p['upstreamVertex']][:3]+[1.] for p in rows]
        outputs=[p['localPosition'] for p in rows]
        matrix=[[sum(x[i]*x[j] for x in inputs) for j in range(4)] for i in range(4)]
        fitted=[solve(matrix,[sum(x[i]*y[axis] for x,y in zip(inputs,outputs)) for i in range(4)]) for axis in range(3)]
        residual=max(abs(sum(fitted[axis][i]*x[i] for i in range(4))-y[axis]) for x,y in zip(inputs,outputs) for axis in range(3))
        bone=rows[0]['transformColumnMajor']; ref=faces[start]['matrixColumnMajor']; ref_bone=faces[start]['boneMatrixColumnMajor']
        if (any(r['transformColumnMajor'] != bone for r in rows)
            or any(faces[i]['matrixColumnMajor'] != ref or faces[i]['boneMatrixColumnMajor'] != ref_bone for i in range(start,start+6))):
            raise ValueError('Cube faces do not share expected transform matrices')
        # The native baked mesh already includes the standing Y half-turn;
        # convert reference bone matrices into that same basis before comparison.
        basis=[(-1 if col in (0,2) else 1)*ref_bone[col*4+row] for col in range(4) for row in range(4)]
        bone_delta=max(abs(a-b) for a,b in zip(bone,basis))
        combined=[sum(bone[k*4+row]*fitted[k][col] for k in range(3))+(bone[12+row] if col==3 else 0.)
                  for col in range(4) for row in range(3)]
        reference_values=[ref[col*4+row] for col in range(4) for row in range(3)]
        matrix_delta=max(abs(a-b) for a,b in zip(combined,reference_values))
        position_delta=max(abs(a-b) for p in rows for a,b in zip(p['cpuPosition'],p['upstreamPosition']))
        groups.append({'nativeQuads':list(range(start,start+6)),'samples':len(rows),'fittedCubeAffineRows':fitted,
                       'maxCubeFitResidual':residual,'maxBoneMatrixDifference':bone_delta,'maxCombinedMatrixDifference':matrix_delta,'maxEmittedPositionDifference':position_delta})
    return {'view':'clip-12-sample-3.png','vertices':len(probes),'groups':groups,
            'scope':'Least-squares affine fit from captured face inputs; diagnostic, not exact float-operation reconstruction'}


def evaluate(game,native,reference,experiment_root,upstream_path,upstream_junit):
    game,native,reference,experiment_root,upstream_path,upstream_junit=(p.resolve(strict=True) for p in (game,native,reference,experiment_root,upstream_path,upstream_junit))
    _,_,manifest,_=depth.experiment_info(game,native,reference,experiment_root)
    upstream=json.loads(upstream_path.read_text()); ref=json.loads(reference.read_text())
    suite=ET.fromstring(upstream_junit.read_bytes())
    sources=capture.ROOT/'src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko'
    if (suite.tag!='testsuite' or any(suite.get(k)!=v for k,v in {'tests':'1','failures':'0','errors':'0','skipped':'0'}.items())
        or upstream.get('schema')!=1 or upstream.get('referenceSha256')!=capture.digest(reference)
        or upstream.get('captureSourceSha256')!=capture.digest(sources/'GeckoUpstreamControllerTest.kt')
        or upstream.get('rendererObserverSha256')!=capture.digest(sources/'GeckoBakedGeometryReferenceTest.kt')):
        raise ValueError('Quad stage reference provenance differs')
    return {'schema':1,'diagnosticOnly':True,'upstreamSha256':capture.digest(upstream_path),'upstreamJUnitSha256':capture.digest(upstream_junit),
            'experimentManifestSha256':capture.digest(experiment_root/'experiment/manifest.json'),
            'referenceSha256':capture.digest(reference),'scriptSha256':capture.digest(Path(__file__)),
            'assessment':assess(ref,upstream,manifest)}


def page(report):
    rows=[]
    for g in report['assessment']['groups']:
        rows.append('<tr>'+''.join(f'<td>{html.escape(str(g[k]))}</td>' for k in ('nativeQuads','samples','maxCubeFitResidual','maxBoneMatrixDifference','maxCombinedMatrixDifference','maxEmittedPositionDifference'))+'</tr>')
    return ('<!doctype html><meta charset="utf-8"><title>Scale quad transform stages</title><h1>Scale quad transform stages</h1>'
            '<p>GeckoLib quad inputs use unrotated cube positions and a combined matrix; Minosoft uses baked cube positions and a bone matrix. Reference bone matrices are adjusted for the baked standing basis. A fitted affine map compares the two factorizations. This is an approximate numerical diagnostic, not exact operation tracing or rendering parity.</p><p><a href="manifest.json">Evidence manifest</a></p><table><tr><th>Faces</th><th>Vertices</th><th>Cube fit max residual</th><th>Bone matrix max difference</th><th>Combined matrix max difference</th><th>Position max difference</th></tr>'+''.join(rows)+'</table>')


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for name in ('game','native','reference','experiment-root','upstream','upstream-junit','output'): p.add_argument('--'+name,type=Path,required=True)
    p.add_argument('--verify',action='store_true');a=p.parse_args()
    report=evaluate(a.game,a.native,a.reference,a.experiment_root,a.upstream,a.upstream_junit); rendered=page(report)
    if a.verify:
        if json.loads((a.output/'manifest.json').read_text())!=report or (a.output/'index.html').read_text()!=rendered: raise ValueError('Quad stage report differs')
    else:
        a.output.mkdir(parents=False,exist_ok=False); (a.output/'manifest.json').write_text(json.dumps(report,indent=2)+'\n'); (a.output/'index.html').write_text(rendered)
    print(json.dumps(report['assessment'],indent=2))


if __name__=='__main__': main()
