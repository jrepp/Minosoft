<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Far terrain basic validation — LANTERN-5

**Basic validation PASS. Full environmental acceptance INCOMPLETE; human visual
acceptance UNREVIEWED.** Executed 2026-12-07 local / 2026-12-08 UTC, in worktree
`Minosoft-lantern-5-far-terrain`, branch `lantern-5-far-terrain-acceptance`, based
on `6789839a14bb3be3ed85d1d307f44cc1f2ec0698` plus the recorded working patch.
This completes the foundational validation follow-up, not LANTERN-5/M5 or the
whole [environmental acceptance matrix](../acceptance/environmental-rendering.md).
The [initial failed checkpoint](2026-12-07-far-terrain-basic-acceptance.md) remains
historical evidence; its failures and original artifacts were not overwritten.

## Scope and identity

Java 25.0.4.1; macOS 26.4.1 (25E253), Apple M5 Max, OpenGL 4.1 Metal 90.5.
Minecraft 1.20.4, source-native local-authority debug world, seed
`6072333650475958863`, trajectory `far-terrain-basic-20261207`; no dedicated
server. Native and Bliss presentations use the same selected
`minosoft:sodium-compatible-terrain` near provider and
`minosoft:distant-terrain` distant provider. This does not independently qualify
another near backend.

Bliss archive SHA-256:
`75c33bb1c702b70fb7d228f306503983cdb19dbb75f54e980cb1e890b65d756d`.
Pipeline fingerprint:
`0d08296d769374f7e8991c2fa4cd2e591b18b11a213f62908f825f23542262da`.
The aggregate also enforces the checked-in packwiz SHA-512 pin. Standalone
content fingerprint prefix `5b005f37be98`, 7,342 files, 12 sources, zero content
fixtures. The debug generator is the scene fixture; its fallback biome now
supplies sky/fog colors and precipitation. Existing registered biomes keep
priority.

Retained bundle: `.run/acceptance/far-terrain-basic-shared-view-20261208/`.
`basic-report.json` binds source hashes and results; `index.html` links review
images and reports; `junit/` retains executed XML. `environment/` contains
native/Bliss noon, dusk and night captures. Camera body `(80.5,60,80.5)`, eye
`(80.5,61.61999988555908,80.5)`, yaw 0, pitch 30, 1800×1000 framebuffer.
`pool-repeated/`, `after-pressure/`, `native-ab/` and `final-probes/` retain
live repetition, pressure, presentation and capture evidence. These are local
runtime artifacts, not checked-in goldens or human approval.

## Passing lanes

| Lane | Result | Bounded conclusion |
| --- | --- | --- |
| `:render-contracts:test` | 213 passed, zero skips | Graph, hierarchy, selection, lifecycle, storage, authority and telemetry contracts; shared native distance and bounded pool migration controls. Performance-tagged tests are excluded. |
| `farTerrainBasicUnitTest` | 172 passed, zero skips | Application terrain/fog/distance contracts, actual production-device distant GLSL draws, depth/water controls, Iris targets and pinned Bliss shadow coordinates. |
| `farTerrainBasicIntegrationTest` | 40 passed, zero skips | Near/far lighting/materials, fluid semantic signatures, debug environment inputs, world epoch and graph integration. |
| `geckoFogColorReferenceTest` | One passed, zero skips | Retained rainy-noon plains fog-color reference, not all atmospheric behavior. |
| Python verifier mutation suites | 11 passed | Six capture-integrity controls and five fault-consumption/restoration controls. |
| Repeated live scenarios | Nine passed | Three same-process rounds each of shader/resource transition, distant-only selection and fast seam relocation. |
| After-pressure live scenarios | Three passed | Same three scenarios after the populated 165-page near scene, without restarting the client. |
| Returned-token fault probes | Three passed and independently verified | Actual sign mutation triggers exactly one rejected near upload and drains; invalidation count unchanged; seven compensations restored per run. |
| Native DH on/off/on | Passed | Re-enable reached ALL idle in 95,264,542 ns; every idle gauge zero. |
| Fresh depth probe | Capture integrity PASS | All four targets copied frame 136830, endpoint generation 1, shader generation 21; finite nonempty raw depth, matching frame state, PNG hashes and restoration. |

426 JVM checks and 11 Python checks passed. Live counts describe the named
final lanes; earlier failures remain in the bundle. Live teleport assertions
establish publication recovery, not continuous temporal pixel fidelity.

## Corrected contracts and independent controls

**Native depth encoding:** shader-off near terrain, objects and distant terrain
share the host attachment, so they now use one host projection. The host far
plane encloses the configured distant radius; effective frontier hydration can
change fog without changing that native depth encoding. Iris retains separate
native/DH projections and attachments. `WorldViewDistance` owns checked distance
math, and stationary-camera presentation switches recalculate the projection.

The real-GL test deliberately draws a farther green surface at 160 blocks with
the former distant projection against a red surface at 128 with the former
host projection. Green incorrectly wins: the negative control is required.
With the common production projection, red wins. The test also verifies analytic
DEPTH24 values and eye-distance reconstruction in a bounded 0.1–100 projection,
clear depth, discarded reveal pixels, foreground/water ordering and actual
translucent depth writes. It does not establish far-horizon precision limits.

