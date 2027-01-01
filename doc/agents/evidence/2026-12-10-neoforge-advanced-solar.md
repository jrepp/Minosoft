<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: Advanced Solar Generator menu and power

The exact Advanced Solar Generator menu now opens through the same native
machine container, screen and Solar tracker decoder as the basic generator.
Previously its distinct source menu identity was explicitly rejected. The
adapter supplies the source identity and synchronized advancedSolarGenerator
capacity; the engine and GUI gain no loader-specific branch. This extends the
[Solar checkpoint](2026-12-10-neoforge-solar-screen.md).

## Boundary and source contract

Pinned source b66db9e2592b7f848b1379521926c3e17a965223 has Advanced Solar extend
TileEntitySolarGenerator. Its menu has the same eight trackers: access record,
security mode, redstone mode, received energy, stored energy, sees-sun flag,
maximum output and produced energy. Both share two hidden muffling upgrade slots
and one visible energy item slot. The source base validates the matching loaded
block and menu identity; a basic Solar block cannot authorize an Advanced menu.

MekanismGeneratorConfigurations now retains an optional distinct advanced storage
capacity per session. Missing configuration prevents opening, with no guessed
fallback. Positive canonical decimal joules accept up to four fractional digits
and the source unsigned FloatingLong maximum. BigInteger ten-thousandths retain
that maximum throughout storage, received energy and rates. Solar's existing Long
constructor/capacity callback remains supported. Shared MachineScreenSnapshot
carries received energy in its typed wide input-rate field rather than narrowing
it into a generic Long property. Parsing completes before session config changes;
duplicate, malformed, oversized and out-of-range data reject.

The adapter's shared placement/interaction declaration now includes the advanced
base block. This qualifies facing prediction, not native survival placement,
complete bounding-block prediction, acquisition, mining or drop behavior.

## Verification

Java 25 default unit suite: 3,288 cases, 2,484 passed, 804 explicit optional skips,
no failures. Eight configured integration cases pass without skips and cover the new
capacity parser, original Solar and Heat behavior, exact two-module preparation
and ownership, and placement facing for all twelve declared interactive blocks.
Advanced menu tests cover absent config, wrong source block, unsigned-maximum
storage/input, native slot layout, sun and production updates, malformed-update
rollback and owned close. Config parser checks cover missing capacity, duplicate
keys, unsigned maximum, oversized input and invalid decimal/type/range values.

## Native reference evidence

The normal managed client connects to the original pinned Core/Generators server
at 25568, trajectory mekanism-solar-20261210, actor NeoForgeSolar. Negotiation
retains 24 registries, 29,360 states and ten configs with no failure. In verified
air, explicitly granted fixture blocks put Advanced Solar at (6,100,0), a receiver
Smelter below at (6,99,0), and a temporary standing block at (6,99,-4). The fixture
uses command-created base blocks, not a claim of native placement or source
bounding-block construction. Native interaction opens the Advanced Solar screen
showing 200,000 J capacity and 537.6600 J/t maximum output. The original server
fills the receiver to 20,000 J without injected energy or progress.

A temporary stone roof across all nine panel-check positions changes sees-sun
from one to zero and stops production. A newly granted empty tablet inserted by
native clicks receives the generator's exact 200,000 J, leaving zero stored.
Removing the roof restores production; a replicated sample reports 150.2100 J/t.
Native HIGH redstone mode then halts generation/export. The temporary tablet is
returned to inventory with 275,432.3900 J. Native clicks insert one explicitly
granted raw iron into the receiver, produce one iron ingot and collect it. The
receiver falls from 20,000 to 10,000 J: exactly 10,000 J recipe cost with generator
export disabled. Framebuffer captures verify the native screen and contents;
these are consumer evidence, not full upstream screen pixel parity or human
approval. No performance inference is made from frame counters or screenshots.

Client rejoin preserves the complete authoritative fixture NBT and player
inventory byte-for-byte, including HIGH mode, the charged tablet, collected ingot
and the receiver's remaining 10,000 J. The updated decoder reopens the Advanced
menu with the same limits and typed input rate. This is client rejoin, not a new
server-restart or disk-persistence qualification. The test client stopped without
errors in its recorded shutdown interval. Final updated client parent 61825 /
JVM 63625 is joined and render ready.

Targeted cleanup removes only the two granted test items, both source fixture
blocks and the temporary standing block. All 22 fixture/panel/roof positions are
air again. Original full inventory and three original block NBT responses match
before/after exactly. Player pose, health/mode, dimension, frozen clear noon,
presentation overrides and shader state match. No server config was changed.
The separate grounded Fabric island remains ready on its original parent 27771 /
JVM 27900. Guardrails cover 4,545 source files with the unchanged 361 accepted
debts, four matrices, 40 rows and 43 pins. Whitespace and newly added document
links pass. An overlapping play preparation initially caused a partial-JAR read
during verification; preparation completed and verification was rerun serially.

Raw local evidence lives outside source under the inspection cache with prefix
neoforge-advanced-solar-. Full support remains PARTIAL: further generator/machine
menus, acquisition/crafting, source bounding prediction, security/upgrades,
complete shader/model fidelity, native transfer transactions and second-mod
interoperation remain open in the [backlog](../backlog/loader-neutral-mod-adaptation.md).
