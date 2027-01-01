<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Mekanism merged chemical storage

LOADOUT-7 remains active. All five original chemical tank tiers now expose native
storage menus, typed routing/ejection, redstone and noncreative disposal controls.
This advances the partial adapter; it does not establish complete Mekanism parity.

## Neutral contracts and exact quantities

`MekanismChemicalTankProperties` decodes eight original base trackers into the
shared screen snapshot. Gas, infusion, pigment and slurry remain distinct
resource domains. Their replicated quantities are signed 64-bit values, including
the creative tier's exact `9223372036854775807`; quantities do not pass through
floating point. A candidate containing multiple nonempty families is rejected
before publication. Amount-only updates retain the acknowledged chemical type.

`MekanismChemicalTankConfigurations` obtains each tier capacity from synchronized
server configuration. Investigation found that bundled Jackson TOML 2.22.0 reads
the decimal `9223372036854775807` as `6854775807`, including through its text and
BigInteger paths. The chemical capacity decoder therefore uses a bounded Jackson
syntax/duplicate/depth validation pass followed by NightConfig 3.6.4 for exact
numbers, matching the pinned reference server's parser. Both runtime parser JARs
match the reference JAR hashes. Tests cover custom capacities, decimal/underscore/
hexadecimal extrema, bad types, overflow, duplicate fields and oversized input.
Other configuration decoders are not changed by this checkpoint.

The five blocks reuse source port hosts with four chemical domains and the item
container domain. Chemical storage rejects an injected electrical side policy.
Item route purpose is independent of bidirectional container access; item
ejection is unavailable, matching the source. Each chemical family can eject.
Routing and ejection requests use existing owned-menu acknowledgement paths.
Tank types do not acquire processor upgrade controls or artificial energy state.

Common `MachineResourceDisposalMode` values RETAIN, EXCESS and ALL end source enum
handling at the adapter. The native Discard button sends a request and awaits the
original server; creative tanks expose no disposal control. Shared quantity labels
use compact engineering notation for large values while gauges/tooltips retain
exact integers. The port selector names distinct domains when several share a
kind, so gas, infusion, pigment and slurry are distinguishable without a source
branch in the screen. Two tank slots, 36 inventory slots and five equipment slots
retain original wire identities.

## Original-code fixtures and verification

`ChemicalTankMenuObservation` creates original menus without placing world blocks
and exports their slots, trackers, chemical states and original disposal command
serializer. It also uses the existing original port/ejection observers. The
retained corpus covers five tiers, 40 low/full chemical snapshots, 100 route
states, 450 exact route commands, 20 chemical ejection commands and 15 disposal
states. Each fixture's bytes and digest are verified before normal payload
dispatch. Tests include wide quantities, amount deltas, malformed mixed-family
rollback, unsupported energy rejection, absent tier configuration and retirement.

Final Java 25 checks pass: 211 integration checks across 62 classes without skips,
3,357 root tests with 804 optional skips and 116 launcher checks; no failures or
errors. Helper/main compilation and final immutable installation pass. Guardrails
cover 4,731 sources at the unchanged 361 accepted-debt entries and four compliance
matrices (41 rows, 46 pinned artifacts). No baseline adjustment was used.

## Native storage, transfer and disposal

Final native probe 84195/generation 19 joined isolated mixed Core+Generators+IE
authority 63048 using `chemical-tank-drag-cleanup-20261211`. Two prechecked air
cells held the source and recipient stores. Ingredients and quantities were
explicitly seeded for acceptance; this is not survival-earned production.

An empty carried basic tank was inserted through ordinary native mouse actions.
The source store's 1,000 hydrogen moved into the item. Native shift-click recovered
that filled item, and original player NBT retained exactly 1,000 hydrogen in its
gas attachment. Putting it into the other tank slot returned all 1,000 hydrogen
to storage. Native retrieval recovered one empty item; source NBT confirmed the
resource attachment absent. The test item was cleared only after recovery evidence.

