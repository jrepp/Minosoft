#!/usr/bin/env python3
"""Capture the generated scale ladder in Minecraft for an unshaded diagnostic review."""
import argparse
import html
import json
import math
import os
from pathlib import Path
import re
import runpy
import subprocess
import sys
import tempfile
import zipfile

import capture

FIXTURE = capture.ROOT / 'src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder'
SOURCES = [Path(__file__), capture.ROOT/'dev/gecko-acceptance.py'] + capture.INPUTS
DEPTH_CONTROLS = ('less','lequal','float-less','float-lequal','reference-float-less','reference-float-lequal')


def depth_control_path(native, label, name):
    if label == 'viewport': return native/('scale-full-viewport-'+name)
    if label == 'reference-viewport': return native/('upstream-scale-full-viewport-'+name)
    if label.startswith('reference-'):
        return native/('upstream-scale-depth-'+label.removeprefix('reference-')+'-'+name)
    return native/('scale-depth-'+label+'-'+name)


def depth_control_labels(native_manifest):
    return DEPTH_CONTROLS + (('viewport','reference-viewport') if native_manifest.get('scaleViewportControl') is not None else ())


def compare_samples(game, native):
    try:
        return capture.compare_renderers(game,native), None
    except ValueError as error:
        if str(error) != 'renderers have no overlapping foreground': raise
        def count(path):
            width,height,channels,rows = capture.pixels(path)
            background = rows[0][:channels]
            return sum(row[x:x+channels] != background for row in rows for x in range(0,len(row),channels))
        game_count, native_count = count(game),count(native)
        reason = 'both images have no foreground; not assessed' if game_count == native_count == 0 else 'no overlapping foreground; not assessed'
        return None, {'reason':reason,'gameForegroundPixels':game_count,'nativeForegroundPixels':native_count}


def validate_frame_markers(log, frame_info):
    markers = re.findall(r'GECKO_SCALE_FRAME name=([^ ]+) clip=([^ ]+) tick=([^ ]+) yaw=([0-9]+)',log)
    observed = {}
    for name,clip,tick,yaw in markers:
        if name in observed: raise ValueError('Duplicate game frame marker: '+name)
        observed[name] = (clip,float(tick),int(yaw))
    expected_names = {name for name in frame_info} | {name[:-4]+'-repeat.png' for name in frame_info}
    if set(observed) != expected_names: raise ValueError('Game frame marker inventory differs')
    for name,info in frame_info.items():
        expected = (info['clip'] or 'none',0. if info['clip'] is None else 1.+20.*info['seconds'],round(math.degrees(info['yawRadians'])))
        for key in (name,name[:-4]+'-repeat.png'):
            clip,tick,yaw = observed[key]
            if clip != expected[0] or not math.isfinite(tick) or abs(tick-expected[1]) > 1e-6 or yaw != expected[2]:
                raise ValueError('Game frame timing or clip differs: '+key)
    return len(observed)


def expected_scale(animation, bone, seconds):
    value = animation.get('bones',{}).get(bone,{}).get('scale',[1.,1.,1.])
    if isinstance(value,list): return value
    if not isinstance(value,dict) or not value: raise ValueError('Unsupported scale fixture channel')
    keys = sorted((float(time),vector) for time,vector in value.items())
    if any(not isinstance(vector,list) or len(vector) != 3 or any(type(v) not in (int,float) or not math.isfinite(v) for v in vector) for _,vector in keys):
        raise ValueError('Invalid scale fixture keyframe')
    if seconds <= keys[0][0]: return keys[0][1]
    for (start,a),(end,b) in zip(keys,keys[1:]):
        if seconds <= end:
            fraction = (seconds-start)/(end-start)
            return [x+(y-x)*fraction for x,y in zip(a,b)]
    return keys[-1][1]


