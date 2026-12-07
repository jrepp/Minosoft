#!/usr/bin/env python3
"""Capture and audit reference and native scale-ladder cube matrices."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

import scale_cube_stage_audit as audit

REFERENCES = ('geckoReferenceJar', 'geckoMinecraftJar', 'geckoDfuJar', 'geckoCommonsJar', 'geckoAuthlibJar',
              'geckoJomlJar', 'geckoGuavaJar', 'geckoFastutilJar', 'geckoLoggingJar')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in REFERENCES: parser.add_argument('--' + name, type=Path, required=True)
    parser.add_argument('--java-home', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args(); output = args.output.resolve(); output.mkdir(exist_ok=False)
    env = dict(os.environ); env['JAVA_HOME'] = str(args.java_home.resolve(strict=True))
    command = [str(audit.ROOT / 'gradlew'), '--no-watch-fs', ':geckoScaleLadderReferenceCaptureTest',
               '-PgeckoScaleReferenceOutput=' + str(output / 'reference.json'), '-PgeckoResultsDir=' + str(output / 'junit'),
               '-PgeckoScaleCubeAuditOutput=' + str(output / 'cube-stages.json')]
    command += ['-P' + name + '=' + str(getattr(args, name).resolve(strict=True)) for name in REFERENCES]
    subprocess.run(command, cwd=audit.ROOT, env=env, check=True)
    result_file = output / 'junit/geckoScaleLadderReferenceCaptureTest/TEST-de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.xml'
    result = ET.parse(result_file).getroot()
    if int(result.get('tests', '0')) != 1 or any(int(result.get(k, '0')) for k in ('failures', 'errors', 'skipped')):
        raise ValueError('Reference capture was not executed successfully')
    report = audit.audit(output / 'cube-stages.json', output / 'reference.json')
    if not report['native'] or not report['native']['sequentialBoneControl'] or not report['native']['sequentialCubeControl'] or not report['native']['scaleComparison']:
        raise ValueError('Model-derived controls and sampled scale values were not captured')
    with (output / 'audit.json').open('x') as target: json.dump(report, target, indent=2); target.write('\n')
    print(json.dumps(report, indent=2))


if __name__ == '__main__': main()
