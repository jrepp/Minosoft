#!/usr/bin/env python3
# Minosoft — Copyright (C) 2026 Jacob Repp
# SPDX-License-Identifier: GPL-3.0-or-later
"""Build the wizard test pack; keep exported assets and server state outside the repository."""
import argparse
import getpass
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import uuid
import zipfile

ROOT = Path(__file__).resolve().parents[2]
PACK = Path(__file__).resolve().parent
HEADER = '# Copyright (C) 2026 Jacob Repp\n\n'


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--forge-root', type=Path, default=ROOT.parent / 'content-forge')
    parser.add_argument('--store', type=Path, required=True)
    parser.add_argument('--start', action='store_true')
    args = parser.parse_args()
    store = args.store.resolve()
    forge = args.forge_root.resolve()
    source = forge / 'producers/blockbench/entities/wizard/source.bbmodel'
    inputs = [source, forge / 'producers/blockbench/character-export.mjs', forge / 'producers/blockbench/character-expression.mjs', forge / 'producers/raster/png.mjs']
    identity = hashlib.sha256(''.join(digest(p) for p in inputs).encode()).hexdigest()
    exported = store / 'exports' / identity
    env = dict(os.environ)
    java = env.get('MINOSOFT_JAVA_HOME', '/opt/homebrew/opt/openjdk@25')
    env['JAVA_HOME'] = java
    env['PATH'] = str(Path(java) / 'bin') + os.pathsep + env['PATH']
    if not exported.exists():
        subprocess.run(['node', str(inputs[1]), str(source), str(exported)], check=True)
    env['MINOSOFT_CHARACTER_CATALOG'] = str(exported / 'server')
    subprocess.run([str(ROOT / 'gradlew'), ':character-test-fabric:test', ':character-test-fabric:remapJar'], cwd=ROOT, env=env, check=True)
    artifacts = store / 'artifacts'
    artifacts.mkdir(parents=True, exist_ok=True)
    archive = artifacts / ('wizard-' + identity[:16] + '.zip')
    with zipfile.ZipFile(archive, 'w', compression=zipfile.ZIP_DEFLATED) as output:
        for path in sorted((exported / 'resources').rglob('*')):
            if path.is_file():
                info = zipfile.ZipInfo(path.relative_to(exported / 'resources').as_posix(), (1980,1,1,0,0,0))
                info.compress_type = zipfile.ZIP_DEFLATED
                output.writestr(info, path.read_bytes())
    cache = store / 'cache'
    env['MINOSOFT_MODPACK_CACHE'] = str(cache)
    jar = ROOT / 'character-test-fabric/build/libs/minosoft-character-test-fabric-1.20.4-0.1.0.jar'
    def artifact(path, folder, name, side):
        sha = digest(path)
        target = cache / 'sha256' / sha / path.name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(path, target)
        definition = PACK / folder / (name + '.pw.toml')
        definition.parent.mkdir(parents=True, exist_ok=True)
        definition.write_text(HEADER + f'name = "{name}"\nfilename = "{path.name}"\nside = "{side}"\n\n[download]\nhash-format = "sha256"\nhash = "{sha}"\nurl = "minosoft-cache:{path.name}"\n')
    artifact(jar, 'mods', 'character-test', 'server')
    artifact(archive, 'resourcepacks', 'wizard', 'client')
    # Reuse the reviewed shader stack's exact artifact identities.
    shared = ['mods/fabric-api.pw.toml', 'mods/sodium.pw.toml', 'mods/iris.pw.toml', 'mods/distant-horizons.pw.toml', 'shaderpacks/bliss.pw.toml']
    for entry in shared:
        destination = PACK / entry
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / 'modpacks/fabric-stack' / entry, destination)
    entries = ['fabric.mod.json', 'ladder.tsv', *shared, 'mods/character-test.pw.toml', 'resourcepacks/wizard.pw.toml']
    index = HEADER + 'hash-format = "sha256"\n'
    for entry in entries:
        index += f'\n[[files]]\nfile = "{entry}"\nhash = "{digest(PACK / entry)}"\n'
        if entry.endswith('.pw.toml'):
            index += 'metafile = true\n'
    (PACK / 'index.toml').write_text(index)
    (PACK / 'pack.toml').write_text(HEADER + f'name = "Minosoft Character Laboratory"\nversion = "0.1.0"\npack-format = "packwiz:1.1.0"\n\n[index]\nfile = "index.toml"\nhash-format = "sha256"\nhash = "{digest(PACK / "index.toml")}"\n\n[versions]\nfabric = "0.15.11"\nminecraft = "1.20.4"\n')
    env['MINOSOFT_CHARACTER_CATALOG'] = str(exported / 'server')
    env['MINOSOFT_CHARACTER_PREVIEW'] = 'wizard'
    env['MINOSOFT_SERVER_MODPACK'] = 'character-lab'
    env['MINECRAFT_SERVER_DIR'] = str(store / 'server')
    env['MINECRAFT_SERVER_ADDRESS'] = '127.0.0.1:25566'
    env['MINECRAFT_SERVER_FLAVOR'] = 'fabric'
    env['MINOSOFT_TRAJECTORY'] = 'character-lab'
    env['MINOSOFT_CONTENT_PROVIDER'] = 'voxelibre'
    env['MINOSOFT_VOXELIBRE_ROOT'] = str(ROOT.parent / 'VoxeLibre')
    env['MINOSOFT_STANDALONE_CONTENT'] = 'true'
    # Retain only explicit runtime settings; no credentials or inherited environment.
    settings = {key: env[key] for key in ['MINOSOFT_MODPACK_CACHE', 'MINOSOFT_CHARACTER_CATALOG', 'MINOSOFT_CHARACTER_PREVIEW', 'MINOSOFT_SERVER_MODPACK', 'MINECRAFT_SERVER_DIR', 'MINECRAFT_SERVER_ADDRESS', 'MINECRAFT_SERVER_FLAVOR', 'MINOSOFT_TRAJECTORY', 'MINOSOFT_CONTENT_PROVIDER', 'MINOSOFT_VOXELIBRE_ROOT', 'MINOSOFT_STANDALONE_CONTENT']}
    (store / 'launch.json').write_text(json.dumps(settings, indent=2) + '\n')
    print(f'Prepared wizard pack. Runtime settings: {store / "launch.json"}', flush=True)
    if not args.start:
        return
    status = json.loads(subprocess.check_output([str(ROOT / 'play.sh'), 'status', '--modpack', 'character-lab', '--json'], env=env, text=True))
    if any(status.get(key) for key in ['parentPid', 'serverPid', 'clientPid', 'serverPortOpen', 'externalClientPids']):
        raise SystemExit('A play session is active; leave it intact and stop it before starting character-lab.')
    server = store / 'server'
    server.mkdir(parents=True, exist_ok=True)
    eula = ROOT / 'server/eula.txt'
    if not (server / 'eula.txt').exists() and eula.exists():
        shutil.copyfile(eula, server / 'eula.txt')
    properties = server / 'server.properties'
    if not properties.exists():
        properties.write_text('server-ip=127.0.0.1\nserver-port=25566\nonline-mode=false\nenforce-secure-profile=false\nlevel-name=character-lab\nlevel-type=minecraft:flat\ngenerate-structures=false\ngamemode=creative\nforce-gamemode=true\ndifficulty=peaceful\nspawn-protection=0\nview-distance=6\nsimulation-distance=5\nmax-players=4\n')
    operators = server / 'ops.json'
    if not operators.exists():
        name = getpass.getuser()
        player_id = uuid.UUID(bytes=hashlib.md5(('OfflinePlayer:' + name).encode()).digest(), version=3)
        operators.write_text(json.dumps([{'uuid': str(player_id), 'name': name, 'level': 2, 'bypassesPlayerLimit': False}]))
    os.chdir(ROOT)
    os.execve(ROOT / 'play.sh', [str(ROOT / 'play.sh'), 'start', '--modpack', 'character-lab', '--trajectory', 'character-lab', '--content-source', 'directory=' + str(forge / 'out'), '--content-source', 'directory=' + str(exported / 'resources')], env)


if __name__ == '__main__':
    main()
