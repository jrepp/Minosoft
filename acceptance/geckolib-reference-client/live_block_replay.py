#!/usr/bin/env python3
# Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
"""Reproduce the diagnostic live-block shader replay from a saved two-client run."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

import capture
import live_client_evidence as live
import live_block_normal_review as review

ROOT = capture.ROOT
PAIR_JUNIT = 'TEST-de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.xml'
GPU_JUNIT = 'TEST-de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoBlockLightReferenceTest.xml'


def ensure_block_result(root):
    """Recover a block result only from a fully revalidated combined run."""
    target = root / 'live-block-result.json'
    if not target.exists():
        combined = live.verify(root)
        block = combined.get('blockEvidence')
        if not isinstance(block, dict):
            raise ValueError('Combined run has no verified block evidence')
        inputs = json.loads((root / 'minosoft-live-inputs.json').read_text())
        result = {**block, 'status': 'observed', 'sourceSha256': inputs['sourceSha256'],
                  'manifestSha256': capture.digest(root / 'manifest.json')}
        # Never overwrite pre-existing evidence, including a concurrent writer.
        with target.open('x') as output:
            try:
                json.dump(result, output, indent=2)
                output.write('\n')
            except Exception:
                target.unlink(missing_ok=True)
                raise
        try:
            live.verify_block_report(root)
        except Exception:
            target.unlink(missing_ok=True)
            raise
    else:
        live.verify_block_report(root)
    return target


def run(root, output):
    root = root.resolve(strict=True)
    output = output.resolve()
    if output.exists():
        raise ValueError('Output directory already exists')
    block_result = ensure_block_result(root)
    output.mkdir(parents=True)
    pairs = output / 'pairs.json'
    gpu = output / 'gpu.json'
    # Inject the optional property without changing build.gradle.kts, which is
    # part of the saved live capture's source fingerprint.
    init = '''gradle.projectsEvaluated {
    rootProject.tasks.named("geckoBlockLightReferenceTest") {
        systemProperty("gecko.liveBlockResult", System.getenv("GECKO_REPLAY_BLOCK_RESULT"))
    }
}
'''
    with tempfile.TemporaryDirectory(prefix='gecko-block-replay-') as temporary:
        init_file = Path(temporary) / 'replay.init.gradle'
        init_file.write_text(init)
        env = {**os.environ, 'GECKO_REPLAY_BLOCK_RESULT': str(block_result)}
        subprocess.run([str(ROOT / 'gradlew'), '--no-watch-fs', '--init-script', str(init_file),
                        ':geckoPlacedWorldVertexTest', ':geckoBlockLightReferenceTest',
                        '-PgeckoWorldTrace=' + str(root / 'manifest.json'),
                        '-PgeckoPlacedVertexOutput=' + str(pairs),
                        '-PgeckoBlockLightOutput=' + str(gpu)], cwd=ROOT, env=env, check=True)
    pair_junit = output / 'pairs-junit.xml'
    gpu_junit = output / 'gpu-junit.xml'
    shutil.copyfile(ROOT / 'build/test-results/geckoPlacedWorldVertexTest' / PAIR_JUNIT, pair_junit)
    shutil.copyfile(ROOT / 'build/test-results/geckoBlockLightReferenceTest' / GPU_JUNIT, gpu_junit)
    result = review.evaluate(root, pairs, pair_junit, gpu, gpu_junit)
    report = output / 'report'
    report.mkdir()
    (report / 'manifest.json').write_text(json.dumps(result, indent=2) + '\n')
    (report / 'index.html').write_text(review.page(result))
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--live', type=Path, required=True, help='Saved full or block-only live capture')
    parser.add_argument('--output', type=Path, required=True, help='New output directory')
    args = parser.parse_args()
    result = run(args.live, args.output)
    print(json.dumps({'report': str(args.output / 'report/index.html'),
                      'comparison': {k: v for k, v in result['comparison'].items() if k != 'faces'},
                      'gpuReplay': result['gpuReplay']}, indent=2))


if __name__ == '__main__':
    main()
