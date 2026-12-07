#!/usr/bin/env python3
"""Compare the magnified game captures to a fresh native depth diagnostic."""
import argparse
import html
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

import capture
import scale_ladder_capture as scale
import scale_magnified_capture as game_capture



def compare(game, native):
    width, height, channels, a = capture.pixels(game)
    w, h, c, b = capture.pixels(native)
    if (width, height, channels) != (w, h, c) or (w, h) != (256, 256):
        raise ValueError('Magnified comparison dimensions differ')
    background_a, background_b = bytes(a[0][:channels]), bytes(b[0][:channels])
    counts = {'gamePixels': 0, 'nativePixels': 0, 'silhouetteDifferences': 0, 'overlapDifferentRgba': 0}
    for row_a, row_b in zip(a, b):
        for i in range(0, len(row_a), channels):
            pa, pb = bytes(row_a[i:i+channels]), bytes(row_b[i:i+channels])
            visible_a, visible_b = pa != background_a, pb != background_b
            counts['gamePixels'] += visible_a
            counts['nativePixels'] += visible_b
            counts['silhouetteDifferences'] += visible_a != visible_b
            counts['overlapDifferentRgba'] += visible_a and visible_b and pa != pb
    return counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('game', 'native-render', 'reference-vertices', 'experiment', 'junit', 'output'):
        parser.add_argument('--'+name, type=Path, required=True)
    args = parser.parse_args()
    game, native, reference, experiment, junit = (p.resolve(strict=True) for p in
        (args.game, args.native_render, args.reference_vertices, args.experiment, args.junit))
    game_data = game_capture.verify(game, reference, native)
    data = json.loads((experiment/'manifest.json').read_text())
    native_data = json.loads((native/'manifest.json').read_text())
    suite = ET.fromstring(junit.read_bytes())
    viewport, depth = data['experimentalFullViewport'], data['experimentalScaleDepthExperiment']
    gui_scales = re.findall(r'GECKO_SCALE_CAMERA .* guiScale=([^\s]+)', (game/'client.log').read_text(errors='replace'))
    fixture_files = {name: capture.digest(scale.FIXTURE/name) for name in data['inputs']}
    capture.validate_capture_source_hashes(data)
    if (suite.tag != 'testsuite' or suite.get('name') != 'de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest'
        or any(suite.get(k) != v for k, v in {'tests': '1', 'failures': '0', 'errors': '0', 'skipped': '0'}.items())
        or data.get('inputs') != fixture_files
        or data.get('candidateManifestSha256') != capture.digest(scale.FIXTURE/'manifest.json')
        or data.get('referenceVerticesSha256') != capture.digest(reference)
        or data.get('bounds') != native_data.get('bounds') or data.get('inputs') != native_data.get('inputs')
        or data.get('gpuProductionStreamDrawVerified') is not True
        or len(gui_scales) != 1 or float(gui_scales[0]) != data['experimentalGameDepth']['guiScale']
        or [viewport.get('width'), viewport.get('height')] != game_data['depth']['viewport'][2:]
        or viewport.get('cropSize') != 256 or depth.get('depthFunction') != game_data['depth']['function']
        or depth.get('framebufferDepthBits') != game_data['depth']['bits']
        or depth.get('framebufferDepthComponentType') != game_data['depth']['componentType']):
        raise ValueError('Native experiment provenance or depth settings differ')
    output = args.output.absolute(); output.mkdir(parents=False, exist_ok=False)
    (output/'native-junit.xml').write_bytes(junit.read_bytes())
    rows = {}; cards = []
    for label, name in game_capture.VIEWS.items():
        control = data['magnifiedScaleControls'][name]
        image = experiment/('magnified-native-'+name)
        if (control.get('scale') != game_capture.FACTOR or capture.digest(image) != data['images'][image.name]):
            raise ValueError('Native magnified image differs')
        result = compare(game/('crop-'+name), image)
        if (result['gamePixels'] != game_data['views'][label]['foregroundPixels']
            or result['nativePixels'] != control['nativeForegroundPixels']):
            raise ValueError('Magnified image counts differ')
        for prefix, source in (('game-', game/('crop-'+name)), ('native-', image)):
            (output/(prefix+name)).write_bytes(source.read_bytes())
        rows[label] = result
        cards.append(f'<section><h2>{html.escape(label)}</h2><img src="game-{name}" alt="Minecraft {label}">'
                     f'<img src="native-{name}" alt="Native diagnostic {label}"><p>{html.escape(str(result))}</p></section>')
    report = {'schema': 1, 'scope': 'Magnified unshaded game and native local-geometry diagnostic; not production GUI or material parity',
              'gameManifestSha256': capture.digest(game/'manifest.json'), 'nativeManifestSha256': capture.digest(experiment/'manifest.json'),
              'referenceSha256': capture.digest(reference), 'junitSha256': capture.digest(output/'native-junit.xml'),
              'comparisonSourceSha256': capture.digest(Path(__file__)),
              'sourcePaths': {'game': str(game), 'nativeRender': str(native), 'experiment': str(experiment), 'reference': str(reference)},
              'images': {f'{prefix}{name}': capture.digest(output/(prefix+name))
                         for name in game_capture.VIEWS.values() for prefix in ('game-', 'native-')}, 'views': rows}
    (output/'manifest.json').write_text(json.dumps(report, indent=2)+'\n')
    (output/'index.html').write_text('<!doctype html><meta charset="utf-8"><title>Magnified scale comparison</title>'
        '<style>body{font:16px system-ui;background:#1b2028;color:white}img{width:384px;image-rendering:pixelated}a{color:#acf}</style>'
        '<h1>Magnified scale: Minecraft and native diagnostic</h1><p>Left: Minecraft; right: Minosoft local geometry in an experimental '
        'float-depth GUI reconstruction. Background colors differ and are excluded. Empty collapsed frames verify visibility only; '
        'this is not production GUI, lighting, or material parity.</p><p><a href="manifest.json">Evidence</a></p>'+''.join(cards))
    print(json.dumps({'views': rows, 'report': str(output/'index.html')}))
    if any(row['silhouetteDifferences'] or row['overlapDifferentRgba'] for row in rows.values()):
        raise ValueError('Magnified comparison differs')


if __name__ == '__main__':
    main()
