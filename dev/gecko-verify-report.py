#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.

"""Check retained Gecko acceptance inputs against the current selected sources."""

import argparse
import hashlib
import json
from pathlib import Path
import runpy

acceptance = runpy.run_path(str(Path(__file__).with_name("gecko-acceptance.py")), run_name="gecko_freshness")


def assess(report, report_dir, candidate=None):
    changes = []
    if report.get("selectedSourcesStable") is not True:
        changes.append("The original selected-source stability check did not pass")
    try:
        current = acceptance["selected_source_hashes"]()
        retained = report.get("selectedSourceHashes")
        if not isinstance(retained, dict):
            changes.append("Selected source hashes are missing")
        else:
            for name in sorted(current.keys() | retained.keys()):
                if current.get(name) != retained.get(name):
                    changes.append(f"Selected source changed or inventory differs: {name}")
    except (OSError, ValueError) as error:
        changes.append(f"Cannot read selected sources: {error}")
    hashes = report.get("candidateSnapshotHashes")
    if hashes is not None:
        if report.get("candidateInputsStable") is not True or not isinstance(hashes, dict):
            changes.append("The original candidate stability check did not pass")
        else:
            for label, directory in (("retained candidate", report_dir / "candidate-export"), ("current candidate", candidate)):
                if directory is None:
                    changes.append("Current candidate was not supplied")
                    continue
                try:
                    files = acceptance["candidate_snapshot"](directory)
                    actual = {name: hashlib.sha256(data).hexdigest() for name, data in files.items()}
                    if actual != hashes:
                        changes.append(f"{label.capitalize()} differs from the report")
                except (OSError, ValueError, KeyError, TypeError) as error:
                    changes.append(f"Cannot read {label}: {error}")
    elif candidate is not None:
        changes.append("The report has no candidate snapshot to compare")
    return {"status": "stale" if changes else "current", "changes": changes,
            "scope": "Selected source and candidate bytes only; not artifact integrity, test validity or compatibility approval"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report", required=True, type=Path, help="Retained report directory")
    parser.add_argument("--candidate", type=Path, help="Current candidate directory, required if the report has a candidate")
    args = parser.parse_args()
    try:
        report = json.loads((args.report / "report.json").read_bytes())
        if not isinstance(report, dict) or report.get("schema") != 1:
            raise ValueError("Unexpected report schema")
        result = assess(report, args.report, args.candidate)
    except (OSError, ValueError, TypeError) as error:
        result = {"status": "stale", "changes": [f"Cannot read report: {error}"],
                  "scope": "Selected source and candidate bytes only"}
    print(json.dumps(result, indent=2))
    return 0 if result["status"] == "current" else 2


if __name__ == "__main__":
    raise SystemExit(main())
