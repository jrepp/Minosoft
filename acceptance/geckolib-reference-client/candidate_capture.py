#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful, but WITHOUT
# ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
# FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
#
# You should have received a copy of the GNU General Public License along with
# this program. If not, see <https://www.gnu.org/licenses/>.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.
"""Capture an exported candidate in a pinned real Minecraft GUI reference."""
import argparse
import hashlib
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
import scale_ladder_capture as scale


def validate_native_candidate(files, native):
    native_manifest = json.loads((native/'manifest.json').read_text())
    if (native_manifest.get('candidateManifestSha256') != hashlib.sha256(files['manifest.json']).hexdigest()
        or native_manifest.get('inputs') != {name: hashlib.sha256(data).hexdigest() for name, data in files.items() if name != 'manifest.json'}):
        raise ValueError('Native render does not identify this candidate snapshot')
    for yaw in (0, 90, 180, 270):
        name = f'yaw-{yaw}.png'
        if capture.digest(native/name) != native_manifest.get('images', {}).get(name):
            raise ValueError('Native candidate view differs from its manifest')
    return native_manifest, scale.camera_for_bounds(native_manifest['bounds'])


def animation_plan(files, native, native_manifest):
    animations = json.loads(files['fixture.animation.json']).get('animations', {})
    if not isinstance(animations, dict):
        raise ValueError('Candidate animation inventory is invalid')
    views = native_manifest.get('views', [])
    if not isinstance(views, list) or any(not isinstance(view, dict) for view in views):
        raise ValueError('Native animation view inventory is invalid')
    groups = {}
    for view in views:
        if 'clip' not in view:
            continue
        name, seconds, image = view.get('clip'), view.get('seconds'), view.get('image')
        if (not isinstance(name, str) or not re.fullmatch(r'[A-Za-z0-9_.:-]{1,200}', name)
            or name not in animations or type(seconds) not in (int, float) or not math.isfinite(seconds)
            or not 0 <= seconds <= 600 or not isinstance(image, str)):
            raise ValueError('Unsupported candidate animation sample')
        groups.setdefault(name, []).append((seconds, image))
    if len(groups) > 32:
        raise ValueError('Candidate has too many animation clips for reference capture')
    plan = []
    for index, (name, samples) in enumerate(groups.items(), 1):
        if len(samples) != 4 or any(image != f'clip-{index}-sample-{sample}.png' for sample, (_, image) in enumerate(samples, 1)):
            raise ValueError('Candidate animation samples are incomplete or out of order')
        if any(left[0] > right[0] for left, right in zip(samples, samples[1:])):
            raise ValueError('Candidate animation sample times are not ordered')
        for _, image in samples:
            if capture.digest(native/image) != native_manifest.get('images', {}).get(image):
                raise ValueError('Native candidate animation view differs from its manifest')
        plan.append({'name': name, 'times': [seconds for seconds, _ in samples]})
    return plan


