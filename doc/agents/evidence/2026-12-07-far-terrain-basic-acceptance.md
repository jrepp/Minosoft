<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Far terrain basic acceptance checkpoint — LANTERN-5

2026-12-07 local time / 2026-12-08 UTC. **Historical failed checkpoint.**
Follow-up: [basic validation completed](2026-12-08-far-terrain-basic-validation.md).
The results and open findings below describe the initial run; retain them as
failure evidence, not the current candidate assessment.
Source base `6789839a14bb3be3ed85d1d307f44cc1f2ec0698`, with the working-tree
fixture and validation changes described below. This is foundational execution
of the [environmental specification](../acceptance/environmental-rendering.md),
not closure of LANTERN-5 or M5.

## Identity and retained results

- Worktree/branch: `Minosoft-lantern-5-far-terrain` /
  `lantern-5-far-terrain-acceptance`.
- Java 25.0.4.1; macOS 26.4.1 (25E253), Apple M5 Max, OpenGL 4.1 Metal 90.5.
- Minecraft 1.20.4, isolated local-authority debug world, seed
  `6072333650475958863`, trajectory `far-terrain-basic-20261207`. No dedicated
  server was started or changed.
- Framebuffer 1800×1000. Environment camera body `(80.5,60,80.5)`, eye
  `(80.5,61.61999988555908,80.5)`, yaw 0, pitch 30; noon/dusk/night at
  presentation ticks 6000/12000/18000. Exact camera/projection/environment
  observations accompany each screenshot.
- Native and Bliss presentations used the selected
  `minosoft:sodium-compatible-terrain` near provider, not two independently
  qualified near backends. Distant provider: `minosoft:distant-terrain`.
- Bliss v2.1.0 archive SHA-256
  `75c33bb1c702b70fb7d228f306503983cdb19dbb75f54e980cb1e890b65d756d`;
  pipeline fingerprint
  `0d08296d769374f7e8991c2fa4cd2e591b18b11a213f62908f825f23542262da`.
  The basic task also enforces the archive's checked-in packwiz SHA-512 pin.
- Standalone content fingerprint prefix `5b005f37be98`, 7,342 files from 12
  sources, zero acceptance content fixtures. This differs from the August
  cardinal baseline's content stack; its pixels were not recaptured or updated.

Untracked artifacts are under
`.run/acceptance/far-terrain-basic-20261207/`: `index.html` is the review,
`basic-report.json` records the selected source inventory and lane outcomes,
`junit/` retains XML, and the individual scenario directories retain their
reports. `post-fallback/` contains fresh-process captures after fixture repair;
the earlier captures and failure logs remain separate. These are runtime
artifacts, not checked-in golden images or human approval.

## Executed checks

| Lane | Result | What it proves |
| --- | --- | --- |
| `:render-contracts:test` | 205 passed, no skips | Current headless graph, distant hierarchy/selection, authority, codec, coverage, storage/publication, lifecycle and diagnostic contracts; performance-tagged tests are outside this task. |
| `farTerrainBasicUnitTest` | 171 passed, no skips | Application terrain/source/fog/distance contracts plus actual OpenGL region draw, native distant shader, Iris targets and pinned Bliss shadow-coordinate controls. |
| `farTerrainBasicIntegrationTest` | 39 passed, one failed, no skips | Near/far light and material paths, debug generation, world epoch and graph integration run; `NearTerrainSemanticParityTest` retains the failing fluid reference comparison. |
| `geckoFogColorReferenceTest` | One passed, no skips | Bounded rainy-noon plains fog-color comparison against the retained validated Minecraft capture. |
| Depth-verifier mutation suite | Six passed | Missing captures, wrong source/frame/generation, altered report/PNG hashes, nonfinite samples and restore conflicts are rejected. |
| Initial-generation live scenarios | Four passed | Distant-only selection, fast seam camera relocation, shader/resource transitions and diagnostic fault-control protocol. Scope is the assertions actually in those definitions; later repeated-cycle failures are retained below. |

The JVM aggregate is 417 executed checks: 416 passed and one failed, with zero
skips. The rainy reference is
`content-forge/work/reviews/gecko-rain-frame-verified-20261206/manifest.json`;
this lane does not validate the whole Gecko fixture or establish complete
atmosphere parity.

The fault-control scenario tests diagnostic fault configuration/rejection. It
must not be described as proof that every actual GPU upload fault was triggered
and recovered. Likewise, nonzero selected shadow pages do not establish a
`dh_shadow` draw, and rapid camera relocation without temporal pixel assertions
does not establish smooth movement or seam fidelity.

## New production OpenGL controls

