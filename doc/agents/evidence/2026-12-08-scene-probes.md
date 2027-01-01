<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Scene visibility probes — LANTERN-1 / LANTERN-5 / LANTERN-6

Implemented independent expected visibility, GPU geometry/raster observations,
comparison/attribution evidence and semantic failure controls. Full environmental
acceptance remains **INCOMPLETE**; human visual approval remains **UNREVIEWED**.
The [submission and probe contract](../../rendering/SceneProbes.md) describes
ownership, coordinate systems, supported scope and scaling requirements.

Consumer changes remain uncommitted in `Minosoft-lantern-1-whole-scene`, branch
`lantern-1-whole-scene`, base `6789839a14bb3be3ed85d1d307f44cc1f2ec0698` plus
its pre-existing dirty changes. Main and original worktrees remain untouched.
This extends the [earlier checkpoint](2026-12-08-whole-scene-cross-sectional.md).

## Retained evidence

- [Gallery and GPU controls](../../../.run/acceptance/scene-probes/index.html).
- [Final-source native scene and annotations](../../../.run/acceptance/scene-probes/live-native-final/index.html).
- [Final native verification and source/input identity](../../../.run/acceptance/scene-probes/live-native-final/verification.json).
- [GPU fixture measurements](../../../.run/acceptance/scene-probes/report.json),
  with per-domain raw expected/observed ID, normal, metric-distance and device-depth
  samples beside their identity images.
- [Final capability descriptors](../../../.run/acceptance/scene-probes/capabilities.json),
  [restored player](../../../.run/acceptance/scene-probes/final-player-state.json)
  and [stopped runtime](../../../.run/acceptance/scene-probes/final-runtime-status.json).

These are ignored local artifacts, not immutable publication references. The
final live driver records SHA-256 for every Kotlin/Java file under application
and render-contracts main sources, the working diff, plan and exact content/pack
inputs. All recorded main-source bytes still matched at handoff. Raw probe report
SHA-256 is `16772218dffc11811b0728fac4a6d0578c7d0670cd86a63fb76017f6c438d3d2`.
GPU fixture report SHA-256 is
`8058655225558b2f302b166c822d3c60b3e55f4efde08ff3506f9c80894543da`.

## Results

| Observation | Result | Boundary |
| --- | --- | --- |
| Independent analytic oracle versus GPU rays and raster replay | Four domains × 256 samples; zero qualified mismatches. | Opaque boxes, explicit geometric cutout holes, thin translucent geometry and foreground crossing the near plane. Does not validate texture alpha, native hand models or water shading. |
| Remove resident geometry | Detected 18 missing pixels. | Actual GPU-cache removal, with independent expected geometry retained. |
| Suppress raster draw | Detected 18 missing pixels while GPU ray cache remained complete. | Actual replay draw suppression; distinguishes geometry presence from raster submission. |
| Corrupt device depth | Detected 24 mismatches. | Device depth changed without changing the reported surface-distance payload; independent unprojection detects it. |
| Submission lifecycle | Repeated bytes and translations upload zero geometry; newer identical-byte revisions reuse buffers; stale/reused revisions reject; budget failure retains prior engine mesh. GL state restores and managed GPU object count returns to zero after close. | Bounded diagnostic backend; no whole-world performance or driver-memory claim. |
| Final native consumer replay | 34 of 64 samples qualify and match; 30 remain incomplete. | Full opaque cubes in observed near pages. Cache footprint and unsupported surface semantics remain explicit. |
| Actual native opaque depth | 24 of 64 same-frame samples qualify and match; 40 remain incomplete. Maximum qualified distance error 0.000371 blocks; declared tolerance 0.05 blocks. | Fixed 64×64 ROI `[600,350]` on a 1350×750 world target. Exact frame 4724, endpoint generation 1; full screenshot is 1800×1000. |
| Retained consumer cache | 13 meshes, 496,928 geometry bytes; repeated camera queries add zero uploads/bytes. | Derived XYZ/BVH buffers share geometry across diagnostic ray and raster work. Ordinary terrain VBOs remain separately owned. |
| Restoration | All 17 final compensations restored; player returned to `(0.5,20,0.5)`, yaw/pitch zero. | Owned local-world trajectory; no dedicated server or source-world mutation. Final status has no PIDs, listening port, external clients or discoverable debug roles. |

Hardware: Apple M5 Max, OpenGL `4.1 Metal - 90.5`; fixture requests core GL 3.3
and executes fragment-shader BVH traversal. Java 25 builds and tests. The live
workload uses `whole-scene-probes-20261208`, debug seed `6072333650475958863`,
`whole-scene-acceptance` and its existing pinned diagnostic content. This is
consumer diagnostic evidence, not a natural capstone or artistic approval.

The native pass samples opaque depth before transparency, foreground and late
overlays. The live world oracle does not reconstruct arbitrary entities/weather;
a depth discrepancy outside the qualified ROI requires attribution. Replay IDs
identify mesh partitions, and material IDs identify domain classes. Actual
production per-object IDs/normals and complete material semantics remain open.

## Historical failures and fixes

Attempts `live-native-1` through `live-native-4` remain in the bundle. Initial
readiness waited for empty/unselected sections; readiness now waits only for
known selected resident publications, with unobserved pages still reported.
The live comparison also exposed the adapter's incorrect section-local assumption:
production vertices are render-origin-relative. Conversion now pins the source
origin and normalizes positions into section-local cache coordinates.

Native capture admission initially rejected the newly added depth boundary.
That attempt records a failed cancellation journal because no schedule ID was
created; all actual mutations, including the geometry cache, restored. Scheduler
admission now recognizes the native producer. `live-native-5` passed before the
final context/atomic-ownership hardening. The final-source run above repeats the
consumer checks after that hardening; it is the review candidate.

The first GPU controls exposed ray misses on shared triangle diagonals; bounded
barycentric edge tolerance fixes those seams. Fixture samples avoid ambiguous
cube-corner normals. The 16×16 raster fixture declares a 1 cm distance tolerance
for fixed subpixel rasterization; it does not silently relax identity checks.

## Validation

282 JVM checks pass without failures/skips: 219 render-contracts, 13 focused
root checks, one real-GL control matrix, 25 render-pipeline integration checks,
and 24 guardrail checks. Four Python verifier tests pass, including seven
malformed/semantic corruption subcontrols. Structural checks cover 4,349 source
files with the existing 365 accepted debts; four compliance matrices, 38 rows
and 53 pinned artifacts conform. No baseline or compliance status was relaxed.
`git diff --check` passes.

Commands are documented in [SceneProbes](../../rendering/SceneProbes.md). Fixture
and consumer checks remain separate. No performance gate, shader-pack depth
qualification, natural-world material coverage or human approval is promoted.
The next scaling work is worker-built acceleration data, leased views into
canonical GPU arenas, a top-level instance structure, supported dynamic geometry
and material-aware hits, followed by measured lighting-probe budgets.
