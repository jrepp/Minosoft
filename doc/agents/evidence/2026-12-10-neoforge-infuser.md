<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Native Metallurgic Infuser checkpoint

Workstream: **LOADOUT-7**. The exact original-server Infuser now opens through the
native machine screen, displays replicated infusion identity/quantity, accepts
recipe inputs and redstone fuel through native inventory actions, processes two
Basic Control Circuits, and returns them to the player's inventory. The result
survives client rejoin. This is granted-fixture gameplay evidence, not survival
acquisition, machine crafting, world reload or full-pack completion.

## Shared boundary

`MachineChemicalState` carries a storage ID, domain, chemical identity, amount
and capacity independently of fluid tanks or electrical energy. It rejects
invalid IDs, negative/over-capacity amounts and nonempty anonymous contents.
`MachineScreenSnapshot.chemicals` bounds and validates the unique storage list.
These are replicated presentation states; no new authoritative chemical
storage/transfer or cross-domain conversion API is claimed.

The common `MachineChemicalPanel` renders chemical labels, quantities and gauges
and exposes their tooltips through the native machine screen. It retains rows
and unchanged GUI geometry; close retires active gauge poppers through the
existing lifecycle. It knows no NeoForge property ordinals or Mekanism renderer
classes. This checkpoint qualifies one infusion store at the captured 1928×1118,
GUI-scale-4 window. Small-window and multi-chemical layout acceptance remain open.

`NeoForgeMachineAdapter` supplies the six-slot source layout: hidden upgrade
slots 0/1, infusion 2, item input 3, output 4, energy 5, then 36 player slots.
Native placement prediction, interaction consumption and source mining profiles
also recognize this newly supported block through the existing contribution
set. Native placement/harvesting of this particular machine were not exercised.

## Pinned source schema

Mekanism 10.5.20.41, source `b66db9e2592b7f848b1379521926c3e17a965223`,
NeoForge 20.4.253. `MekanismInfuserProperties` translates these fifteen trackers:

| Indices | Source meaning |
| --- | --- |
| 0–2 | Security frequency, security mode, redstone mode |
| 3 | Infusion stack; fixed capacity 1,000 |
| 4–7 | Last energy received, capacity, cost per tick, stored energy |
| 8–12 | Five ordered recipe error flags |
| 13–14 | Operating and required ticks |

The source hierarchy is `TileEntityMekanism` → recipe machine → progress machine
→ Metallurgic Infuser. `ChemicalStackPropertyData` has a presence byte before
its stack, unlike direct recipe-stack serialization. The first live open caught
that distinction: the initial synthetic fixture omitted the byte. The corrected
source-edge decoder validates the byte, reuses the existing bounded stack
codec for populated values and handles source `LONG` amount-only updates.
Unknown registry IDs, wrong types, invalid amounts, duplicate fields and malformed
payloads reject before replacing accepted state. A size update cannot invent an
unknown chemical identity.

The final native open synchronizes all fifteen trackers: 20,000 J capacity,
50 J/t operation cost, 200 required ticks and the named infusion store. Loader
and source packet details remain at the adapter edge.

## Native recipe and accounting

Separate creative actor `NeoForgeInfuser`, trajectory `mekanism-infuser-20261210`,
began with an empty inventory. The original Generators server at 25568 stayed
running. An explicitly created, empty Infuser at (0,100,-2), facing north, served
as the isolated fixture; the recorded prior block was air.

Pinned recipes establish:

- Four redstone dust convert to 40 redstone infusion units.
- Each Basic Control Circuit needs one osmium ingot and 20 redstone infusion
  units. Two osmium ingots therefore produce exactly two circuits.
- Each redstone fuel dust supplies 10,000 J. Two fuel dust supply 20,000 J.
- Two 200-tick operations at 50 J/t consume exactly 20,000 J.

