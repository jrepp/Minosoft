#!/usr/bin/env python3
"""Run and retain a bounded exploratory Minecraft/GeckoLib framebuffer capture."""
import argparse
import copy
import hashlib
import json
import math
import os
import re
from pathlib import Path
import struct
import subprocess
import sys
import zipfile
import zlib

ROOT = Path(__file__).resolve().parents[2]
PROJECT = Path(__file__).resolve().parent
LAYER_TEXTURE = PROJECT / 'src/main/resources/assets/gecko_reference/textures/entity/layer-control.png'
CAPTURE_IMPLEMENTATION_SOURCES = (
    'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateRenderTest.kt',
    'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureDiagnostics.kt',
    'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureReport.kt',
    'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureRenderSession.kt',
    'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureRenderState.kt',
)
GECKO_SHA512 = '6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568'
INPUTS = [PROJECT / 'capture.py', PROJECT / 'build.gradle.kts', PROJECT / 'settings.gradle.kts',
          PROJECT / 'src/main/resources/fabric.mod.json', PROJECT / 'src/main/resources/gecko_reference.mixins.json',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/mixin/ReferenceEntityDispatcherMixin.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/mixin/ReferenceGameRendererMixin.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/mixin/ReferenceRenderLayerMixin.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/mixin/ReferenceShaderProgramMixin.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/mixin/ReferenceBlockPacketMixin.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/ReferenceClient.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/ReferenceDrawObservation.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/GameWaveUvProbe.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/WorldFixture.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/WorldProbe.java',
          PROJECT / 'src/main/java/de/bixilon/geckoreference/GameClipProbe.java']
