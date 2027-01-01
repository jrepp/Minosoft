<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Cross-sectional whole-scene workload — LANTERN-1

This workload executes the [Content Forge roadmap](../../../../content-forge/docs/rendering-acceptance-plan.md)
across rendering contracts in one diagnostic scene. It supplements the
[environmental matrix](environmental-rendering.md) and [GeckoLib coverage ledger](geckolib-coverage.md).
Passing execution or report verification does not close their untested rows.

## Inputs and scope

[`acceptance/scenes/whole-scene.json`](../../../acceptance/scenes/whole-scene.json)
pins the debug generator/seed, camera/origin, empty placement bounds, material
samples, conditions and views. `whole-scene-acceptance` adds the existing pinned
GeckoLib/Naturalist artifacts to the DH/Bliss stack. Its two explicit fixtures
are the existing Naturalist controller fixture and diagnostic material geometry.
The `whole-scene` content stack preserves authored survival content and the
pinned resource-pack order. This is a local-authority workload on the selected
near backend, not the full capstone pack or a remote-mod compatibility claim.

The material fixture supplies ten cube definitions and a held-glass item model
where the composed standalone content has textures but lacks model/blockstate
inputs. It replaces no bitmap assets. These are independent diagnostic inputs;
they neither repair nor approve missing ordinary content. Never mount this pack
as an ordinary play or release baseline.

All contributors stay enabled in the normal probe: materials, foliage, glass,
water, animated Gecko entity, chest block entity, particle, foreground, sky and
near/far terrain. Entity-off and particle-off runs are explicit negative controls.
Native clouds may be unavailable when the content stack lacks their texture;
requesting clouds is not proof of visible native cloud geometry.

## Run and verify

Follow root AGENTS.md: resolve exact roles/generations and record restoration
state before mutation. Use an explicit `whole-scene-*` trajectory with no shared
server. Java 25 and Python 3.9 or later are required.

```sh
./play.sh start client --local-world --world-generator debug \
  --world-seed 6072333650475958863 --content-stack whole-scene \
  --modpack whole-scene-acceptance --trajectory whole-scene-REVIEW

python3 dev/whole-scene.py --trajectory whole-scene-REVIEW \
  --profile bliss --quality authored --condition day --output NEW_OUTPUT
python3 dev/whole-scene-report.py NEW_OUTPUT
python3 dev/whole-scene-mutation-check.py NEW_OUTPUT
```

The driver saves its exact plan and hashes, then invokes the existing restoring
probe engine. Outputs must be new directories. Choose `native` or `bliss`,
`day|dusk|night|rain`, `--motion`, and `--view composition|underwater|vista`.
The underwater camera eye is in the one-block canary pond; this is a medium
composition control, not a swimming/collision test. Vista and underwater views
have their own framing limits and do not replace the close composition view.

Bliss tiers are `baseline` (pack defaults), `authored` (`SSS_TYPE=3`,
`EMISSIVE_TYPE=1`), and `balanced` (authored plus 1024 shadow resolution and seven
filter samples). Every change is checkpointed and restored. Interleave tiers
at matched inputs before attributing a performance change. The balanced tier
trades shadow quality for potential cost savings; it is not an approved default.

The verifier checks plan/report/artifact hashes, dimensions, frame and shader
correlation, material cells, retained Gecko topology/controllers, expected
compensation inventory, restoration conflicts, endpoint continuity and counter
resets. Bliss probes additionally require positive physical draw deltas for
foreground, block entities, and applicable entity/particle producers, with
empty shader rejection/fallback maps. The mutation command verifies that eleven
corruptions of a real report are rejected without editing the original files.
It verifies evidence integrity and producer execution, not artistic quality or
independent pixel/depth reconstruction.

## Timing interpretation

Measure after capture encoding completes. Use compact metric boundaries and
GPU histogram deltas from the same generation; do not compare cumulative totals
from different process uptimes. A frame percentile is reported only if its
600-frame rolling window fits wholly within the measured interval. GPU
percentiles require at least 100 delta samples and positive timer results and
are reported as fixed-histogram upper bounds. Zero/underpowered timers remain
incomplete. CPU-observed frame/draw wall time is not isolated CPU execution time.

The short probe intervals do not establish global p99, exact hitch counts,
long-duration memory behavior, remote loading or the natural capstone target.
Copies, readback and PNG encoding are recorded separately from measurement.

## Sustained workload and cancellation

Create a plan with `--plan-only --profile bliss --quality authored`, then run the
bounded utility from the installed play classpath:

```sh
java -Dminosoft.project="$PWD" -cp 'util/play/build/install/play-util/lib/*' \
  WholeSceneSoak whole-scene-REVIEW NEW_PLAN/plan.json 1800 NEW_SOAK_OUTPUT
```

The utility uses `AgentDebugRuntime` and a client mutation lease. It retains one
pinned connection, presentation/Iris journals, guarded stage removal, actor and
held-item cleanup. It warms the scene and rejects missing physical foreground,
entity, block-entity or translucent-particle draws before measurement. It keeps
the bounded particle alive with a named ten-second refresh workload, samples
compact metrics and entity state, and captures detailed substrate state only at
measurement boundaries. Pose conflicts abort measurement; cleanup preserves an
unexpected pose or changed stage. SIGTERM interrupts the owned main thread and
runs cleanup with a separate 60-second deadline. A cancelled run remains failed
even if restoration succeeds.

The 10-second samples contain rolling frame windows; they do not constitute a
complete distribution of every frame across the soak. Report observed rolling
p95, mean frame interval, GPU histogram deltas, sample count, sampling gaps,
terrain failure/byte deltas and resource accounting separately. A successful
30-minute execution alone is not full LANTERN-4/M5 performance acceptance.

Run `python3 dev/whole-scene-soak-report.py NEW_SOAK_OUTPUT` after retaining the
exact input `plan.json` in that directory. It verifies all 180 samples, producer
controls, correlation and restoration and reports rolling-window coverage gaps.

At handoff inspect restoration results, sample the final pose/presentation,
stop the owned client/parent and confirm status. Preserve failed/cancelled
attempts and source identities. Human review and ordinary asset approval remain
separate from these consumer diagnostics.

## Natural-world A/B captures

Use a closed-source snapshot and an owned mutable server copy. At an established
pose, run `python3 dev/whole-scene-environment.py --trajectory
whole-scene-environment-REVIEW --condition day --output NEW_OUTPUT`, followed by
`python3 dev/whole-scene-report.py --environment NEW_OUTPUT`. Dusk and night use
the same command. This runner retains exact input provenance, enables the profile
before applying its options, captures both presentations, and restores its journals.
It neither places diagnostic geometry nor teleports the player. Captures supply
composition evidence, not steady-state timing, temporal fidelity or human approval.

See the [executed checkpoint](../evidence/2026-12-08-whole-scene-cross-sectional.md).
