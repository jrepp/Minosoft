<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: Wind Generator world geometry and rotor

The original Wind Generator terrain model deliberately inherits
mekanism:block/nothing: loading that resource alone cannot display its source
Java renderer. The exact adapter now normalizes its body and rotor into native
skeletal geometry. This extends the [Wind menu checkpoint](2026-12-10-neoforge-wind-screen.md)
and the earlier item geometry, without running NeoForge renderer classes.

## Translation before engine consumption

The adapter reuses the licensed pinned ModelWindGenerator box definitions and
original 128-by-128 wind_generator texture. Seventy-eight body quads and 48 rotor
quads become one native mesh and two transforms. World placement applies the
source's one-block vertical difference from the item basis, horizontal facing
rotation and rotor pivot (0.5,4.5,0.5). The source edge supplies source identities,
mesh coordinates, poses and bounded extents; the engine sees native skeletal
models and block-entity contributions. Empty terrain geometry stays empty.

PosedSkeletalBlockEntityRenderer owns a BakedSkeletalModel and retained instance,
uses the native skeletal lightmap shader, and retires its resources through the
normal block-entity cache. Preparation drop, repeated close, successful upload
and failure cleanup retain native ownership rules. This opaque route uses normal
world light, alpha cutoff and transform uniforms rather than the full-bright
translucent energy-core path. Inspection reports the native model and retained
bone matrices through existing scene captures.

Source state supplies facing and activation. Rotor speed is the pinned height
rule: 32 degrees per client tick times (base Y + 4 - minimum Y) / physical world
height. A retained 20 Hz visual clock accumulates whole and fractional ticks,
independent of draw frequency and world simulation distance. Inactive/paused
intervals and backward-clock rebasing do not catch up rotation. Double precision
retains phase internally; bounded modulo arithmetic precedes multiplication.
A native pose trace rejected an earlier implementation that advanced only the
interpolation fraction when ordinary world ticks did not reach the fixture.
The final clock has explicit sparse-versus-frequent-sampling regressions.
This is visual animation, not local power simulation or persistence of a
server-owned rotor phase.

## Bounds and ownership

BlockEntityRenderBounds is a finite, ordered, bounded local extent. Wind supplies
the source conservative bounds from (-2,0,-2) through (3,7,3). Loaded visibility
collects these models independently of terrain-section frustum/occlusion results,
while preserving column admission and loaded-resource ownership. Incremental
insertion and complete visibility snapshots deduplicate model identity; removing
the parent section removes its independent submissions. Terrain geometry keeps
its existing culling. Collection happens during visibility updates, not by
scanning world blocks during each draw. Shadow-fringe behavior under external
shader packs remains unqualified.

## Verification

Java 25 unit suite: 3,294 cases, 2,490 passed, 804 explicit optional skips and no
failures. Twenty-six configured integration cases pass without skips. Structural
guardrails cover 4,558 source files with the unchanged 361 accepted debts and
four compliance matrices / 40 rows / 43 pins.

Focused checks cover all 24 source active/facing/fluid states, the original empty
terrain parent, two-transform baking, source extents/UVs/pivots/facings, malformed
bounds and clock values, whole-tick accumulation, pause/inactive/reset behavior,
resource upload/drop/repeated cleanup, and upper-model visibility without duplicate
submission. The configured broader suite also covers existing chunk publication,
source pack lifecycle, Wind items/menu and cube world models. Native evidence and
restoration receipts are recorded under the inspection-cache prefix
neoforge-wind-world-. Fixture CPU results, consumer pixels and human approval
remain separate.

## Native consumer acceptance

The final managed client joins the original Core/Generators authority at 25568,
trajectory mekanism-solar-20261210, actor NeoForgeSolar. Negotiation remains
24 registries, 29,360 states and ten configs without failure. No upstream Java
renderer is loaded. A temporary command-created Wind base at (6,110,0), a cover
at (6,115,0), and standing blocks at (6,111,-10) and (6,117,-10) occupy verified
air. This is a renderer fixture, not native survival placement or source bounding
construction. No inventory items, energy or progress were granted in this slice.

The final original-texture body and rotor are visible. Native scene matrices
sample rotor angles 273.9331, 290.8466 and 358.9508 degrees. Capture intervals
include complete revolutions; wrapped phase deltas agree with the reference
height rule to less than one degree. This checks visual clock behavior, not
performance or fixed-phase upstream pixel parity. The earlier fraction-only
trace is retained as rejected diagnostic evidence; final-* consumer captures
qualify the corrected clock.

In the fixed 370-by-400 rotor crop, the corrected active pair changes 10,875 pixels
when any RGB channel changes by more than two intensity levels. After the replicated inactive state
settles, two captures change zero pixels and retain identical bone matrices.
A matched-geometry daylight/night check samples 11,852 model pixels in the body
crop: mean RGB intensity falls from 129.8114 to 36.9833. This verifies actual native
lightmap response. Server time is then restored to frozen clear noon (6000).
All four facing captures report the expected source facing and transformed
forward axis through the existing native scene inspector.

The upper-only camera still displays one current renderer while the parent
terrain's occupied bounds are entirely below the frustum. The loaded block dump
bounds the parent's maximum Y at 111 and maximum Z at 2; the most favorable
projected vertical coordinate is -1.07049, below the viewport. This independently
supports the overhanging-model route rather than relying only on its metadata.

At an unchanged camera pose, stable before/after GPU ledgers across removal of
only the Wind model show two fewer buffers and one fewer vertex array. Every
other live resource count is unchanged. The entity and visible renderer disappear.
This supports normal native model retirement; it does not qualify complete
session/generation hot replacement or every GPU failure path.

## Restoration and evidence boundaries

All eight fixture/cover/standing positions are air again. The complete original
inventory and three original machine/cube NBT responses match before/after
exactly. Dimension, health, creative mode, frozen clear noon, presentation
settings and shader state match. A heading change during the first launch was
observed before any fixture mutation; the later stable pre-fixture heading
(36.635925 yaw, 1.8070312 pitch) is the restoration baseline. The original and
later pose receipts are both retained. That settled pose is restored exactly.
No server configuration changed, no temporary item remains, and the native GUI
is closed. Final parent 17836 / JVM 22166 is joined and render ready. The grounded
Fabric crescent island remains ready on its original parent 27771 / JVM 27900.

Accepted local consumer files use neoforge-wind-world-final-* under the inspection
cache: original-resource framebuffers, scene/pose metadata, clock/pixel/bounds
acceptance, and stable GPU removal ledgers. The final acceptance JSON also records
tests, restoration and source hashes. ValidateWindWorldPixels.java measures the
recorded crops through ImageIO. Earlier non-final captures diagnose the rejected
clock and transitional stop frame; they do not establish final fidelity. These
consumer checks do not grant artistic/catalog approval or human visual approval.

Full Mekanism support remains PARTIAL. Exact upstream material/filter/shader
parity, native pause/stall phase parity, external shadow bounds, native survival placement/bounding construction,
full hot-reload/GPU generation replacement and cross-mod electrical interoperation
remain open in the [adapter backlog](../backlog/loader-neutral-mod-adaptation.md).
