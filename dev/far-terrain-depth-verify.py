#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.

"""Independently check a completed far-terrain-basic-depth probe and its PNGs.

This accepts capture integrity only. It does not establish correct reconstruction,
scene fidelity, or whole-system environmental acceptance.
"""

import argparse
import hashlib
import json
import math
from pathlib import Path
import struct

SOURCES = {
    "pre_hand_depth": "iris:depthtex2",
    "current_depth": "iris:depthtex0",
    "distant_depth": "iris:dhDepthTex1",
    "framebuffer": "default_framebuffer",
}
MAX_REPORT_BYTES = 8 * 1024 * 1024
MAX_PNG_BYTES = 16 * 1024 * 1024


def require(condition, message):
    if not condition:
        raise ValueError(message)


def finite_unit(value):
    return isinstance(value, (int, float)) and not isinstance(value, bool) and math.isfinite(value) and 0 <= value <= 1


def verify(report_path, expected_sha256):
    report_path = Path(report_path).resolve()
    require(report_path.stat().st_size <= MAX_REPORT_BYTES, "report exceeds size bound")
    raw = report_path.read_bytes()
    require(hashlib.sha256(raw).hexdigest() == expected_sha256, "probe report digest changed")
    report = json.loads(raw)
    require(report.get("name") == "far-terrain-basic-depth", "wrong probe")
    require(report.get("status") == "passed", "probe did not pass")
    restoration = report.get("restoration", [])
    require(len(restoration) == 3 and all(item.get("status") == "restored" for item in restoration),
            "probe did not restore all three compensations")
    require(not any(item.get("result", {}).get("conflict") for item in restoration), "restoration conflict")
    results = report["results"]
    require(set(results) == {"scene", "profile", "clearGui", "frame", "taps", "ready", *SOURCES}, "probe inventory changed")
    profile = results["profile"]
    require(profile.get("enabled") is True and profile.get("installed") is True, "shader profile is unavailable")
    require(results["scene"]["player"]["gamemode"] == "creative", "wrong scene mode")
    captures = []
    frame = state = generation = None
    for index, (name, source) in enumerate(SOURCES.items()):
        record = results[name]
        body = record["result"]
        target = body["target"]
        artifact = record["artifact"]
        require(target.get("semantic") == name and target.get("source") == source, f"{name}: wrong depth source")
        require(target.get("index") == index and target.get("late") is False, f"{name}: late or reordered capture")
        require(target.get("requestedFrame") == target.get("copiedFrame") == results["frame"]["correlation"]["frame"] + 120,
                f"{name}: wrong copied frame")
        require(body["generation"] == report["endpoints"]["client"]["generation"] == results["frame"]["correlation"]["endpointGeneration"],
                f"{name}: endpoint generation changed")
        require(target["frameState"]["shaderGeneration"] == results["frame"]["correlation"]["shaderGeneration"],
                f"{name}: shader generation changed")
        require(isinstance(target.get("readbackFrame"), int) and target["readbackFrame"] >= target["copiedFrame"], f"{name}: invalid readback frame")
        if frame is None:
            frame, state, generation = target["copiedFrame"], target["frameState"], body["generation"]
        require(target["copiedFrame"] == frame and target["frameState"] == state and body["generation"] == generation,
                f"{name}: captures are not from the same frame and scene generation")
        require(state.get("shaderFingerprint") == profile.get("fingerprint"), f"{name}: shader fingerprint changed")
        path = Path(artifact["path"]).resolve()
        require(path.parent == report_path.parent and path.suffix == ".png", f"{name}: artifact outside report directory")
        require(path.stat().st_size <= MAX_PNG_BYTES, f"{name}: PNG exceeds size bound")
        png = path.read_bytes()
        digest = hashlib.sha256(png).hexdigest()
        require(digest == artifact["sha256"] == body["sha256"], f"{name}: PNG digest changed")
        require(png[:8] == b"\x89PNG\r\n\x1a\n" and png[12:16] == b"IHDR", f"{name}: invalid PNG header")
        width, height = struct.unpack(">II", png[16:24])
        region = target["region"]
        require((width, height) == (body["width"], body["height"]) == (region["width"], region["height"]),
                f"{name}: image dimensions changed")
        require(0 < width * height <= 4_194_304, f"{name}: invalid dimensions")
        if name != "framebuffer":
            require(region == {"x": 800, "y": 250, "width": 64, "height": 64}, f"{name}: depth region changed")
            require(target.get("pixelTransform") == "depth_float_to_grayscale8", f"{name}: missing raw depth diagnostics")
            diagnostics = target["depthDiagnostics"]
            require(diagnostics.get("nonFiniteCount") == 0, f"{name}: nonfinite depth")
            require(finite_unit(diagnostics["min"]) and finite_unit(diagnostics["max"])
                    and diagnostics["min"] <= diagnostics["max"] and diagnostics["min"] < 1,
                    f"{name}: invalid or entirely clear depth")
            samples = diagnostics.get("samples", [])
            require(len(samples) == 64, f"{name}: missing exact samples")
            require(len({(s["x"], s["y"]) for s in samples}) == 64, f"{name}: duplicate sample coordinates")
            require(all(finite_unit(s["value"]) and 0 <= s["x"] < width and 0 <= s["y"] < height for s in samples),
                    f"{name}: invalid sample")
            require(any(s["value"] < 1 for s in samples), f"{name}: exact samples see no geometry")
        captures.append({"semantic": name, "source": source, "sha256": digest, "path": str(path)})
    return {"schema": 1, "captureIntegrity": "PASS", "visualAcceptance": "UNREVIEWED",
            "scope": "same-frame finite nonempty depth capture; not a reconstruction or occlusion acceptance gate",
            "probeSha256": expected_sha256, "frame": frame, "endpointGeneration": generation,
            "frameState": state, "captures": captures}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("report", type=Path)
    parser.add_argument("--sha256", required=True, help="digest returned by the completed probe")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    try:
        result = verify(args.report, args.sha256)
    except (ValueError, KeyError, TypeError, OSError, struct.error) as error:
        result = {"schema": 1, "captureIntegrity": "FAIL", "reason": str(error)}
    args.output.write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result))
    return 0 if result["captureIntegrity"] == "PASS" else 1


if __name__ == "__main__":
    raise SystemExit(main())
