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
"""Run the bounded, exploratory live Minecraft/Minosoft fixture capture."""
import argparse
import hashlib
import json
import math
import os
import re
from pathlib import Path
import shutil
import signal
import socket
import subprocess
import tempfile
import time
import uuid

import live_client_evidence
from live_inputs import INPUTS

ROOT = Path(__file__).resolve().parents[2]
FIXTURE = ROOT / 'src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror'
def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def phase_search_pause(attempt):
    """Vary bounded polling cadence to avoid repeatedly sampling one loop phase."""
    if type(attempt) is not int or not 0 <= attempt < 32:
        raise ValueError('Invalid phase-search attempt')
    return 0.04 + 0.17 * ((attempt * 0.6180339887498949) % 1.0)


def run_json(arguments, env):
    result = subprocess.run([str(ROOT / 'play.sh'), *arguments, '--json'], cwd=ROOT, env=env,
                            capture_output=True, text=True, timeout=15, check=False)
    if result.returncode:
        raise ValueError('Debug request failed: ' + result.stderr[-500:] + result.stdout[-500:])
    return json.loads(result.stdout)


def stop(process):
    if process is None or process.poll() is not None:
        return
    process.send_signal(signal.SIGINT)
    try:
        process.wait(timeout=15)
    except subprocess.TimeoutExpired:
        process.terminate()
        try:
            process.wait(timeout=10)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()


