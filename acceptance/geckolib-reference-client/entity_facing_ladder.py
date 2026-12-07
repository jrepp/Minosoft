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
"""Verify and display four retained live entity-facing experiments."""
import argparse
import html
import json
import os
from pathlib import Path

import capture
import live_client_evidence


def compare_entity_region(reference, native):
    width, height, channels, game = capture.pixels(reference)
    nw, nh, nc, client = capture.pixels(native)
    if (width, height, channels) != (nw, nh, nc):
        raise ValueError('Entity frame dimensions differ')
    a = b = overlap = same = 0
    for y in range(int(height * .35), int(height * .75)):
        for x in range(int(width * .35), int(width * .65)):
            index = x * channels
            first = live_client_evidence.diagnostic_hue(*game[y][index:index + 3])
            second = live_client_evidence.diagnostic_hue(*client[y][index:index + 3])
            a += first is not None
            b += second is not None
            overlap += first is not None and second is not None
            same += first is not None and first == second
    union = a + b - overlap
    if min(a, b) < 300 or not union:
        raise ValueError('Entity diagnostic region has too few colored pixels')
    return {'minecraftPixels': a, 'minosoftPixels': b, 'intersectionPixels': overlap,
            'sameHuePixels': same, 'unionPixels': union, 'sameHueOverUnion': same / union}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for yaw in (0, 90, 180, 270):
        parser.add_argument(f'--yaw-{yaw}', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    rows = []
    for yaw in (0, 90, 180, 270):
        root = getattr(args, f'yaw_{yaw}').resolve()
        evidence = live_client_evidence.verify(root)
        match = evidence['matchedEntity']
        if match['entityYawDegrees'] != yaw:
            raise ValueError(f'Expected {yaw} degree fixture')
        game = root/'minecraft-world-entity-phase-matched.png'
        native = root/'minosoft-live.png'
        mask = compare_entity_region(game, native)
        if mask['sameHueOverUnion'] < .5:
            raise ValueError(f'{yaw} degree fixture failed diagnostic color overlap: {mask}')
        rows.append({'yawDegrees': yaw, 'phaseDifferenceSeconds': match['phaseDifferenceSeconds'],
                     'mask': mask, 'gameImageSha256': capture.digest(game), 'nativeImageSha256': capture.digest(native),
                     'gameImage': os.path.relpath(game, output), 'nativeImage': os.path.relpath(native, output),
                     'liveReview': os.path.relpath(root/'minosoft-live-review.html', output)})
    result = {'status': 'passed', 'scope': 'Pinned synthetic non-living entity; cropped diagnostic color overlap, not exact pixel parity',
              'verifierSha256': capture.digest(Path(__file__)), 'minimumSameHueOverUnion': .5, 'views': rows}
    (output/'entity-facing-ladder.json').write_text(json.dumps(result, indent=2) + '\n')
    body = []
    for row in rows:
        url = lambda key: html.escape(row[key], quote=True)
        body.append(f"<section><h2>{row['yawDegrees']}° — same-hue overlap {row['mask']['sameHueOverUnion']:.3f}</h2>"
                    f"<p>Phase difference {row['phaseDifferenceSeconds']:.4f} s · <a href=\"{url('liveReview')}\">Full live evidence</a></p>"
                    f"<div><figure><img src=\"{url('gameImage')}\"><figcaption>Minecraft</figcaption></figure>"
                    f"<figure><img src=\"{url('nativeImage')}\"><figcaption>Minosoft</figcaption></figure></div></section>")
    page = ('<!doctype html><meta charset="utf-8"><title>Entity facing ladder</title>'
            '<style>body{font:16px system-ui;background:#181818;color:#eee;margin:2em}section{margin:2em 0}'
            'section div{display:flex;gap:1em}figure{margin:0;flex:1}img{width:100%}a{color:#9cf}</style>'
            '<h1>Entity facing ladder</h1><p>Phase-targeted, asynchronous captures of a synthetic non-living entity. '
            'The center crop checks diagnostic colors; backgrounds and lighting differ. This is not pixel parity.</p>' + ''.join(body))
    (output/'index.html').write_text(page)
    print(json.dumps({'status': 'passed', 'review': str(output/'index.html')}, indent=2))


if __name__ == '__main__':
    main()