`OpenGlFarTerrainBasicTest` executes the actual native distant vertex/fragment
sources, including the light and loading includes, through
`OpenGlTerrainRegionDevice`, production range publication and batch caching.
Three synthetic page streams use the production distant physical layout:

1. Two opaque pages at known depths 16 and 64 occupy separate screen regions.
   Independent VAO/VBO/EBO storage and explicit conventional draws reproduce
   the multi-draw output exactly, including nonzero index/base-vertex offsets.
   Physical-work deltas require one multi-draw call for two logical commands.
   Omitting the second page changes pixels and leaves its depth clear.
2. Raw DEPTH24 samples match independently calculated projected values within
   two quantization steps; reconstructing eye distance differs by less than
   0.01 block in this bounded 0.1–100 projection. Background depth is one.
3. A half-reveal draw retains approximately half the known geometry pixels;
   discarded pixels leave depth clear. Quarter-strength light produces the
   predicted swatch, and full fog produces the specified fog color while
   preserving geometric depth.
4. A translucent water page at depth 32 uses the actual translucent layer.
   The nearer opaque page rejects it; the farther opaque page receives the
   predicted blend. Depth writes are retained by that layer and the sampled
   depth becomes 32. Teardown returns tracked GPU resources to zero.

This is a controlled production-device/shader test, not the full distant
renderer or a near/DH cross-projection scene. It does not close all of ENV-G07,
ENV-D02/D04 or ENV-E05. Main/shadow/reveal-run ordering and exact-pack water
composition still need their integrated scene gates.

`OpenGlIrisRenderTargetsTest` now writes different known depth values to each
source texture, invokes all four production snapshot copies, changes the live
source, and reads retained destination values. It uses each texture's actual
size, including the smaller shadow target. Native pre-hand and pre-translucent
snapshots must retain distinct values. This strengthens ENV-D01/D03 controls;
it does not prove actual scene contributors or graph capture timing by itself.

## Same-frame live depth capture

The checked `acceptance/probes/far-terrain-basic-depth.json` schedules native
pre-hand/current depth, distant pre-translucent depth and the framebuffer for
the same frame, then collects through the existing render-owned probe path.
In the retained run all four copied at frame **51318**, shader generation 3,
endpoint generation 1, with matching camera/origin/publication state:

| Source | Raw minimum | Raw maximum | Nonfinite samples |
| --- | --- | --- | --- |
| `iris:depthtex2` | 0.99995023 | 1 | 0 |
| `iris:depthtex0` | 0.99995023 | 0.9999857 | 0 |
| `iris:dhDepthTex1` | 0.9999472 | 1 | 0 |

Depth ROI: `[800,250,64,64]`, in source texture pixels. The report retains 64
exact float samples per depth target. PNG depth images are display conversions,
not linear metric-depth measurements. The independent verifier binds the exact
source/ROI/inventory, endpoint/shader generation and copied frame, verifies
image hashes/dimensions, requires finite nonempty depth, and checks restoration.
It reports **capture integrity PASS / visual acceptance UNREVIEWED**.

Probe report:
`.run/probes/4274f59e-565f-4454-a074-e0aee62f487f/report-13e2a991-806e-4a9c-96a1-4e736e555d35.json`,
SHA-256 `07b1a41698629553b58a5118dcfe8ac1c28457c05bbc83c75196580fb248b15b`.
The generated `depth-verification.json` is retained in the acceptance bundle.
This does not accept raw native/DH depth comparison, merged nearest-surface
selection or whole-frame reconstruction. Phase-bound projection metadata and
known live geometry remain necessary for those stronger claims.

## Fixture defect corrected

The debug generator's fallback plains/swamp supplied water colors but omitted
sky/fog colors and precipitation. On a standalone stack without registered
biomes, the camera consequently reported null sky/fog colors and the native
sky used the deliberate `#ecff89` fallback. This is a fixture input failure,
not evidence for a shader sky regression.

The fallback now supplies the same ordinary sky/fog colors used by the flat
world fallback and rain metadata; existing registered biomes retain priority.
An integration check covers ordinary and terrain-canary fallback chunks. A
new client process retained native and Bliss noon/dusk/night captures with
those inputs. The native sky is blue and fog is present. The native near/far
visual discontinuity remains visible and is not hidden by replacing a crop.

## Unresolved acceptance failures

1. **Fluid reference signatures:** water still/flowing and lava produce stable,
   mutually distinct signatures, matching between repetitions and across
   1.7.10, 1.12.2 and 1.19.3, but differing from all three retained hashes.
   Bounds and vertex/index byte counts still match. Isolation and an AO-off
   diagnostic reproduce the mismatch. The test now collects all version
   failures rather than stopping at the first and prints actual/expected
   signatures. No reference hashes were changed. A geometry/material/packing
   explanation or independent replacement oracle is required before closure.
