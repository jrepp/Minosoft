<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: original factory menus and native parallel operations

## Gap and shared representation

`mekanism:factory` was rejected by the previous machine adapter. The single
source menu serves all four tiers (3/5/7/9 lanes) and nine types: smelting,
enriching, crushing, compressing, combining, purifying, injecting, infusing and
sawing. Ultimate chemical factories also exceed the earlier 64-tracker ceiling:
they synchronize 65 fields. These were missing gameplay surfaces even when
their blocks and item models loaded.

Shared `MachineProcessState` carries a bounded independent gauge and issue IDs.
`MachineScreenSnapshot` accepts at most 16 unique operations, optional sorting
state and an exact nonnegative 128-bit consumption rate. `MachineLayout` adds
bounded panel dimensions, inventory placement and process-gauge placement;
existing layouts retain their defaults. `MachineContainerScreen` uses those
common values for slots, bars, hit testing, tooltips and sorting controls. Wider
panels reserve enough left margin for the sidebar when space permits. None of
these engine/UI paths knows the source factory names or packet ordinals.

`MekanismFactoryDefinition` owns the pinned slot arrangement: two hidden upgrade
slots, interleaved lane inputs/outputs, an optional shared ingredient slot and
energy last. Output slots use the existing remove-only policy. Sawmills retain
two output slots per operation. All 36 block identities receive the existing
owned machine interaction contribution. The menu validates the actual loaded
factory block before opening. Commands require the same block identity, current
owned synchronized container and active play connection; teardown retires them.

`MekanismFactoryProperties` translates source arrays to one atomic snapshot.
Access/security/redstone, optional chemical tank, four energy values, independent
progress/error arrays, measured usage, sorting and required ticks retain their
original ordering only at the source edge. The bounded common tracker decoder
now permits 128 fields and configurable infusion capacity. Tank capacities are
210 gas units or 1,000 infusion units per source lane. Native sorting emits the
pinned original INT/AUTO_SORT_BUTTON request (ordinal 8); state changes only on
authoritative source updates, without a predicted toggle.

## Original fixtures and automated checks

An explicit opt-in reference helper constructs unattached original block
entities and original FactoryContainer instances around an unjoined fake player.
It never places world blocks. Reflection, including private tracker/error fields,
is confined to the fixture helper. Production adaptation executes no Mekanism
Java. The helper is off unless `minosoft.reference.exportFactoryMenus=true` and
checks Core version and exact artifact SHA-256 before observing anything.
Each unique fixture directory publishes its manifest last, with initial/seeded
original `mekanism:update_container` payload lengths and hashes. Seeded progress,
per-lane errors, sorting and fractional energy are synthetic fixture values.

The seeded original export contains 36 layouts and 72 packets, 14,004 bytes total.
`NeoForgeFactoryIntegrationTest` opens every menu through ClientPayloadChannels,
compares all visible slot identities/coordinates/output policies against the
original layout, decodes each original packet and checks independent lane
progress/errors, exact fractional energy and sorting. Additional checks cover
chemical capacity/overflow rollback, invalid progress rollback, partial lane
updates, command bytes, source-only sorting acknowledgement, changed-context
rejection and owned cleanup. Shared screen tests verify nine separate gauge
hit targets, retained geometry through updates/idle frames, sidebar placement,
and geometry for every machine/player slot. The screen fixture now initializes
its empty atlas before constructing native buttons.

Java 25 root suite: 3,345 cases, 2,541 passing and 804 configured skips; launcher:
116 passing; broadened integration: 135 passing across 46 classes, no skips,
failures or errors. The later geometry-strengthened screen class passes all five
cases. Guardrails retain 361 accepted debts; no baseline tightening was run.
Logs and exact checksums are external under inspection prefix `neoforge-factory-`;
`neoforge-factory-acceptance.json` records pins, captures, validation and cleanup.

## Native source-authority runs

The isolated original Core/Generators server reused the stopped flat reference
world `mekanism-transmitters-reference`, ports 25572/25582. Only its private
reference-helper JAR was replaced after unlinking its earlier hard link. The
original user authority on 25568 (PID 6148) and its helper were untouched.

Four positions were verified air before placing owned fixture machines. Account
FactoryProbe joined a separate native client. Basic Smelting opened a three-lane
menu; its native sorting button produced a server-confirmed sorting=true. Three
iron ores processed to three ingots, consuming exactly 30,000 J. A primed pointer
and ordinary hotbar-1 gesture at output slot 3 transferred one ingot into player
hotbar 0, independently confirmed by source inventory/block NBT.

Ultimate Smelting progressed all nine lanes and produced nine iron ingots.
Ultimate Infusing tracked a 9,000-unit chemical tank, accepted redstone infusion,
ran all nine lanes and produced nine basic control circuits. Ultimate Sawing
ran nine lanes, produced 54 planks and two source-random secondary sawdust items
in its first run; all 18 output slots are represented. These are deliberately
seeded input/energy fixtures, with behavior executed by the original server.
The remaining factory variants have original layout/wire coverage, not separate
live recipe execution claims.

The final candidate `build/install/minosoft-hot-reload/factories-accepted-20261210`
was exercised separately as probe generation 3. Its native sawmill capture shows
all nine progress bars, outputs, the full sidebar and inventory. A synchronized
sample records 7/200 ticks in every lane and 450.0000 J/t measured consumption.
The captured inventory passed 144 border and 35 unoccupied-interior pixel samples
covering all 36 player slots. The one occupied interior is intentionally excluded.
Preview-scale apparent missing borders were not reproduced in direct pixels or
complete CPU geometry. Captures are native consumer evidence, not source-client
pixel parity, catalog grades or human approval.

All four fixture blocks were compare-owned restored to air and verified. Probe
inventory was cleared, advancements revoked and the probe disconnected. All
three probe client processes exited, and the isolated authority saved/stopped
with zero players. No fixture blocks or items were introduced into the user's
world.

## Adoption and remaining limits

The original user authority stayed running at PID 6148. Previous client 62606
was gracefully disconnected only after a fresh pose/inventory observation; its
process exited before the new client joined. Native client 41758, trajectory
`mekanism-solar-20261210`, generation 4, now uses the accepted isolated distribution.
Main JAR SHA-256 is
`4cc31a0f3947dc3b1313e203c62c6e5840c65b45ea66c6c8183a723563a9421c`.
It is joined/render-ready, with the same position, rotation, health/game mode and
all 16 occupied inventory slots including stack data. No teleport or inventory
mutation was issued to this account. All 24 registries and 10 configurations
negotiate, mapping 29,360 states without failure; mod availability remains partial.
The Fabric/Naturalist island is observed only and stays joined/render-ready.

Factory upgrade/configuration panels, complete chemical/side-control screens,
other Mekanism menus/machines, full item/module behavior, formed multiblocks,
native cross-mod energy execution and IE activation remain incomplete. This is
remote-authoritative factory operation through shared native presentation, not
local Mekanism simulation or a combined Fabric/NeoForge server. LOADOUT-7 remains
open. Preserve the accepted isolated distribution while its user JVM lives.
