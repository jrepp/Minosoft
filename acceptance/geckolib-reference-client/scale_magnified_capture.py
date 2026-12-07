#!/usr/bin/env python3
"""Capture tiny and collapsed scale poses in the actual Minecraft GUI renderer.

This is an unshaded reference visibility diagnostic, not Minosoft image parity.
"""
import argparse
import html
import json
import os
from pathlib import Path
import re
import subprocess
import zipfile

import capture
import scale_ladder_capture as scale

VIEWS = {'tiny': 'clip-8-sample-3.png', 'collapsed': 'clip-11-sample-3.png'}
FACTOR = 1000


def foreground(path):
    width, height, channels, rows = capture.pixels(path)
    if (width, height) != (256, 256):
        raise ValueError('Unexpected magnified crop size')
    background = bytes((51, 51, 51))
    return sum(bytes(row[x:x + 3]) != background for row in rows for x in range(0, len(row), channels))


def verify(out, reference, native):
    data = json.loads((out / 'manifest.json').read_text())
    paths = scale.SOURCES + [Path(__file__), scale.FIXTURE/'manifest.json', scale.FIXTURE/'fixture.geo.json',
                             scale.FIXTURE/'fixture.animation.json', scale.FIXTURE/'textures/texture-01.png']
    if (data.get('schema') != 1 or data.get('inputs') != {str(p.relative_to(capture.ROOT)): capture.digest(p) for p in paths}
        or data.get('referenceSha256') != capture.digest(reference) or data.get('nativeManifestSha256') != capture.digest(native/'manifest.json')
        or data.get('geckoSha512') != capture.GECKO_SHA512):
        raise ValueError('Magnified capture inputs differ')
    bounds = json.loads((native/'manifest.json').read_text())['bounds']
    base = scale.camera_for_bounds(bounds)
    expected = {'center': [base['center'][0]/FACTOR, .5 + (base['center'][1]-.5)/FACTOR, base['center'][2]],
                'scale': base['scale']*FACTOR}
    if data.get('camera') != expected or data.get('factor') != FACTOR:
        raise ValueError('Magnified camera differs')
    log = (out/'client.log').read_text(errors='replace')
    if data.get('logSha256') != capture.digest(out/'client.log'):
        raise ValueError('Magnified log differs')
    info = json.loads(reference.read_text())['frameInfo']
    scale.validate_frame_markers(log, info)
    scale.validate_camera(log, expected)
    if re.findall(r'GECKO_SCALE_DEPTH_DIVISOR value=([^\s]+)', log) != ['1000.0']:
        raise ValueError('Magnified depth divisor differs')
    scale.validate_bone_markers(log, info, json.loads((scale.FIXTURE/'fixture.animation.json').read_text())['animations'])
    if data.get('depth') != scale.validate_depth(log):
        raise ValueError('Magnified depth state differs')
    for label, name in VIEWS.items():
        row = data['views'][label]
        game, repeat, crop = out/name, out/(name[:-4]+'-repeat.png'), out/('crop-'+name)
        if (row['imageSha256'] != capture.digest(game) or capture.digest(game) != capture.digest(repeat)
            or row['cropSha256'] != capture.digest(crop) or row['foregroundPixels'] != foreground(crop)):
            raise ValueError(f'Magnified {label} frame differs')
        # Verify the stored crop against its source, not merely its fingerprint.
        width, height, channels, rows = capture.pixels(game)
        cw, ch, cc, cropped = capture.pixels(crop)
        x, y = (width-cw)//2, (height-ch)//2
        if channels != cc or x < 0 or y < 0 or any(cropped[i] != rows[y+i][x*channels:(x+cw)*channels] for i in range(ch)):
            raise ValueError(f'Magnified {label} crop differs')
    if data['views']['tiny']['foregroundPixels'] < 10 or data['views']['collapsed']['foregroundPixels'] != 0:
        raise ValueError('Magnified tiny or collapsed geometry visibility differs')
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('gecko-jar', 'gradle-java-home', 'client-java', 'native-render', 'reference-vertices', 'output'):
        parser.add_argument('--'+name, type=Path, required=True)
    args = parser.parse_args()
    jar, native, reference = (p.resolve(strict=True) for p in (args.gecko_jar, args.native_render, args.reference_vertices))
    if capture.digest(jar, 'sha512') != capture.GECKO_SHA512:
        raise ValueError('Unexpected GeckoLib jar')
    base = scale.camera_for_bounds(json.loads((native/'manifest.json').read_text())['bounds'])
    camera = {'center': [base['center'][0]/FACTOR, .5 + (base['center'][1]-.5)/FACTOR, base['center'][2]],
              'scale': base['scale']*FACTOR}
    paths = scale.SOURCES + [Path(__file__), scale.FIXTURE/'manifest.json', scale.FIXTURE/'fixture.geo.json',
                             scale.FIXTURE/'fixture.animation.json', scale.FIXTURE/'textures/texture-01.png']
    inputs = {str(p.relative_to(capture.ROOT)): capture.digest(p) for p in paths}
    out = args.output.absolute(); out.mkdir(parents=False, exist_ok=False)
    run = out/'client-run'; run.mkdir(); (run/'options.txt').write_text('onboardAccessibility:false\n')
    mclib = out/'mclib-20.jar'
    with zipfile.ZipFile(jar) as archive: mclib.write_bytes(archive.read('META-INF/jars/mclib-20.jar'))
    command = [str(capture.ROOT/'gradlew'), '--no-watch-fs', '-p', str(capture.PROJECT), 'runClient',
               '-PgeckoReferenceJar='+str(jar), '-PgeckoReferenceMclibJar='+str(mclib), '-PgeckoReferenceRunDir='+str(run),
               '-PgeckoReferenceOutput='+str(out/'placeholder.png'), '-PgeckoReferenceJava='+str(args.client_java.resolve(strict=True)),
               '-PgeckoReferenceScaleLadder=true', '-PgeckoReferenceCenterX='+str(camera['center'][0]),
               '-PgeckoReferenceCenterY='+str(camera['center'][1]), '-PgeckoReferenceProjectionScale='+str(camera['scale']),
               '-PgeckoReferenceDepthScaleDivisor='+str(FACTOR)]
    with (out/'client.log').open('x') as log:
        result = subprocess.run(command, cwd=capture.ROOT, env={**os.environ, 'JAVA_HOME': str(args.gradle_java_home.resolve(strict=True))},
                                stdout=log, stderr=subprocess.STDOUT, timeout=300)
    if result.returncode:
        raise ValueError(f'Minecraft capture failed: {result.returncode}; see client.log')
    views = {}
    for label, name in VIEWS.items():
        crop = out/('crop-'+name); capture.crop_center(out/name, crop)
        views[label] = {'image': name, 'imageSha256': capture.digest(out/name), 'cropSha256': capture.digest(crop),
                        'foregroundPixels': foreground(crop)}
    log = (out/'client.log').read_text(errors='replace')
    data = {'schema': 1, 'scope': 'Magnified unshaded Minecraft GUI reference; no Minosoft image parity',
            'inputs': inputs, 'geckoSha512': capture.digest(jar, 'sha512'), 'referenceSha256': capture.digest(reference),
            'nativeManifestSha256': capture.digest(native/'manifest.json'), 'camera': camera, 'factor': FACTOR,
            'depth': scale.validate_depth(log), 'logSha256': capture.digest(out/'client.log'), 'views': views}
    (out/'manifest.json').write_text(json.dumps(data, indent=2)+'\n')
    verify(out, reference, native)
    cards = ''.join(f'<figure><img src="crop-{html.escape(row["image"])}" alt="{label}"><figcaption>{label}: {row["foregroundPixels"]} foreground pixels</figcaption></figure>' for label, row in views.items())
    (out/'index.html').write_text('<!doctype html><meta charset="utf-8"><title>Magnified Minecraft scale poses</title>'
        '<style>body{font:16px system-ui;background:#1b2028;color:white}figure{display:inline-block}img{width:512px;image-rendering:pixelated}a{color:#acf}</style>'
        '<h1>Magnified Minecraft scale poses</h1><p>Actual Minecraft 1.20.4 and GeckoLib 4.4.4, unshaded GUI, 1000× camera magnification. '
        'This reference visibility check does not establish Minosoft image parity.</p><p><a href="manifest.json">Evidence</a></p>'+cards)
    print(json.dumps({'status': 'observed', 'views': views, 'report': str(out/'index.html')}))


if __name__ == '__main__':
    main()