2. **Native near/far discontinuity:** the full native frame still shows a fog
   band and a separated distant surface region after correcting the biome
   inputs. Source shows native and distant distance/projection policies differ;
   that is a hypothesis, not a proven sole cause. A later matched native DH
   on/off/on capture confirms the distant surface region appears with DH; all
   captures retain the same pose. The effective frontier was 23 chunks against
   a configured 128. Known surface geometry, shared-frame projection/depth
   evidence and a bounded regression test are still required before renderer
   changes. The cross-projection depth contract remains open.
3. **Re-enable drain:** in the first generation, disabling then re-enabling DH
   at the reference pose failed to reach `render.terrain.flush-idle ALL` within
   29 seconds. Restoration completed and the override was explicitly cleared.
   Preserve the failure even though initial and shader/resource transition
   idle boundaries passed. A later warm on/off/on reproduction in the repaired
   fixture reached the full idle boundary in 106,455,584 ns, with every idle
   gauge zero. `native-ab/` retains its counters, diagnostics and images. This
   does not reproduce or explain the earlier deadline failure; cold/warm source
   state must be separated before classifying it as renderer churn.

4. **Near-region allocation under churn:** after the later presentation cycles,
   the distant-only rerun failed its zero-hard-failures assertion: device
   accounting reported five hard failures. Detailed state attributes all five
   to near-region allocation failures, with zero near/distant upload failures
   and zero distant allocation failures. The near vertex high-water mark was
   16,739,520 bytes against the per-region 16 MiB vertex arena; global accounted
   residency was only about 28 MiB against the roughly 664 MiB device cap.
   This distinguishes local arena pressure from global budget exhaustion, but
   does not yet prove the exact failure sequence or recovery policy. Source
   `OpenGlNearTerrainRegionRuntime.publish` uses one physical region per spatial
   key and returns false when publication cannot allocate. Retain the rerun
   reports in `post-fallback/scenarios/`; do not clear counters or restart solely
   to obtain a green result. The repeated fast-seam scenario also failed because
   near publication had no view records after the return pose, despite the idle
   boundary succeeding: eight coverage cells remained BUILDING while scheduler
   work was idle, five near pages were resident and distant main/shadow views
   each retained 512 pages. This is not yet a pixel-proven hole; inspect the
   camera/visibility and readiness path before attributing a cause. The shader/
   resource transition and diagnostic fault-control reruns passed.

The 512-page shadow selection is consistent with `updateSelections` raising
its nominal 256-page budget to the minimum balanced source-root requirement.
The grounding map now records that rule explicitly rather than calling 256 an
unconditional cap.

Full capstone natural-world scenes, candidate-pack comparison, every atmosphere
and depth consumer, remote-authority DH, a second driver, continuous temporal
seam qualification and the named 30-minute performance gate remain outside the
passing evidence above. The basic acceptance goal remains active.

## Reproduction

Use Java 25 and the exact artifacts named above:

```sh
MINOSOFT_BLISS_TEST_PACK=/path/to/pinned/Bliss.zip \
  ./gradlew farTerrainBasicTest \
  -PgeckoFogReferenceManifest=/path/to/validated/rain/manifest.json \
  --continue --console=plain
python3 -m unittest discover -s dev/tests -p test_far_terrain_depth_verify.py
```

The aggregate intentionally remains nonzero while the fluid signature gate
fails. It requires the exact checked-in Bliss archive pin, enables its real-GL
checks and fails when the pack is missing instead of silently skipping them.

For live probes first resolve and record the exact trajectory and restoration
state per root AGENTS.md. Use the named isolated local world, sample camera
blocks, prepare the reference pose, then run:

```sh
./play.sh probe run acceptance/probes/far-terrain-basic-depth.json \
  --trajectory far-terrain-basic-20261207 --json
python3 dev/far-terrain-depth-verify.py /path/to/probe-report.json \
  --sha256 DIGEST_RETURNED_BY_PROBE --output /path/to/depth-verification.json
```

The depth probe uses the current camera; its fixed source-texture ROI requires
a sufficiently large target and visible geometry in that region. It restores
its presentation changes and capture schedule; any camera mutation used to set
up the scene must be restored separately. Keep the full frame and interpret
finite depth separately from visual acceptance.

## Runtime handoff

The owned test client was restored to `(0.5,20,0.5)`, yaw/pitch zero, Iris
installed/enabled and configured DH behavior with no override. Presentation
clock/weather overrides were absent, and the probe schedules were cancelled.
The client and its parent were then stopped, restoring the initial absence of
running test processes; `final-status.json` confirms no client/server/parent
PID. No shared dedicated server or other trajectory was changed.
