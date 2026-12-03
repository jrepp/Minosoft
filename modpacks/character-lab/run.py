#!/usr/bin/env python3
# Minosoft — Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Run play.sh with the exact isolated character-lab server identity."""
import argparse
import json
import os
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--store', type=Path, required=True)
parser.add_argument('command', nargs=argparse.REMAINDER)
args = parser.parse_args()
root = Path(__file__).resolve().parents[2]
settings = json.loads((args.store / 'launch.json').read_text())
env = dict(os.environ, **settings)
env['MINOSOFT_MODPACK'] = 'character-lab'
os.chdir(root)
os.execve(root / 'play.sh', [str(root / 'play.sh'), *(args.command or ['status', '--json'])], env)
