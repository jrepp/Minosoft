<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Mekanism acknowledged automatic output

LOADOUT-7 remains active. This checkpoint adds automatic item output for the 45
adapted processors/factories and gas output for the Electrolytic Separator.
Complete Mekanism compatibility remains unproven.

## Source boundary and neutral presentation

Ejection flags are absent from ordinary reduced block updates. The original
`TileComponentConfig` instead appends Boolean menu trackers when the client
requests `CONTAINER_TRACK_SIDE_CONFIG`. `MekanismEjectionDefinition` captures the
pinned source's exact family order and controllable subset; all source enum
numbers and packet envelopes remain in the NeoForge edge.

`MachineEjectionState` freezes at most eight normalized domain flags before
publication. Common `MachinePortControl` exposes subscription, acknowledged
state and toggle requests. The shared port panel displays Auto output only for
the selected controllable domain after its state arrives. Requests never predict
the toggle, and source-disabled capabilities are unavailable. Its height and
the following redstone controls adjust together, preserving hit regions.

The existing source property decoder now records independent offsets for upgrade
and side-config extensions. Either extension can be requested first, and partial
or malformed packets preserve the accepted screen snapshot. A shared command
lock serializes schema allocation and subscription sends across both services;
a latch-controlled concurrent test proves that a second allocation waits until
the first request is on the wire. Subscription state remains bound to its owned,
synchronized menu, live connection, source block and adapter generation. Menu
closure disposes the remote container; adapter retirement withdraws controls.

## Original-code corpus and checks

The opt-in `EjectionMenuObservation` exporter uses original ConfigInfo metadata,
trackers and PacketEjectConfiguration serializers. It exports both subscription
orders, original initial/disabled/enabled flags, combined updates and upgrade
extensions. All 45 hosts pass both orders: 224 Boolean bindings and 92 exact
toggle command comparisons covering 46 controllable host/domain pairs. Ordinary
energy, fluid and input-only chemical domains are not exposed as eject controls.
The corpus also covers malformed Boolean rollback, duplicate subscription
rejection, no prediction, disconnection, replaced blocks and retired owners.

Java 25 validation passes: 208 integration checks across 60 classes without
skips, 3,354 root tests with 804 optional skips, and 116 launcher checks. There
are no failures or errors. Helper/main compilation and immutable installation
pass. Guardrails cover 4,724 sources at the unchanged 361 accepted-debt entries,
plus four compliance matrices, 41 rows and 46 pinned artifacts. No baseline or
suppression adjustment was used.

## Native original-authority checks

The isolated mixed Core+Generators+IE authority 44047 and final native probe
52153/generation 16 used `ejection-ordered-20261211`. Earlier prototype captures
are retained separately; the following checks were repeated on the exact final
binary subsequently adopted by the user.

Three prechecked air cells held a south-facing Smelter, charged cube behind it
and ordinary chest to its west. Source commands explicitly seeded one iron ore
and 100,000 J. The original Smelter completed one ingot at a cost of 10,000 J:
70,000 J remained in the cube and 20,000 J in the machine. LEFT item output was
enabled, but automatic output was off. An active 41-tick sample retained the
completed ingot and the chest remained empty. Clicking Auto output in the native
Item ports panel transferred exactly one ingot into the chest; the machine was
empty. A fresh native menu (window 2) retained the acknowledged enabled flag.

After compare-owned restoration of those cells, a Separator and recipient
chemical tank reused the fixture. Ten mB of water and 100,000 J were explicitly
seeded. The original server produced 10 hydrogen and 5 oxygen, retaining
98,000 J. LEFT primary gas output was enabled but ejection was off. A second
41-active-tick sample held both products and left the recipient empty. Clicking
Auto output in Chemical ports transferred exactly 10 hydrogen; 5 oxygen remained
in the Separator. Fresh native window 4 retained enabled gas ejection. Recipient
NBT is source storage evidence, not chemical-tank native menu/render parity.

Six final saved PNGs pass ImageIO checks for all 237 visible slot borders and six
Inventory labels at 1928x1118 and scale four. Each bounded label region contains
1,816 white pixels. The retained oracle uses origin (612,211) and border RGB
0x3a404d, with three 39-slot Smelter and three 40-slot Separator captures. No GUI
buffer defect or repair is claimed; preview impressions are not a pixel oracle.

Both fixtures' three cells were compare-owned restored and verified as air.
Probe inventory was empty, advancements revoked and spawn pose restored. The
immediate post-kick list still showed the disconnecting probe; the subsequent
RCON stop guard required a zero-player response and succeeded. The source log
records departure before stop and graceful saves. Both prototype/final probes
and the isolated authority exited, and the trajectory has no live debug endpoint.

## User adoption and remaining scope

Core+Generators trajectory `mekanism-solar-20261210` now runs client
54098/generation 14 on the final distribution. Main JAR SHA-256:
`a5c45917405142b411964f9926dcadf0b7f90e47da369ae22626949f53f28c16`.
Authority 6148 was not restarted. Native inventory's 16 occupied slots and player
pose match exactly. Complete source Inventory, EnderItems, Pos, Rotation, UUID,
Health, XpLevel, XpP, SelectedItemSlot, playerGameType and Dimension match
before/after. The client is negotiated and render-ready; previous client 40542
exited. Fabric island client 27900 remains render-ready and was not mutated.

Raw evidence resides under
`~/Library/Caches/Minosoft/modpacks/inspection/`, prefix
`neoforge-ejection-`. Final native captures/receipts use `neoforge-ejection-final-`;
the corpus is `neoforge-ejection-original-20261211`. The acceptance JSON hashes
the manifest, source, drivers and retained evidence. No human approval is implied.

Automatic-output policy is corpus-qualified on all 45 hosts. Actual item/gas
transfers are native-qualified on the Smelter and Separator respectively.
Security controls, more machine menus, tool/module behavior, tier shell colors,
broader IE and local simulation, arbitrary source-mod execution and combined
loader authority remain incomplete. The adapter continues to report partial.