FIXTURE = ROOT / 'src/integration-test/resources/content_fidelity/blockbench-gecko-inherited-mirror'
INPUTS += [FIXTURE / n for n in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png')]
EXPLICIT = ROOT / 'src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror'
INPUTS += [EXPLICIT / n for n in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png')]
INPUTS.append(LAYER_TEXTURE)
LADDERS = {name: ROOT / f'src/integration-test/resources/content_fidelity/blockbench-gecko-{name}'
           for name in ('rotation-ladder', 'bone-rotation-ladder', 'per-face')}
for fixture in LADDERS.values():
    INPUTS += [fixture / name for name in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png')]


def digest(path, algorithm='sha256'):
    h = hashlib.new(algorithm)
    with path.open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def capture_implementation_digest(root=ROOT):
    """Fingerprint the entrypoint and all split native-capture implementation files."""
    payload = ''.join(f'{source}\0{digest(root / source)}\n' for source in CAPTURE_IMPLEMENTATION_SOURCES)
    return hashlib.sha256(payload.encode('utf-8')).hexdigest()


def validate_capture_source_hashes(manifest):
    """Validate legacy entrypoint provenance and, when present, full split provenance."""
    entrypoint = ROOT / CAPTURE_IMPLEMENTATION_SOURCES[0]
    if manifest.get('captureSourceSha256') != digest(entrypoint):
        raise ValueError('native capture source differs or is not recorded')
    implementation = manifest.get('captureImplementationSha256')
    if implementation is not None and implementation != capture_implementation_digest():
        raise ValueError('native capture implementation differs')


def pixels(path):
    """Decode the 8-bit non-interlaced RGB/RGBA PNGs emitted by Minecraft."""
    data = path.read_bytes()
    if data[:8] != b'\x89PNG\r\n\x1a\n':
        raise ValueError('not a PNG')
    pos, compressed, header, ended = 8, bytearray(), None, False
    while pos < len(data):
        if pos + 12 > len(data):
            raise ValueError('truncated PNG chunk')
        size = int.from_bytes(data[pos:pos+4], 'big')
        kind = data[pos+4:pos+8]
        chunk = data[pos+8:pos+8+size]
        end = pos + size + 12
        if end > len(data) or zlib.crc32(kind + chunk) != int.from_bytes(data[end-4:end], 'big'):
            raise ValueError('invalid PNG chunk')
        if kind == b'IHDR':
            if header is not None or size != 13:
                raise ValueError('invalid PNG header')
            header = struct.unpack('>IIBBBBB', chunk)
        elif kind == b'IDAT':
            compressed.extend(chunk)
        elif kind == b'IEND':
            ended = True
            break
        pos = end
    if not ended or header is None:
        raise ValueError('incomplete PNG')
    width, height, depth, color, compression, filtering, interlace = header
    if not (0 < width <= 8192 and 0 < height <= 8192 and depth == 8 and color in (2, 6) and compression == filtering == interlace == 0):
        raise ValueError('unsupported screenshot format')
    channels = 3 if color == 2 else 4
    stride = width * channels
    raw = zlib.decompress(compressed)
    if len(raw) != (stride + 1) * height:
        raise ValueError('invalid screenshot data length')
    previous = bytearray(stride)
    # Per-byte sums can be done in parallel without cross-byte carries by
    # adding the seven low bits and XORing the two original high bits.
    low_bits = int.from_bytes(b'\x7f' * stride, 'little')
    high_bits = int.from_bytes(b'\x80' * stride, 'little')
    rows = []
    for y in range(height):
        offset = y * (stride + 1)
        mode = raw[offset]
        row = bytearray(raw[offset+1:offset+1+stride])
        if mode > 4:
            raise ValueError('invalid PNG filter')
        if mode == 0:
            rows.append(row)
            previous = row
            continue
        if mode == 2:
            left = int.from_bytes(row, 'little')
            up = int.from_bytes(previous, 'little')
            value = ((left & low_bits) + (up & low_bits)) ^ ((left ^ up) & high_bits)
            row = bytearray(value.to_bytes(stride, 'little'))
            rows.append(row)
            previous = row
            continue
        for i in range(stride):
            left = row[i-channels] if i >= channels else 0
            up = previous[i]
            upper_left = previous[i-channels] if i >= channels else 0
            if mode == 1:
                value = left
            elif mode == 2:
                value = up
            elif mode == 3:
                value = (left + up) // 2
            elif mode == 4:
                p = left + up - upper_left
                a, b, c = abs(p-left), abs(p-up), abs(p-upper_left)
                value = left if a <= b and a <= c else up if b <= c else upper_left
            else:
                value = 0
            row[i] = (row[i] + value) & 255
        rows.append(row)
        previous = row
    return width, height, channels, rows


def validate(path, minimum_colors=4):
    width, height, channels, rows = pixels(path)
    background = bytes(rows[0][:channels])
    if background[:3] not in (b'\x33\x33\x33', b'\x2b\x2b\x2b'):
        raise ValueError('unexpected capture background or overlay')
    count, min_x, min_y, max_x, max_y, colors = 0, width, height, -1, -1, set()
    background_row = background * width
    for y, row in enumerate(rows):
        if row == background_row:
            continue
        for x in range(width):
            color = bytes(row[x*channels:(x+1)*channels])
            if color != background:
                count += 1
                min_x, min_y = min(min_x, x), min(min_y, y)
                max_x, max_y = max(max_x, x), max(max_y, y)
                if len(colors) < 256:
                    colors.add(color)
    if count < 500 or len(colors) < minimum_colors:
        raise ValueError('capture has no recognizable multicolor fixture')
    if min_x <= 2 or min_y <= 2 or max_x >= width - 3 or max_y >= height - 3:
        raise ValueError('fixture is clipped or capture contains an overlay')
    return {'width': width, 'height': height, 'background': background.hex(),
            'foregroundPixels': count, 'bounds': [min_x, min_y, max_x, max_y], 'colorsAtLeast': len(colors)}



def verify_fixture_pair():
    for name in ('source.bbmodel', 'fixture.animation.json', 'textures/texture-01.png'):
        if (FIXTURE / name).read_bytes() != (EXPLICIT / name).read_bytes():
            raise ValueError(f'fixture pair differs in {name}')
    _, _, channels, rows = pixels(FIXTURE / 'textures/texture-01.png')
    if channels == 4 and any(row[i] != 255 for row in rows for i in range(3, len(row), 4)):
        raise ValueError('unshaded comparison requires a fully opaque fixture')
    original = json.loads((FIXTURE / 'fixture.geo.json').read_bytes())
    explicit = json.loads((EXPLICIT / 'fixture.geo.json').read_bytes())
    expected = copy.deepcopy(original)
    bone = expected['minecraft:geometry'][0]['bones'][0]
    cube = bone['cubes'][0]
    if bone.get('mirror') is not True or 'mirror' in cube:
        raise ValueError('original fixture no longer has inherited-only mirror')
    cube['mirror'] = True
    if expected != explicit:
        raise ValueError('fixture geometry differs beyond the explicit mirror flag')


def image_difference(first, second):
    w, h, channels, a = pixels(first)
    w2, h2, channels2, b = pixels(second)
    if (w, h, channels) != (w2, h2, channels2):
        raise ValueError('framebuffer capture dimensions differ')
    background = bytes(a[0][:channels])
    if bytes(b[0][:channels]) != background:
        raise ValueError('capture backgrounds differ')
    changed = silhouette_changed = 0
    for row_a, row_b in zip(a, b):
        if row_a == row_b:
            continue
        for i in range(0, len(row_a), channels):
            pixel_a, pixel_b = row_a[i:i+channels], row_b[i:i+channels]
            if pixel_a != pixel_b:
                changed += 1
            if (pixel_a == background) != (pixel_b == background):
                silhouette_changed += 1
    return {'differentPixels': changed, 'silhouetteDifferentPixels': silhouette_changed}


def compare_images(first, second):
    result = image_difference(first, second)
    if result['differentPixels'] == 0:
        raise ValueError('mirror control did not change any framebuffer pixels')
    if result['silhouetteDifferentPixels']:
        raise ValueError('mirror control unexpectedly changed the framebuffer silhouette')
    return result


def read_native_view(directory):
    manifest_path = directory / 'manifest.json'
    manifest = json.loads(manifest_path.read_bytes())
    if manifest.get('schema') != 1:
        raise ValueError('unsupported native capture manifest')
    if 'experimentalLadderCamera' in manifest:
        raise ValueError('borrowed fixture camera is not a production native capture')
    if 'experimentalGameDepth' in manifest:
        raise ValueError('experimental game-depth shader is not a production native capture')
    if 'experimentalFullViewport' in manifest:
        raise ValueError('experimental full viewport is not a production native capture')
    if 'experimentalWaveUvProbe' in manifest:
        raise ValueError('experimental wave UV probe is not a production native capture')
    validate_capture_source_hashes(manifest)
    raster_source = ROOT / 'src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoRasterStateProbe.kt'
    if manifest.get('rasterProbeSourceSha256') != digest(raster_source):
        raise ValueError('native raster probe source differs or is not recorded')
    for name in ('source.bbmodel', 'fixture.geo.json', 'fixture.animation.json', 'textures/texture-01.png'):
        if manifest.get('inputs', {}).get(name) != digest(EXPLICIT / name):
            raise ValueError(f'native capture input differs: {name}')
    image = directory / 'yaw-0.png'
    if manifest.get('images', {}).get(image.name) != digest(image):
        raise ValueError('native image hash mismatch')
    w, h, _, _ = pixels(image)
    if (w, h) != (256, 256):
        raise ValueError('native capture is not 256 by 256')
    bounds = manifest.get('bounds', {})
    if not bounds or any(len(v) != 6 for v in bounds.values()):
        raise ValueError('invalid native camera bounds')
    minimum = [min(v[i] for v in bounds.values()) for i in range(3)]
    maximum = [max(v[i+3] for v in bounds.values()) for i in range(3)]
    center = [(minimum[i] + maximum[i]) / 2 for i in range(3)]
    span = max(maximum[i] - minimum[i] for i in range(3))
    if not 0.000001 < span < 1000000 or any(not -1000000 < x < 1000000 for x in center):
        raise ValueError('invalid native camera')
    unshaded = directory / 'unshaded-yaw-0.png'
    if not unshaded.is_file() or manifest.get('images', {}).get(unshaded.name) != digest(unshaded):
        raise ValueError('native unshaded control missing or hash mismatch')
    if pixels(unshaded)[:2] != (256, 256):
        raise ValueError('native unshaded control is not 256 by 256')
    wave_views = {}
    expected_samples = [('0', 0.0), ('05', 0.5), ('10', 1.0), ('15', 1.5)]
    for index, (suffix, seconds) in enumerate(expected_samples, 1):
        filename = f'unshaded-clip-2-sample-{index}.png'
        view_name = f'clip-2-sample-{index}.png'
        views = [v for v in manifest.get('views', []) if v.get('image') == view_name]
        if len(views) != 1 or views[0].get('clip') != 'animation.fixture.wave' or views[0].get('seconds') != seconds or views[0].get('yawDegrees') != 0:
            raise ValueError(f'native wave view metadata differs: {view_name}')
        sample = directory / filename
        if not sample.is_file() or manifest.get('images', {}).get(filename) != digest(sample):
            raise ValueError(f'native unshaded wave sample missing or changed: {filename}')
        if pixels(sample)[:2] != (256, 256):
            raise ValueError('native wave sample has unexpected dimensions')
        wave_views[suffix] = {'seconds': seconds, 'path': sample, 'sha256': digest(sample)}
    trigger_views = {}
    for index, (suffix, seconds) in enumerate([('0', 0.0), ('025', 0.25), ('05', 0.5), ('075', 0.75)], 1):
        filename = f'unshaded-clip-1-sample-{index}.png'
        view_name = f'clip-1-sample-{index}.png'
        views = [v for v in manifest.get('views', []) if v.get('image') == view_name]
        if len(views) != 1 or views[0].get('clip') != 'animation.fixture.trigger' or views[0].get('seconds') != seconds or views[0].get('yawDegrees') != 0:
            raise ValueError(f'native trigger clip view metadata differs: {view_name}')
        sample = directory / filename
        if not sample.is_file() or manifest.get('images', {}).get(filename) != digest(sample) or pixels(sample)[:2] != (256, 256):
            raise ValueError(f'native trigger clip sample missing, invalid or changed: {filename}')
        trigger_views[suffix] = {'seconds': seconds, 'path': sample, 'sha256': digest(sample)}
    vertices_path = directory / 'reference-vertices.json'
    if not vertices_path.is_file() or manifest.get('referenceVerticesSha256') != digest(vertices_path):
        raise ValueError('native reference vertices are missing or changed')
    vertices = json.loads(vertices_path.read_bytes())
    if (vertices.get('kind') != 'geckolib-candidate-renderer-vertices' or
        vertices.get('candidateManifestSha256') != digest(EXPLICIT / 'manifest.json') or
        vertices.get('geometrySha256') != digest(EXPLICIT / 'fixture.geo.json') or
        vertices.get('animationSha256') != digest(EXPLICIT / 'fixture.animation.json') or
        vertices.get('geckoSha512') != GECKO_SHA512):
        raise ValueError('native reference vertices do not match candidate and GeckoLib')
    reference_rows = vertices.get('frames', {}).get('clip-1-sample-2.png')
    if not isinstance(reference_rows, list) or not 4 <= len(reference_rows) <= 1536 or len(reference_rows) % 4 or any(not isinstance(row, list) or len(row) != 8 or any(type(x) not in (int, float) or not math.isfinite(x) for x in row) for row in reference_rows):
        raise ValueError('invalid reference vertex sample')
    isolated_files = {}
    for label in ('quad7', 'quad9', 'quads7-9', 'quads9-7', 'without-quads7-9',
                  'quads7-9-less', 'quads7-9-lequal', 'quads9-7-less', 'quads9-7-lequal'):
        sample = directory / f'unshaded-isolated-{label}.png'
        if not sample.is_file() or manifest.get('images', {}).get(sample.name) != digest(sample) or pixels(sample)[:2] != (256, 256):
            raise ValueError(f'native isolated image missing or changed: {sample.name}')
        isolated_files[label] = {'path': sample, 'sha256': digest(sample)}
    full_depth_files = {}
    for label in ('less', 'lequal'):
        sample = directory / f'unshaded-full-depth-{label}.png'
        if not sample.is_file() or manifest.get('images', {}).get(sample.name) != digest(sample) or pixels(sample)[:2] != (256, 256):
            raise ValueError(f'native full-depth control missing or changed: {sample.name}')
        full_depth_files[label] = {'path': sample, 'sha256': digest(sample)}
    depth_state = {'function': manifest.get('quadIsolationDepthFunction'), 'framebuffer': manifest.get('quadIsolationFramebuffer'),
                   'bits': manifest.get('quadIsolationDepthBits'), 'componentType': manifest.get('quadIsolationDepthComponentType'),
                   'samples': manifest.get('quadIsolationDepthSamples'), 'raster': validate_raster_state(manifest.get('quadIsolationRasterState'))}
    expected_depths = set(isolated_files)
    if any(type(depth_state[key]) is not int for key in ('function', 'framebuffer', 'bits', 'componentType')) or not isinstance(depth_state['samples'], dict) or set(depth_state['samples']) != expected_depths:
        raise ValueError('invalid native depth state or sample inventory')
    for sample in depth_state['samples'].values():
        if not isinstance(sample, dict) or type(sample.get('floatBits')) is not int or not isinstance(sample.get('value'), (int, float)) or not math.isfinite(sample['value']):
            raise ValueError('invalid native depth sample')
        if struct.unpack('>i', struct.pack('>f', sample['value']))[0] != sample['floatBits']:
            raise ValueError('native depth value does not match its float bits')
    trigger_api_views = None
    if 'triggerApiControl' in manifest:
        if manifest['triggerApiControl'] != 'Minosoft retained GeckoLibAnimationManager with host event and injected tick deltas, unshaded native shader':
            raise ValueError('native trigger API capture did not use the retained animation manager')
        states = manifest.get('triggerApiStates')
        names = ('wave', 'start', 'running', 'quarter', 'three-quarter', 'finish', 'after', 'resume')
        if not isinstance(states, dict) or set(states) != set(names):
            raise ValueError('native trigger API state inventory differs')
        if manifest.get('liveTintControl') != 'Opaque green two-pass control, LEQUAL, unshaded native shader':
            raise ValueError('native layer tint control is missing')
        tint_sample = directory / 'live-layer-tinted.png'
        if manifest.get('images', {}).get(tint_sample.name) != digest(tint_sample) or pixels(tint_sample)[:2] != (256, 256):
            raise ValueError('native layer tint image is missing or changed')
        if manifest.get('liveTranslucentControl') != 'Green alpha 128/255, SRC_ALPHA ONE_MINUS_SRC_ALPHA, LEQUAL, depth writes off, unshaded native shader':
            raise ValueError('native translucent layer control is missing')
        translucent_sample = directory / 'live-layer-translucent.png'
        if manifest.get('images', {}).get(translucent_sample.name) != digest(translucent_sample) or pixels(translucent_sample)[:2] != (256, 256):
            raise ValueError('native translucent layer image is missing or changed')
        if manifest.get('liveLayerOrderControl') != 'Green and red alpha 128/255 in both orders, LEQUAL, depth writes off, unshaded native shader':
            raise ValueError('native layer order control is missing')
        if manifest.get('liveTextureControl') != digest(LAYER_TEXTURE):
            raise ValueError('native distinct layer texture fingerprint differs')
        if manifest.get('liveEyesControl') != 'Registered SkeletalFeature EYES layer, full bright, depth-only base, additive ONE ONE, LEQUAL':
            raise ValueError('native registered eyes layer control is missing')
        eyes_layer_views = {}
        for label in ('feature', 'manual', 'disabled', 'reenabled', 'closed'):
            sample = directory / f'live-layer-eyes-{label}.png'
            if not sample.is_file() or manifest.get('images', {}).get(sample.name) != digest(sample) or pixels(sample)[:2] != (256, 256):
                raise ValueError(f'native eyes layer image is missing or changed: {label}')
            eyes_layer_views[label] = {'path': sample, 'sha256': digest(sample)}
        verify_eyes_layer_controls(eyes_layer_views)
        texture_layer_sample = directory / 'live-layer-texture.png'
        if manifest.get('images', {}).get(texture_layer_sample.name) != digest(texture_layer_sample) or pixels(texture_layer_sample)[:2] != (256, 256):
            raise ValueError('native distinct texture layer image is missing or changed')
        layer_order_views = {}
        for order in ('green-red', 'red-green'):
            sample = directory / f'live-layer-{order}.png'
            if manifest.get('images', {}).get(sample.name) != digest(sample) or pixels(sample)[:2] != (256, 256):
                raise ValueError(f'native layer order image is missing or changed: {order}')
            layer_order_views[order] = {'path': sample, 'sha256': digest(sample)}
        trigger_api_views = {}
        for name in names:
            sample = directory / f'trigger-api-{name}.png'
            state = states[name]
            if (not isinstance(state, dict) or type(state.get('triggered')) is not bool
                or type(state.get('tick')) not in (int, float) or not math.isfinite(state['tick'])
                or state.get('clip') is not None and not isinstance(state['clip'], str)
                or manifest.get('images', {}).get(sample.name) != digest(sample)
                or pixels(sample)[:2] != (256, 256)):
                raise ValueError(f'invalid native trigger API sample: {name}')
            trigger_api_views[name] = {'path': sample, 'sha256': digest(sample), 'state': state}
    native_lighting_difference = image_difference(image, unshaded)
    if not native_lighting_difference['differentPixels'] or native_lighting_difference['silhouetteDifferentPixels']:
        raise ValueError('native unshaded control did not preserve silhouette and change lighting')
    return {'nativeLightingDifference': native_lighting_difference, 'center': center, 'scale': 1.7 / span, 'manifestSha256': digest(manifest_path),
            'imageSha256': digest(image), 'imagePath': image,
            'unshadedSha256': digest(unshaded), 'unshadedPath': unshaded, 'waveViews': wave_views, 'triggerViews': trigger_views, 'triggerApiViews': trigger_api_views, 'layerOrderViews': layer_order_views if trigger_api_views is not None else None, 'eyesLayerViews': eyes_layer_views if trigger_api_views is not None else None, 'layerTextureView': {'path': texture_layer_sample, 'sha256': digest(texture_layer_sample)} if trigger_api_views is not None else None, 'liveTintPath': tint_sample if trigger_api_views is not None else None, 'liveTintSha256': digest(tint_sample) if trigger_api_views is not None else None, 'liveTranslucentPath': translucent_sample if trigger_api_views is not None else None, 'liveTranslucentSha256': digest(translucent_sample) if trigger_api_views is not None else None,
            'referenceRows': reference_rows, 'referenceVerticesSha256': digest(vertices_path), 'referenceVerticesPath': vertices_path,
            'isolatedFiles': isolated_files, 'fullDepthFiles': full_depth_files, 'depthState': depth_state}


def png_chunk(kind, data):
    return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))


def crop_center(source, destination, size=256, offset=(0, 0)):
    w, h, channels, rows = pixels(source)
    if w < size or h < size or (w-size) % 2 or (h-size) % 2:
        raise ValueError('framebuffer cannot produce a centered integer crop')
    left, top = (w-size)//2 + offset[0], (h-size)//2 + offset[1]
    if left < 0 or top < 0 or left + size > w or top + size > h:
        raise ValueError('crop lies outside framebuffer')
    raw = b''.join(b'\0' + bytes(row[left*channels:(left+size)*channels]) for row in rows[top:top+size])
    header = struct.pack('>IIBBBBB', size, size, 8, 2 if channels == 3 else 6, 0, 0, 0)
    destination.write_bytes(b'\x89PNG\r\n\x1a\n' + png_chunk(b'IHDR', header) + png_chunk(b'IDAT', zlib.compress(raw)) + png_chunk(b'IEND', b''))


def compare_renderers(game_path, native_path):
    w, h, a_channels, game = pixels(game_path)
    w2, h2, b_channels, native = pixels(native_path)
    if (w, h) != (w2, h2):
        raise ValueError('renderer image dimensions differ')
    a_bg, b_bg = bytes(game[0][:a_channels]), bytes(native[0][:b_channels])
    intersection = union = game_only = native_only = different_rgb = 0
    a_background_row, b_background_row = a_bg * w, b_bg * w
    for a, b in zip(game, native):
        if a == a_background_row and b == b_background_row:
            continue
        for x in range(w):
            ap = a[x*a_channels:(x+1)*a_channels]
            bp = b[x*b_channels:(x+1)*b_channels]
            af, bf = ap != a_bg, bp != b_bg
            intersection += af and bf
            union += af or bf
            game_only += af and not bf
            native_only += bf and not af
            different_rgb += af and bf and ap[:3] != bp[:3]
    if not intersection or not union:
        raise ValueError('renderers have no overlapping foreground')
    return {'foregroundIntersection': intersection, 'foregroundUnion': union,
            'gameOnlyForeground': game_only, 'nativeOnlyForeground': native_only,
            'overlapDifferentRgb': different_rgb, 'intersectionOverUnion': intersection / union}



def foreground_color_differences(game_path, native_path, limit=32):
    w, h, a_channels, game = pixels(game_path)
    w2, h2, b_channels, native = pixels(native_path)
    if (w, h) != (w2, h2):
        raise ValueError('renderer image dimensions differ')
    a_bg, b_bg = bytes(game[0][:a_channels]), bytes(native[0][:b_channels])
    differences = []
    for y, (a, b) in enumerate(zip(game, native)):
        for x in range(w):
            ap = a[x*a_channels:(x+1)*a_channels]
            bp = b[x*b_channels:(x+1)*b_channels]
            if ap != a_bg and bp != b_bg and ap[:3] != bp[:3] and len(differences) < limit:
                differences.append({'x': x, 'y': y, 'gameRgb': bytes(ap[:3]).hex(), 'nativeRgb': bytes(bp[:3]).hex()})
    return differences


def clip_failures(comparisons):
    return [suffix for suffix, sample in comparisons.items()
            if any(sample['comparison'][key] for key in ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb'))]



def trace_projected_quads(rows, center, scale, x, y, texture):
    """Approximate screen-space intersections from hash-checked reference vertices."""
    width, height, channels, atlas = pixels(texture)
    hits = []
    for q in range(len(rows) // 4):
        vertices = rows[4*q:4*q+4]
        points = [(128 + 128*scale*(v[0]-center[0]), 128 - 128*scale*(v[1]-center[1])) for v in vertices]
        for tri in ((0, 1, 2), (0, 2, 3)):
            a, b, c = (points[i] for i in tri)
            det = (b[1]-c[1])*(a[0]-c[0]) + (c[0]-b[0])*(a[1]-c[1])
            if abs(det) < 1e-10:
                continue
            px, py = x + 0.5, y + 0.5
            w0 = ((b[1]-c[1])*(px-c[0]) + (c[0]-b[0])*(py-c[1])) / det
            w1 = ((c[1]-a[1])*(px-c[0]) + (a[0]-c[0])*(py-c[1])) / det
            weights = (w0, w1, 1-w0-w1)
            if min(weights) < -1e-6:
                continue
            def interp(i):
                return sum(weights[j] * vertices[tri[j]][i] for j in range(3))
            u, v = interp(3), interp(4)
            tx, ty = math.floor(u*width), math.floor(v*height)
            texel = bytes(atlas[ty][tx*channels:(tx+1)*channels]).hex() if 0 <= tx < width and 0 <= ty < height else None
            hits.append({'quad': q, 'triangle': list(tri), 'barycentric': list(weights),
                         'modelDepth': interp(2), 'uv': [u, v], 'texelCoordinate': [tx, ty], 'texel': texel})
    return hits


def require_scoped_unshaded_parity(comparison, shifted):
    keys = ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb')
    if any(comparison[k] != 0 for k in keys):
        raise ValueError('unshaded framebuffer silhouette or foreground RGB differ')
    if not any(shifted[k] != 0 for k in keys):
        raise ValueError('shifted crop negative control did not differ')




def parse_live_layer_log(log):
    matches = re.findall(r'GECKO_LAYER_API frame=(\d+) before=(\d+) bones=(\d+) after=(\d+) tinted=(true|false) translucent=(true|false)', log)
    expected = [(str(frame), '1', '2', '1', 'true' if 352 <= frame < 354 else 'false', 'true' if frame >= 354 else 'false') for frame in range(348, 356)]
    if matches != expected:
        raise ValueError('Normal GeckoLib renderer did not execute the expected layer callbacks')
    return {'neutralFrames': [348, 349, 350, 351], 'tintedFrames': [352, 353], 'translucentFrames': [354, 355], 'preRender': 1, 'perBone': 2, 'render': 1}


def parse_texture_layer_log(log):
    matches = re.findall(r'GECKO_TEXTURE_LAYER frame=(\d+) before=(\d+) bones=(\d+) after=(\d+)', log)
    if matches != [('360', '1', '2', '1'), ('361', '1', '2', '1')]:
        raise ValueError('Distinct texture layer callback trace differs')
    return {'frames': [360, 361], 'preRender': 1, 'perBone': 2, 'render': 1}


def parse_eyes_layer_log(log):
    matches = re.findall(r'GECKO_EYES_LAYER frame=(\d+) before=(\d+) bones=(\d+) after=(\d+)', log)
    if matches != [('362', '1', '2', '1'), ('363', '1', '2', '1')]:
        raise ValueError('Eyes layer callback trace differs')
    return {'frames': [362, 363], 'preRender': 1, 'perBone': 2, 'render': 1}


def verify_eyes_layer_controls(views):
    """Require an effective layer predicate and immediate registration closure."""
    feature = views['feature']['path']
    if image_difference(feature, views['reenabled']['path'])['differentPixels']:
        raise ValueError('Eyes layer did not return to the enabled image after re-enabling')
    for label in ('disabled', 'closed'):
        width, height, channels, rows = pixels(views[label]['path'])
        background = bytes(rows[0][:channels])
        if (width, height) != (256, 256) or background[:3] != b'\x33\x33\x33' or any(row != background * width for row in rows):
            raise ValueError(f'Eyes layer {label} control is not blank')
        if image_difference(feature, views[label]['path'])['differentPixels'] < 500:
            raise ValueError(f'Eyes layer {label} control did not disable a visible pass')


def layer_texture_inventory():
    width, height, channels, rows = pixels(LAYER_TEXTURE)
    if (width, height, channels) != (16, 16, 4):
        raise ValueError('Invalid diagnostic layer texture dimensions or channels')
    counts = {str(alpha): sum(row[i] == alpha for row in rows for i in range(3, len(row), 4)) for alpha in (0, 128, 255)}
    if not all(counts.values()) or sum(counts.values()) != width * height:
        raise ValueError('Diagnostic layer texture alpha inventory differs')
    if not any(row[i + 3] == 0 and any(row[i:i + 3]) for row in rows for i in range(0, len(row), 4)):
        raise ValueError('Diagnostic layer texture lost RGB under zero alpha')
    return counts


def parse_layer_order_log(log):
    matches = re.findall(r'GECKO_LAYER_ORDER frame=(\d+) callbacks=([GR]+)', log)
    expected = [('356', 'GR'), ('357', 'GR'), ('358', 'RG'), ('359', 'RG')]
    if matches != expected:
        raise ValueError('GeckoLib layer callbacks did not execute in the registered order')
    return {'green-red': [356, 357], 'red-green': [358, 359]}


def parse_trigger_api_log(log):
    if len(re.findall(r'GECKO_TRIGGER_ACCEPTED value=true\b', log)) != 1:
        raise ValueError('GeckoLib trigger API did not accept exactly one trigger')
    pattern = r'GECKO_TRIGGER_API frame=(\d+) tick=([0-9.]+) triggered=(true|false) state=([A-Z]+) clip=([a-zA-Z0-9._-]+)'
    matches = re.findall(pattern, log)
    expected = [
        ('wave', 332, 11.0, False, 'RUNNING', 'animation.fixture.wave'),
        ('start', 334, 12.0, True, 'TRANSITIONING', 'animation.fixture.trigger'),
        ('running', 336, 17.0, True, 'RUNNING', 'animation.fixture.trigger'),
        ('quarter', 338, 22.0, True, 'RUNNING', 'animation.fixture.trigger'),
        ('three-quarter', 340, 32.0, True, 'RUNNING', 'animation.fixture.trigger'),
        ('finish', 342, 37.0, False, 'STOPPED', 'animation.fixture.trigger'),
        ('after', 344, 38.0, False, 'TRANSITIONING', 'animation.fixture.wave'),
        ('resume', 346, 39.0, False, 'RUNNING', 'animation.fixture.wave'),
    ]
    if len(matches) != 16:
        raise ValueError('Incomplete or duplicate GeckoLib trigger API trace')
    result = {}
    for index, (name, frame, tick, triggered, state, clip) in enumerate(expected):
        pair = matches[index * 2:index * 2 + 2]
        for offset, (actual_frame, actual_tick, actual_triggered, actual_state, actual_clip) in enumerate(pair):
            if (int(actual_frame), float(actual_tick), actual_triggered == 'true', actual_state, actual_clip) != (frame + offset, tick, triggered, state, clip):
                raise ValueError(f'Unexpected GeckoLib trigger API state: {name}')
        result[name] = {'frame': frame, 'tick': tick, 'triggered': triggered, 'state': state, 'clip': clip}
    return result


def validate_raster_state(state):
    if (not isinstance(state, dict) or set(state) != {'subpixelBits', 'sampleBuffers', 'samples', 'multisample', 'scissor', 'viewport'}
        or any(type(state.get(k)) is not int or not 0 <= state[k] <= 128 for k in ('subpixelBits', 'sampleBuffers', 'samples'))
        or any(type(state.get(k)) is not bool for k in ('multisample', 'scissor'))
        or not isinstance(state.get('viewport'), list) or len(state['viewport']) != 4
        or any(type(v) is not int or abs(v) > 32768 for v in state['viewport'])
        or state['viewport'][2] < 1 or state['viewport'][3] < 1):
        raise ValueError('Invalid raster state observation')
    return state


def parse_game_depth_log(log):
    states = re.findall(r'GECKO_DEPTH_STATE func=(\d+) framebuffer=(\d+) bits=(\d+) type=(\d+)', log)
    samples = re.findall(r'GECKO_DEPTH_SAMPLE frame=(\d+) value=([0-9.eE+-]+) bits=(-?\d+)', log)
    filters = re.findall(r'GECKO_QUAD_FILTER mode=(\d+) seen=(\d+) emitted=(\d+)', log)
    raster = re.findall(r'GECKO_RASTER_STATE subpixel=(\d+) sampleBuffers=(\d+) samples=(\d+) multisample=(true|false) scissor=(true|false) viewport=(-?\d+),(-?\d+),(\d+),(\d+)', log)
    if len(states) != 1 or len(samples) != 11 or len(raster) != 1:
        raise ValueError('missing or duplicate game depth evidence')
    expected_filters = [(0, 48, 4), (1, 48, 4), (2, 48, 8), (3, 48, 40), (4, 48, 8), (2, 48, 8), (2, 48, 8)]
    if [tuple(map(int, item)) for item in filters] != expected_filters:
        raise ValueError('game quad-filter controls did not execute as expected')
    state = dict(zip(('function', 'framebuffer', 'bits', 'componentType'), map(int, states[0])))
    subpixel, buffers, count, multisample, scissor, *viewport = raster[0]
    state['raster'] = validate_raster_state({'subpixelBits': int(subpixel), 'sampleBuffers': int(buffers), 'samples': int(count),
                                             'multisample': multisample == 'true', 'scissor': scissor == 'true',
                                             'viewport': list(map(int, viewport))})
    state['samples'] = {}
    for frame, value, bits in samples:
        frame, value, bits = int(frame), float(value), int(bits)
        if frame in state['samples'] or not math.isfinite(value) or struct.unpack('>i', struct.pack('>f', value))[0] != bits:
            raise ValueError('invalid or duplicate game depth sample')
        state['samples'][frame] = {'value': value, 'floatBits': bits}
    if set(state['samples']) != set(range(227, 238)):
        raise ValueError('game depth sample inventory differs')
    return state



def parse_game_wave_uv_log(log, expected_shader_hash):
    hashes = re.findall(r'GECKO_WAVE_UV_SHADER_SHA256 value=([0-9a-f]{64})', log)
    vertices = re.findall(r'GECKO_WAVE_UV_VERTEX vertex=(\d+) x=([0-9.eE+-]+) y=([0-9.eE+-]+) z=([0-9.eE+-]+) u=([0-9.eE+-]+) v=([0-9.eE+-]+)', log)
    clips = re.findall(r'GECKO_WAVE_UV_CLIP vertex=(\d+) x=([0-9.eE+-]+) y=([0-9.eE+-]+) z=([0-9.eE+-]+) w=([0-9.eE+-]+)', log)
    samples = re.findall(r'GECKO_WAVE_UV_SAMPLE x=(\d+) y=(\d+) u=([0-9.eE+-]+) v=([0-9.eE+-]+) covered=([0-9.eE+-]+)', log)
    if hashes != [expected_shader_hash] or len(vertices) != 4 or len(clips) != 4 or len(samples) != 3:
        raise ValueError('Missing or duplicate game wave UV evidence')
    parsed_vertices = []
    for index, x, y, z, u, v in vertices:
        values = [float(a) for a in (x, y, z, u, v)]
        if int(index) != len(parsed_vertices) or not all(math.isfinite(a) for a in values):
            raise ValueError('Invalid game wave UV vertex')
        parsed_vertices.append(values)
    parsed_clips = []
    for index, x, y, z, w in clips:
        values = [float(a) for a in (x, y, z, w)]
        if int(index) != len(parsed_clips) or not all(math.isfinite(a) for a in values) or abs(values[3]) < 1e-9:
            raise ValueError('Invalid game wave clip vertex')
        parsed_clips.append(values)
    result = {}
    for x, y, u, v, covered in samples:
        x, y, u, v, covered = int(x), int(y), float(u), float(v), float(covered)
        if x not in (94, 95, 96) or y != 187 or x in result or not all(math.isfinite(a) for a in (u, v, covered)) or covered not in (0, 1):
            raise ValueError('Invalid game wave UV sample')
        result[x] = {'u': u, 'v': v, 'covered': bool(covered)}
    if set(result) != {94, 95, 96}:
        raise ValueError('Game wave UV sample inventory differs')
    return {'shaderSha256': hashes[0], 'vertices': parsed_vertices, 'clips': parsed_clips, 'samples': result,
            'scope': 'Game vertex shader re-linked with a diagnostic UV fragment shader; isolated face, not original fragment ownership.'}


def parse_game_vertex_log(log, reference_rows):
    projection = re.findall(r'GECKO_PROJECTION guiScale=([0-9.eE+-]+) scale=([0-9.eE+-]+) projection=(\[[^\]]+\]) modelView=(\[[^\]]+\])', log)
    if len(projection) != 1:
        raise ValueError('missing or duplicate game projection observation')
    gui_scale, model_scale, projection_raw, model_view_raw = projection[0]
    gui_scale, model_scale = float(gui_scale), float(model_scale)
    projection_matrix, model_view = json.loads(projection_raw), json.loads(model_view_raw)
    if (not 0 < gui_scale < 100 or not 0 < model_scale < 10000 or
        len(projection_matrix) != 16 or len(model_view) != 16 or
        any(type(v) not in (int, float) or not math.isfinite(v) for v in projection_matrix + model_view)):
        raise ValueError('invalid game projection observation')
    pattern = r'GECKO_VERTEX quad=(\d+) vertex=(\d+) x=([0-9.eE+-]+) y=([0-9.eE+-]+) z=([0-9.eE+-]+) u=([0-9.eE+-]+) v=([0-9.eE+-]+)'
    observations = re.findall(pattern, log)
    if len(observations) != 8:
        raise ValueError('missing or duplicate game vertex observations')
    vertices = []
    seen = set()
    for quad, vertex, x, y, z, u, v in observations:
        quad, vertex = int(quad), int(vertex)
        x, y, z, u, v = map(float, (x, y, z, u, v))
        if quad not in (7, 9) or vertex not in range(4) or (quad, vertex) in seen or not all(math.isfinite(n) for n in (x, y, z, u, v)):
            raise ValueError('invalid game vertex observation')
        seen.add((quad, vertex))
        matches = [i for i, row in enumerate(reference_rows[4*quad:4*quad+4]) if abs(row[3]-u) <= 1e-7 and abs(row[4]-v) <= 1e-7]
        if len(matches) != 1:
            raise ValueError('game vertex UV cannot identify one reference vertex')
        vertices.append({'referenceQuad': quad, 'referenceVertex': matches[0], 'gameEmissionVertex': vertex,
                         'guiPosition': [x, y, z], 'uv': [u, v]})
    if len({(v['referenceQuad'], v['referenceVertex']) for v in vertices}) != 8:
        raise ValueError('game vertex/reference correspondence is ambiguous')
    shader_hashes = re.findall(r'GECKO_GPU_SHADER_SHA256 value=([0-9a-f]{64})', log)
    clip_pattern = r'GECKO_GPU_CLIP quad=(\d+) vertex=(\d+) x=([0-9.eE+-]+) y=([0-9.eE+-]+) z=([0-9.eE+-]+) w=([0-9.eE+-]+)'
    clips = re.findall(clip_pattern, log)
    if len(shader_hashes) != 1 or len(clips) != 8:
        raise ValueError('missing or duplicate game GPU clip observations')
    by_emission = {(v['referenceQuad'], v['gameEmissionVertex']): v for v in vertices}
    clip_seen = set()
    for quad, vertex, x, y, z, w in clips:
        key = (int(quad), int(vertex))
        values = list(map(float, (x, y, z, w)))
        if key not in by_emission or key in clip_seen or any(not math.isfinite(n) for n in values):
            raise ValueError('invalid game GPU clip observation')
        clip_seen.add(key)
        by_emission[key]['gameGpuClip'] = values
    if len(clip_seen) != 8:
        raise ValueError('game GPU clip observations incomplete')
    return {'guiScale': gui_scale, 'guiModelScale': model_scale, 'projection': projection_matrix,
            'modelView': model_view, 'gameVertexShaderSha256': shader_hashes[0],
            'gpuClipScope': 'Game compiled vertex shader re-linked for transform feedback; not the original draw program',
            'vertices': vertices}


def shared_edge_diagnostic(state, width, height, pixel=(121, 55), crop_size=256):
    if width < crop_size or height < crop_size or (width - crop_size) % 2 or (height - crop_size) % 2:
        raise ValueError('Invalid framebuffer dimensions for edge diagnostic')
    if not (0 <= pixel[0] < crop_size and 0 <= pixel[1] < crop_size):
        raise ValueError('Edge diagnostic pixel outside crop')
    vertices = {(v['referenceQuad'], v['gameEmissionVertex']): v['gameGpuClip'] for v in state['vertices']}
    pairs = [((7, 1), (9, 0)), ((7, 2), (9, 3))]
    endpoints = []
    for left, right in pairs:
        a, b = vertices[left], vertices[right]
        if len(a) != 4 or len(b) != 4 or any(not math.isfinite(v) for v in a + b) or abs(a[3]) < 1e-9:
            raise ValueError('Invalid shared edge clip coordinates')
        if any(abs(x - y) > 1e-6 for x, y in zip(a, b)):
            raise ValueError('Reference quads do not share their observed edge')
        endpoints.append([(a[0] / a[3] + 1) * width / 2, (1 - a[1] / a[3]) * height / 2])
    (ax, ay), (bx, by) = endpoints
    length = math.hypot(bx - ax, by - ay)
    if length < 1e-9:
        raise ValueError('Degenerate shared edge')
    center = [(width - crop_size) / 2 + pixel[0] + .5, (height - crop_size) / 2 + pixel[1] + .5]
    def signed_distance(x, y):
        return ((bx - ax) * (y - ay) - (by - ay) * (x - ax)) / length
    return {'pixel': list(pixel), 'framebufferCenter': center, 'edgeEndpoints': endpoints,
            'signedDistancePixels': signed_distance(*center),
            'shiftedOnePixelDistance': signed_distance(center[0] + 1, center[1]),
            'scope': 'Clip positions from a re-linked game vertex shader; proximity is not proof of fragment ownership or cause.'}


def rgba_at(path, x=121, y=55):
    w, h, channels, rows = pixels(path)
    if not (0 <= x < w and 0 <= y < h):
        raise ValueError('pixel coordinate outside image')
    return bytes(rows[y][x*channels:(x+1)*channels]).hex()


def render_probe_summary(matched):
    probes = matched['trigger025Probes']
    rows = ''.join('<tr><td>' + name + '</td><td>' + str(p['comparison']['gameOnlyForeground']) +
                   '</td><td>' + str(p['comparison']['nativeOnlyForeground']) + '</td><td>' +
                   str(p['comparison']['overlapDifferentRgb']) + '</td></tr>' for name, p in probes.items())
    hit_rows = ''.join('<li>Quad ' + str(hit['quad']) + ', approximate model Z ' + format(hit['modelDepth'], '.9f') +
                       ', UV (' + ', '.join(format(v, '.8f') for v in hit['uv']) + '), atlas texel ' +
                       str(hit['texelCoordinate']) + ' = ' + str(hit['texel']) + '</li>'
                       for hit in matched['trigger025ProjectedQuads'])
    first = matched['triggerClipComparisons']['025']['firstColorDifferences']
    pixel = ('(' + str(first[0]['x']) + ', ' + str(first[0]['y']) + ')') if first else 'none'
    isolation = matched['quadIsolation']
    edge = isolation['sharedEdge']
    isolated_rows = ''.join('<tr><td>' + label + '</td><td>' + value['gameRgba'] + '</td><td>' + value['nativeRgba'] +
                            '</td><td>' + str(value['gameDepth']['floatBits']) + '</td><td>' + str(value['nativeDepth']['floatBits']) + '</td></tr>'
                            for label, value in isolation['controls'].items())
    isolation_html = ('<h3>Actual GPU quad isolation</h3><p>Game depth: function ' + str(isolation['gameDepthState']['function']) +
                      ', bits ' + str(isolation['gameDepthState']['bits']) + ', component type ' + str(isolation['gameDepthState']['componentType']) +
                      '. Native depth: function ' + str(isolation['nativeDepthState']['function']) + ', bits ' +
                      str(isolation['nativeDepthState']['bits']) + ', component type ' + str(isolation['nativeDepthState']['componentType']) +
                      '. Numeric values are OpenGL enums; depth columns are raw float bits read at the pixel.</p>'
                      '<p>Game raster state: ' + str(isolation['gameDepthState']['raster']) +
                      '. Native raster state: ' + str(isolation['nativeDepthState']['raster']) + '.</p>'
                      '<table><thead><tr><th>Control</th><th>Game RGBA</th><th>Native RGBA</th><th>Game depth bits</th><th>Native depth bits</th></tr></thead><tbody>' + isolated_rows + '</tbody></table>' +
                      '<p>Full-frame RGB differences with LESS on both renderers: ' +
                      str(isolation['fullDepthComparisons']['less']['comparison']['overlapDifferentRgb']) +
                      '; with LEQUAL on both: ' + str(isolation['fullDepthComparisons']['lequal']['comparison']['overlapDifferentRgb']) +
                      '. These are controls, not production-state changes.</p>')
    return ('<h3>0.25-second pixel diagnostic</h3><p>First differing pixel: ' + pixel +
            '. Its center is ' + format(abs(edge['signedDistancePixels']), '.6f') +
            ' pixels from the observed shared edge; a one-pixel shift gives ' +
            format(abs(edge['shiftedOnePixelDistance']), '.6f') + ' pixels. ' + edge['scope'] +
            '. Probes are diagnostic only. The four camera probes apply ±0.001/guiScale; '
            'depth probes use OpenGL depth ranges 0.45–0.55 and 0.495–0.505. '
            'The baseline remains unchanged and the exact gate still applies.</p>'
            '<table><thead><tr><th>Probe</th><th>Game-only</th><th>Native-only</th><th>Different overlapping RGB</th></tr></thead><tbody>' +
            rows + '</tbody></table>' + isolation_html + '<p>Approximate CPU intersections of the pixel center with captured GeckoLib reference quads; '
            'these are not GPU fragment attribution:</p><ul>' + hit_rows + '</ul>')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--gecko-jar', type=Path, required=True)
    parser.add_argument('--gradle-java-home', type=Path, required=True)
    parser.add_argument('--client-java', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True, help='new directory; must not already exist')
    parser.add_argument('--native-render', type=Path, help='existing native candidate-render directory for experimental camera matching')
    args = parser.parse_args()
    jar = args.gecko_jar.resolve(strict=True)
    if digest(jar, 'sha512') != GECKO_SHA512:
        raise ValueError('GeckoLib jar differs from the pinned 4.4.4 artifact')
    verify_fixture_pair()
    for name, fixture in LADDERS.items():
        if digest(fixture / 'textures/texture-01.png') != digest(EXPLICIT / 'textures/texture-01.png'):
            raise ValueError(f'ladder texture differs from shared game texture: {name}')
    native_view = read_native_view(args.native_render.resolve(strict=True)) if args.native_render else None
    before = {str(p.relative_to(ROOT)): digest(p) for p in INPUTS}
    out = args.output.absolute()
    out.mkdir(parents=False, exist_ok=False)
    run_dir = out / 'client-run'
    run_dir.mkdir()
    # Skip Minecraft's first-run accessibility screen in this disposable profile.
    (run_dir / 'options.txt').write_text('onboardAccessibility:false\n')
    mclib = out / 'mclib-20.jar'
    with zipfile.ZipFile(jar) as archive:
        mclib.write_bytes(archive.read('META-INF/jars/mclib-20.jar'))
    image = out / 'minecraft-neutral.png'
    command = [str(ROOT / 'gradlew'), '--no-watch-fs', '-p', str(PROJECT), 'runClient',
               '-PgeckoReferenceJar=' + str(jar), '-PgeckoReferenceMclibJar=' + str(mclib),
               '-PgeckoReferenceRunDir=' + str(run_dir), '-PgeckoReferenceOutput=' + str(image),
               '-PgeckoReferenceJava=' + str(args.client_java.resolve(strict=True))]
    if native_view:
        command += ['-PgeckoReferenceMatch=true', '-PgeckoReferenceCenterX=' + str(native_view['center'][0]),
                    '-PgeckoReferenceCenterY=' + str(native_view['center'][1]), '-PgeckoReferenceProjectionScale=' + str(native_view['scale'])]
    env = os.environ.copy()
    env['JAVA_HOME'] = str(args.gradle_java_home.resolve(strict=True))
    with (out / 'client.log').open('w') as log:
        completed = subprocess.run(command, cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT, timeout=240)
    if completed.returncode:
        raise ValueError(f'Minecraft client failed ({completed.returncode}); see {out / "client.log"}')
    if before != {str(p.relative_to(ROOT)): digest(p) for p in INPUTS} or digest(jar, 'sha512') != GECKO_SHA512:
        raise ValueError('capture inputs changed while client ran')
    explicit_image = out / 'minecraft-explicit-mirror.png'
    summary = validate(image)
    explicit_summary = validate(explicit_image)
    difference = compare_images(image, explicit_image)
    repeat_image = out / 'minecraft-repeat.png'
    repeat_summary = validate(repeat_image)
    repeat_difference = image_difference(image, repeat_image)
    if repeat_difference['differentPixels']:
        raise ValueError('unchanged fixture produced different framebuffer pixels in the repeat control')
    unshaded_image = out / 'minecraft-unshaded.png'
    unshaded_repeat = out / 'minecraft-unshaded-repeat.png'
    unshaded_stats = validate(unshaded_image)
    validate(unshaded_repeat)
    unshaded_difference = image_difference(explicit_image, unshaded_image)
    if not unshaded_difference['differentPixels'] or unshaded_difference['silhouetteDifferentPixels']:
        raise ValueError('unshaded game control did not preserve silhouette and change lighting')
    if image_difference(unshaded_image, unshaded_repeat)['differentPixels']:
        raise ValueError('unshaded repeat was not pixel-identical')
    ladder_frames = {}
    for name, filename in (('rotation-ladder', 'rotation'), ('bone-rotation-ladder', 'bone-rotation'), ('per-face', 'per-face')):
        sample = out / f'minecraft-ladder-{filename}.png'
        repeat = out / f'minecraft-ladder-{filename}-repeat.png'
        if digest(sample) != digest(repeat):
            raise ValueError(f'ladder screenshot is unstable: {name}')
        stats = validate(sample)
        ladder_difference = image_difference(unshaded_image, sample)
        if not ladder_difference['differentPixels']:
            raise ValueError(f'ladder screenshot does not differ from base fixture: {name}')
        displayed = sample
        if native_view:
            displayed = out / f'minecraft-ladder-{filename}-crop.png'
            crop_center(sample, displayed)
            validate(displayed)
        ladder_frames[name] = {'image': sample.name, 'imageSha256': digest(sample),
                               'repeatSha256': digest(repeat), 'displayImage': displayed.name,
                               'displaySha256': digest(displayed), 'pixels': stats,
                               'versusExplicit': ladder_difference}
    live_layer_callbacks = parse_live_layer_log((out / 'client.log').read_text(errors='replace'))
    live_layer_image = out / 'minecraft-live-layer-neutral.png'
    live_layer_repeat = out / 'minecraft-live-layer-neutral-repeat.png'
    if digest(live_layer_image) != digest(live_layer_repeat):
        raise ValueError('normal renderer layer capture is unstable')
    live_layer_difference = image_difference(unshaded_image, live_layer_image)
    if live_layer_difference['differentPixels']:
        raise ValueError('no-op layer changed the neutral game frame')
    live_layer_crop = out / 'minecraft-live-layer-neutral-crop.png'
    crop_center(live_layer_image, live_layer_crop)
    live_layer_control = {'callbacks': live_layer_callbacks, 'imageSha256': digest(live_layer_image),
                          'repeatSha256': digest(live_layer_repeat), 'cropSha256': digest(live_layer_crop),
                          'pixels': validate(live_layer_crop), 'versusUnshaded': live_layer_difference}
    tinted_image = out / 'minecraft-live-layer-tinted.png'
    tinted_repeat = out / 'minecraft-live-layer-tinted-repeat.png'
    if digest(tinted_image) != digest(tinted_repeat):
        raise ValueError('tinted layer screenshot is unstable')
    tinted_difference = image_difference(live_layer_image, tinted_image)
    if not tinted_difference['differentPixels'] or tinted_difference['silhouetteDifferentPixels']:
        raise ValueError('tinted layer did not change color while preserving the silhouette')
    tinted_crop = out / 'minecraft-live-layer-tinted-crop.png'
    crop_center(tinted_image, tinted_crop)
    tinted_layer_control = {'imageSha256': digest(tinted_image), 'repeatSha256': digest(tinted_repeat),
                            'cropSha256': digest(tinted_crop), 'pixels': validate(tinted_crop), 'versusNeutral': tinted_difference}
    translucent_image = out / 'minecraft-live-layer-translucent.png'
    translucent_repeat = out / 'minecraft-live-layer-translucent-repeat.png'
    if digest(translucent_image) != digest(translucent_repeat):
        raise ValueError('translucent layer screenshot is unstable')
    translucent_vs_base = image_difference(live_layer_image, translucent_image)
    translucent_vs_opaque = image_difference(tinted_image, translucent_image)
    if (not translucent_vs_base['differentPixels'] or translucent_vs_base['silhouetteDifferentPixels']
        or not translucent_vs_opaque['differentPixels'] or translucent_vs_opaque['silhouetteDifferentPixels']):
        raise ValueError('translucent layer must differ from both base and opaque controls without changing silhouette')
    translucent_crop = out / 'minecraft-live-layer-translucent-crop.png'
    crop_center(translucent_image, translucent_crop)
    translucent_layer_control = {'imageSha256': digest(translucent_image), 'repeatSha256': digest(translucent_repeat),
                                 'cropSha256': digest(translucent_crop), 'pixels': validate(translucent_crop),
                                 'versusNeutral': translucent_vs_base, 'versusOpaque': translucent_vs_opaque}
    layer_order_trace = parse_layer_order_log((out / 'client.log').read_text(errors='replace'))
    layer_order_frames = {}
    for order in ('green-red', 'red-green'):
        sample = out / f'minecraft-live-layer-{order}.png'
        repeat = out / f'minecraft-live-layer-{order}-repeat.png'
        if digest(sample) != digest(repeat):
            raise ValueError(f'layer order frame is unstable: {order}')
        crop = out / f'minecraft-live-layer-{order}-crop.png'
        crop_center(sample, crop)
        layer_order_frames[order] = {'imageSha256': digest(sample), 'repeatSha256': digest(repeat),
                                     'cropSha256': digest(crop), 'pixels': validate(crop)}
    order_difference = image_difference(out / 'minecraft-live-layer-green-red.png', out / 'minecraft-live-layer-red-green.png')
    if not order_difference['differentPixels'] or order_difference['silhouetteDifferentPixels']:
        raise ValueError('reversing layer order did not change color while preserving silhouette')
    layer_order_control = {'callbacks': layer_order_trace, 'frames': layer_order_frames, 'orderDifference': order_difference}
    texture_layer_trace = parse_texture_layer_log((out / 'client.log').read_text(errors='replace'))
    texture_layer_image = out / 'minecraft-live-layer-texture.png'
    texture_layer_repeat = out / 'minecraft-live-layer-texture-repeat.png'
    if digest(texture_layer_image) != digest(texture_layer_repeat):
        raise ValueError('distinct texture layer screenshot is unstable')
    texture_layer_difference = image_difference(live_layer_image, texture_layer_image)
    if not texture_layer_difference['differentPixels'] or texture_layer_difference['silhouetteDifferentPixels']:
        raise ValueError('distinct texture layer did not change color while preserving silhouette')
    texture_layer_crop = out / 'minecraft-live-layer-texture-crop.png'
    crop_center(texture_layer_image, texture_layer_crop)
    texture_layer_control = {'callbacks': texture_layer_trace, 'textureSha256': digest(LAYER_TEXTURE),
                             'alphaInventory': layer_texture_inventory(), 'imageSha256': digest(texture_layer_image),
                             'repeatSha256': digest(texture_layer_repeat), 'cropSha256': digest(texture_layer_crop),
                             'pixels': validate(texture_layer_crop), 'versusNeutral': texture_layer_difference}
    eyes_layer_trace = parse_eyes_layer_log((out / 'client.log').read_text(errors='replace'))
    eyes_layer_image = out / 'minecraft-live-layer-eyes.png'
    eyes_layer_repeat = out / 'minecraft-live-layer-eyes-repeat.png'
    if digest(eyes_layer_image) != digest(eyes_layer_repeat):
        raise ValueError('eyes layer screenshot is unstable')
    eyes_layer_crop = out / 'minecraft-live-layer-eyes-crop.png'
    crop_center(eyes_layer_image, eyes_layer_crop)
    eyes_layer_control = {'callbacks': eyes_layer_trace, 'textureSha256': digest(LAYER_TEXTURE),
                          'imageSha256': digest(eyes_layer_image), 'repeatSha256': digest(eyes_layer_repeat),
                          'cropSha256': digest(eyes_layer_crop), 'pixels': validate(eyes_layer_crop, minimum_colors=3)}
    trigger_api_states = parse_trigger_api_log((out / 'client.log').read_text(errors='replace'))
    trigger_api_frames = {}
    for name in trigger_api_states:
        sample = out / f'minecraft-trigger-api-{name}.png'
        repeat = out / f'minecraft-trigger-api-{name}-repeat.png'
        if digest(sample) != digest(repeat):
            raise ValueError(f'trigger API screenshot is unstable: {name}')
        crop = out / f'minecraft-trigger-api-{name}-crop.png'
        crop_center(sample, crop)
        trigger_api_frames[name] = {'imageSha256': digest(sample), 'repeatSha256': digest(repeat),
                                    'cropSha256': digest(crop), 'pixels': validate(crop)}
    if trigger_api_frames['wave']['cropSha256'] == trigger_api_frames['quarter']['cropSha256']:
        raise ValueError('trigger API did not change the displayed pose')
    ladder_animation = {}
    for name, filename in (('rotation-ladder', 'rotation'), ('bone-rotation-ladder', 'bone-rotation'), ('per-face', 'per-face')):
        samples = {}
        for suffix, seconds in (('0', 0.0), ('05', 0.5), ('10', 1.0), ('15', 1.5)):
            sample = out / f'minecraft-ladder-{filename}-wave-{suffix}.png'
            repeat = out / f'minecraft-ladder-{filename}-wave-{suffix}-repeat.png'
            if digest(sample) != digest(repeat):
                raise ValueError(f'ladder animation screenshot is unstable: {name}/{suffix}')
            crop = out / f'minecraft-ladder-{filename}-wave-{suffix}-crop.png'
            crop_center(sample, crop)
            samples[suffix] = {'seconds': seconds, 'imageSha256': digest(sample), 'repeatSha256': digest(repeat),
                               'cropSha256': digest(crop), 'pixels': validate(crop)}
        if samples['0']['cropSha256'] == samples['05']['cropSha256']:
            raise ValueError(f'ladder animation did not move: {name}')
        ladder_animation[name] = samples
    ladder_trigger_animation = {}
    for name, filename in (('rotation-ladder', 'rotation'), ('bone-rotation-ladder', 'bone-rotation'), ('per-face', 'per-face')):
        samples = {}
        for suffix, seconds in (('0', 0.0), ('025', 0.25), ('05', 0.5), ('075', 0.75)):
            sample = out / f'minecraft-ladder-{filename}-trigger-{suffix}.png'
            repeat = out / f'minecraft-ladder-{filename}-trigger-{suffix}-repeat.png'
            if digest(sample) != digest(repeat):
                raise ValueError(f'ladder trigger screenshot is unstable: {name}/{suffix}')
            crop = out / f'minecraft-ladder-{filename}-trigger-{suffix}-crop.png'
            crop_center(sample, crop)
            samples[suffix] = {'seconds': seconds, 'imageSha256': digest(sample), 'repeatSha256': digest(repeat),
                               'cropSha256': digest(crop), 'pixels': validate(crop)}
        if samples['0']['cropSha256'] == samples['025']['cropSha256']:
            raise ValueError(f'ladder trigger animation did not move: {name}')
        ladder_trigger_animation[name] = samples
    # Two consecutive frames at each fixed time must be byte-identical. The
    # screenshot encoder is deterministic in this client session.
    wave_files = {}
    for suffix in ('0', '05', '10', '15'):
        sample = out / f'minecraft-wave-{suffix}.png'
        repeat = out / f'minecraft-wave-{suffix}-repeat.png'
        if not sample.is_file() or not repeat.is_file() or digest(sample) != digest(repeat):
            raise ValueError(f'wave sample is missing or unstable: {suffix}')
        crop = out / f'minecraft-wave-{suffix}-crop.png'
        crop_center(sample, crop)
        wave_files[suffix] = {'imageSha256': digest(sample), 'repeatSha256': digest(repeat),
                              'cropSha256': digest(crop), 'pixels': validate(crop)}
    if digest(out / 'minecraft-wave-0-crop.png') == digest(out / 'minecraft-wave-05-crop.png'):
        raise ValueError('wave animation did not move between sampled times')
    trigger_files = {}
    for suffix in ('0', '025', '05', '075'):
        sample = out / f'minecraft-trigger-{suffix}.png'
        repeat = out / f'minecraft-trigger-{suffix}-repeat.png'
        if not sample.is_file() or not repeat.is_file() or digest(sample) != digest(repeat):
            raise ValueError(f'trigger clip sample is missing or unstable: {suffix}')
        crop = out / f'minecraft-trigger-{suffix}-crop.png'
        crop_center(sample, crop)
        trigger_files[suffix] = {'imageSha256': digest(sample), 'repeatSha256': digest(repeat),
                                 'cropSha256': digest(crop), 'pixels': validate(crop)}
    if digest(out / 'minecraft-trigger-0-crop.png') == digest(out / 'minecraft-trigger-025-crop.png'):
        raise ValueError('trigger clip did not move between sampled times')
    for name in ('resume', 'advanced'):
        sample = out / f'minecraft-wave-{name}.png'
        repeat = out / f'minecraft-wave-{name}-repeat.png'
        if not sample.is_file() or not repeat.is_file() or digest(sample) != digest(repeat):
            raise ValueError(f'instance switching control is missing or unstable: {name}')
        crop_center(sample, out / f'minecraft-wave-{name}-crop.png')
    original_wave = out / 'minecraft-wave-15-crop.png'
    resumed = out / 'minecraft-wave-resume-crop.png'
    advanced = out / 'minecraft-wave-advanced-crop.png'
    switch_observation = {
        'sameTickVersusPriorWave': image_difference(original_wave, resumed),
        'sameTickVersusLastTrigger': image_difference(out / 'minecraft-trigger-075-crop.png', resumed),
        'advancedTickVersusPriorWave': image_difference(original_wave, advanced),
        'sameTickImageSha256': digest(resumed), 'advancedTickImageSha256': digest(advanced),
        'scope': 'Two separate renderer/model objects share one baked geometry in an injected-clock GUI rerender test; not a live entity lifecycle',
    }
    matched = None
    if native_view:
        if read_native_view(args.native_render.resolve(strict=True)) != native_view:
            raise ValueError('native reference changed while client ran')
        neutral_game_crop = out / 'minecraft-matched-view.png'
        native_copy = out / 'minosoft-matched-view.png'
        crop_center(explicit_image, neutral_game_crop)
        native_copy.write_bytes(native_view['imagePath'].read_bytes())
        native_manifest_copy = out / 'native-manifest.json'
        native_manifest_copy.write_bytes((args.native_render / 'manifest.json').read_bytes())
        if digest(native_manifest_copy) != native_view['manifestSha256']:
            raise ValueError('native manifest changed during copy')
        game_unshaded_crop = out / 'minecraft-unshaded-matched-view.png'
        native_unshaded_copy = out / 'minosoft-unshaded-matched-view.png'
        crop_center(unshaded_image, game_unshaded_crop)
        native_unshaded_copy.write_bytes(native_view['unshadedPath'].read_bytes())
        unshaded_comparison = compare_renderers(game_unshaded_crop, native_unshaded_copy)
        shifted_crop = out / 'minecraft-unshaded-shifted-control.png'
        crop_center(unshaded_image, shifted_crop, offset=(1, 1))
        shifted_comparison = compare_renderers(shifted_crop, native_unshaded_copy)
        require_scoped_unshaded_parity(unshaded_comparison, shifted_comparison)
        wave_comparisons = {}
        for suffix, sample in native_view['waveViews'].items():
            native_sample = out / f'minosoft-wave-{suffix}.png'
            native_sample.write_bytes(sample['path'].read_bytes())
            if digest(native_sample) != sample['sha256']:
                raise ValueError('native animation sample changed during copy')
            comparison = compare_renderers(out / f'minecraft-wave-{suffix}-crop.png', native_sample)
            # The established shifted neutral capture is a negative control
            # for the same camera and comparison logic.
            require_scoped_unshaded_parity(comparison, shifted_comparison)
            wave_comparisons[suffix] = {'seconds': sample['seconds'], 'nativeSha256': sample['sha256'], 'comparison': comparison}
        trigger_comparisons = {}
        for suffix, sample in native_view['triggerViews'].items():
            native_sample = out / f'minosoft-trigger-{suffix}.png'
            native_sample.write_bytes(sample['path'].read_bytes())
            if digest(native_sample) != sample['sha256']:
                raise ValueError('native trigger clip sample changed during copy')
            comparison = compare_renderers(out / f'minecraft-trigger-{suffix}-crop.png', native_sample)
            trigger_comparisons[suffix] = {'seconds': sample['seconds'], 'nativeSha256': sample['sha256'], 'comparison': comparison,
                                           'firstColorDifferences': foreground_color_differences(out / f'minecraft-trigger-{suffix}-crop.png', native_sample)}
        probe_results = {}
        native_trigger = out / 'minosoft-trigger-025.png'
        for name in ('xplus', 'xminus', 'yplus', 'yminus', 'depth01', 'depth001'):
            raw_probe = out / f'minecraft-trigger-025-probe-{name}.png'
            if not raw_probe.is_file():
                raise ValueError(f'missing reference probe: {name}')
            crop = out / f'minecraft-trigger-025-probe-{name}-crop.png'
            crop_center(raw_probe, crop)
            probe_results[name] = {'sourceSha256': digest(raw_probe), 'cropSha256': digest(crop),
                                   'comparison': compare_renderers(crop, native_trigger),
                                   'firstColorDifferences': foreground_color_differences(crop, native_trigger)}
        mismatch = trigger_comparisons['025']['firstColorDifferences']
        projected = (trace_projected_quads(native_view['referenceRows'], native_view['center'], native_view['scale'],
                                           mismatch[0]['x'], mismatch[0]['y'], EXPLICIT / 'textures/texture-01.png')
                     if mismatch else [])
        reference_vertices_copy = out / 'native-reference-vertices.json'
        reference_vertices_copy.write_bytes(native_view['referenceVerticesPath'].read_bytes())
        if digest(reference_vertices_copy) != native_view['referenceVerticesSha256']:
            raise ValueError('reference vertices changed during copy')
        game_log = (out / 'client.log').read_text(errors='replace')
        game_depth_state = parse_game_depth_log(game_log)
        game_vertex_state = parse_game_vertex_log(game_log, native_view['referenceRows'])
        game_wave_uv = parse_game_wave_uv_log(game_log, game_vertex_state['gameVertexShaderSha256'])
        if digest(out / 'minecraft-trigger-025.png') != digest(out / 'minecraft-trigger-025-full-after.png') or digest(out / 'minecraft-trigger-025.png') != digest(out / 'minecraft-trigger-025-full-after-depth.png'):
            raise ValueError('game baseline changed after isolation or depth controls')
        isolated_controls = {}
        isolation_cases = {
            'quad7': ('only-quad7', 227), 'quad9': ('only-quad9', 228),
            'quads7-9': ('only-quads7-9', 229), 'without-quads7-9': ('without-quads7-9', 230),
            'quads9-7': ('only-quads9-7', 232), 'quads7-9-less': ('only-quads7-9-less', 233),
            'quads7-9-lequal': ('only-quads7-9-lequal', 234),
        }
        for label, (game_label, frame) in isolation_cases.items():
            raw = out / f'minecraft-trigger-025-{game_label}.png'
            crop = out / f'minecraft-isolated-{label}.png'
            crop_center(raw, crop)
            native_sample = out / f'minosoft-isolated-{label}.png'
            native_meta = native_view['isolatedFiles'][label]
            native_sample.write_bytes(native_meta['path'].read_bytes())
            if digest(native_sample) != native_meta['sha256']:
                raise ValueError('native isolation image changed during copy')
            isolated_controls[label] = {
                'gameImageSha256': digest(crop), 'nativeImageSha256': digest(native_sample),
                'gameRgba': rgba_at(crop), 'nativeRgba': rgba_at(native_sample),
                'gameDepth': game_depth_state['samples'][frame],
                'nativeDepth': native_view['depthState']['samples'][label],
            }
        full_depth_comparisons = {}
        for label in ('less', 'lequal'):
            raw = out / f'minecraft-trigger-025-full-{label}.png'
            game_crop = out / f'minecraft-full-depth-{label}.png'
            crop_center(raw, game_crop)
            native_sample = out / f'minosoft-full-depth-{label}.png'
            native_meta = native_view['fullDepthFiles'][label]
            native_sample.write_bytes(native_meta['path'].read_bytes())
            if digest(native_sample) != native_meta['sha256']:
                raise ValueError('native full-depth image changed during copy')
            full_depth_comparisons[label] = {'gameImageSha256': digest(game_crop), 'nativeImageSha256': digest(native_sample),
                                             'comparison': compare_renderers(game_crop, native_sample)}
        for side in ('gameRgba', 'nativeRgba'):
            if isolated_controls['quad7'][side] == isolated_controls['quad9'][side]:
                raise ValueError('isolated quads did not produce distinct colors')
        native_layer_copy = out / 'minosoft-live-layer-neutral.png'
        native_layer_copy.write_bytes(native_view['unshadedPath'].read_bytes())
        live_layer_comparison = compare_renderers(live_layer_crop, native_layer_copy)
        live_layer_failures = clip_failures({'neutral': {'comparison': live_layer_comparison}})
        tinted_comparison = None
        if native_view['liveTintPath'] is not None:
            tinted_native = out / 'minosoft-live-layer-tinted.png'
            tinted_native.write_bytes(native_view['liveTintPath'].read_bytes())
            tinted_comparison = compare_renderers(tinted_crop, tinted_native)
            live_layer_failures += clip_failures({'tinted': {'comparison': tinted_comparison}})
        translucent_comparison = None
        if native_view['liveTranslucentPath'] is not None:
            translucent_native = out / 'minosoft-live-layer-translucent.png'
            translucent_native.write_bytes(native_view['liveTranslucentPath'].read_bytes())
            translucent_comparison = compare_renderers(translucent_crop, translucent_native)
            live_layer_failures += clip_failures({'translucent': {'comparison': translucent_comparison}})
        layer_order_comparisons = {}
        if native_view['layerOrderViews'] is not None:
            for order, sample in native_view['layerOrderViews'].items():
                native_order = out / f'minosoft-live-layer-{order}.png'
                native_order.write_bytes(sample['path'].read_bytes())
                comparison = compare_renderers(out / f'minecraft-live-layer-{order}-crop.png', native_order)
                layer_order_comparisons[order] = {'nativeSha256': sample['sha256'], 'comparison': comparison}
            live_layer_failures += clip_failures(layer_order_comparisons)
        texture_layer_comparison = None
        if native_view['layerTextureView'] is not None:
            texture_layer_native = out / 'minosoft-live-layer-texture.png'
            texture_layer_native.write_bytes(native_view['layerTextureView']['path'].read_bytes())
            texture_layer_comparison = compare_renderers(texture_layer_crop, texture_layer_native)
            live_layer_failures += clip_failures({'texture': {'comparison': texture_layer_comparison}})
        eyes_layer_comparisons = {}
        if native_view['eyesLayerViews'] is not None:
            for label in ('feature', 'manual'):
                sample = native_view['eyesLayerViews'][label]
                native_eyes = out / f'minosoft-live-layer-eyes-{label}.png'
                native_eyes.write_bytes(sample['path'].read_bytes())
                comparison = compare_renderers(eyes_layer_crop, native_eyes)
                eyes_layer_comparisons[label] = {'nativeSha256': sample['sha256'], 'comparison': comparison}
            live_layer_failures += clip_failures({'eyes-feature': eyes_layer_comparisons['feature']})
            live_layer_failures += clip_failures({'eyes-manual-control': eyes_layer_comparisons['manual']})
            for label in ('disabled', 'reenabled', 'closed'):
                sample = native_view['eyesLayerViews'][label]
                (out / f'minosoft-live-layer-eyes-{label}.png').write_bytes(sample['path'].read_bytes())
        trigger_api_comparisons = {}
        for name, sample in (('wave', native_view['waveViews']['05']), ('running', native_view['triggerViews']['0']),
                             ('quarter', native_view['triggerViews']['025']), ('three-quarter', native_view['triggerViews']['075']),
                             ('resume', native_view['waveViews']['0'])):
            native_sample = out / f'minosoft-trigger-api-{name}.png'
            native_sample.write_bytes(sample['path'].read_bytes())
            comparison = compare_renderers(out / f'minecraft-trigger-api-{name}-crop.png', native_sample)
            trigger_api_comparisons[name] = {'nativeSha256': sample['sha256'], 'comparison': comparison}
        trigger_api_failures = clip_failures(trigger_api_comparisons)
        native_trigger_api_comparisons = {}
        native_trigger_api_failures = []
        if native_view['triggerApiViews'] is not None:
            for name, sample in native_view['triggerApiViews'].items():
                state = trigger_api_states[name]
                expected_clip = None if state['state'] == 'STOPPED' else state['clip']
                state_match = sample['state'] == {'tick': state['tick'], 'triggered': state['triggered'], 'clip': expected_clip}
                native_sample = out / f'minosoft-controller-api-{name}.png'
                native_sample.write_bytes(sample['path'].read_bytes())
                comparison = compare_renderers(out / f'minecraft-trigger-api-{name}-crop.png', native_sample)
                differences = any(comparison[key] for key in ('gameOnlyForeground', 'nativeOnlyForeground', 'overlapDifferentRgb'))
                native_trigger_api_comparisons[name] = {'nativeSha256': sample['sha256'], 'nativeState': sample['state'],
                                                        'stateMatch': state_match, 'comparison': comparison}
                if not state_match or differences:
                    native_trigger_api_failures.append(name)
        trigger_failures = clip_failures(trigger_comparisons)
        matched = {'nativeUnshadedSha256': native_view['unshadedSha256'], 'minecraftUnshadedCropSha256': digest(game_unshaded_crop),
                   'unshadedComparison': unshaded_comparison, 'waveComparisons': wave_comparisons, 'gameWaveUv': game_wave_uv, 'triggerClipComparisons': trigger_comparisons, 'triggerClipFailures': trigger_failures, 'triggerApiComparisons': trigger_api_comparisons, 'triggerApiFailures': trigger_api_failures, 'liveLayerComparison': live_layer_comparison, 'liveTintComparison': tinted_comparison, 'liveTranslucentComparison': translucent_comparison, 'layerOrderComparisons': layer_order_comparisons, 'textureLayerComparison': texture_layer_comparison, 'eyesLayerComparisons': eyes_layer_comparisons, 'liveLayerFailures': live_layer_failures, 'nativeTriggerApiComparisons': native_trigger_api_comparisons, 'nativeTriggerApiFailures': native_trigger_api_failures, 'trigger025Probes': probe_results, 'trigger025ProjectedQuads': projected, 'quadIsolation': {'pixel': [121, 55], 'gameVertexState': game_vertex_state, 'sharedEdge': shared_edge_diagnostic(game_vertex_state, summary['width'], summary['height']), 'gameDepthState': game_depth_state, 'nativeDepthState': native_view['depthState'], 'controls': isolated_controls, 'fullDepthComparisons': full_depth_comparisons}, 'referenceVerticesSha256': native_view['referenceVerticesSha256'], 'shiftedControl': {'offsetPixels': [1, 1], 'imageSha256': digest(shifted_crop), 'comparison': shifted_comparison}, 'nativeLightingDifference': native_view['nativeLightingDifference'], 'nativeManifestSha256': native_view['manifestSha256'], 'nativeImageSha256': native_view['imageSha256'],
                   'minecraftCropSha256': digest(neutral_game_crop), 'center': native_view['center'], 'scale': native_view['scale'],
                   'comparison': compare_renderers(neutral_game_crop, native_copy)}
    result = {'status': ('experimental-failed' if matched and (matched['triggerClipFailures'] or matched['triggerApiFailures'] or matched['nativeTriggerApiFailures'] or matched['liveLayerFailures']) else 'experimental-capture'), 'scope': 'Minecraft 1.20.4 GeckoLib 4.4.4 GUI object renderer; neutral and two fixed-clock clips, no world or MoLang',
              'geckoSha512': GECKO_SHA512, 'mclibSha256': digest(mclib), 'inputsSha256': before,
              'imageSha256': digest(image), 'image': image.name, 'pixels': summary,
              'explicitMirror': {'image': explicit_image.name, 'imageSha256': digest(explicit_image), 'pixels': explicit_summary},
              'mirrorControl': difference, 'liveLayerControl': live_layer_control, 'liveTintControl': tinted_layer_control, 'liveTranslucentControl': translucent_layer_control, 'layerOrderControl': layer_order_control, 'textureLayerControl': texture_layer_control, 'eyesLayerControl': eyes_layer_control, 'triggerApiStates': trigger_api_states, 'triggerApiFrames': trigger_api_frames, 'ladderFrames': ladder_frames, 'ladderAnimationFrames': ladder_animation, 'ladderTriggerFrames': ladder_trigger_animation, 'waveSamples': wave_files, 'triggerClipSamples': trigger_files, 'instanceSwitchObservation': switch_observation,
              'animationControl': {'clip': 'animation.fixture.wave', 'additionalClip': 'animation.fixture.trigger, forced loop for within-clip sampling (not GeckoLib trigger API)', 'additionalSampleTicks': [1, 6, 11, 16], 'additionalSampleSeconds': [0.0, 0.25, 0.5, 0.75], 'startupTicks': [0, 1], 'sampleTicks': [1, 11, 21, 31], 'sampleSeconds': [0.0, 0.5, 1.0, 1.5], 'method': 'Explicit DataTickets.TICK fed to GeckoLib GeoModel.handleAnimations; renderer is invoked as a rerender to avoid a second wall-clock update', 'layers': 'rerender flag skips normal layer callbacks'},
              'unshadedControl': {'image': unshaded_image.name, 'imageSha256': digest(unshaded_image), 'pixels': unshaded_stats, 'versusShaded': unshaded_difference, 'repeatImage': unshaded_repeat.name, 'repeatSha256': digest(unshaded_repeat), 'repeatDifferentPixels': 0},
              'repeatControl': {'image': repeat_image.name, 'imageSha256': digest(repeat_image), 'pixels': repeat_summary, **repeat_difference},
              'camera': {'yawDegrees': 180, 'mode': 'native-bounds-matched-experimental', 'cropOffsetPixels': [0, 0]} if native_view else {'yawDegrees': 35, 'scale': 90, 'offsetGui': [-79, 63]},
              'matchedView': matched,
              'limitations': (['camera equivalence is verified only for this fixture and environment', 'animation clock is injected and rerender flag skips layer callbacks', 'projected quad trace is a CPU approximation, not GPU fragment attribution', 'game and native shader and lighting differ', 'native capture source hash is not a complete worktree hash', 'not a full compatibility gate'] if native_view else ['not compared to Minosoft', 'display dimensions and lighting are not normalized', 'not a full compatibility gate'])}
    (out / 'manifest.json').write_text(json.dumps(result, indent=2) + '\n')
    (out / 'index.html').write_text('''<!doctype html><html lang="en"><meta charset="utf-8"><title>Minecraft GeckoLib mirror control</title>
<style>body{font:16px system-ui;background:#20242a;color:#eee;margin:2rem}main{display:flex;flex-wrap:wrap;gap:1rem}figure{margin:0;max-width:48%}img{width:100%;image-rendering:pixelated}a{color:#a5d2ff}</style>
<h1>Minecraft GeckoLib mirror control</h1><p>Real Minecraft 1.20.4 framebuffer; GeckoLib 4.4.4; same client session, neutral pose and camera. The second geometry differs only by an explicit cube mirror flag. This is a scoped GUI capture, not a full compatibility gate.</p>
<p>Different pixels: ''' + str(difference['differentPixels']) + '''. Silhouette differences: ''' + str(difference['silhouetteDifferentPixels']) + '''. Original repeat differences: ''' + str(repeat_difference['differentPixels']) + '''. <a href="manifest.json">Manifest</a></p>
''' + '<h2>Generated geometry ladder in Minecraft</h2><p>Static unshaded GUI captures of the retained rotation, bone-rotation and per-face UV fixtures. These frames are not yet compared against Minosoft or an artistic reference.</p><main>' + ''.join('<figure><img src="' + info['displayImage'] + '" alt="' + name + '"><figcaption>' + name + '</figcaption></figure>' for name, info in ladder_frames.items()) + '</main>' + ('''<h2>Experimental camera-matched view</h2><p>The game crop is centered on the framebuffer. Native and game lighting, filtering and render paths remain different; shaded comparisons are diagnostic.</p><main><figure><img src="minecraft-matched-view.png" alt="Minecraft matched view"><figcaption>Minecraft</figcaption></figure><figure><img src="minosoft-matched-view.png" alt="Minosoft matched view"><figcaption>Minosoft native shader</figcaption></figure></main>''' if matched else '') + '''''' + ('''<h2>Unshaded diagnostic control</h2><p><a href="minecraft-unshaded-shifted-control.png">Shifted crop negative control</a></p><p>Minecraft uses its eyes shader with opaque, depth-writing test state; Minosoft disables directional shading. This opaque-fixture control does not represent production material behavior. The silhouette and foreground RGB gate requires an exact match, and a deliberately shifted crop must differ. Shaded overlapping RGB differences: ''' + str(matched['comparison']['overlapDifferentRgb']) + '''; unshaded differences: ''' + str(matched['unshadedComparison']['overlapDifferentRgb']) + '''.</p><main><figure><img src="minecraft-unshaded-matched-view.png" alt="Minecraft unshaded control"><figcaption>Minecraft unshaded control</figcaption></figure><figure><img src="minosoft-unshaded-matched-view.png" alt="Minosoft unshaded control"><figcaption>Minosoft unshaded control</figcaption></figure></main>''' + '<h2>Controlled wave animation</h2><p>The GeckoLib animation processor receives injected sample ticks; the rendering call uses the rerender path and skips layer callbacks. Each sample is repeated and checked for exact unshaded foreground RGB agreement.</p>' + ''.join('<main><figure><img src="minecraft-wave-' + suffix + '-crop.png" alt="Minecraft wave"><figcaption>Minecraft · ' + str(matched['waveComparisons'][suffix]['seconds']) + ' s</figcaption></figure><figure><img src="minosoft-wave-' + suffix + '.png" alt="Minosoft wave"><figcaption>Minosoft</figcaption></figure></main>' for suffix in ('0', '05', '10', '15')) + '<h2>Normal Minecraft renderer layer callbacks</h2><p>A no-op layer runs pre-render, per-bone and render callbacks on the ordinary renderer. The neutral image is compared with Minosoft; layer material drawing is not tested.</p><main><figure><img src="minecraft-live-layer-neutral-crop.png" alt="Minecraft normal renderer"><figcaption>Minecraft normal renderer</figcaption></figure><figure><img src="minosoft-live-layer-neutral.png" alt="Minosoft"><figcaption>Minosoft neutral control</figcaption></figure></main>' + ('<h2>Opaque tinted layer pass</h2><p>GeckoLib redraws the model in green using an unshaded, depth-writing layer; Minosoft draws the same two-pass diagnostic under LEQUAL. This is not a production material or transparent blending test.</p><main><figure><img src="minecraft-live-layer-tinted-crop.png" alt="Minecraft tinted layer"><figcaption>Minecraft</figcaption></figure><figure><img src="minosoft-live-layer-tinted.png" alt="Minosoft tinted layer"><figcaption>Minosoft</figcaption></figure></main>' if matched['liveTintComparison'] is not None else '') + ('<h2>Translucent layer pass</h2><p>A green alpha 128/255 layer uses straight alpha blending and disabled depth writes; its output differs from the base and opaque controls. Both sides use a diagnostic unshaded material.</p><main><figure><img src="minecraft-live-layer-translucent-crop.png" alt="Minecraft translucent layer"><figcaption>Minecraft</figcaption></figure><figure><img src="minosoft-live-layer-translucent.png" alt="Minosoft translucent layer"><figcaption>Minosoft</figcaption></figure></main>' if matched['liveTranslucentComparison'] is not None else '') + ('<h2>Translucent layer order</h2><p>Two registered layers draw green and red at alpha 128/255 in both orders; reversing order must visibly change color. This is an unshaded, same-texture diagnostic.</p>' + ''.join('<main><figure><img src="minecraft-live-layer-' + order + '-crop.png" alt="Minecraft layer order"><figcaption>Minecraft · ' + order + '</figcaption></figure><figure><img src="minosoft-live-layer-' + order + '.png" alt="Minosoft layer order"><figcaption>Minosoft · ' + order + '</figcaption></figure></main>' for order in matched['layerOrderComparisons']) if matched['layerOrderComparisons'] else '') + ('<h2>Distinct layer texture</h2><p>A diagnostic texture with transparent, half-alpha and opaque regions is drawn as a separate layer over the base. This uses explicit unshaded straight-alpha state.</p><main><figure><img src="minecraft-live-layer-texture-crop.png" alt="Minecraft textured layer"><figcaption>Minecraft</figcaption></figure><figure><img src="minosoft-live-layer-texture.png" alt="Minosoft textured layer"><figcaption>Minosoft</figcaption></figure></main>' if matched['textureLayerComparison'] is not None else '') + '<h2>GeckoLib trigger API in Minecraft</h2><p>The game calls tryTriggerAnimation and records the transition, completion and wave resumption with an injected clock. Native images show matching within-clip samples; they do not yet drive Minosoft’s trigger API. The transition start and stop frames are reference-only.</p>' + ''.join('<main><figure><img src="minecraft-trigger-api-' + name + '-crop.png" alt="Minecraft trigger API"><figcaption>Minecraft · ' + name + '</figcaption></figure>' + ('<figure><img src="minosoft-trigger-api-' + name + '.png" alt="Minosoft sample"><figcaption>Minosoft within-clip sample</figcaption></figure>' if name in matched['triggerApiComparisons'] else '') + '</main>' for name in trigger_api_states) + ('<h2>Minosoft trigger controller comparison</h2><p>Both renderers use their own trigger controllers with injected ticks; Minosoft uses its retained animation manager, registered host event, production skeletal pose binding and unshaded native rendering. State and pixels are checked at each sampled phase.</p>' + ''.join('<main><figure><img src="minecraft-trigger-api-' + name + '-crop.png" alt="Minecraft trigger controller"><figcaption>Minecraft · ' + name + '</figcaption></figure><figure><img src="minosoft-controller-api-' + name + '.png" alt="Minosoft trigger controller"><figcaption>Minosoft · ' + name + '</figcaption></figure></main>' for name in matched['nativeTriggerApiComparisons']) if matched['nativeTriggerApiComparisons'] else '') + '<h2>Second clip: ' + ('FAILED at ' + ', '.join(matched['triggerClipFailures']) if matched['triggerClipFailures'] else 'passed') + '</h2>' + render_probe_summary(matched) + '<p>This samples the clip named trigger as a forced loop; it does not test the trigger API. Same-tick instance switch versus prior wave: ' + str(switch_observation['sameTickVersusPriorWave']['differentPixels']) + ' different pixels; after a small clock advance: ' + str(switch_observation['advancedTickVersusPriorWave']['differentPixels']) + '. This is a test-harness observation requiring further investigation.</p>' + ''.join('<main><figure><img src="minecraft-trigger-' + suffix + '-crop.png" alt="Minecraft trigger clip"><figcaption>Minecraft · ' + str(matched['triggerClipComparisons'][suffix]['seconds']) + ' s</figcaption></figure><figure><img src="minosoft-trigger-' + suffix + '.png" alt="Minosoft trigger clip"><figcaption>Minosoft</figcaption></figure></main>' for suffix in ('0','025','05','075')) if matched else '') + '''<main><figure><img src="minecraft-neutral.png" alt="Inherited-only mirror export"><figcaption>Inherited-only export</figcaption></figure><figure><img src="minecraft-explicit-mirror.png" alt="Explicit cube mirror export"><figcaption>Explicit cube mirror export</figcaption></figure></main>
<p><a href="minecraft-repeat.png">Original repeat capture</a></p></html>''')
    if matched and matched['eyesLayerComparisons']:
        report_path = out / 'index.html'
        eyes_html = ('<h2>Registered eyes layer</h2><p>Minecraft calls an ordinary GeckoLib render layer with an additive eyes shader; '
                     'Minosoft uses its registered full-bright EYES feature. A depth-only base isolates the layer. '
                     'The manual Minosoft pass is a diagnostic control; this does not test an in-world entity.</p><main>'
                     '<figure><img src="minecraft-live-layer-eyes-crop.png" alt="Minecraft eyes layer"><figcaption>Minecraft</figcaption></figure>'
                     '<figure><img src="minosoft-live-layer-eyes-feature.png" alt="Minosoft registered eyes layer"><figcaption>Minosoft registered feature</figcaption></figure>'
                     '<figure><img src="minosoft-live-layer-eyes-manual.png" alt="Minosoft manual eyes control"><figcaption>Minosoft manual control</figcaption></figure></main>'
                     '<p>The retained feature is also checked after disabling its predicate, re-enabling it, and closing its registration.</p><main>'
                     '<figure><img src="minosoft-live-layer-eyes-disabled.png" alt="Eyes layer disabled"><figcaption>Predicate disabled</figcaption></figure>'
                     '<figure><img src="minosoft-live-layer-eyes-reenabled.png" alt="Eyes layer re-enabled"><figcaption>Predicate re-enabled</figcaption></figure>'
                     '<figure><img src="minosoft-live-layer-eyes-closed.png" alt="Eyes layer registration closed"><figcaption>Registration closed</figcaption></figure></main>')
        report_path.write_text(report_path.read_text().replace('</html>', eyes_html + '</html>'))
    print(json.dumps(result, indent=2))
    return 2 if matched and (matched['triggerClipFailures'] or matched['triggerApiFailures'] or matched['nativeTriggerApiFailures'] or matched['liveLayerFailures']) else 0


if __name__ == '__main__':
    try:
        sys.exit(main())
    except (OSError, ValueError, subprocess.TimeoutExpired, zipfile.BadZipFile) as e:
        print(f'reference capture failed: {e}', file=sys.stderr)
        sys.exit(1)
