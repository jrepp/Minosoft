<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: Processor and factory energy ports

All nine adapted single processors and all 36 factory variants now expose the
existing source-neutral MachinePortControl API. This extends energy-cube controls;
it does not introduce source-specific engine or screen branches. Processor sides
support input/disabled only. The source boundary owns componentConfig.config0,
RelativeSide, MekClickType, TransmissionType and PacketSideData interpretation.
The normal external NeoForge loader owns 45 additional block-entity factories
alongside its existing presentation contributions.

MekanismProcessorBlockEntity publishes immutable accepted policy only after a
complete bounded six-side update. Missing or unrelated tags retain known state;
partial side arrays leave control unavailable. Malformed/unsupported modes reject
before publication. Cubes and processors share a source-edge host interface; the
existing command owner enforces current owned/synchronized/open menu, connected
PLAYING session, matching loaded block and known policy. Requests never predict
new policy. Owner retirement rejects further calls. Engines and tools consume the
same typed energy domain and modes as before.

## Shared screen composition

Machines with chemical/fluid/thermal resources and energy ports now provide a
shared sidebar switch: Energy ports opens port controls, Resources returns to
the resource gauges. Redstone/sorting placement follows the visible page, and
rendering and hit testing use the same offsets. This avoids overlapping controls
or an excessively tall combined sidebar. Machines without resource gauges retain
the existing direct port panel.

## Original-source and regression checks

The opt-in pinned reference helper observes all 45 original machine instances.
Each records initial, bottom-disabled and restored reduced update tags through
original PacketUpdateTile serialization, plus three original bottom-side
PacketSideData commands. Thus 135 state payloads and 135 command payloads are
retained with byte counts/SHA-256. Original source commit is
`b66db9e2592b7f848b1379521926c3e17a965223`. Existing factory, upgrade and fluid-tank
corpora remain distinct; the generic reference payload writer is shared.

All 45 replay cases verify acknowledged native policy, exact outbound bytes,
no prediction, malformed-tag rollback, unrelated/partial tags, disconnected and
replaced blocks, duplicate owners and retirement. Common GUI checks exercise
both sidebar pages, matching hit targets and uploaded geometry counts across
page-size changes. Final Java 25 checks passed: 202 integration checks across
56 classes, zero skips/failures/errors; 3,351 root tests with 804 optional skips
and zero failures/errors; all 116 launcher checks. Guardrails passed 4,716 source
files at the existing 361 accepted-debt entries, with four compliance matrices
(41 rows/46 pinned artifacts). No baseline adjustment was used. Helper and
immutable native distribution builds passed; git diff --check passed.

## Native original-authority acceptance

The isolated Core+Generators+IE authority 4050 and native client 38186/generation
12 used the normal external-pack frontend. A source-seeded Basic Energy Cube
below an empty Energized Smelter held 100,000 J while the bottom input was disabled;
a 485-tick sample retained zero smelter energy and unchanged cube energy. Native
UI next enabled bottom input: source and screen confirmed 20,000 J in the smelter
and 80,000 J remaining in the cube. Native previous disabled it again. A fresh
second menu retained the disabled policy and stored energy. This is source-
authoritative transfer, not local engine simulation or a processing recipe.

A separate Infuser fixture verified resource -> ports -> resource switching in
the native screen. The initial impression that inventory widgets disappeared
was a mistaken reading of the displayed preview. Direct ImageIO checks of the
saved PNGs prove all 40 slot borders and the inventory label on every page:
120 slot checks and three label checks, with a same-pose world-only negative
control. The tracked capture integration test preserves that oracle. GPU
readback independently found zero mismatches in the first 4,096 vertex words,
correct full index patterns, and expected draw bindings. **No GUI buffer defect
or buffer repair is claimed. Saved PNG pixels take precedence over previews.**

All three owned cells were prechecked, compare-owned restored (air at (4,-60,3)
and (6,-60,3); grass_block[snowy=false] at (4,-61,3)), then verified. Probe inventory
was empty, advancements revoked, and actor returned to spawn. The probe exited;
the isolated authority stopped after an explicit zero-player observation and
its zero-player RCON stop guard. The retired endpoint is absent.

## Adoption and evidence

The live Core+Generators trajectory mekanism-solar-20261210 now runs client
88184/generation 11 from immutable distribution processor-ports-20261211. Main
JAR SHA-256: `c1d93cc175877cb48431b6fef7df6cc7362b2e72240166e8d8ffc4bad3b7b926`.
Original authority 6148 was not restarted. All 16 occupied native inventory slots
match before/after, as do complete source inventory, ender items, position,
rotation, UUID, health, experience, selected slot, game mode and dimension.
The client is negotiated/joined/render-ready. The separate Fabric island client
27900 remains render-ready and was not mutated.

Raw evidence resides under ~/Library/Caches/Minosoft/modpacks/inspection/
with prefix neoforge-processor-ports-. Original fixtures are in
neoforge-processor-ports-original-20261211. The acceptance receipt hashes retained
artifacts and source files. Pixel checks are technical evidence, not human approval.

This qualifies energy-side controls on the 45 named machines by original packets,
with native power acceptance on the Smelter and screen composition on the Infuser.
Other machines are not individually native-gameplay qualified. Item/fluid/chemical
routing, eject controls, security, remaining machine/tool/module behavior, tier
shell colors, broader IE/local simulation and arbitrary or combined loader
execution remain open. The full goal remains active.