def observe_blocks(out, world, client, selection, env):
    deadline = time.monotonic() + 120
    position = None
    while position is None:
        match = re.search(r'GECKO_PLACED_BLOCK_SERVER_PLACE pos=(-?\d+),(-?\d+),(-?\d+)', (out/'client.log').read_text(errors='replace'))
        if match: position = [int(value) for value in match.groups()]; break
        if world.poll() is not None or client.poll() is not None or time.monotonic() >= deadline:
            raise ValueError('Fixture block was not placed')
        time.sleep(.2)
    block_args = ['debug', 'blocks', *map(str, position), *map(str, position), *selection]
    def wait_block(expected, destination):
        deadline = time.monotonic() + 25
        while True:
            sample = run_json(block_args, env)
            if sample.get('notLoaded') == 0 and sample.get('volume') == 1 and sample.get('palette') == [expected]:
                (out/destination).write_text(json.dumps(sample, indent=2)+'\n')
                return
            if world.poll() is not None or client.poll() is not None or time.monotonic() >= deadline:
                raise ValueError(f'Minosoft did not observe block {expected}: {sample}')
            time.sleep(.2)
    wait_block('gecko_reference:clock_block[facing=north]', 'minosoft-block-present.json')
    request = json.dumps(dict(zip(('x', 'y', 'z'), position)))
    def wait_renderer(present, destination, expected_facing=None):
        deadline = time.monotonic() + 20
        while True:
            observation = run_json(['debug', 'request', 'world.block-entity.sample', request, *selection], env)
            renderers = observation.get('visibleRenderers', [])
            ready = (observation.get('entityType') == 'FabricGeckoBlockEntity' and len(renderers) == 1
                     and renderers[0].get('type') == 'GeckoLibBlockEntityRenderer' and renderers[0].get('currentEntity') is True
                     and renderers[0].get('model') == 'gecko_reference:geo/fixture-explicit.geo.json'
                     and type(renderers[0].get('drawCalls')) is int and renderers[0]['drawCalls'] > 0
                     and type(renderers[0].get('localPositionDrawCalls')) is int and renderers[0]['localPositionDrawCalls'] > 0
                     and (expected_facing is None or renderers[0].get('facing') == expected_facing)) if present else (
                     observation.get('entityType') is None and renderers == [])
            if ready:
                (out/destination).write_text(json.dumps(observation, indent=2)+'\n')
                return
            if world.poll() is not None or client.poll() is not None or time.monotonic() >= deadline:
                raise ValueError(f'Minosoft block renderer did not reach expected state: {observation}')
            time.sleep(.2)
    def capture_frame(name):
        preparation = run_json(['debug', 'request', 'visual.prepare-reference', '{"hideArm":true}', *selection], env)
        if preparation.get('overlaysCleared') is not True or preparation.get('hudEnabled') is not False:
            raise ValueError('Minosoft visual reference preparation failed')
        (out/f'minosoft-block-{name}-preparation.json').write_text(json.dumps(preparation, indent=2)+'\n')
        target = out/f'minosoft-block-{name}.png'
        metadata = run_json(['debug', 'visual', 'capture', str(target), '--scene', *selection], env)
        if metadata.get('sha256') != sha256(target) or metadata.get('verifiedSha256') != metadata.get('sha256'):
            raise ValueError('Minosoft block frame hash differs')
        (out/f'minosoft-block-{name}-capture.json').write_text(json.dumps(metadata, indent=2)+'\n')
        return metadata
    wait_renderer(True, 'minosoft-block-renderer-present.json')
    capture_frame('present')
    metadata = json.loads((out/'minosoft-block-present-capture.json').read_text())
    block_entries = [entry for entry in metadata.get('scene', {}).get('blockEntities', [])
                     if entry.get('position') == dict(zip(('x', 'y', 'z'), position))]
    if len(block_entries) != 1 or len(block_entries[0].get('controllers', [])) != 1:
        raise ValueError('Missing placed-block controller in capture frame')
    target_phase = block_entries[0]['controllers'][0].get('elapsedSeconds')
    if type(target_phase) not in (int, float) or not math.isfinite(target_phase) or target_phase < 0:
        raise ValueError('Invalid placed-block capture phase')
    wait_block('gecko_reference:clock_block[facing=north]', 'minosoft-block-present.json')
    wait_renderer(True, 'minosoft-block-renderer-present.json')
    marker = out/'release-block-present'
    pending = out/'release-block-present.tmp'
    pending.write_text(json.dumps({'imageSha256': sha256(out/'minosoft-block-present.png'),
        'stateSha256': sha256(out/'minosoft-block-present.json'), 'rendererSha256': sha256(out/'minosoft-block-renderer-present.json'),
        'metadataSha256': sha256(out/'minosoft-block-present-capture.json'), 'targetPhaseSeconds': target_phase % 2}), encoding='utf-8')
    os.replace(pending, marker)
    while 'GECKO_PLACED_BLOCK_SERVER_REMOVE' not in (out/'client.log').read_text(errors='replace'):
        if world.poll() is not None or client.poll() is not None or time.monotonic() >= deadline:
            raise ValueError('Fixture block was not removed')
        time.sleep(.2)
    wait_block('minecraft:air', 'minosoft-block-removed.json')
    wait_renderer(False, 'minosoft-block-renderer-removed.json')
    capture_frame('removed')
    wait_block('minecraft:air', 'minosoft-block-removed.json')
    wait_renderer(False, 'minosoft-block-renderer-removed.json')
    (out/'release-block-removed').write_text(json.dumps({'imageSha256': sha256(out/'minosoft-block-removed.png'),
        'stateSha256': sha256(out/'minosoft-block-removed.json'), 'rendererSha256': sha256(out/'minosoft-block-renderer-removed.json'),
        'metadataSha256': sha256(out/'minosoft-block-removed-capture.json')}), encoding='utf-8')
    # The fixture next places an elevated block and changes its actual state
    # through all six facings, holding each until both clients capture it.
    position = [position[0], position[1] + 1, position[2]]
    block_args = ['debug', 'blocks', *map(str, position), *map(str, position), *selection]
    request = json.dumps(dict(zip(('x', 'y', 'z'), position)))
    for facing in ('north', 'east', 'south', 'west', 'up', 'down'):
        deadline = time.monotonic() + 60
        marker_text = f'GECKO_REFERENCE_VISUAL_FACING_SET facing={facing}'
        while marker_text not in (out/'client.log').read_text(errors='replace'):
            if world.poll() is not None or client.poll() is not None or time.monotonic() >= deadline:
                raise ValueError(f'Fixture visual facing was not set: {facing}')
            time.sleep(.2)
        state_name = f'minosoft-facing-{facing}.json'
        renderer_name = f'minosoft-facing-renderer-{facing}.json'
        wait_block(f'gecko_reference:clock_block[facing={facing}]', state_name)
        wait_renderer(True, renderer_name, facing)
        metadata = capture_frame(f'view-{facing}')
        entries = [entry for entry in metadata.get('scene', {}).get('blockEntities', [])
                   if entry.get('position') == dict(zip(('x', 'y', 'z'), position)) and entry.get('facing') == facing]
        if len(entries) != 1 or len(entries[0].get('controllers', [])) != 1:
            raise ValueError(f'Missing renderer facing in capture: {facing}')
        target = entries[0]['controllers'][0].get('elapsedSeconds')
        if type(target) not in (int, float) or not math.isfinite(target) or target < 0:
            raise ValueError(f'Invalid animation phase for facing: {facing}')
        wait_block(f'gecko_reference:clock_block[facing={facing}]', state_name)
        wait_renderer(True, renderer_name, facing)
        marker = out/f'release-facing-{facing}'
        pending = out/f'release-facing-{facing}.tmp'
        pending.write_text(json.dumps({'imageSha256': sha256(out/f'minosoft-block-view-{facing}.png'),
            'metadataSha256': sha256(out/f'minosoft-block-view-{facing}-capture.json'),
            'stateSha256': sha256(out/state_name), 'rendererSha256': sha256(out/renderer_name),
            'targetPhaseSeconds': target % 2}), encoding='utf-8')
        os.replace(pending, marker)
    deadline = time.monotonic() + 60
    while 'GECKO_REFERENCE_VISUAL_FACING_FINISH count=6' not in (out/'client.log').read_text(errors='replace'):
        if world.poll() is not None or client.poll() is not None or time.monotonic() >= deadline:
            raise ValueError('Fixture visual facing sequence did not finish')
        time.sleep(.2)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--gecko-jar', type=Path, required=True)
    parser.add_argument('--gradle-java-home', type=Path, required=True)
    parser.add_argument('--client-java', type=Path, required=True, help='Java 17/18 for Minecraft')
    parser.add_argument('--profiles-template', type=Path, required=True, help='existing standalone-content profile directory')
    parser.add_argument('--fabric-pack', type=Path, required=True, help='prepared isolated Minosoft Fabric pack view')
    parser.add_argument('--assets-dir', type=Path, required=True, help='local Minosoft asset cache')
    parser.add_argument('--output', type=Path, required=True, help='new evidence directory')
    parser.add_argument('--hold-ticks', type=int, default=1800, help='fixture lifetime in game ticks, 600–3000')
    parser.add_argument('--weather', choices=('clear', 'thunder'), default='clear', help='settled weather for the disposable world')
    parser.add_argument('--entity-yaw', type=int, choices=(0,90,180,270), default=180, help='fixture entity cardinal yaw')
    parser.add_argument('--blocks-only', action='store_true', help='capture the live block synchronization lifecycle without the entity visual phase search')
    args = parser.parse_args()
    if not 600 <= args.hold_ticks <= 3000:
        raise ValueError('Live fixture hold must be 600–3000 ticks')
    out = args.output.absolute()
    if out.exists() or not out.parent.is_dir():
        raise ValueError('Output must be a new directory with an existing parent')
    for path in (args.gecko_jar, args.gradle_java_home, args.client_java, args.profiles_template, args.fabric_pack, args.assets_dir):
        path.resolve(strict=True)
    env = {**os.environ, 'JAVA_HOME': str(args.gradle_java_home.resolve()),
           'MINOSOFT_JAVA_HOME': str(args.gradle_java_home.resolve()), 'PYTHONDONTWRITEBYTECODE': '1'}
    input_hashes = {name: sha256(ROOT/name) for name in INPUTS}
    status = run_json(['status'], env)
    if status.get('clientPid') is not None or status.get('parentPid') is not None or status.get('externalClientPids'):
        raise ValueError('Another Minosoft client is active; live fixture capture requires an isolated client')
    subprocess.run([str(ROOT/'gradlew'), '--no-watch-fs', ':integrationTestClasses'], cwd=ROOT, env=env,
                   stdout=subprocess.DEVNULL, stderr=subprocess.STDOUT, timeout=300, check=True)
    with tempfile.TemporaryDirectory(prefix='minosoft-gecko-live-') as temporary:
        temporary = Path(temporary)
        profiles = temporary/'profiles'
        shutil.copytree(args.profiles_template, profiles)
        home = temporary/'home'; home.mkdir()
        pack = temporary/'fixture-pack'
        for source, destination in [
            ('fixture.geo.json', 'assets/gecko_reference/geo/fixture-explicit.geo.json'),
            ('fixture.animation.json', 'assets/gecko_reference/animations/fixture-explicit.animation.json'),
            ('textures/texture-01.png', 'assets/gecko_reference/textures/entity/fixture.png'),
            ('textures/texture-01.png', 'assets/gecko_reference/textures/__content/geometry.unknown.png'),
        ]:
            target = pack/destination; target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(FIXTURE/source, target)
            source_name = str((FIXTURE/source).relative_to(ROOT))
            if sha256(target) != input_hashes[source_name]:
                raise ValueError('Fixture asset changed while preparing the client')
        (pack/'pack.mcmeta').write_text(json.dumps({'pack': {'pack_format': 22, 'description': 'Disposable Gecko fixture'}}))
        profile = profiles/'minosoft/resources/Default.json'
        settings = json.loads(profile.read_text())
        if not settings.get('assets', {}).get('disable_index_assets') or not settings['assets'].get('disable_jar_assets'):
            raise ValueError('Profile template must use standalone local content')
        settings['assets']['resource_packs'].append({'type': 'DIRECTORY', 'path': str(pack)})
        profile.write_text(json.dumps(settings, indent=2)+'\n')
        block_profile = profiles/'minosoft/block/Default.json'
        block_settings = json.loads(block_profile.read_text())
        block_settings['view_distance'] = 10
        block_profile.write_text(json.dumps(block_settings, indent=2)+'\n')
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as reservation:
            reservation.bind(('127.0.0.1', 0)); port = reservation.getsockname()[1]
        trajectory = 'gecko-live-' + uuid.uuid4().hex[:12]
        client_args = ['--no-eros', '--connect', '--address=127.0.0.1:'+str(port), '--protocol-version=1.20.4',
                       '--mod-trajectory='+trajectory, '--hot-reload-generation=1', '--fabric-pack='+str(args.fabric_pack.resolve()),
                       '--home='+str(home), '--profiles='+str(profiles), '--assets='+str(args.assets_dir.resolve())]
        args_file = temporary/'args.json'; args_file.write_text(json.dumps(client_args))
        world_args = ['python3', str(ROOT/'acceptance/geckolib-reference-client/world_capture.py'),
                      '--gecko-jar', str(args.gecko_jar.resolve()), '--gradle-java-home', str(args.gradle_java_home.resolve()),
                      '--client-java', str(args.client_java.resolve()), '--output', str(out), '--loopback-port', str(port),
                      '--verify-loopback', '--offline-loopback', '--align-reference-camera',
                      '--render-distance', '10',
                      '--fixed-time', '6000',
                      '--fixed-weather', args.weather, '--spawn-tick', '240' if args.weather == 'thunder' else '60', '--entity-yaw', str(args.entity_yaw),
                      '--hold-ticks', str(args.hold_ticks), '--post-removal-ticks', '200', '--placed-block', '--block-hold-ticks', '240', '--block-barrier']
        world = client = None
        with (temporary/'world-run.log').open('w') as world_log, (temporary/'client-run.log').open('w') as client_log:
            try:
                world = subprocess.Popen(world_args, cwd=ROOT, env=env, stdout=world_log, stderr=subprocess.STDOUT)
                deadline = time.monotonic() + 180
                marker = f'GECKO_WORLD_LOOPBACK_READY port={port} online=false'
                while not (out/'client.log').exists() or marker not in (out/'client.log').read_text(errors='replace'):
                    if world.poll() is not None or time.monotonic() >= deadline:
                        raise ValueError('Minecraft fixture did not become ready; see fixture client.log')
                    time.sleep(.2)
                definitions = out/'minecraft-world-entity-types.json'
                command = [str(ROOT/'gradlew'), '--no-watch-fs', ':geckoLiveAcceptanceClient',
                           '-PgeckoLiveDefinitions='+str(definitions), '-PgeckoLiveArgs='+str(args_file), '-PgeckoLiveGeckoJar='+str(args.gecko_jar.resolve()),
                           '-PgeckoLiveCommandArguments='+str(out/'minecraft-command-arguments.json')]
                client = subprocess.Popen(command, cwd=ROOT, env={**env, 'MINOSOFT_DEBUG': 'true'}, stdout=client_log, stderr=subprocess.STDOUT)
                selection = ['--role', 'client', '--trajectory', trajectory]
                if args.blocks_only:
                    observe_blocks(out, world, client, selection, env)
                    if world.wait(timeout=180) != 0:
                        raise ValueError('Minecraft fixture capture failed; see fixture client.log')
                    try: client.wait(timeout=20)
                    except subprocess.TimeoutExpired: stop(client)
                    if input_hashes != {name: sha256(ROOT/name) for name in INPUTS}:
                        raise ValueError('Live client inputs changed during capture')
                    client_log.flush()
                    shutil.copyfile(temporary/'client-run.log', out/'live-minosoft-runner.log')
                    game = json.loads((out/'manifest.json').read_text())
                    result = live_client_evidence.validate_live_block_evidence(out, game, (out/'client.log').read_text(errors='replace'))
                    result.update({'status': 'observed', 'sourceSha256': input_hashes, 'manifestSha256': sha256(out/'manifest.json')})
                    (out/'live-block-result.json').write_text(json.dumps(result, indent=2)+'\n')
                    live_client_evidence.verify_block_report(out)
                    phase = result['animationComparison']['phaseDifferenceSeconds']
                    overlap = result['visualComparison']['intersectionOverUnion']
                    facing_cards = ''.join('<h3>' + view['facing'].title() + '</h3><p>Phase difference %.4f s; diagnostic mask overlap %.3f; local-position draws %d, fallbacks %d.</p>' %
                        (view['phaseDifferenceSeconds'], view['visualComparison']['intersectionOverUnion'], view['localPositionDrawCalls'], view['localPositionFallbackCalls']) +
                        '<main><figure><img src="minecraft-facing-view-' + view['facing'] + '.png" alt="Minecraft ' + view['facing'] + '"><figcaption>Minecraft</figcaption></figure>' +
                        '<figure><img src="minosoft-block-view-' + view['facing'] + '.png" alt="Minosoft ' + view['facing'] + '"><figcaption>Minosoft</figcaption></figure></main>'
                        for view in result['visualFacingLadder']['views'])
                    (out/'live-block-review.html').write_text('<!doctype html><meta charset="utf-8"><title>Live Gecko block synchronization</title><style>main{display:flex;gap:1em}figure{flex:1}img{width:100%}</style><h1>Live Gecko block synchronization</h1>'
                        f'<p>Phase difference: {phase:.4f} seconds. Diagnostic color-mask intersection over union: {overlap:.3f}. Frames are captured asynchronously and this is not exact pixel parity.</p>'
                        '<p><a href="live-block-result.json">Observed block lifecycle and comparison</a> · <a href="minosoft-block-renderer-present.json">Renderer</a> · <a href="minosoft-block-present.json">Placed state</a> · <a href="minosoft-block-removed.json">Removed state</a> · <a href="index.html">Minecraft reference captures</a></p>'
                        '<main><figure><img src="minecraft-world-block.png" alt="Minecraft block"><figcaption>Minecraft block present</figcaption></figure><figure><img src="minosoft-block-present.png" alt="Minosoft block"><figcaption>Minosoft block present</figcaption></figure></main><figure><img src="minosoft-block-removed.png" style="max-width:720px" alt="Minosoft after block removal"><figcaption>Minosoft block removed</figcaption></figure><h2>Elevated facing ladder</h2>' + facing_cards)
                    print(json.dumps({'status': 'observed', 'review': str(out/'live-block-review.html')}, indent=2))
                    return
                deadline = time.monotonic() + 90
                entity = player = None
                while time.monotonic() < deadline:
                    if client.poll() is not None or world.poll() is not None:
                        raise ValueError('Client or fixture exited before the entity was tracked')
                    try:
                        state = run_json(['debug', 'state', 'client.entities', *selection], env)
                        candidates = [e for e in state.get('entities', []) if e.get('type') == 'gecko_reference:fixture']
                        if state.get('sessionState') == 'playing' and len(candidates) == 1:
                            entity = candidates[0]
                            player = run_json(['debug', 'state', 'client.player', *selection], env)['player']
                            break
                    except (ValueError, subprocess.TimeoutExpired, json.JSONDecodeError):
                        pass
                    time.sleep(.5)
                if entity is None or player is None:
                    raise ValueError('Minosoft did not track the fixture before the deadline')
                # The server teleports this disposable client to the reference
                # camera; wait for the actual network correction to arrive.
                deadline = time.monotonic() + 30
                camera_path = out/'minecraft-world-camera.json'
                while not camera_path.is_file():
                    if client.poll() is not None or world.poll() is not None or time.monotonic() >= deadline:
                        raise ValueError('Reference camera alignment did not complete')
                    time.sleep(.2)
                reference_pose = json.loads(camera_path.read_text())
                while True:
                    player_state = run_json(['debug', 'state', 'client.player', *selection], env)
                    player = player_state.get('player')
                    if (player_state.get('sessionState') == 'playing' and isinstance(player, dict)
                        and all(type(player.get(key)) in (int, float) and abs(player[key] - reference_pose[key]) <= .02
                                for key in ('x', 'y', 'z', 'yaw', 'pitch'))):
                        break
                    if client.poll() is not None or world.poll() is not None or time.monotonic() >= deadline:
                        raise ValueError('Minosoft did not receive the reference camera pose')
                    time.sleep(.2)
                run_json(['debug', 'request', 'visual.prepare-reference', '{}', *selection], env)
                deadline = time.monotonic() + 15
                while True:
                    state = run_json(['debug', 'state', 'client.entities', *selection], env)
                    entries = [e for e in state.get('entities', []) if e.get('id') == entity['id']]
                    if len(entries) == 1 and entries[0].get('visibility') == 'visible' and entries[0].get('contentControllers'):
                        break
                    if time.monotonic() >= deadline:
                        raise ValueError('Fixture did not become visible with an active content controller')
                    time.sleep(.2)
                # Search the looping animation for a visible sample close to
                # the reference controller phase; fail if the bound is exhausted.
                target_phase = live_client_evidence.reference_phase(reference_pose)
                visible_candidates = phase_candidates = 0
                minimum_phase_difference = float('inf')
                search_samples = []
                candidates_dir = out / 'phase-candidates'
                candidates_dir.mkdir()
                for attempt in range(32):
                    candidate = candidates_dir / f'{attempt:02}.png'
                    metadata = candidates_dir / f'{attempt:02}.json'
                    preparation = run_json(['debug', 'request', 'visual.prepare-reference', '{"hideArm":true}', *selection], env)
                    if (preparation.get('overlaysCleared') is not True or preparation.get('hudEnabled') is not False
                        or preparation.get('armSuppressed') is not True):
                        raise ValueError('Minosoft phase-search visual preparation failed')
                    (candidates_dir / f'{attempt:02}-preparation.json').write_text(json.dumps(preparation, indent=2)+'\n')
                    first = run_json(['debug', 'visual', 'capture', str(candidate), '--scene', *selection], env)
                    if first.get('sha256') != first.get('verifiedSha256') or first.get('sha256') != sha256(candidate):
                        raise ValueError('Phase-search screenshot hash differs from its metadata')
                    metadata.write_text(json.dumps(first, indent=2)+'\n')
                    controller = live_client_evidence.capture_controller(first, entity)
                    difference = live_client_evidence.phase_difference(target_phase, controller['elapsedSeconds'])
                    counts = live_client_evidence.diagnostic_counts(candidate)
                    visible = max(counts.values()) >= 100
                    phase_matches = difference <= live_client_evidence.PHASE_TOLERANCE_SECONDS
                    visible_candidates += int(visible)
                    phase_candidates += int(phase_matches)
                    minimum_phase_difference = min(minimum_phase_difference, difference)
                    search_samples.append({'attempt': attempt, 'frame': first['frame'], 'phaseDifference': difference,
                                           'visible': visible, 'phaseMatches': phase_matches, 'diagnosticCounts': counts,
                                           'imageSha256': sha256(candidate), 'metadataSha256': sha256(metadata)})
                    if phase_matches and visible:
                        shutil.copyfile(candidate, out/'minosoft-live.png')
                        first['output'] = str(out/'minosoft-live.png')
                        (out/'minosoft-capture.json').write_text(json.dumps(first, indent=2)+'\n')
                        (out/'phase-search.json').write_text(json.dumps({'selectedAttempt': attempt, 'samples': search_samples}, indent=2)+'\n')
                        break
                    time.sleep(phase_search_pause(attempt))
                else:
                    (out/'phase-search.json').write_text(json.dumps({'selectedAttempt': None, 'samples': search_samples}, indent=2)+'\n')
                    live_client_evidence.verify_phase_candidates(out, {'samples': search_samples}, reference_pose, entity)
                    live_client_evidence.write_phase_search_review(out, {'selectedAttempt': None, 'samples': search_samples})
                    raise ValueError(f'No visible fixture frame matched the reference animation phase in 32 attempts; visible={visible_candidates}, phaseMatches={phase_candidates}, minimumPhaseDifference={minimum_phase_difference:.4f}')
                # Ask the reference client to capture a later render at the
                # retained Minosoft phase. The marker is atomic so the render
                # thread never observes a partially written JSON document.
                entity_phase = live_client_evidence.capture_controller(first, entity)['elapsedSeconds'] % 2
                marker = {'targetPhaseSeconds': entity_phase, 'imageSha256': sha256(out/'minosoft-live.png'),
                          'metadataSha256': sha256(out/'minosoft-capture.json')}
                temporary_marker = out/'entity-phase-target.tmp'
                temporary_marker.write_text(json.dumps(marker)+'\n', encoding='utf-8')
                temporary_marker.replace(out/'entity-phase-target.json')
                deadline = time.monotonic() + 15
                while not (out/'minecraft-entity-phase-camera.json').is_file():
                    if client.poll() is not None or world.poll() is not None or time.monotonic() >= deadline:
                        raise ValueError('Minecraft did not capture the requested entity animation phase')
                    time.sleep(.05)
                time.sleep(1)
                second = run_json(['debug', 'visual', 'capture', str(out/'minosoft-live-second.png'), '--scene', *selection], env)
                (out/'minosoft-capture-second.json').write_text(json.dumps(second, indent=2)+'\n')
                (out/'minosoft-entities.json').write_text(json.dumps(run_json(['debug', 'state', 'client.entities', *selection], env), indent=2)+'\n')
                (out/'minosoft-player.json').write_text(json.dumps(run_json(['debug', 'state', 'client.player', *selection], env), indent=2)+'\n')
                # Observe server removal first, then wait until Minosoft has
                # processed it while the disposable world is still running.
                expected_removal = f"GECKO_WORLD_SERVER_REMOVE id={entity['id']} uuid={entity['uuid']}"
                deadline = time.monotonic() + 200
                with (out/'client.log').open(errors='replace') as fixture_log:
                    tail = ''
                    while True:
                        chunk = fixture_log.read(1 << 20)
                        if chunk:
                            text = tail + chunk
                            if expected_removal in text:
                                break
                            tail = text[-4096:]
                        elif world.poll() is not None or client.poll() is not None or time.monotonic() >= deadline:
                            raise ValueError('Fixture or client exited before server removal')
                        else:
                            time.sleep(.2)
                deadline = time.monotonic() + 8
                while True:
                    removed_state = run_json(['debug', 'state', 'client.entities', *selection], env)
                    if removed_state.get('sessionState') == 'playing' and not any(
                        e.get('id') == entity['id'] or e.get('uuid') == entity['uuid']
                        for e in removed_state.get('entities', [])
                    ):
                        break
                    if time.monotonic() >= deadline:
                        raise ValueError('Minosoft did not remove the tracked fixture')
                    time.sleep(.15)
                (out/'minosoft-entities-removed.json').write_text(json.dumps(removed_state, indent=2)+'\n')
                removed_player = run_json(['debug', 'state', 'client.player', *selection], env)
                (out/'minosoft-player-removed.json').write_text(json.dumps(removed_player, indent=2)+'\n')
                removed_capture = run_json(['debug', 'visual', 'capture', str(out/'minosoft-removed.png'), *selection], env)
                (out/'minosoft-capture-removed.json').write_text(json.dumps(removed_capture, indent=2)+'\n')
                observe_blocks(out, world, client, selection, env)
                if world.wait(timeout=180) != 0:
                    raise ValueError('Minecraft fixture capture failed; see fixture client.log')
                try:
                    client.wait(timeout=20)
                except subprocess.TimeoutExpired:
                    stop(client)
                if input_hashes != {name: sha256(ROOT/name) for name in INPUTS}:
                    raise ValueError('Live client inputs changed during capture')
                client_log.flush()
                shutil.copyfile(temporary/'client-run.log', out/'live-minosoft-runner.log')
                (out/'minosoft-live-inputs.json').write_text(json.dumps({'sourceSha256': input_hashes}, indent=2)+'\n')
                result = live_client_evidence.verify(out)
                if result.get('blockEvidence') is None:
                    raise ValueError('Live block evidence was not verified')
                live_client_evidence.write_review(out, result)
                print(json.dumps({'status': 'observed', 'review': str(out/'minosoft-live-review.html'), 'trajectory': trajectory}, indent=2))
            finally:
                stop(client)
                stop(world)
                world_log.flush(); client_log.flush()
                if out.exists():
                    shutil.copyfile(temporary/'world-run.log', out/'live-world-runner.log')
                    shutil.copyfile(temporary/'client-run.log', out/'live-minosoft-runner.log')


if __name__ == '__main__':
    main()
