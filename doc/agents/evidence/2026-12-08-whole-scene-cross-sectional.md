<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Whole-scene cross-sectional checkpoint — 2026-12-08

Full acceptance: **INCOMPLETE**. Human visual approval: **UNREVIEWED**.
This executes bounded work across all five passes of the
[Content Forge roadmap](../../../../content-forge/docs/rendering-acceptance-plan.md).
It does not close pass 5 or promote the environmental/program gates.

## Scope and reproducibility

Branch `lantern-1-whole-scene`, isolated worktree `Minosoft-lantern-1-whole-scene`,
base `6789839a14bb3be3ed85d1d307f44cc1f2ec0698`, plus the inherited uncommitted
far-terrain patch. Original consumer worktrees and source remain untouched.
Changes here are uncommitted. See the [workload](../acceptance/whole-scene.md),
[environmental matrix](../acceptance/environmental-rendering.md),
[prior basic validation](2026-12-08-far-terrain-basic-validation.md), and
[shader contracts](../../rendering/ShaderContracts.md).

Retained local bundle: [gallery](../../../.run/acceptance/whole-scene-20261208/index.html).
The bundle contains exact plans, reports, hashes, input provenance, failures,
verification output and source identity. These ignored local artifacts are not
published or immutable repository references.

Pinned pack `whole-scene-acceptance` fingerprint
`fe10bfef8ae71bd380daa29a6bd937b0233f1001e8e55a85cd9913c87af22a4e`;
composed content fingerprint begins `b879e01361b0`. It combines the existing
Bliss/DH content with pinned GeckoLib/Naturalist and a diagnostic geometry fixture.
Bliss archive SHA256:
`75c33bb1c702b70fb7d228f306503983cdb19dbb75f54e980cb1e890b65d756d`.
Per-case input identity retains exact profile and provenance bytes. Older cases
without those records are explicitly `NOT_RECORDED`.

## Cross-sectional results

| Pass | Result | Remaining boundary |
| --- | --- | --- |
| 1 — Baseline | Restoring diagnostic composition combines material samples, foliage, glass/water, animated Naturalist snake, chest, particle, held glass and native/far terrain. | Independently specified depth/pixel oracles and artistic review remain open. |
| 2 — Defects | Fixed metadata-only fixture composition, duplicate camera declaration in legacy skeletal shaders, and scheduled motion settlement using a completed simulation-tick clock instead of frozen world age. Added bounded metadata validation and focused controls. | Standalone missing models are exposed by explicit diagnostic models, not repaired across the ordinary registry. |
| 3 — Conditions | Ten contributor-qualified diagnostic cases: native/Bliss × day/dusk/night/rain, plus four-frame motion in each profile with restored measurement view. Shader/resource transition scenario passed. Natural-world A/B captures form a separate lane. | Earlier underwater/vista/tier attempts lacked foreground and remain preliminary. Additional profile/driver, cave, traversal and continuous temporal coverage remain open. |
| 4 — Quality/cost | Completed the 30-minute qualified workload with six restored journals and zero managed GPU object delta. | Sampled frame-tail budget failed; no lower-quality default promoted. Global p99/hitches and driver VRAM remain unmeasured. |
| 5 — Closure | Focused JVM, real GL, Python integrity/negative controls, lifecycle and cancellation checks. | Full material, environmental, temporal, platform, performance and human acceptance remain incomplete. |

The strengthened verifier requires positive physical foreground, entity,
block-entity and translucent-particle draws for applicable Bliss cases. A held
item setup initially passed with zero draws; this failure is retained. Explicit
native JSON glass-item geometry now supplies the foreground. Its actual route
is `gbuffers_hand`, so it does not prove partial-alpha `hand_water` support.
Native clouds were requested but their ordinary texture coverage is unqualified.
Diagnostic geometry does not supply artistic approval or full material semantics.

Motion originally ended too close to the actor to retain an entity draw in the
cost interval. That failed verification is retained. Final motion cases restore
the fixed composition before starting their separate ten-second cost interval.
Four separated captures do not establish continuous temporal fidelity.

## Thirty-minute measurement

Workload: stationary diagnostic scene with a bounded particle refreshed through
a side pose every ten seconds. It is not a natural capstone or traversal benchmark.
No heavyweight tests ran during the measurement interval.

