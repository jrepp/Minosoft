#!/usr/bin/env python3
"""Validate a rainy Minecraft capture and compare Minosoft's fog-color model."""
import argparse
import json
import os
from pathlib import Path
import subprocess

import capture
import network_probe
import world_capture


def validate_reference(root):
    root = Path(root).resolve(strict=True)
    manifest_path = root / 'manifest.json'
    manifest = json.loads(manifest_path.read_text())
    log = (root / 'client.log').read_text(errors='replace')
    settings = manifest.get('loopbackConfiguration', {})
    if (manifest.get('status') != 'exploratory' or manifest.get('geckoSha512') != capture.GECKO_SHA512
        or settings.get('fixedTime') != 6000 or settings.get('fixedWeather') != 'rain' or settings.get('renderDistance') != 10):
        raise ValueError('Expected the pinned rainy noon reference')
    inputs = capture.INPUTS + [Path(world_capture.__file__).resolve(), Path(network_probe.__file__).resolve()]
    if manifest.get('inputsSha256') != {str(path.relative_to(capture.ROOT)): capture.digest(path) for path in inputs}:
        raise ValueError('Reference source inputs are stale or differ')
    observation = world_capture.parse_fog_observation(log)
    if (manifest.get('lifecycle') != world_capture.validate_log(log)
        or manifest.get('frameRecords') != world_capture.validate_world_frames(log, manifest['lifecycle'])
        or manifest.get('fogObservation') != observation
        or manifest.get('fogUniform') != world_capture.parse_fog_uniform(log, observation)
        or manifest.get('fogColor') != world_capture.parse_fog_color(log)
        or manifest.get('worldEnvironment') != world_capture.parse_world_environment(log, 6000, 'rain')
        or manifest.get('worldBiome') != world_capture.parse_world_biome(log)
        or manifest.get('fogInputs') != world_capture.parse_fog_inputs(log)
        or manifest.get('drawMatrices') != world_capture.parse_draw_matrices(log)):
        raise ValueError('Reference fog or lifecycle evidence differs from the log')
    if observation['submersion'] != 'NONE' or observation['blindness'] or observation['darkness'] or not observation['rain']:
        raise ValueError('Reference is not a rainy ordinary-air sample')
    return manifest_path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--reference', type=Path, required=True, help='retained rainy Minecraft world capture directory')
    parser.add_argument('--gradle-java-home', type=Path, required=True)
    args = parser.parse_args()
    manifest = validate_reference(args.reference)
    subprocess.run([str(capture.ROOT / 'gradlew'), '--no-watch-fs', ':geckoFogColorReferenceTest',
                    '-PgeckoFogReferenceManifest=' + str(manifest)], cwd=capture.ROOT,
                   env={**os.environ, 'JAVA_HOME': str(args.gradle_java_home.resolve(strict=True))}, check=True)


if __name__ == '__main__':
    main()