**Native fog coherence:** ordinary-air near/object and distant programs share
interpolated fog bounds/color and the existing weighted squared-distance law.
Restricted medium/vision fog keeps its short camera range. The distant GLSL
uses interpolated fragment positions rather than vertex-interpolated distances.
The real-GL near/object fog include and distant fog agree within one RGBA8
quantization step on opaque geometry. The live reference no longer shows the
former broad native near/far fog band. Thin reveal/geometry seams, natural
horizons and the full atmosphere matrix remain scene gates. This change does
not implement a new cylindrical fog model in the native GLSL.

**Geometry ownership and batching:** the production region GPU fixture publishes
five synthetic pages. Two opaque pages reproduce independent conventional
VAO/VBO/EBO draws exactly, including nonzero offsets/base vertices. One physical
multi-draw submits two logical commands; omitting a page changes color and
leaves clear depth. Additional pages test cross-projection ordering and water.
Tracked GPU resources return to zero. Iris depth snapshots retain distinct
known source values after the source changes, including smaller shadow targets.

**Near arena pressure:** `TerrainRegionPool` allows several physical arenas for
one spatial region, within the existing 16-arena, 320 MiB range-storage ceiling
plus 16 MiB staging. Admission preflight avoids treating ordinary local pressure
as a hard allocator failure. Pool-wide publication versions remain unique as
pages migrate. A replacement publishes before the old arena retires its ranges;
CPU leases and submission completion still protect those ranges. True failures
from closed arenas remain included in failure accounting. Capacity deferrals
are reported separately. Conventional fallback retires the old pooled page
only after its replacement loads. Translucent batching uses contiguous owner
runs to preserve distance order across arenas.

Five headless pool tests cover successful migration, failed upload preserving
the old publication, global cap, oversize admission, CPU/GPU retirement, clear,
idempotent close and context abandonment. The final live pressure boundary had
165 near pages in six arenas, 38,779,104 resident bytes, zero retired bytes,
zero allocation/upload failures and zero device deferrals. Near vertex
high-water across current arenas was 43,600,032 bytes. These are observations,
not a performance benchmark or proof that conventional fallback can never occur.

**Fluid reference reconciliation:** detached source `856ec1b84` passes its original
integration reference. Raw historical/current vertex streams are byte-identical
for still water, flowing water and lava; bounds/metadata match. The accepted
Gecko quad-diagonal implementation rotates each quad's index cycle by one to
honor `flipDiagonal`, preserving winding. Full artifact hashes were updated
only after that comparison. New assertions retain the historical vertex hashes
and exact intended indices across 1.7.10, 1.12.2 and 1.19.3. Raw streams and
`fluid-reference/comparison.json` retain the independent explanation.

## Historical failures and limits

The initial 29-second re-enable timeout is retained; a subsequent warm repeat
and this candidate's on/off/on boundary pass. No cold-store performance claim
is made. The old allocation failures and absent near-view rerun also remain;
the candidate passes repeated and after-pressure scenarios with no device
failures. That establishes this bounded recovery workload, not all scheduling
or source-readiness states.

The old `terrain-diagnostics-and-upload-fault.json` scenario assumes the first
process-local token and consumed count. Its second invocation aborts before
cleanup and leaves DH disabled/fault armed; later failures in that contaminated
round are retained in `pool/scenarios/`. The owner token was explicitly restored.
Use `far-terrain-basic-upload-fault.json` for repeat-safe execution. Its
compensations reference the returned token and its independent verifier checks
consumption deltas, generations and cleanup. Three early probe attempts also
retain an unsupported dynamic-assertion mistake; the final probe uses supported
literal assertions and the separate verifier supplies the delta oracle.

Full natural-world capstone scenes, every sky/cloud/weather/media/object
contributor, exact-pack water/refraction/SSR/SSAO, merged metric depth,
phase-content snapshots, temporal history/disocclusion, large-coordinate/far
precision, remote DH, independent near backends, a second driver and the named
30-minute performance gate remain **INCOMPLETE**. Human visual approval remains
**UNREVIEWED**. M5 stays in progress.

## Reproduction and handoff

Use Java 25 and the pinned archives/reference named in the initial checkpoint:

```sh
MINOSOFT_BLISS_TEST_PACK=/path/to/pinned/Bliss.zip \
  ./gradlew farTerrainBasicTest \
  -PgeckoFogReferenceManifest=/path/to/validated/rain/manifest.json \
  --continue --console=plain
python3 -m unittest discover -s dev/tests -p 'test_far_terrain*verify.py'
```

Resolve and record runtime restoration state per AGENTS.md before live mutation.
Run the three named scenarios on the isolated local-authority trajectory. At
the stated camera pose, run the depth and upload-fault probes using
`./play.sh probe run acceptance/probes/NAME.json --trajectory NAME --json`.
Verify each returned report with its returned SHA-256 using
`dev/far-terrain-depth-verify.py` (also requires `--output`) or
`dev/far-terrain-fault-verify.py`. The depth result accepts capture integrity
only. The fault probe requires configured DH with no existing override and an
unowned sign fixture; restore the setup camera separately.

The owned client was restored to `(0.5,20,0.5)`, yaw/pitch zero, Iris installed
and enabled, DH override null, no presentation time/weather overrides, no armed
fault and no transient visual suppression. The test sign mutation was restored.
Client and parent were stopped; `handoff/final-status.json` confirms no
client/server/parent PID. The main Minosoft worktree remains untouched.
