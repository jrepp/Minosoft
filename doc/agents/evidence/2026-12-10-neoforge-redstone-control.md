<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: native machine redstone controls

The supported Mekanism screens previously displayed replicated redstone mode in
diagnostics but provided no interaction to change it. Native machine screens now
show the authoritative mode and provide forward and reverse cycle controls.
This extends the [tablet/power checkpoint](2026-12-10-neoforge-tablet-power.md),
[processor checkpoint](2026-12-10-neoforge-electric-processors.md) and
[Solar screen checkpoint](2026-12-10-neoforge-solar-screen.md).

## Shared boundary

`MachineScreenSnapshot.redstoneMode` uses the source-independent
`MachineRedstoneMode` identity: IGNORED, HIGH, LOW or PULSE. A container has an
optional cycle request callback. The native screen consumes these host concepts;
no Mekanism channel IDs, enum ordinals or NeoForge objects enter the screen.
Existing contributors without a control callback retain their previous UI.

The exact pinned 10.5.20.41 adapter maps source DISABLED/HIGH/LOW/PULSE explicitly.
`MekanismRedstoneControl` writes PacketGuiInteract's INT kind (2), source action
35 or 36, the canonical 1.20.4 block position and zero extra argument, on
`mekanism:gui_interact`. These identities come from pinned source commit
b66db9e2592b7f848b1379521926c3e17a965223, not another loader version.
The upstream server chooses the next supported mode, including skipping PULSE
where unsupported. The client never predicts or commits the requested mode.

Commands require the same open and registered container, completed replicated
mode state, live PLAYING connection, adapter-owned state and the matching loaded
block. A quiescent registration-owned gate rejects retired callbacks and waits
for in-flight command submission before adapter state cleanup. No callback is
invoked while holding the adapter state lock. This is scoped command submission,
not a general security override or a live-generation migration guarantee.

## Checks

Java 25 default unit suite: 3,276 cases, 2,472 passed, 804 explicitly skipped,
zero failures. The configured integration suite has six cases without skips:
three processors, Infuser, Solar and the five-tier cube menu fixture.

Tests verify exact channel bytes in both directions, no optimistic state update,
explicit mode decoding, malformed-update rollback, missing block, disconnected
session, incomplete state, closed menu and stale container after retirement.
The existing Infuser, Solar and cube tracker/slot tests continue to pass.
Guardrails cover 4,525 source files and four compliance matrices, with the same
361 accepted debts and 40 rows / 43 pins. No baseline change in this increment.

## Original-server native acceptance

An updated Minosoft client joined the original pinned NeoForge Core/Generators
server at 25568 using trajectory `mekanism-solar-20261210`, actor NeoForgeSolar.
It negotiated 24 registries, 29,360 states and ten configs without failure.
Native button clicks and server block NBT agree on forward
IGNORED → HIGH → LOW → IGNORED and reverse IGNORED → LOW → HIGH → IGNORED.
This also verifies that unsupported PULSE is skipped by authority. Framebuffers
show the labels, both controls and the normal machine and inventory contents.

For gameplay, one raw iron was explicitly granted as a test input in empty
inventory slot 16. Solar was put into HIGH with no signal; its 96,000 J remained
unchanged during the recipe. Native clicks set the Energized Smelter to HIGH and
inserted that input. Across server ticks 664016–664241 (225 ticks, longer than its
200-tick recipe), progress stayed zero, input remained one raw iron, output stayed
empty and stored energy remained 20,000 J. Native forward cycling to LOW then
produced exactly one iron ingot and reduced the store to 10,000 J: exactly
50 J/tick × 200 ticks. No direct state injection changed redstone mode, progress
or energy during this acceptance.

The output was collected using native inventory clicks into test slot 16, then
removed by a targeted test-fixture cleanup command. All original inventory
entries, including tablet NBT, match the recorded originals. Both machine modes
were returned to IGNORED using native controls. Solar was allowed to refill the
Smelter to 20,000 J and itself to 96,000 J. Both machine inventories are empty,
progress is zero and no granted test item remains. The derived Smelter
`currentRedstone` cache changed from its historical 1 to 0 through ordinary mode
cycling; configuration, side arrays and stored resources are preserved.

Pose, clear frozen noon and presentation were restored. The native test client
stopped cleanly; a fresh updated launch is joined/render ready. The existing
Fabric crescent island remains on its original processes. Raw logs, snapshots,
authoritative data and framebuffers are outside source under the inspection root,
prefix `neoforge-redstone-`; the acceptance JSON records final endpoint identity
and comparisons.

## Remaining scope

Support remains PARTIAL. This does not add side configuration, security changes,
upgrades, other unsupported machine menus, crafting acquisition, arbitrary
NeoForge execution, local machine authority, cross-mod energy transactions or a
combined Fabric/NeoForge server. See the [loader-neutral backlog](../backlog/loader-neutral-mod-adaptation.md)
and [publication checkpoint](2026-12-10-model-contribution-publication.md).
