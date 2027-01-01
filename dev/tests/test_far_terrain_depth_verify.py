# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.

import copy
import hashlib
import importlib.util
import json
from pathlib import Path
import struct
import tempfile
import unittest
import zlib

SPEC = importlib.util.spec_from_file_location("far_depth_verify", Path(__file__).parents[1] / "far-terrain-depth-verify.py")
VERIFY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(VERIFY)


def png(width, height):
    def chunk(kind, value):
        return struct.pack(">I", len(value)) + kind + value + struct.pack(">I", zlib.crc32(kind + value))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress((b"\x00" + b"\x80\x40\x20" * width) * height)) + chunk(b"IEND", b""))


class FarTerrainDepthVerifierTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        results = {name: {} for name in ("scene", "profile", "clearGui", "frame", "taps", "ready")}
        results["scene"] = {"player": {"gamemode": "creative"}}
        results["profile"] = {"enabled": True, "installed": True, "fingerprint": "pinned-pack"}
        results["frame"] = {"correlation": {"frame": 10, "endpointGeneration": 2, "shaderGeneration": 3}}
        state = {"shaderFingerprint": "pinned-pack", "shaderGeneration": 3, "absoluteEye": {"x": 0, "y": 60, "z": 0}}
        for index, (name, source) in enumerate(VERIFY.SOURCES.items()):
            image = png(64, 64)
            path = self.root / (name + ".png")
            path.write_bytes(image)
            digest = hashlib.sha256(image).hexdigest()
            target = {"index": index, "semantic": name, "source": source, "late": False,
                      "requestedFrame": 130, "copiedFrame": 130, "readbackFrame": 131,
                      "frameState": copy.deepcopy(state), "region": {"x": 800, "y": 250, "width": 64, "height": 64},
                      "pixelTransform": "depth_float_to_grayscale8",
                      "depthDiagnostics": {"min": 0.5, "max": 1.0, "nonFiniteCount": 0,
                                           "samples": [{"x": 0, "y": y, "value": 0.5} for y in range(64)]}}
            results[name] = {"result": {"target": target, "generation": 2, "width": 64, "height": 64, "sha256": digest},
                             "artifact": {"path": str(path), "sha256": digest}}
        self.report = {"name": "far-terrain-basic-depth", "status": "passed", "results": results,
                       "endpoints": {"client": {"generation": 2}},
                       "restoration": [{"status": "restored", "result": {}} for _ in range(3)]}

    def check_report(self):
        path = self.root / "report.json"
        raw = json.dumps(self.report).encode()
        path.write_bytes(raw)
        return VERIFY.verify(path, hashlib.sha256(raw).hexdigest())

    def test_complete_capture_has_limited_scope(self):
        result = self.check_report()
        self.assertEqual(result["captureIntegrity"], "PASS")
        self.assertEqual(result["visualAcceptance"], "UNREVIEWED")

    def test_missing_capture_rejected(self):
        del self.report["results"]["distant_depth"]
        with self.assertRaisesRegex(ValueError, "inventory"):
            self.check_report()

    def test_changed_frame_or_generation_rejected(self):
        target = self.report["results"]["current_depth"]["result"]["target"]
        target["copiedFrame"] = 131
        with self.assertRaisesRegex(ValueError, "copied frame"):
            self.check_report()
        target["copiedFrame"] = 130
        target["frameState"]["shaderGeneration"] = 4
        with self.assertRaisesRegex(ValueError, "shader generation"):
            self.check_report()

    def test_changed_source_and_missing_depth_rejected(self):
        target = self.report["results"]["distant_depth"]["result"]["target"]
        target["source"] = "iris:depthtex1"
        with self.assertRaisesRegex(ValueError, "wrong depth source"):
            self.check_report()
        target["source"] = "iris:dhDepthTex1"
        target["depthDiagnostics"]["min"] = 1.0
        with self.assertRaisesRegex(ValueError, "entirely clear"):
            self.check_report()

    def test_changed_png_and_report_hash_rejected(self):
        (self.root / "framebuffer.png").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "PNG digest"):
            self.check_report()
        with self.assertRaisesRegex(ValueError, "report digest"):
            VERIFY.verify(self.root / "report.json", "0" * 64)

    def test_nonfinite_samples_and_restore_conflict_rejected(self):
        target = self.report["results"]["pre_hand_depth"]["result"]["target"]
        target["depthDiagnostics"]["samples"][0]["value"] = "NaN"
        with self.assertRaisesRegex(ValueError, "invalid sample"):
            self.check_report()
        target["depthDiagnostics"]["samples"][0]["value"] = 0.5
        self.report["restoration"][0]["result"]["conflict"] = True
        with self.assertRaisesRegex(ValueError, "restoration conflict"):
            self.check_report()


if __name__ == "__main__":
    unittest.main()
