#!/usr/bin/env python3
"""Compare every pinned Naturalist entity geometry against GeckoLib's baked renderer.

This is a bounded CPU geometry corpus, not a framebuffer or animation test.
All Gradle reference properties must be supplied after ``--``.
"""
import argparse
import hashlib
import html
import json
import runpy
from pathlib import Path
import subprocess
import sys
import zipfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
NATURALIST_SHA512 = "de03e454b3f06769c62a981f800952bc2e13d9879532238f657de4b175ff19b46b3b8729ec9be1dd7551dbc8780740ebd089e771b67a030c6f5987c353ca7f9a"
EXPECTED_CASES = {f"{name}()" for name in (
    "candidateRenderedCubePositions", "candidateRenderedCubeUvs", "candidateRenderedCubeNormals", "candidateRenderedCubeWinding",
    "candidateHierarchyNeutralPositions", "candidateHierarchyNeutralUvs", "candidateHierarchyNeutralNormals", "candidateHierarchyNeutralOrder",
    "candidateBakedPositions", "candidateFacingPositions", "candidateFacingUvs",
)}


def render_index(rows, sources_stable):
    lines = []
    for row in rows:
        name = html.escape(row["name"], quote=True)
        status = html.escape(row["status"], quote=True)
        tests = str(row.get("tests", 0))
        junit = f'<a href="{name}/junit.xml">Test results</a> · ' if row["status"] == "passed" else ""
        lines.append(f'<tr><th scope="row">{name}</th><td>{status}</td><td>{tests}</td><td><a href="{name}/fixture.geo.json">Geometry</a> · {junit}<a href="{name}/gradle.log">Log</a></td></tr>')
    passed = sum(row["status"] == "passed" for row in rows)
    return f'''<!doctype html><html lang="en"><meta charset="utf-8"><title>Naturalist geometry corpus</title>
<style>body{{font:16px system-ui;max-width:70rem;margin:2rem auto;padding:0 1rem;background:#151c24;color:#e8edf4}}a{{color:#8cc8ff}}table{{border-collapse:collapse;width:100%}}th,td{{text-align:left;padding:.55rem;border-bottom:1px solid #405060}}th[scope=row]{{font-weight:500}}</style>
<h1>Naturalist geometry corpus</h1><p>{passed} of {len(rows)} entity models passed; selected sources were {'stable' if sources_stable else 'changed'} during the run.</p>
<p>CPU baked, facing and neutral-hierarchy geometry comparisons against pinned GeckoLib 4.4.4. These results do not assess animation, textures, Minecraft framebuffer pixels or artistic approval.</p>
<p><a href="report.json">Evidence manifest</a></p><table><thead><tr><th>Model</th><th>Result</th><th>Checks</th><th>Evidence</th></tr></thead><tbody>{''.join(lines)}</tbody></table></html>'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--naturalist-jar", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("gradle_properties", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    properties = args.gradle_properties
    if properties[:1] == ["--"]:
        properties = properties[1:]
    if not properties or any(not item.startswith("-Pgecko") or "=" not in item for item in properties):
        parser.error("supply pinned GeckoLib and Minecraft -Pgecko... properties after --")
    jar = args.naturalist_jar.resolve(strict=True)
    if not jar.is_file() or jar.stat().st_size > 256 * 1024 * 1024:
        raise ValueError("Invalid Naturalist jar")
    if hashlib.sha512(jar.read_bytes()).hexdigest() != NATURALIST_SHA512:
        raise ValueError("Naturalist jar hash differs from the pinned version")
    acceptance = runpy.run_path(str(ROOT / "dev/gecko-acceptance.py"), run_name="gecko_corpus_inventory")
    source_hashes = acceptance["selected_source_hashes"]()
    script_hash = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    output = args.output.absolute()
    output.mkdir(parents=True, exist_ok=False)
    rows = []
    with zipfile.ZipFile(jar) as archive:
        entries = sorted((entry for entry in archive.infolist() if entry.filename.startswith("assets/naturalist/geo/entity/") and entry.filename.endswith(".geo.json")), key=lambda entry: entry.filename)
        if len(entries) != 29 or len({item.filename for item in entries}) != 29:
            raise ValueError("Unexpected Naturalist entity geometry inventory")
        for entry in entries:
            name = Path(entry.filename).name.removesuffix(".geo.json")
            if not name or not all(c.isascii() and (c.islower() or c.isdigit() or c == "_") for c in name):
                raise ValueError("Invalid geometry name")
            if not 1 <= entry.file_size <= 16 * 1024 * 1024:
                raise ValueError("Invalid geometry size")
            data = archive.read(entry)
            if len(data) != entry.file_size:
                raise ValueError("Geometry size changed")
            candidate = output / name
            candidate.mkdir()
            (candidate / "fixture.geo.json").write_bytes(data)
            digest = hashlib.sha256(data).hexdigest()
            (candidate / "manifest.json").write_text(json.dumps({"schema": 1, "files": {"fixture.geo.json": digest}}) + "\n")
            command = [str(ROOT / "gradlew"), "--no-watch-fs", "geckoNaturalistGeometryReferenceTest", *properties, f"-PgeckoNaturalistGeometry={candidate}"]
            with (candidate / "gradle.log").open("x") as log:
                try:
                    run = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=300, check=False)
                    exit_code = run.returncode
                except subprocess.TimeoutExpired:
                    exit_code = None
                    log.write("\nCorpus task timed out.\n")
            row = {"name": name, "entry": entry.filename, "sha256": digest, "exitCode": exit_code, "status": "failed"}
            junit = ROOT / "build/test-results/geckoNaturalistGeometryReferenceTest/TEST-de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.xml"
            if exit_code == 0 and junit.is_file() and junit.stat().st_size <= 16 * 1024 * 1024:
                result = junit.read_bytes()
                try:
                    cases = ET.fromstring(result).findall("testcase")
                except ET.ParseError:
                    cases = []
                if len(cases) == len(EXPECTED_CASES) and {case.get("name") for case in cases} == EXPECTED_CASES and all(not any(case.find(tag) is not None for tag in ("failure", "error", "skipped")) for case in cases):
                    (candidate / "junit.xml").write_bytes(result)
                    row.update(status="passed", tests=len(cases), junitSha256=hashlib.sha256(result).hexdigest())
            rows.append(row)
            print(f"{name}: {row['status']}", flush=True)
    stable = source_hashes == acceptance["selected_source_hashes"]() and script_hash == hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    index = render_index(rows, stable).encode("utf-8")
    (output / "index.html").write_bytes(index)
    report = {"schema": 1, "scope": "CPU geometry comparisons for pinned Naturalist entity models; not images, animation or compatibility approval", "naturalistSha512": NATURALIST_SHA512, "selectedSourceHashes": source_hashes, "corpusScriptSha256": script_hash, "selectedSourcesStable": stable, "indexSha256": hashlib.sha256(index).hexdigest(), "models": rows}
    (output / "report.json").write_text(json.dumps(report, indent=2) + "\n")
    return 1 if not stable or any(row["status"] != "passed" for row in rows) else 0


if __name__ == "__main__":
    sys.exit(main())
