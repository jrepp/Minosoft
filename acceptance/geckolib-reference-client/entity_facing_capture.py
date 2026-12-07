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
"""Capture and review the four-cardinal live entity-facing fixture."""
import argparse
from pathlib import Path
import subprocess
import sys


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for option in ('gecko-jar', 'gradle-java-home', 'client-java', 'profiles-template', 'fabric-pack', 'assets-dir', 'output'):
        parser.add_argument('--' + option, type=Path, required=True)
    parser.add_argument('--hold-ticks', type=int, default=600)
    args = parser.parse_args()
    root = args.output.resolve()
    root.mkdir(parents=True, exist_ok=False)
    scripts = Path(__file__).resolve().parent
    common = []
    for option in ('gecko-jar', 'gradle-java-home', 'client-java', 'profiles-template', 'fabric-pack', 'assets-dir'):
        common.extend(['--' + option, str(getattr(args, option.replace('-', '_')).resolve())])
    for yaw in (0, 90, 180, 270):
        print(f'Capturing fixture yaw {yaw}°', flush=True)
        subprocess.run([sys.executable, str(scripts/'live_client_run.py'), *common,
                        '--hold-ticks', str(args.hold_ticks), '--entity-yaw', str(yaw),
                        '--output', str(root/f'yaw-{yaw}')], check=True)
    ladder_args = []
    for yaw in (0, 90, 180, 270):
        ladder_args.extend([f'--yaw-{yaw}', str(root/f'yaw-{yaw}')])
    subprocess.run([sys.executable, str(scripts/'entity_facing_ladder.py'), *ladder_args,
                    '--output', str(root/'review')], check=True)


if __name__ == '__main__':
    main()
