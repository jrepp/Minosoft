#!/usr/bin/env python3
# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
"""Verify the retained positive-determinant normal-scale range comparison."""
import ctypes
import hashlib
import html
import itertools
import json
import math
import struct
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parents[2]
GECKO='6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568'
MINECRAFT='085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21'
MAGNITUDES=(.000001,.0001,.001,.01,.1,1.,2.,10.,100.,10000.,1000000.)
SIGNS=((1,1,1),(-1,-1,1),(-1,1,-1),(1,-1,-1))
CLASS='de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest'
CASE='positive determinant normal scale factors agree across broad finite inputs()'


def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def f32(value): return ctypes.c_float(value).value

def pack(value): return math.trunc(f32(max(-1.,min(1.,f32(value)))*127.))


def inputs():
    grid=[tuple(f32(m*s) for m,s in zip(magnitudes,sign)) for magnitudes in itertools.product(MAGNITUDES,repeat=3) for sign in SIGNS]
    for level in range(1,127):
        center=f32((127.0/level)**1.5)
        bits=struct.unpack('>I',struct.pack('>f',center))[0]
        for offset in (-2,-1,0,1,2):
            x=struct.unpack('>f',struct.pack('>I',bits+offset))[0]
            for sign in SIGNS: grid.append((f32(x*sign[0]),float(sign[1]),float(sign[2])))
    seed=0x5eed1234
    def random_magnitude():
        nonlocal seed
        seed=(seed*1664525+1013904223)&0xffffffff
        exponent=107+((seed>>24)%41)
        seed=(seed*1664525+1013904223)&0xffffffff
        return struct.unpack('>f',struct.pack('>I',(exponent<<23)|(seed&0x7fffff)))[0]
    for _ in range(2048):
        values=(random_magnitude(),random_magnitude(),random_magnitude())
        for sign in SIGNS: grid.append(tuple(f32(m*s) for m,s in zip(values,sign)))
    return grid


def audit(path, junit):
    data=json.loads(path.read_text()); suite=ET.fromstring(junit.read_bytes()); cases=suite.findall('testcase')
    if (data.get('schema')!=1 or data.get('geckoSha512')!=GECKO or data.get('minecraftSha256')!=MINECRAFT
        or data.get('testSourceSha256')!=digest(ROOT/'src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerTest.kt')
        or data.get('nativeSourceSha256')!=digest(ROOT/'src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt')):
        raise ValueError('Normal scale range provenance differs')
    if (suite.tag!='testsuite' or suite.get('name')!=CLASS or suite.get('tests')!='1' or suite.get('errors')!='0' or suite.get('skipped')!='0'
        or len(cases)!=1 or cases[0].get('classname')!=CLASS or cases[0].get('name')!=CASE or cases[0].find('error') is not None or cases[0].find('skipped') is not None):
        raise ValueError('Normal scale range JUnit inventory differs')
    expected=set(inputs())
    rows=data.get('observations')
    if len(expected)!=16036 or not isinstance(rows,list) or len(rows)!=len(expected): raise ValueError('Normal scale range inventory differs')
    seen=set(); differences=[]; maximum=0.
    for index,row in enumerate(rows):
        if not isinstance(row,dict) or set(row)!={'scale','native','reference'}: raise ValueError('Malformed normal scale observation')
        scale=row['scale']; native=row['native']; reference=row['reference']
        if any(not isinstance(v,list) or len(v)!=3 or any(type(x) not in (int,float) or not math.isfinite(x) for x in v) for v in (scale,native,reference)):
            raise ValueError('Malformed normal scale vectors')
        key=tuple(f32(x) for x in scale)
        if key not in expected or key in seen: raise ValueError('Unexpected normal scale input')
        seen.add(key); factor=math.prod(key)**(1/3)
        for axis,(n,r) in enumerate(zip(native,reference)):
            expected_native=factor/key[axis]
            if abs(n-expected_native)>max(1e-9,abs(expected_native)*4e-6): raise ValueError('Native normal scale result differs')
            error=abs(n-r)/max(abs(r),1e-30); maximum=max(maximum,error)
            if error>=.00002: raise ValueError('Normal scale relative error exceeds bound')
            native_byte,reference_byte=pack(n),pack(r)
            if native_byte!=reference_byte:
                differences.append({'index':index,'scale':scale,'axis':axis,'native':n,'reference':r,'nativeByte':native_byte,'referenceByte':reference_byte})
    if seen!=expected: raise ValueError('Normal scale inputs incomplete')
    status='failed' if differences else 'passed'
    if suite.get('failures')!=('1' if differences else '0') or (cases[0].find('failure') is not None)!=bool(differences):
        raise ValueError('Normal scale JUnit verdict differs from observations')
    return {'schema':1,'status':status,'inputs':len(seen),'axes':len(seen)*3,'packedDifferences':len(differences),
            'maxRelativeError':maximum,'observationsSha256':digest(path),'junitSha256':digest(junit),
            'scope':'Isolated positive-determinant scale factors and packed axis normals; not world or framebuffer parity', 'differences':differences}