def validate_bone_markers(log, frame_info, animations):
    markers = re.findall(r'GECKO_SCALE_BONE name=([^ ]+) bone=([^ ]+) x=([^ ]+) y=([^ ]+) z=([^\s]+)',log)
    observed = {}
    for name,bone,x,y,z in markers:
        key = (name,bone)
        if key in observed: raise ValueError('Duplicate game bone marker')
        values = [float(x),float(y),float(z)]
        if not all(math.isfinite(value) for value in values): raise ValueError('Non-finite game bone scale')
        observed[key] = values
    expected_keys = {(key,bone) for name,info in frame_info.items() if info['clip'] is not None
                     for key in (name,name[:-4]+'-repeat.png') for bone in ('root','arm')}
    if set(observed) != expected_keys: raise ValueError('Game bone marker inventory differs')
    for name,info in frame_info.items():
        if info['clip'] is None: continue
        animation = animations[info['clip']]
        for key in (name,name[:-4]+'-repeat.png'):
            for bone in ('root','arm'):
                expected = expected_scale(animation,bone,info['seconds'])
                if any(abs(actual-target) > .00001 for actual,target in zip(observed[(key,bone)],expected)):
                    raise ValueError(f'Game bone scale differs: {key} {bone}')
    return len(observed)


def camera_for_bounds(bounds):
    if not isinstance(bounds,dict) or not bounds or any(not isinstance(v,list) or len(v) != 6 or any(type(x) not in (int,float) or not math.isfinite(x) for x in v) for v in bounds.values()):
        raise ValueError('Invalid camera bounds')
    minimum = [min(v[i] for v in bounds.values()) for i in range(3)]
    maximum = [max(v[i+3] for v in bounds.values()) for i in range(3)]
    center = [(a+b)/2 for a,b in zip(minimum,maximum)]; span = max(b-a for a,b in zip(minimum,maximum))
    if not 1e-6 < span < 1e6 or any(not math.isfinite(x) for x in center): raise ValueError('Invalid camera bounds')
    return {'center':center,'scale':1.7/span}


def validate_camera(log, expected):
    markers = re.findall(r'GECKO_SCALE_CAMERA centerX=([^ ]+) centerY=([^ ]+) scale=([^ ]+) guiScale=([^\s]+)',log)
    if len(markers) != 1: raise ValueError('Scale camera marker inventory differs')
    x,y,scale,gui = map(float,markers[0])
    if (not all(math.isfinite(value) for value in (x,y,scale,gui)) or gui <= 0
        or abs(x-expected['center'][0]) > 1e-9 or abs(y-expected['center'][1]) > 1e-9
        or abs(scale-expected['scale']) > 1e-9):
        raise ValueError('Scale camera marker differs')


def validate_depth(log):
    markers = re.findall(r'GECKO_SCALE_DEPTH func=([0-9]+) bits=([0-9]+) type=([0-9]+) viewport=([0-9]+),([0-9]+),([0-9]+),([0-9]+)',log)
    if len(markers) != 1: raise ValueError('Scale depth marker inventory differs')
    function,bits,component_type,x,y,width,height = map(int,markers[0])
    if function not in (0x0201,0x0203) or bits <= 0 or component_type <= 0 or width <= 0 or height <= 0:
        raise ValueError('Scale depth marker invalid')
    return {'function':function,'bits':bits,'componentType':component_type,'viewport':[x,y,width,height]}


