#!/usr/bin/env python3
# Minosoft — Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Exercise the real isolated Fabric server without opening a client window."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import queue
import shutil
import socket
import subprocess
import threading
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--store', type=Path, required=True)
args = parser.parse_args()
root = Path(__file__).resolve().parents[2]
store = args.store.resolve()
settings = json.loads((store / 'launch.json').read_text())
server = Path(settings['MINECRAFT_SERVER_DIR']).resolve()
if server != store / 'server' or server == root / 'server':
    raise SystemExit('Smoke test requires the isolated character-lab server directory')
host, port = settings['MINECRAFT_SERVER_ADDRESS'].split(':')
if host != '127.0.0.1':
    raise SystemExit('Smoke test requires loopback')
with socket.socket() as probe:
    if probe.connect_ex((host, int(port))) == 0:
        raise SystemExit('Server port is in use; leave the running server intact')
jar = root / 'character-test-fabric/build/libs/minosoft-character-test-fabric-1.20.4-0.1.0.jar'
candidate = server / 'mods' / ('.' + jar.name + '.candidate')
shutil.copyfile(jar, candidate)
candidate.replace(server / 'mods' / jar.name)
java = Path(os.environ.get('MINOSOFT_JAVA_HOME', '/opt/homebrew/opt/openjdk@25')) / 'bin/java'
env = dict(os.environ, **settings)
env['MINOSOFT_DEBUG'] = 'true'
launcher = server / 'fabric-server-mc.1.20.4-loader.0.19.3-launcher.1.1.2.jar'
process = subprocess.Popen([str(java), '-Xms512M', '-Xmx2G', '-jar', str(launcher), 'nogui', '--port', port], cwd=server, env=env,
                           stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, bufsize=1)
lines = queue.Queue(maxsize=4096)
def read():
    for line in process.stdout:
        lines.put(line)
threading.Thread(target=read, daemon=True).start()
checks = []
def wait_for(marker, timeout=60):
    deadline = time.monotonic() + timeout
    recent = []
    while time.monotonic() < deadline:
        try:
            line = lines.get(timeout=0.25)
        except queue.Empty:
            if process.poll() is not None:
                break
            continue
        recent = (recent + [line.rstrip()])[-12:]
        if marker in line:
            checks.append(marker)
            print(marker, flush=True)
            return
    raise RuntimeError(f'Server did not report {marker}: ' + '\n'.join(recent))
def command(text, marker):
    process.stdin.write(text + '\n'); process.stdin.flush(); wait_for(marker, 15)
try:
    wait_for('CHARACTER_CATALOG_READY')
    wait_for('Done (')
    command('execute positioned 0 -60 0 run character spawn wizard', 'CHARACTER_SPAWN id=wizard parts=40')
    for clip in ['idle', 'walk', 'look_at', 'fidget', 'work_table']:
        command('character play wizard ' + clip, 'CHARACTER_PLAY id=wizard clip=' + clip)
        time.sleep(0.15)  # Allow several real server ticks before changing clips.
    command('execute if entity @e[type=minecraft:item_display,tag=minosoft_character_test] run say CHARACTER_PRESENT', '[Server] CHARACTER_PRESENT')
    command('character remove wizard', 'CHARACTER_REMOVE id=wizard')
    command('execute unless entity @e[type=minecraft:item_display,tag=minosoft_character_test] run say CHARACTER_CLEAN', '[Server] CHARACTER_CLEAN')
    # A fresh spawn after removal proves the one-rig guard was released.
    command('execute positioned 0 -60 0 run character spawn wizard', 'CHARACTER_SPAWN id=wizard parts=40')
    command('character remove wizard', 'CHARACTER_REMOVE id=wizard')
finally:
    if process.poll() is None:
        process.stdin.write('stop\n'); process.stdin.flush()
        try:
            process.wait(timeout=30)
        except subprocess.TimeoutExpired:
            process.terminate(); process.wait(timeout=10)
    process.stdin.close(); process.stdout.close()
if process.returncode != 0:
    raise SystemExit('Server exited unsuccessfully: ' + str(process.returncode))
evidence = store / 'evidence'
evidence.mkdir(exist_ok=True)
(evidence / 'server-smoke.json').write_text(json.dumps({
    'schema': 1, 'checks': checks, 'exitCode': process.returncode,
    'serverModSha256': hashlib.sha256(jar.read_bytes()).hexdigest(),
    'catalogSha256': hashlib.sha256((Path(settings['MINOSOFT_CHARACTER_CATALOG']) / 'wizard.json').read_bytes()).hexdigest(),
}, indent=2) + '\n')
print('Server character smoke passed; isolated server stopped.', flush=True)
