<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.

  This program is distributed in the hope that it will be useful, but WITHOUT
  ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
  FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

  You should have received a copy of the GNU General Public License along with
  this program. If not, see <https://www.gnu.org/licenses/>.
-->

# Agent-native probe acceptance, 2026-09-07

The preceding rendering slice is committed as `856ec1b84`. This slice implements
all five requested tooling capabilities: native typed tools, persistent restoring
probe sessions, bounded correlated queries and attachment taps, render-owned
movement/capture scheduling, and reusable experiments with evidence reports.
The [guide](../guides/agent-probes.md) gives the invocation and contracts. The
[durable artifact index](artifacts/2026-09-07-agent-probes/probe-evidence.json)
contains selected original PNGs, hashes, capture metadata and comparison metrics;
it also separates successful probes from deliberate negative checks.

## Runtime and reproducibility

Live acceptance uses Java 25 on Apple OpenGL 4.1, the `small-survival` trajectory,
`distant-horizons-bliss` modpack, `standalone` content stack, creative mode and
1800×1000 framebuffer. The immutable pack view is
`63bc96772499560070c42c4b2a4408abfd7dd1bfc727d981261b1fe05c8e7cd5`.
Ordinary-play acceptance fixtures are absent. Camera-block sampling found 27
loaded air blocks around the camera, with skylight 15 and no block light.

The initial pose was `(1.2384954965289323, 77, -26.379936672934974)`, yaw
`67.00009`, pitch `7.7000103`, in `minecraft:overworld`. Baseline Iris is enabled,
Bliss v2.1.0 is selected, shader fingerprint
`470f848b4aef17276579e132370d27989171d3b4524fe3f91794e901c019da2e`, and DH is enabled
with no transient override. Visual plans capture presentation, pin midday/clear
weather, suppress HUD/entities/particles/clouds, and explicitly clear transient
GUI state. They restore journaled fields afterward. GUI clearing is intentional.
Capture `worldTime` is authoritative world time; the presentation pin is recorded
by the plan/checkpoint and must not be inferred from that field.

## Live contracts

- The native MCP frontend initializes, lists eight tools, resolves exact endpoint
  generations, describes operations, makes bounded read-only queries and closes
  its persistent runtime without stdout contamination.
- A summary/terrain query returned about 1.5 KiB: profile native distance 10,
  authoritative server distance 6, effective native distance 6; DH configured
  distance 128 and effective distance 11 at that boundary. These are different
  authorities, not a promise of 128 chunks of locally available terrain.
- A shader digest query returned 450 bytes for a 152,757-byte transformed fragment
  shader with 2,128 lines. A mismatched expected shader generation rejected with
  `not_ready` and an explicit changed-generation message.
- Shader/native, hand/DH and material/biome declarative plans passed and restored
  their settings. Scheduled framebuffer captures used `pbo_fence`, copied on the
  requested frame and read back on the next frame. The separate timings are CPU
  elapsed measurements, not GPU execution timings or a non-perturbation claim.
- Six 256×256 semantic taps succeeded: current color, current depth, pre-hand
  depth, distant depth, packed hand marker and history. Four targets shared one
  requested frame; the other two used the next frame to respect the four-copy
  limit. Source names and raw bounded depth samples accompany the PNG previews.
- Deliberate assertion failure and cancellation each restored the presentation
  checkpoint. A separate intervening background-throttle change produced a
  restoration conflict and retained the newer value; the test then restored its
  own change with the existing atomic expected-value operation.

The corrected scheduler now treats the configured frame delay as a minimum and
requires three distinct stable world ticks with near-zero physics velocity before
publishing a certain terminal pose, including when the minimum delay is zero.
The first motion attempt rejected an incorrect example key name before injecting
input. A subsequent attempt executed every press/release on its requested frame,
but exposed post-release inertia beyond the original frame-only settle interval.
The server pose comparison refused that stale terminal pose. These failures were
used to improve the shipped plan and completion contract, and are retained as
negative evidence rather than described as successful restoration.

## Visual conclusions and limitations

The probes validate debugging contracts; they do not fix the remaining pixels.
The matched shader/native pair still shows a broad native terrain gap. The
DH-enabled hand retains a pale terrain imprint, which disappears in the observed
DH-disabled image. Forward/backward captures show a substantial hill/tree pop.
Disabling the selected scattering/biome options does not remove the hand imprint.

The semantic previews prove the declared producer taps are readable. Packed
marker colors and clipped HDR history previews are diagnostic encodings, not
final displayed colors. Eight-bit depth previews collapse most distant depth
variation; use the accompanying raw float samples. The example plans wait for native queues to drain; they do not prove DH source
hydration or temporal-history convergence. A newly launched runtime can therefore
show different distant coverage and must not be called a pixel repair.
These samples do not establish
a specific pixel's last writer or prove the hand-history root cause. Section
visibility reasons remain conservative where the renderer does not expose an
exact rejection/submission fact.

Apple PBO/fence behavior is live verified. A second GPU/backend and the labeled
synchronous fallback have not been live qualified on this machine. Deferred
capture still has overhead; this work makes no renderer performance claim.

## Orchestration cost and checks

The [orchestration benchmark](artifacts/2026-09-07-agent-probes/orchestration-benchmark.json)
interleaves three matched eight-ping pairs. The old path starts eight processes
and connections; the persistent path starts one each. Median elapsed time was
1317.33 ms versus 268.76 ms. Inline output grew from 872 to 1184 bytes because the
probe returns evidence links. This is an orchestration benchmark, not measured
model-token savings.

The complete root, render-contracts, debug-core and play-util unit gate passed
2,575 reported tests with zero failures/errors and four skips before the final small
validation fixes. The final complete play-util gate passed 72 tests. The
exact immutable Bliss archive planner check and the three server-distance
integration checks passed separately. The focused server teleport comparison
checks passed. Final follow-up validation is recorded below.

Final focused checks passed: `compileKotlin`, ten probe-runner tests (all six
shipped plans), seven scheduled-input tests including zero-delay settlement, and
twelve related render-query/framebuffer checks. Source-buffer dimensions are now
discoverable as `worldFramebufferWidth`/`worldFramebufferHeight` in `render.query`;
semantic crops use those pixels, while ordinary framebuffer crops use window
framebuffer pixels. Rejected source crops identify their actual dimensions.


## Final motion and runtime handoff

The final motion plan passed with all six compensations restored. Every scheduled
key event and all four moving captures executed at the exact requested frame;
readback completed one frame later, with no late target. The input report records
three stable ticks and an empty owned-key set. The server compared the settled
pose successfully and returned the player to the original pose recorded above.
The capture retention window now covers the potentially long ice-settling period.

The complete tooling build was relaunched against the saved Small Survival world.
The final semantic-buffer rerun passed with all three compensations restored;
a capture-only handoff probe also passed with all three checkpoints closed.
The final endpoints are `client-5918` and `server-5748` under parent `5709`, with
server ready, client joined/render-ready, and no external client process. Client and server are intentionally left running
in creative mode at the original pose, with Iris/Bliss and DH enabled, original
shader options and no transient presentation/provider/input overrides. The GUI
stack was cleared for visual inspection. No acceptance fixture was mounted.