def verify_gpu(report, range_path, gpu_path):
    gpu=json.loads(gpu_path.read_text()); probe=gpu.get('rangeProbe')
    if not isinstance(probe,dict) or probe.get('inputSha256')!=digest(range_path): raise ValueError('Normal scale GPU range provenance differs')
    expected={(row['index'],row['axis']):row for row in report['differences']}
    samples=probe.get('samples')
    if not isinstance(samples,list) or len(samples)!=len(expected): raise ValueError('Normal scale GPU range inventory differs')
    seen=set(); differences=[]; checked=[]
    lights=((.2,1.,-.7),(-.2,1.,.7))
    for row in samples:
        if not isinstance(row,dict): raise ValueError('Malformed normal scale GPU sample')
        key=(row.get('index'),row.get('axis'))
        if key not in expected or key in seen: raise ValueError('Unexpected normal scale GPU sample')
        seen.add(key); ref=expected[key]
        if row.get('referenceByte')!=ref['referenceByte'] or row.get('nativeByte')!=ref['nativeByte']:
            raise ValueError('Normal scale GPU packed input differs')
        game=row.get('referenceShade'); production=row.get('productionShade')
        if any(type(x) not in (int,float) or not math.isfinite(x) for x in (game,production)):
            raise ValueError('Malformed normal scale GPU shade')
        normal=[ref['referenceByte']/127 if i==key[1] else 0. for i in range(3)]
        expected_shade=min(1.,.4+.6*sum(max(0.,sum(a*b for a,b in zip(light,normal))/math.sqrt(sum(a*a for a in light))) for light in lights))
        if abs(game-expected_shade)>.00001: raise ValueError('Reference normal scale GPU shade differs')
        error=abs(game-production); differences.append(error)
        checked.append({**ref,'referenceShade':game,'productionShade':production,'shadeDifference':error})
    if seen!=set(expected): raise ValueError('Normal scale GPU samples incomplete')
    return {'samples':len(seen),'differentShades':sum(error>1e-6 for error in differences),
            'outsideTolerance':sum(error>.005 for error in differences),'maxShadeDifference':max(differences,default=0.),
            'gpuSha256':digest(gpu_path),'scope':'Production vertex shader and captured reference normal on isolated boundary inputs; not framebuffer or live-world parity',
            'samplesDetail':checked}


def page(report):
    rows=''.join('<tr>'+''.join('<td>'+html.escape(str(row[k]))+'</td>' for k in ('scale','axis','native','reference','nativeByte','referenceByte'))+'</tr>' for row in report['differences'])
    gpu=report.get('productionGpu')
    gpu_text=('<p>Production GPU boundary replay: '+html.escape(str({k:v for k,v in gpu.items() if k!='samplesDetail'}))+'</p>') if gpu else '<p>Production GPU boundary replay was not available.</p>'
    gpu_rows=''.join('<tr>'+''.join('<td>'+html.escape(str(row[k]))+'</td>' for k in ('scale','axis','referenceShade','productionShade','shadeDifference'))+'</tr>' for row in gpu['samplesDetail']) if gpu else ''
    return ('<!doctype html><meta charset="utf-8"><title>Normal scale range parity</title><h1>Normal scale range: '+html.escape(report['status'])+'</h1>'
            '<p>'+str(report['packedDifferences'])+' packed-axis differences across '+str(report['inputs'])+' input triples. '+html.escape(report['scope'])+'</p>'+gpu_text+
            '<p><a href="manifest.json">Evidence manifest</a> · <a href="../normal-scale-range.json">All observations</a></p>'
            '<table><tr><th>Scale</th><th>Axis</th><th>Native factor</th><th>Reference factor</th><th>Native byte</th><th>Reference byte</th></tr>'+rows+'</table>'+
            '<h2>Production GPU boundary replay</h2><table><tr><th>Scale</th><th>Axis</th><th>Reference shade</th><th>Production shade</th><th>Difference</th></tr>'+gpu_rows+'</table>')