- Duration: 1,800.011 seconds; 215,827 frames; 180 samples.
- Mean frame interval: **8.340 ms**.
- Worst observed 600-frame rolling p95: **24.092 ms**.
- **32/180** sampled windows exceed 16.667 ms: the steady 60 FPS gate is not met.
- Rolling windows leave 107,402 frames uncovered. No global p95/p99 or complete
  hitch distribution is claimed.
- Managed GPU object delta: **0**; matched endpoint and shader generation.
- Terrain interval deltas: zero failed builds/uploads and zero uploaded bytes;
  this warm stationary interval does not test streaming pressure.
- Physical hand/entity draws approximately one per frame; translucent particle
  approximately 0.998 per frame; block entities approximately 46.95 per frame.
  The debug catalog's many chests make this unlike a representative natural scene.
- Largest measured GPU pass: opaque block entities, mean **2.692 ms**, histogram
  p95 upper bound **8 ms**. Nested timer values must not be summed into frame time.

Report SHA256:
`3591e673dc2468839470fc719faef3df9bf2a367f39dfd1ad803865e1424a3df`.
SIGTERM cancellation controls preserved failed execution status while restoring
all six journals; cancelled attempts are not counted as completed soak passes.

## Natural-world lane and final compile correction

The source world was closed and snapshotted before inspection; only a separate
mutable copy was served on loopback port 25566. Snapshot: 57 files, 70,356,932 bytes,
tree SHA256 `63a1ab7b9394f53de1ae3ca7a76e6f58b36ff452a0cf1686c6e23106499ee0fa`.
Seed `80812202647291357`; bounded inspection covered 4,096 chunks with zero failed
chunks and `truncated=true`. It is not a whole-world canonical scan.

Native/Bliss captures use the existing player pose at (-523.5, 84, -767.5),
yaw 85, pitch 25, with all scene contributors enabled. Images show forest/water,
foreground and lighting; absent or problematic ordinary assets remain visible.
Capture integrity is distinct from visual quality and steady-state performance.

Enabling a previously disabled shader profile must precede applying its options;
the first combined attempt failed and restored its state. The natural lane also
exposed compile warnings in unused legacy skeletal variants: the initial GL test
omitted `SHADER_TYPE_VERTEX`, concealing a duplicate tint declaration supplied by
the production include. The final source removes that extra declaration and the
GL test now uses the production define. Earlier live runs predate this final
compile-only correction; their exact source identity is retained separately. A restarted final-source
native/Bliss day capture passed with twelve restored compensations and without
the duplicate-declaration warnings. Natural day/dusk/night pairs each passed
integrity verification; these are composition captures, not performance runs.

## Validation

The original focused run passed 64 JVM checks and the play utility passed 95:
159 total, with zero skips/failures. After the final tint correction, 57 affected
root checks (52 transformer, one real-GL compile matrix, four tick-runner) and all
95 utility checks passed again. The seven scheduled-input checks are retained
from the earlier run; that code did not change afterward. The real-GL matrix
covers three legacy families × two skeletal states plus duplicate-camera
negative controls, with production vertex defines enabled in the final run.

Eight Python verifier unit tests and eleven semantic corruption controls against
a real contributor-qualified Bliss report pass. Structural/compliance checks pass:
4,328 source files, 365 recorded accepted debts, four matrices, 38 rows and 53
pinned artifacts. No baseline was relaxed or compliance status upgraded.

## Outstanding gates

Complete the executable material/channel registry and ordinary content coverage;
independent depth/snapshot-content oracles; continuous history/reveal tests;
full ENV-S01–S08 natural capstone matrix; another exact supported profile and
backend/driver; complete tail/hitch and driver-memory measurement; and explicit
human visual review of exact candidate bytes. The sustained budget failure needs
profiling and a matched rerun before the performance gate can pass.

## Handoff

Every completed probe reports restored compensation journals. Final sampled
player pose equals the initial natural-world pose, and the restored Bliss
fingerprint is `0d08296d769374f7e8991c2fa4cd2e591b18b11a213f62908f825f23542262da`.
The restarted client parent had no ownership record for the earlier owned server;
launcher stop left that process alive. After verifying its exact PID and owned
world-copy command, it was stopped with SIGTERM. Final status confirms no parent,
client, server, listening port or discoverable debug role remains. The source
world and main worktrees were not used as live test targets.

The gallery retains 10 qualified diagnostic cases, three natural condition A/B
pairs and the final-source day A/B check, alongside the sustained report.
Changes are uncommitted; local evidence is reviewable without restarting.