def verify_candidate_capture(out, candidate, native, jar):
    """Recheck a retained capture against current inputs and raw frame bytes."""
    out, candidate, native, jar = (Path(p).resolve(strict=True) for p in (out, candidate, native, jar))
    data = json.loads((out/'candidate-reference.json').read_text())
    acceptance = runpy.run_path(str(capture.ROOT/'dev/gecko-acceptance.py'), run_name='candidate_snapshot_verify')
    files = acceptance['candidate_snapshot'](candidate)
    native_manifest, camera = validate_native_candidate(files, native)
    plan = animation_plan(files, native, native_manifest)
    plan_bytes = json.dumps(plan, separators=(',', ':')).encode('utf-8')
    source_paths = capture.INPUTS + [Path(__file__), Path(scale.__file__), capture.ROOT/'dev/gecko-acceptance.py']
    inputs = {str(path.relative_to(capture.ROOT)): capture.digest(path) for path in source_paths}
    with zipfile.ZipFile(jar) as archive:
        embedded_mclib = hashlib.sha256(archive.read('META-INF/jars/mclib-20.jar')).hexdigest()
    candidate_manifest = json.loads(files['manifest.json'])
    texture_entries = candidate_manifest.get('textures')
    if not isinstance(texture_entries, list) or len(texture_entries) != 1:
        raise ValueError('Candidate reference requires exactly one texture')
    texture = texture_entries[0]['path']
    expected_unsampled = sorted(set(json.loads(files['fixture.animation.json'])['animations']) - {item['name'] for item in plan})
    if (data.get('status') != 'observed' or data.get('inputsSha256') != inputs
        or capture.digest(jar, 'sha512') != capture.GECKO_SHA512 or data.get('geckoSha512') != capture.GECKO_SHA512
        or capture.digest(out/'mclib-20.jar') != embedded_mclib or data.get('mclibSha256') != embedded_mclib
        or data.get('candidateManifestSha256') != hashlib.sha256(files['manifest.json']).hexdigest()
        or data.get('nativeManifestSha256') != capture.digest(native/'manifest.json')
        or data.get('camera') != camera or data.get('animationPlan') != plan
        or data.get('animationPlanSha256') != hashlib.sha256(plan_bytes).hexdigest()
        or (out/'candidate/animation-plan.json').read_bytes() != plan_bytes
        or data.get('unsampledClips') != expected_unsampled
        or any((out/'candidate'/name).read_bytes() != files[source] for source,name in
               [('fixture.geo.json','fixture.geo.json'),('fixture.animation.json','fixture.animation.json'),(texture,'candidate.png')])):
        raise ValueError('Candidate capture provenance differs')
    frames = []
    views = data.get('views'); animations = data.get('animationViews')
    if (not isinstance(views, list) or len(views) != 4 or any(not isinstance(v, dict) for v in views)
        or [v.get('yawDegrees') for v in views] != [0,90,180,270]):
        raise ValueError('Candidate static frame inventory differs')
    for view in views:
        yaw = view['yawDegrees']; frames.append((view, f'candidate-yaw-{yaw}', f'yaw-{yaw}.png'))
    expected_animation = [(item['name'], seconds, f'candidate-clip-{index}-sample-{sample}', f'clip-{index}-sample-{sample}.png')
                          for index,item in enumerate(plan,1) for sample,seconds in enumerate(item['times'],1)]
    if (not isinstance(animations, list) or len(animations) != len(expected_animation)
        or any(not isinstance(view, dict) for view in animations)):
        raise ValueError('Candidate animation frame inventory differs')
    for view, (clip,seconds,stem,native_name) in zip(animations, expected_animation):
        if (view.get('clip'), view.get('seconds'), view.get('image'), view.get('nativeImage')) != (clip,seconds,stem+'.png','native-'+native_name):
            raise ValueError('Candidate animation frame identity differs')
        frames.append((view,stem,native_name))
    markers = re.findall(r'GECKO_CANDIDATE_FRAME name=([^ ]+) yaw=([0-9]+) seconds=([^ ]+) clip=([^\s]+)', (out/'client.log').read_text())
    expected_markers = [(f'candidate-yaw-{yaw}{suffix}.png', yaw, 0, 'none') for yaw in (0,90,180,270) for suffix in ('','-repeat')]
    for clip,seconds,stem,_ in expected_animation:
        expected_markers.extend((stem+suffix+'.png',0,seconds,clip) for suffix in ('','-repeat'))
    if len(markers) != len(expected_markers) or any((name,int(yaw),float(seconds),clip) != expected
        for (name,yaw,seconds,clip),expected in zip(markers,expected_markers)):
        raise ValueError('Candidate reference frame markers differ')
    with tempfile.TemporaryDirectory() as directory:
        rebuilt = Path(directory)/'crop.png'
        for view,stem,native_name in frames:
            game = out/(stem+'.png'); repeat = out/(stem+'-repeat.png'); crop = out/(stem+'-crop.png')
            native_copy = out/('native-'+native_name)
            expected_native_hash = native_manifest['images'][native_name]
            if (any(capture.digest(path) != view[key] for path,key in ((game,'gameSha256'),(repeat,'repeatSha256'),(crop,'cropSha256'),(native_copy,'nativeSha256')))
                or view['nativeSha256'] != expected_native_hash or capture.image_difference(game,repeat)['differentPixels'] != 0):
                raise ValueError('Candidate frame fingerprint or repeat differs')
            capture.validate(game, minimum_colors=1); capture.crop_center(game, rebuilt)
            if capture.digest(rebuilt) != view['cropSha256']: raise ValueError('Candidate frame crop differs')
            try: comparison, error = capture.compare_renderers(crop, native_copy), None
            except ValueError as exc: comparison, error = None, str(exc)
            if (view.get('comparison'),view.get('comparisonError')) != (comparison,error):
                raise ValueError('Candidate frame comparison differs')
    return {'frames':len(frames), 'animationSamples':len(animations), 'unsampledClips':expected_unsampled,
            'manifestSha256':capture.digest(out/'candidate-reference.json')}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('candidate', 'native-render', 'gecko-jar', 'gradle-java-home', 'client-java', 'output'):
        parser.add_argument('--' + name, type=Path, required=True)
    args = parser.parse_args()
    candidate = args.candidate.resolve(strict=True)
    native = args.native_render.resolve(strict=True)
    jar = args.gecko_jar.resolve(strict=True)
    if capture.digest(jar, 'sha512') != capture.GECKO_SHA512:
        raise ValueError('Unexpected GeckoLib jar')
    acceptance = runpy.run_path(str(capture.ROOT/'dev/gecko-acceptance.py'), run_name='candidate_snapshot_capture')
    files = acceptance['candidate_snapshot'](candidate)
    manifest = json.loads(files['manifest.json'])
    textures = manifest.get('textures')
    if not isinstance(textures, list) or len(textures) != 1:
        raise ValueError('Candidate reference capture requires exactly one texture')
    texture = textures[0]['path']
    if texture not in files:
        raise ValueError('Candidate texture is missing from snapshot')
    native_manifest, camera = validate_native_candidate(files, native)
    plan = animation_plan(files, native, native_manifest)
    candidate_clips = set(json.loads(files['fixture.animation.json'])['animations'])
    unsampled_clips = sorted(candidate_clips - {item['name'] for item in plan})
    native_manifest_sha256 = capture.digest(native/'manifest.json')
    inputs = {str(path.relative_to(capture.ROOT)): capture.digest(path) for path in
              capture.INPUTS + [Path(__file__), Path(scale.__file__), capture.ROOT/'dev/gecko-acceptance.py']}
    out = args.output.absolute(); out.mkdir(parents=False, exist_ok=False)
    staged = out/'candidate'; staged.mkdir()
    for source, name in [('fixture.geo.json', 'fixture.geo.json'), ('fixture.animation.json', 'fixture.animation.json'), (texture, 'candidate.png')]:
        (staged/name).write_bytes(files[source])
    plan_bytes = json.dumps(plan, separators=(',', ':')).encode('utf-8')
    (staged/'animation-plan.json').write_bytes(plan_bytes)
    run = out/'client-run'; run.mkdir(); (run/'options.txt').write_text('onboardAccessibility:false\n')
    mclib = out/'mclib-20.jar'
    with zipfile.ZipFile(jar) as archive: mclib.write_bytes(archive.read('META-INF/jars/mclib-20.jar'))
    cmd = [str(capture.ROOT/'gradlew'), '--no-watch-fs', '-p', str(capture.PROJECT), 'runClient',
           '-PgeckoReferenceJar='+str(jar), '-PgeckoReferenceMclibJar='+str(mclib), '-PgeckoReferenceRunDir='+str(run),
           '-PgeckoReferenceOutput='+str(out/'placeholder.png'), '-PgeckoReferenceJava='+str(args.client_java.resolve(strict=True)),
           '-PgeckoReferenceCandidate=true', '-PgeckoReferenceCandidateDir='+str(staged), '-PgeckoReferenceCandidatePlan='+str(staged/'animation-plan.json'),
           '-PgeckoReferenceCenterX='+str(camera['center'][0]), '-PgeckoReferenceCenterY='+str(camera['center'][1]),
           '-PgeckoReferenceProjectionScale='+str(camera['scale'])]
    with (out/'client.log').open('x') as log:
        result = subprocess.run(cmd, cwd=capture.ROOT, env={**os.environ, 'JAVA_HOME':str(args.gradle_java_home.resolve(strict=True))},
                                stdout=log, stderr=subprocess.STDOUT, timeout=300)
    if result.returncode: raise ValueError(f'Minecraft candidate capture failed ({result.returncode}); see client.log')
    if (inputs != {name: capture.digest(capture.ROOT/name) for name in inputs}
        or files != acceptance['candidate_snapshot'](candidate)
        or capture.digest(jar, 'sha512') != capture.GECKO_SHA512
        or capture.digest(native/'manifest.json') != native_manifest_sha256
        or (staged/'animation-plan.json').read_bytes() != plan_bytes
        or any((staged/name).read_bytes() != files[source] for source, name in
               [('fixture.geo.json', 'fixture.geo.json'), ('fixture.animation.json', 'fixture.animation.json'), (texture, 'candidate.png')])):
        raise ValueError('Candidate or capture inputs changed during the run')
    validate_native_candidate(files, native)
    if animation_plan(files, native, native_manifest) != plan: raise ValueError('Native animation views changed during capture')
    markers = re.findall(r'GECKO_CANDIDATE_FRAME name=([^ ]+) yaw=([0-9]+) seconds=([^ ]+) clip=([^\s]+)', (out/'client.log').read_text())
    expected = [(f'candidate-yaw-{yaw}{suffix}.png', yaw, 0, 'none') for yaw in (0,90,180,270) for suffix in ('','-repeat')]
    for index, item in enumerate(plan, 1):
        expected.extend((f'candidate-clip-{index}-sample-{sample}{suffix}.png', 0, seconds, item['name'])
                        for sample, seconds in enumerate(item['times'], 1) for suffix in ('','-repeat'))
    if len(markers) != len(expected) or any((name, int(yaw), float(seconds), clip) != target for (name,yaw,seconds,clip),target in zip(markers, expected)):
        raise ValueError('Candidate frame marker inventory differs')
    views = []
    for yaw in (0,90,180,270):
        game = out/f'candidate-yaw-{yaw}.png'; repeat = out/f'candidate-yaw-{yaw}-repeat.png'
        summary = capture.validate(game, minimum_colors=1)
        if capture.image_difference(game, repeat)['differentPixels'] != 0: raise ValueError(f'Candidate yaw {yaw} is unstable')
        crop = out/f'candidate-yaw-{yaw}-crop.png'; capture.crop_center(game, crop)
        native_image = native/f'yaw-{yaw}.png'; native_copy = out/f'native-yaw-{yaw}.png'; native_copy.write_bytes(native_image.read_bytes())
        if capture.digest(native_copy) != native_manifest['images'][f'yaw-{yaw}.png']:
            raise ValueError('Native candidate view changed during capture')
        try: comparison, error = capture.compare_renderers(crop, native_copy), None
        except ValueError as exc: comparison, error = None, str(exc)
        views.append({'yawDegrees': yaw, 'gameSha256':capture.digest(game), 'repeatSha256':capture.digest(repeat),
                      'cropSha256':capture.digest(crop), 'nativeSha256':capture.digest(native_copy),
                      'visibility':summary, 'comparison':comparison, 'comparisonError':error})
    animation_views = []
    for index, item in enumerate(plan, 1):
        for sample, seconds in enumerate(item['times'], 1):
            stem = f'candidate-clip-{index}-sample-{sample}'
            game = out/(stem+'.png'); repeat = out/(stem+'-repeat.png')
            capture.validate(game, minimum_colors=1)
            if capture.image_difference(game, repeat)['differentPixels'] != 0: raise ValueError(f'{stem} is unstable')
            crop = out/(stem+'-crop.png'); capture.crop_center(game, crop)
            name = f'clip-{index}-sample-{sample}.png'; native_copy = out/('native-'+name)
            native_copy.write_bytes((native/name).read_bytes())
            if capture.digest(native_copy) != native_manifest['images'][name]: raise ValueError('Native animation view changed during capture')
            try: comparison, error = capture.compare_renderers(crop, native_copy), None
            except ValueError as exc: comparison, error = None, str(exc)
            animation_views.append({'clip':item['name'], 'seconds':seconds, 'image':stem+'.png', 'nativeImage':'native-'+name,
                                    'gameSha256':capture.digest(game), 'repeatSha256':capture.digest(repeat), 'cropSha256':capture.digest(crop),
                                    'nativeSha256':capture.digest(native_copy), 'comparison':comparison, 'comparisonError':error})
    data = {'status':'observed', 'scope':'Candidate static and forced-loop sampled animation, one texture, unshaded reference GUI; comparisons are diagnostic, not compatibility or artistic approval',
            'candidateManifestSha256':hashlib.sha256(files['manifest.json']).hexdigest(), 'nativeManifestSha256':native_manifest_sha256,
            'geckoSha512':capture.digest(jar,'sha512'), 'mclibSha256':capture.digest(mclib), 'inputsSha256':inputs, 'camera':camera,
            'animationPlan':plan, 'animationPlanSha256':hashlib.sha256(plan_bytes).hexdigest(),
            'unsampledClips':unsampled_clips, 'views':views, 'animationViews':animation_views}
    (out/'candidate-reference.json').write_text(json.dumps(data,indent=2)+'\n')
    sections = ''.join(f'<section><h2>{v["yawDegrees"]}°</h2><p>{html.escape(str(v["comparison"] or v["comparisonError"]))}</p>'
        f'<img src="candidate-yaw-{v["yawDegrees"]}-crop.png" alt="Minecraft candidate"><img src="native-yaw-{v["yawDegrees"]}.png" alt="Minosoft candidate"></section>' for v in views)
    sections += ''.join(f'<section><h2>{html.escape(v["clip"])} · {v["seconds"]} s</h2><p>{html.escape(str(v["comparison"] or v["comparisonError"]))}</p>'
        f'<img src="{v["image"][:-4]}-crop.png" alt="Minecraft animation"><img src="{v["nativeImage"]}" alt="Minosoft animation"></section>' for v in animation_views)
    (out/'index.html').write_text('<!doctype html><meta charset="utf-8"><title>Candidate reference capture</title>'
        '<style>body{font:16px system-ui;background:#181818;color:#eee}section{display:inline-block;margin:1em}img{width:256px;image-rendering:pixelated}</style>'
        '<h1>Candidate reference capture</h1><p>Minecraft (left), Minosoft (right). Fixed-time forced-loop diagnostic; lighting and rendering conditions differ.</p>'
        '<p>Candidate clips not sampled: '+html.escape(', '.join(unsampled_clips) if unsampled_clips else 'none')+'</p>'+sections)
    print(json.dumps({'status':'observed','review':str(out/'index.html')}))


if __name__ == '__main__':
    try: main()
    except (OSError, ValueError, KeyError, subprocess.SubprocessError, zipfile.BadZipFile) as error:
        print(str(error), file=sys.stderr); sys.exit(2)
