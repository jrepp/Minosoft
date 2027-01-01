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

# Native agent probes

The compiled play utility exposes the authenticated debug channel through two
frontends: `./play.sh agent` runs MCP over stdio, and `./play.sh probe run FILE
--trajectory NAME --json` runs the same bounded experiment engine. Java 25 is
required. Bootstrap messages go to stderr; stdout is protocol-only in agent mode.
The adapter follows the MCP [stdio transport](https://modelcontextprotocol.io/specification/2025-11-25/basic/transports)
and [tools contract](https://modelcontextprotocol.io/specification/2025-11-25/server/tools).
It does not start a second game-control transport or evaluate shell/code.

## Resolve, inspect, run, collect

Start with `./play.sh status --json`. The MCP frontend offers:

| Tool | Purpose |
| --- | --- |
| `runtime_resolve {trajectory}` | Pin exact live client/server endpoint generations; return an opaque runtime handle and safe endpoint identities. |
| `debug_describe {runtime,operation,role?}` | Get an operation's schema, owner thread, effect, restoration and attachment contract. Legacy metadata is explicitly unavailable. |
| `debug_query {runtime,operation,role?,body?,inlineBytes?}` | Call a typed read-only operation. Default/max inline data is 8 KiB; larger data becomes an artifact. |
| `probe_run {runtime,plan}` | Start a named bounded plan, acquiring the client lease and the shared-server lease when required. Return immediately with a job handle. |
| `probe_status {job}` | Read terminal/progress state, restoration counts and report links. |
| `probe_cancel {job}` | Request cancellation; restoration still runs. |
| `artifact_read {artifact,offset?,length?,image?}` | Read at most 8 KiB of text, or explicitly request a PNG image. Only returned handles are accepted; hashes detect changed files. |
| `runtime_close {runtime}` | Close persistent connections after jobs terminate. |

One frontend allows four runtime handles, one active job, sixteen retained job
handles and 512 artifact handles. Each runtime reserves 48 MiB for data plus
16 MiB for reports. Endpoints never silently retarget a replacement generation.
Disconnect and render shutdown release connection-owned presentation/input state.
An operation deadline can still prevent restoration; the report records that
failure instead of claiming rollback succeeded.

A typical MCP exchange initializes with protocol version `2025-11-25`, lists
tools, resolves `small-survival`, describes `render.query`, then calls the query
with `body:{"sections":["summary","terrain"],"maxRows":16}`. Its correlation
record includes the actual frame and endpoint, graph, shader and world generations.
Use `expected` correlation fields to reject stale follow-up requests. Optional
`fields` selects at most sixteen object-only JSON pointers from the assembled
data while retaining correlation; unknown pointers reject explicitly.

## Checked inventory gestures

Pin the endpoint/trajectory and own the relevant input lease before driving a
GUI. `inventory.inspect {}` is a typed read-only client query with bounded native
inventory, hotbar mapping, floating-stack and GUI focus evidence. It contains
client state, including possible predictions; use independent authority receipts
when qualifying resource changes.

After opening a GUI, prime the pointer transition before the intended move.
`InputHandlerManager` intentionally consumes the first mouse event to suppress
a cursor-mode warp. Two ordinary `mouse_move` events to the intended point cover
that transition. Derive coordinates from the current window/GUI geometry, then
query `inventory.inspect`: verify raw/scaled position, expected opened container,
no floating stack, and an active path ending at the intended `ItemElement` slot.
Check its occupied stack and hotbar binding before sending the normal key
press/release or mouse action. Confirm both client state and authoritative
outcome afterward. `input.inject`'s count means events delivered, not a successful
slot action. Do not remove physical warp suppression to make a probe pass.

The [tablet checkpoint](../evidence/2026-12-10-neoforge-tablet-power.md) contains
an observed rejected/primed focus pair and a complete native charge/recipe ledger.

## Declarative plan contract

Plans have `schema:1`, a bounded identifier `name`, optional `maxDurationMs`
(default 120000, maximum 300000), optional presentation `reference`, and 1–64
named `steps`. Input is capped at 256 KiB, nesting at 16, retained inline results
at 4 MiB. Each operation has a deadline (default 5000 ms, maximum 30000 ms).
Restoration has a separate 60-second total deadline.

- `query` calls a read-only operation. Known observational v1 operations remain
  available in plans while legacy providers gain descriptors.
- `request` requires a `restore` operation. Compensation is armed **before**
  mutation and runs in reverse order. `restore.role` defaults to the request role.
- `await` polls an attachment-free status operation against `until` at 50 ms
  intervals. Use it for completion, never to repeatedly download images.
- `capture` is the existing immediate still-frame PNG operation. For motion,
  use render-owned capture scheduling and collect after input completes.
- `sleep` permits a bounded settling interval of at most ten seconds.
- `compare` takes two earlier image-producing step names as `reference` and
  `observed`: either immediate `capture` steps or indexed
  `render.capture.collect` results. Optional `region`, `pixelThreshold` and
  `flatGradientThreshold` fields select the measurement. It reuses
  `MotionNoiseAnalyzer` to report changed pixels and luma/flat-region residuals.
  It reads only hashed artifacts produced by the same runtime, limits each PNG
  to 16 MiB, and rejects images over 4,000,000 pixels before decoding. The
  metrics describe differences; camera motion, presentation changes and
  unresolved artifacts still need visual interpretation.

`assert` and `until` map JSON pointers to exact expected values. Bodies can use
`{"$ref":"/results/stepName/path"}` to consume a named result, with optional
integer `add` for frame offsets. References cannot execute expressions. A response
with an attachment is retained as `{result,artifact}`; an ordinary response is
retained directly. An optional restore `guard:{operation,body,match}` is useful
for observational preconditions, but its query/write pair is not atomic. Prefer
the native checkpoint operations or the server teleport's `expected` pose.

A `reference` captures presentation before applying its requested fields. Its
token is available at `/reference/token`. `probe.presentation` supports
capture/apply/inspect/restore for HUD, hitboxes, cloud/world-border/entity/particle/
arm suppression, time, weather and background throttling. Each changed field is
restored only if it still equals the probe's expected value. Clearing the GUI
stack is a separate transient action: use `visual.prepare-reference` according
to the live-runtime contract before visual diagnosis, and record that change.

`mods.iris.probe` journals enabled state and exact shader-option overrides;
`mods.distanthorizons.probe` journals the nullable DH override. These compare a
coherent provider configuration before restoration, preserving changes made by
another owner. Both use capture/apply/inspect/restore and connection-owned tokens.
Provider updates under a checkpoint can use `core.ping` as their immediate
compensation: the earlier checkpoint owns the eventual configuration rollback.
Server `world.teleport-player` accepts a full `expected` pose and compares it on
the same server tick as teleportation (0.01 block / 0.05 degree tolerance).
A conflict returns the current pose without moving the player.

## Motion, sources and attachments

`input.schedule` declares balanced key press/release events at absolute render
frames, followed by optional bounded `settleFrames` before its owned terminal
pose is recorded. Zero removes only that minimum render-frame delay; terminal
pose certainty still requires stable motion across simulation ticks.
`input.schedule.inspect` reports actual event frames and start/end poses;
`input.schedule.cancel` releases still-owned injected keys. Record independent
user input as a conflict rather than adopting that later pose as the probe's own.
Key codes use the `KeyCodes` wire names, such as `key_w` and `key_s`.

`render.capture.schedule` accepts at most sixteen targets, each with an absolute
`frame` and optional top-left `region:{x,y,width,height}`. Collection is separate:
`render.capture.collect {scheduleId}` returns status without pixels;
`{scheduleId,index}` consumes one ready PNG into the frontend artifact store.
Repeat reads of that index return metadata without pixels; reread the artifact
handle instead. Cancel schedules after collection.
Each target records requested/copied/readback frames, readiness, lateness,
backend, actual pose/render origin, authoritative world time/age, shader
fingerprint and publication state. A reference `timeOfDay` is a presentation
override; it does not rewrite the authoritative `worldTime` field.
Semantic targets require regions no larger than 256×256: `current_color`,
`current_depth`, `pre_hand_depth`, `distant_depth`, `hand_marker`, and `history`.
Their regions use source-texture pixels. `render.query` summary reports
`worldFramebufferWidth`, `worldFramebufferHeight`, and `worldFramebufferScale`
for the scaled world target; these coordinates are distinct from the window
`framebufferWidth`/`framebufferHeight` values.
The color/marker/history mapping is pack-specific; inspect source and boundary
metadata. Depth PNGs use a labeled 8-bit display conversion and retain raw float
min/max, nonfinite count, and up to 64 exact samples in `depthDiagnostics`.
`copyNanos`, `readbackNanos` and `encodingNanos` report CPU elapsed time around
each phase. Deferred GPU readback still has measurable overhead. A synchronous fallback is explicitly labeled.

`render.shader-source {program,stage}` returns the transformed source digest and
line count. Add `startLine` and `lineCount` for a window of at most 32 lines.
It explicitly identifies whether runtime texture specialization is included.
Use the operation descriptor for supported section and attachment selectors;
unavailable producers must be reported as unavailable rather than guessed from
an end-of-frame texture name.

## Repeatable experiments and evidence

The plans under [`acceptance/probes`](../../../acceptance/probes) run against the
current camera pose. Keep the client in creative mode and clear transient GUI
state first. The examples capture the full framebuffer (at most 4,194,304 pixels per target,
64 MiB total queued reservations). Oversized windows reject before allocation;
set an explicit smaller `region` in the checked plan for such a window.

```sh
./play.sh probe run acceptance/probes/shader-native-ab.json --trajectory small-survival --json
./play.sh probe run acceptance/probes/hand-history-dh.json --trajectory small-survival --json
./play.sh probe run acceptance/probes/material-biome-isolation.json --trajectory small-survival --json
./play.sh probe run acceptance/probes/motion-culling.json --trajectory small-survival --json
./play.sh probe run acceptance/probes/bliss-semantic-buffers.json --trajectory small-survival --json
```

The material plan targets the Bliss `SSS_TYPE` and `SWAMP_ENV` options; a different
pack rejects unavailable options. Motion restoration uses the scheduled path's
owned terminal pose. Movement or server/client skew that exceeds tolerance is a
restoration conflict, not permission to overwrite a later player position.

Each run saves a full JSON report, a small index and an editable evidence note
under `.run/probes`. Notes start with visual acceptance **unreviewed**. Inspect
representative image pairs, then copy durable conclusions and selected artifacts
into `doc/agents/`; do not commit raw lifecycle logs. Passing assertions establishes
contracts, not disappearance of the open terrain popping, DH gap or hand imprint.
Reports retain request/connection counts and elapsed time. Benchmark orchestration
with matched named workloads; do not invent token or performance savings.

The older checked scenario runner also reuses client connections across requests
and screenshots. Its existing explicit reload scenarios may select replacement
endpoints; the new probe runner is deliberately pinned for the entire experiment.

The shared named recipe catalog can be inspected with `./play.sh debug request recipes.inspect '{"prefix":"mekanism:nutritional_liquification/","offset":0,"limit":64}' --trajectory NAME --json`. This is a read-only native catalog query; prefix filtering does not select importer behavior. Source-provided default-food descriptions require the updated optional reference helper, and zero matching rows on older helpers is expected. Named recipe IDs and recipe-book execution capability are distinct. See [generated-food evidence](../evidence/2026-12-11-mekanism-generated-food-recipes.md).

The [main helper rollout](../evidence/2026-12-11-mekanism-main-helper-rollout.md) supersedes the earlier zero-food-row main-helper limitation. The primary matching source now provides forty food descriptions. Resolve its current source/client identities from inspection `neoforge-main-helper-authority-launch.json` / `neoforge-main-helper-user-launch.json`; the old long-lived source PID 6148 has exited after a saved, backed-up helper update.