LEFT gas output was enabled while ejection remained off. A 41-active-tick sample
held all 1,000 hydrogen. Enabling Auto output moved exactly 1,000 to the adjacent
store. Fresh native window 2 retained that route and acknowledged ejection state.
Freshly placed source/recipient stores then independently transferred 64 carbon
infusion, 64 blue pigment and 64 dirty-iron slurry through their selected native
domain controls. Source and recipient quantities were checked for every family.

Another fresh store held 1,000 hydrogen under RETAIN. EXCESS retained that low
quantity for 41 active ticks. ALL emptied it through original server simulation;
the next native request restored RETAIN. A creative tank separately displayed
exact Long.MAX_VALUE quantity and capacity, with no disposal control.

An initial attempt to reset loaded stores with empty NBT lists did not clear
their existing chemicals. The resulting incompatible fixture was rejected, and
the transfer/disposal checks were repeated with freshly placed stores. Those
initial probes remain diagnostic evidence, not accepted transfer results.

Sixteen final native PNGs pass 688 exact slot-border checks and sixteen Inventory
label checks at 1928x1118, GUI scale four, origin (612,211), border RGB 0x3a404d.
A world-only negative control fails the same oracle. An earlier item-hover capture
was occluded; the repeat parks the pointer before capture. Saved PNG pixels qualify
widget visibility; preview impressions are not an oracle or human approval.

## Dragged cursor cleanup

The first native run logged buffer leaks during item movement. Repeating with
`--debug-gpu-memory-leaks` and forced collection identified the index/vertex pair
allocated by `DraggedGUIElement.prepareAsync`. `DraggedManager` discarded the old
wrapper after placement without closing its mesh owner.

Dragged wrappers now enter the normal open lifecycle. Replacement/clear closes
the old owner immediately and schedules upload-storage release on the render
queue after asynchronous GUI preparation joins. A focused headless test loads
both old/replacement meshes, verifies retirement on replacement/clear, and rejects
late preparation. The final binary repeated all native storage workflows with
allocation tracing enabled. Two forced collections produced zero buffer-leak
warnings while that client remained render-ready. This is resource-lifecycle
evidence, not a performance measurement or a missing-widget buffer repair.

## Adoption, restoration and remaining scope

Both owned cells were compare-owned restored and verified as air. Probe inventory
was empty, advancements revoked and spawn pose restored. The guarded stop
transcript records zero players before the isolated authority's graceful stop.
All prototype, diagnostic and final probes exited; the trajectory's debug endpoint
is absent. Allocation tracing was confined to the isolated probe.

The live Core+Generators client is now 88371/generation 15 on the final binary,
main JAR SHA-256
`2bb13782cd506e3d671eb4ce94b6c19151acb49a1d78f210830a709fcc455972`.
Source authority 6148 was not restarted. All 16 occupied native inventory slots
and native pose match before/after. Complete source Inventory, EnderItems, Pos,
Rotation, UUID, Health, XpLevel, XpP, SelectedItemSlot, playerGameType and Dimension
also match. The client is negotiated and render-ready without allocation tracing.
Previous user client 54098 exited. Fabric island client 27900 remains render-ready
and was not mutated.

Raw evidence is under
`~/Library/Caches/Minosoft/modpacks/inspection/`, prefix
`neoforge-chemical-tank-`. Final native evidence uses the `final-` subprefix; the
corpus is `neoforge-chemical-tank-original-controls-20261211`. The acceptance JSON
hashes the source, corpus manifest, parser JARs, drivers and retained evidence.

All tier/family storage states and controls are original-corpus qualified. Physical
transfers are native-qualified on basic tanks, with a separate native creative
wide-quantity check. The later [model-lighting audit](2026-12-11-neoforge-model-lighting.md) corrects
the former chemical-visual gap: these original tanks are opaque shells with
tier-specific valve textures, and have no visible contents renderer. Security controls, additional machine menus and tool/module behavior, broader IE
and local simulation, arbitrary source-mod execution and combined loader authority
remain incomplete. The adapter continues to report partial.