Native gestures load infusion and osmium. At zero energy, the synchronized
machine remains at zero progress with the expected insufficient-energy flag.
Native redstone-fuel insertion starts processing. A first-operation sample at
148 ticks reports 12,600 J, exactly `20000 - 148 × 50`. The completed batch has
zero stored energy, empty infusion, empty input and two circuits in output.
Native pickup moves both circuits into hotbar slot 3. Original-server inventory
and empty machine NBT remain byte-identical across the subsequent client rejoin.

A separate attempted tablet path is **unqualified**. Gestures did not transfer
an NBT-granted charged tablet into the Infuser, including after rejoin. A plain
replacement tablet also did not transfer during the Solar charging attempt.
The cause is unresolved: these observations do not establish a capability,
codec or input-dispatch root cause. The fake-charge fixture was replaced with
one empty tablet on this test actor only. All tablet attempts are excluded from
the accepted energy ledger. The reference Solar stayed at its original 96,000 J.
Earlier Solar/cube checkpoints retain their own scopes and receipts; this fresh
actor discrepancy needs investigation rather than a broader charging claim.

## Automated verification and framebuffer gate

- `MachineChemicalStateTest`: chemical/domain separation, quantity/capacity,
  anonymous contents, ID, duplicate storage and list-size bounds.
- `NeoForgeInfuserIntegrationTest`: exact catalog/native container binding,
  slot identities, hidden upgrades, source presence envelope, complete and
  amount-only updates, type changes/clearing, bad payload rollback, lifecycle
  cleanup and no synthesis of a chemical from an amount delta.
- `MachineContainerScreenIntegrationTest`: neutral test-domain chemical gauge
  changes, retained idle mesh identity, existing screen updates/close/reopen.
- Existing three processors, Solar, five cube tiers, Fabric machine screens,
  Fabric registry synchronization, and core/two-module pack publication/rollback
  regressions pass on Java 25.
- `MekanismInfuserCaptureIntegrationTest`: accepted native PNGs plus saved
  replicated state and original-server receipts. At 40/1000, the 544-pixel
  chemical track fills exactly 22 pixels; at empty it fills zero. The processing
  capture has 354 energy pixels and 111 progress pixels. Finished/rejoined
  captures return these gauges to zero and retain visible circuit output/pickup.
  Snapshot and framebuffer samples occur at different ticks; their different
  intermediate energy values are not a synchronization failure.

This is ordinary OpenGL consumer evidence, not upstream UI pixel parity, human
approval, performance evidence or a global memory-lifecycle claim. Rejected
initial opens and unsuccessful tablet attempts are preserved separately.

## Cleanup and remaining scope

The emptied fixture block is removed with a guarded original-server command;
the native loaded block sample again reports air. Test actor inventory retains
one empty tablet and the two produced circuits; its client is stopped.
The normal Solar session is restored at endpoint `client-18964-1-3fb83a3d`,
joined/render-ready, original creative pose (0.5,100,-3.5), yaw 0, pitch 4,
sixteen-item inventory, clear frozen authoritative noon, no presentation
overrides and built-in shaders. The main Fabric crescent island remains a
separate untouched session.

Native tablet insertion/charging on the new actor, chemical buffer persistence
through a server restart, Infuser acquisition/crafting and survival placement,
side/dump/upgrade/security controls, other chemical machines, responsive layout
acceptance, native transactions, managed NeoForge server provisioning and
combined-pack/cross-mod energy operation remain open. Full adapter completion
is not claimed. See the [delivery backlog](../backlog/loader-neutral-mod-adaptation.md).

Out-of-source artifacts live under the configured modpack store's `inspection/`,
prefix `neoforge-infuser-`: acceptance JSON, accepted/rejected PNGs, endpoint and
player snapshots, source-authority inventory/block receipts, source-state
samples, focused Java 25 test/build logs and structural/compliance guardrails.

The subsequent [tablet power checkpoint](2026-12-10-neoforge-tablet-power.md)
resolves the fresh-actor gesture discrepancy with checked cursor priming and
qualifies native Solar charging, Infuser discharge and an additional recipe
batch. The unsuccessful attempts above remain historical observations.