def verify_capture(out, native, reference):
    """Recheck inputs, timelines, screenshots and comparisons without trusting the report."""
    data = json.loads((out/'manifest.json').read_text())
    acceptance = runpy.run_path(str(capture.ROOT/'dev/gecko-acceptance.py'),run_name='gecko_scale_verify')
    native_assessment = acceptance['verify_scale_ladder_paired'](native,FIXTURE,reference,geometry_only=True)
    native_data = json.loads((native/'manifest.json').read_text()); expected_camera = camera_for_bounds(native_data['bounds'])
    frame_info = json.loads(reference.read_text())['frameInfo']
    paths = SOURCES + [FIXTURE/name for name in ('manifest.json','source.bbmodel','fixture.geo.json','fixture.animation.json','textures/texture-01.png')]
    inputs = {str(path.relative_to(capture.ROOT)):capture.digest(path) for path in paths}
    if (data.get('schema') != 1 or data.get('geckoSha512') != capture.GECKO_SHA512
        or data.get('nativeManifestSha256') != capture.digest(native/'manifest.json')
        or data.get('referenceSha256') != capture.digest(reference) or data.get('nativeVerification') != native_assessment
        or data.get('inputsSha256') != inputs or data.get('camera') != expected_camera or data.get('nativeDepthState') != native_data.get('scaleDepthControl')
        or not (out/'index.html').is_file() or (out/'index.html').is_symlink()
        or data.get('indexSha256') != capture.digest(out/'index.html')):
        raise ValueError('Scale game capture provenance differs')
    log = (out/'client.log').read_text(); validate_frame_markers(log,frame_info); validate_camera(log,expected_camera)
    if data.get('gameDepthState') != validate_depth(log): raise ValueError('Scale depth state differs')
    if native_data.get('scaleViewportControl') is not None:
        viewport = native_data['scaleViewportControl']
        if data['gameDepthState']['viewport'] != [0,0,viewport['width'],viewport['height']]:
            raise ValueError('Scale control does not match the game viewport')
    bones = validate_bone_markers(log,frame_info,json.loads((FIXTURE/'fixture.animation.json').read_text())['animations'])
    if data.get('boneScaleMarkers') != bones: raise ValueError('Game bone marker count differs')
    frames = data.get('frames')
    if not isinstance(frames,list) or len(frames) != len(frame_info) or {row.get('image') for row in frames} != set(frame_info):
        raise ValueError('Scale game frame inventory differs')
    matched = different = unassessed = 0
    control_labels = depth_control_labels(native_data)
    depth_counts = {label:{'matched':0,'different':0,'unassessed':0,'improved':0} for label in control_labels}
    reference_control_differences = {function:0 for function in (('less','lequal','viewport') if 'viewport' in control_labels else ('less','lequal'))}
    with tempfile.TemporaryDirectory() as temporary:
        rebuilt = Path(temporary)/'crop.png'
        for row in frames:
            name = row['image']; game = out/name; repeat = out/(name[:-4]+'-repeat.png'); crop = out/('crop-'+name)
            local = native/name; local_copy = out/('native-'+name)
            files = (game,repeat,crop,local,local_copy)
            if any(not file.is_file() or file.is_symlink() for file in files): raise ValueError('Scale game image missing')
            if 'viewport' in control_labels and capture.pixels(game)[:2] != (native_data['scaleViewportControl']['width'],native_data['scaleViewportControl']['height']):
                raise ValueError('Scale full viewport differs from game framebuffer')
            if (capture.digest(game) != row['gameSha256'] or capture.digest(repeat) != row['repeatSha256']
                or row['gameSha256'] != row['repeatSha256'] or capture.digest(crop) != row['cropSha256']
                or capture.digest(local) != row['nativeSha256'] or capture.digest(local_copy) != row['nativeSha256']):
                raise ValueError('Scale game image fingerprint differs')
            capture.crop_center(game,rebuilt)
            if capture.digest(rebuilt) != row['cropSha256']: raise ValueError('Scale game crop differs')
            comparison,error = compare_samples(crop,local)
            if comparison != row.get('comparison') or error != row.get('comparisonError'):
                raise ValueError('Scale game comparison differs')
            controls = row.get('depthControls')
            if not isinstance(controls,dict) or set(controls) != set(control_labels):
                raise ValueError('Scale depth comparison inventory differs')
            for label in control_labels:
                path = depth_control_path(native,label,name); copy = out/('depth-'+label+'-'+name)
                if (not path.is_file() or path.is_symlink() or not copy.is_file() or copy.is_symlink()
                    or capture.digest(path) != controls[label].get('nativeSha256') or capture.digest(copy) != controls[label]['nativeSha256']):
                    raise ValueError('Scale depth control image differs')
                control_comparison,control_error = compare_samples(crop,path)
                if control_comparison != controls[label].get('comparison') or control_error != controls[label].get('comparisonError'):
                    raise ValueError('Scale depth control comparison differs')
                if control_comparison is None: depth_counts[label]['unassessed'] += 1
                else:
                    total = sum(control_comparison[key] for key in ('gameOnlyForeground','nativeOnlyForeground','overlapDifferentRgb'))
                    depth_counts[label]['matched' if total == 0 else 'different'] += 1
                    if comparison is not None and total < sum(comparison[key] for key in ('gameOnlyForeground','nativeOnlyForeground','overlapDifferentRgb')):
                        depth_counts[label]['improved'] += 1
            for function in reference_control_differences:
                label = 'viewport' if function == 'viewport' else 'float-'+function
                direct = capture.image_difference(depth_control_path(native,label,name),
                                                  depth_control_path(native,'reference-'+label,name))
                if direct != row.get('referenceVsNativeFloat',{}).get(function):
                    raise ValueError('Scale reference and native float control comparison differs')
                reference_control_differences[function] += direct['differentPixels'] > 0
            if comparison is None: unassessed += 1
            elif any(comparison[key] for key in ('gameOnlyForeground','nativeOnlyForeground','overlapDifferentRgb')): different += 1
            else: matched += 1
    return {'frames':len(frames),'matched':matched,'different':different,'unassessed':unassessed,'depthControls':depth_counts,
            'referenceVsNativeFloatDifferentFrames':reference_control_differences,
            'manifestSha256':capture.digest(out/'manifest.json'),'scope':'Unshaded GUI diagnostic; not lighting, world or material parity'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('gecko-jar','gradle-java-home','client-java','native-render','reference-vertices','output'):
        parser.add_argument('--'+name,type=Path,required=True)
    args = parser.parse_args()
    jar = args.gecko_jar.resolve(strict=True)
    if capture.digest(jar,'sha512') != capture.GECKO_SHA512: raise ValueError('Unexpected GeckoLib jar')
    native = args.native_render.resolve(strict=True); reference = args.reference_vertices.resolve(strict=True)
    acceptance = runpy.run_path(str(capture.ROOT/'dev/gecko-acceptance.py'),run_name='gecko_scale_game')
    assessment = acceptance['verify_scale_ladder_paired'](native,FIXTURE,reference,geometry_only=True)
    native_manifest = json.loads((native/'manifest.json').read_text())
    control_labels = depth_control_labels(native_manifest)
    if capture.digest(FIXTURE/'textures/texture-01.png') != capture.digest(capture.FIXTURE/'textures/texture-01.png'):
        raise ValueError('Scale fixture texture differs from the game resource')
    camera = camera_for_bounds(native_manifest['bounds']); center = camera['center']
    before = {str(p.relative_to(capture.ROOT)):capture.digest(p) for p in SOURCES}
    for name in ('manifest.json','source.bbmodel','fixture.geo.json','fixture.animation.json','textures/texture-01.png'):
        path = FIXTURE/name; before[str(path.relative_to(capture.ROOT))] = capture.digest(path)
    out = args.output.absolute(); out.mkdir(parents=False,exist_ok=False)
    run = out/'client-run'; run.mkdir(); (run/'options.txt').write_text('onboardAccessibility:false\n')
    embedded = out/'mclib-20.jar'
    with zipfile.ZipFile(jar) as archive: embedded.write_bytes(archive.read('META-INF/jars/mclib-20.jar'))
    cmd = [str(capture.ROOT/'gradlew'),'--no-watch-fs','-p',str(capture.PROJECT),'runClient',
           '-PgeckoReferenceJar='+str(jar),'-PgeckoReferenceMclibJar='+str(embedded),
           '-PgeckoReferenceRunDir='+str(run),'-PgeckoReferenceOutput='+str(out/'placeholder.png'),
           '-PgeckoReferenceJava='+str(args.client_java.resolve(strict=True)), '-PgeckoReferenceScaleLadder=true',
           '-PgeckoReferenceCenterX='+str(center[0]),'-PgeckoReferenceCenterY='+str(center[1]),
           '-PgeckoReferenceProjectionScale='+str(camera['scale'])]
    with (out/'client.log').open('x') as log:
        result = subprocess.run(cmd,cwd=capture.ROOT,env={**os.environ,'JAVA_HOME':str(args.gradle_java_home.resolve(strict=True))},stdout=log,stderr=subprocess.STDOUT,timeout=300)
    if result.returncode: raise ValueError(f'Minecraft scale capture failed ({result.returncode}); see client.log')
    if before != {name:capture.digest(capture.ROOT/name) for name in before}: raise ValueError('Scale capture inputs changed')
    frame_info = json.loads(reference.read_text())['frameInfo']
    log = (out/'client.log').read_text(); validate_frame_markers(log,frame_info); validate_camera(log,camera)
    depth_state = validate_depth(log)
    if native_manifest.get('scaleViewportControl') is not None:
        viewport = native_manifest['scaleViewportControl']
        if depth_state['viewport'] != [0,0,viewport['width'],viewport['height']]:
            raise ValueError('Scale control does not match the game viewport')
    bone_markers = validate_bone_markers(log,frame_info,json.loads((FIXTURE/'fixture.animation.json').read_text())['animations'])
    records = []; cards = []
    for view in native_manifest['views']:
        name = view['image']; game = out/name; repeat = out/(name[:-4]+'-repeat.png'); crop = out/('crop-'+name)
        if not game.is_file() or not repeat.is_file() or capture.digest(game) != capture.digest(repeat):
            raise ValueError('Missing or unstable game screenshot: '+name)
        capture.crop_center(game,crop); native_image = native/name
        comparison, error = compare_samples(crop,native_image)
        record = {'image':name,'gameSha256':capture.digest(game),'repeatSha256':capture.digest(repeat),
                  'cropSha256':capture.digest(crop),'nativeSha256':capture.digest(native_image),'comparison':comparison,'comparisonError':error}
        controls = {}
        if 'viewport' in control_labels and capture.pixels(game)[:2] != (native_manifest['scaleViewportControl']['width'],native_manifest['scaleViewportControl']['height']):
            raise ValueError('Scale full viewport differs from game framebuffer')
        for depth in control_labels:
            path = depth_control_path(native,depth,name)
            control_comparison,control_error = compare_samples(crop,path)
            controls[depth] = {'nativeSha256':capture.digest(path),'comparison':control_comparison,'comparisonError':control_error}
            (out/('depth-'+depth+'-'+name)).write_bytes(path.read_bytes())
        record['depthControls'] = controls
        record['referenceVsNativeFloat'] = {function:capture.image_difference(depth_control_path(native,'float-'+function,name),
                                                    depth_control_path(native,'reference-float-'+function,name))
                                            for function in ('less','lequal')}
        if 'viewport' in control_labels:
            record['referenceVsNativeFloat']['viewport'] = capture.image_difference(depth_control_path(native,'viewport',name),depth_control_path(native,'reference-viewport',name))
        records.append(record)
        label = html.escape(view['label']); summary = html.escape(str(comparison if comparison is not None else error))
        lequal = html.escape(str(controls['lequal']['comparison'] if controls['lequal']['comparison'] is not None else controls['lequal']['comparisonError']))
        float_lequal = html.escape(str(controls['float-lequal']['comparison'] if controls['float-lequal']['comparison'] is not None else controls['float-lequal']['comparisonError']))
        reference_float = html.escape(str(controls['reference-float-lequal']['comparison'] if controls['reference-float-lequal']['comparison'] is not None else controls['reference-float-lequal']['comparisonError']))
        viewport_card = '' if 'viewport' not in controls else (f'<img loading="lazy" src="depth-viewport-{name}" alt="Full viewport native {label}">'
            f'<p>Full-viewport control: {html.escape(str(controls["viewport"]["comparison"] if controls["viewport"]["comparison"] is not None else controls["viewport"]["comparisonError"]))}</p>'
            f'<img loading="lazy" src="depth-reference-viewport-{name}" alt="Full viewport reference vertices {label}">')
        cards.append(f'<section><h2>{label}</h2><img loading="lazy" src="crop-{name}" alt="Minecraft {label}">'
                     f'<img loading="lazy" src="native-{name}" alt="Minosoft {label}"><p>{summary}</p>'
                     f'<details><summary>Native LEQUAL depth controls</summary><img loading="lazy" src="depth-lequal-{name}" alt="Native LEQUAL {label}"><p>{lequal}</p>'
                     f'<img loading="lazy" src="depth-float-lequal-{name}" alt="Native float depth LEQUAL {label}"><p>{float_lequal}</p>'
                     f'<img loading="lazy" src="depth-reference-float-lequal-{name}" alt="Reference vertices float depth LEQUAL {label}"><p>{reference_float}</p>{viewport_card}</details></section>')
        (out/('native-'+name)).write_bytes(native_image.read_bytes())
    report = {'schema':1,'scope':'Unshaded standalone Minecraft GUI capture and Minosoft diagnostic; not lighting, world, production material or compatibility parity',
              'nativeManifestSha256':capture.digest(native/'manifest.json'),'referenceSha256':capture.digest(reference),
              'nativeVerification':assessment,'inputsSha256':before,'geckoSha512':capture.digest(jar,'sha512'),
              'camera':camera,'gameDepthState':depth_state,'nativeDepthState':native_manifest['scaleDepthControl'],
              'boneScaleMarkers':bone_markers,'frames':records}
    def difference(value):
        return None if value is None else sum(value[key] for key in ('gameOnlyForeground','nativeOnlyForeground','overlapDifferentRgb'))
    improved = sum(difference(row['comparison']) is not None and difference(row['depthControls']['lequal']['comparison']) is not None
                   and difference(row['depthControls']['lequal']['comparison']) < difference(row['comparison']) for row in records)
    worse = sum(difference(row['comparison']) is not None and difference(row['depthControls']['lequal']['comparison']) is not None
                and difference(row['depthControls']['lequal']['comparison']) > difference(row['comparison']) for row in records)
    float_improved = sum(difference(row['comparison']) is not None and difference(row['depthControls']['float-lequal']['comparison']) is not None
                         and difference(row['depthControls']['float-lequal']['comparison']) < difference(row['comparison']) for row in records)
    float_worse = sum(difference(row['comparison']) is not None and difference(row['depthControls']['float-lequal']['comparison']) is not None
                      and difference(row['depthControls']['float-lequal']['comparison']) > difference(row['comparison']) for row in records)
    reference_different = sum(row['referenceVsNativeFloat']['lequal']['differentPixels'] > 0 for row in records)
    names = {0x0201:'LESS',0x0203:'LEQUAL'}; types = {0x1406:'floating point',0x8C17:'normalized'}
    native_depth = native_manifest['scaleDepthControl']
    state = (f"Game: {names[depth_state['function']]}, {depth_state['bits']}-bit {types.get(depth_state['componentType'],'other')} depth. "
             f"Native baseline: {names[native_depth['baselineFunction']]}, {native_depth['framebufferDepthBits']}-bit "
             f"{types.get(native_depth['framebufferDepthComponentType'],'other')} depth. "
             f"Native LEQUAL reduces differences in {improved} views and increases them in {worse}; "
             f"with float depth, LEQUAL reduces differences in {float_improved} views and increases them in {float_worse}. "
             f"Reference and native vertices differ in {reference_different} float-depth LEQUAL views.")
    (out/'index.html').write_text('<!doctype html><html lang="en"><meta charset="utf-8"><title>Scale ladder Minecraft captures</title>'
        '<style>body{font:16px system-ui;background:#1b2028;color:white}img{width:320px;image-rendering:pixelated}section{display:inline-block;vertical-align:top;margin:1em;max-width:650px}p{overflow-wrap:anywhere}</style>'
        '<h1>Scale ladder: Minecraft and Minosoft</h1><p>Unshaded GUI diagnostics with a shared fitted camera. Left: Minecraft GeckoLib; right: Minosoft. '
        'The reference-normal replacement in the native diagnostic and singular poses do not establish lighting, world or production-material parity. '
        'A missing overlap is recorded rather than treated as a pass. LESS and LEQUAL images in normalized and floating-point depth buffers are test-only controls. The reference-vertices control uses GeckoLib-emitted vertices with the native shader and float depth. These do not alter the baseline gate.</p><p>' + html.escape(state) + '</p><p><a href="manifest.json">Capture manifest</a></p>' + ''.join(cards) + '</html>')
    report['indexSha256'] = capture.digest(out/'index.html')
    (out/'manifest.json').write_text(json.dumps(report,indent=2)+'\n')
    print(f'Scale ladder diagnostic: {len(records)} pairs — {out / "index.html"}')


if __name__ == '__main__':
    try: main()
    except (OSError,ValueError,KeyError,subprocess.TimeoutExpired) as error:
        print(f'Scale ladder capture failed: {error}',file=sys.stderr); sys.exit(1)
