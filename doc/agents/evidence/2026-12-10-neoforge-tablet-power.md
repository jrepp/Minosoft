<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Native tablet power and checked GUI input checkpoint

Workstream: **LOADOUT-7**. Native Solar charging and Infuser discharge now pass
on the fresh actor from the [Infuser checkpoint](2026-12-10-neoforge-infuser.md).
The earlier unsuccessful gestures did not establish a missing Mekanism energy
capability. A bounded native inventory/input snapshot exposed a cursor-transition
issue in the test procedure. No source-specific energy behavior was added to the
engine and no physical cursor-warp suppression was removed.

## Diagnosis and common tool contract

`InputHandlerManager` intentionally consumes the first pointer event when a GUI
handler replaces the world input handler. This suppresses a cursor-mode warp.
In the rejected probe, input mouse coordinates were (818,835), but the GUI mouse
remained (0,0) and the active path contained only the screen. Keyboard gestures
therefore lacked the intended slot recipient. After priming the transition,
GUI coordinates became (204.5,208.75), and the active path ended at native
`ItemElement` slot 32, the Solar menu's third hotbar slot. The tablet then moved
normally to hotbar 0 and into the energy slot.

New `inventory.inspect {}` is a typed, read-only client operation running on
the render owner. It reports frame, client inventory/opened-container identity
and revision, at most 128 occupied slots per container with truncation, hotbar
bindings, floating stack, raw/scaled cursor/window state, and at most sixteen
GUI roots with bounded active paths. It dumps no NBT and has no mutation or
restoration action. Inventory contents are client views and can contain optimistic
predictions; authoritative results still require independent server receipts.
Container contents are sampled under their locks; behavioral binding lookups run
outside those locks. The operation handles native, Fabric and NeoForge-adapted
containers through the same `Container` contract.

`core.capabilities` advertises `client_render`, `read_only`, empty-object request
schema and no restoration/attachment. Stopping the owned probe client removes
its live endpoint from discovery; a subsequent scoped inspection is rejected.
The restored normal client publishes the operation again under its new endpoint.

Checked GUI gestures now prime the pointer transition, inspect the actual active
slot and client stack/binding, perform ordinary press/release events and verify
authoritative outcomes. An injected-event count only counts delivery. See the
[agent probe guide](../guides/agent-probes.md) for this procedure. No privileged
inventory-mutation route was introduced.

## Original-authority power chain

Pinned Mekanism 10.5.20.41, source
`b66db9e2592b7f848b1379521926c3e17a965223`, NeoForge 20.4.253. The original
Generators server at 25568 stays running. A separate temporary Solar at
(0,100,-2) begins with an explicitly supplied 96,000 J buffer. Native charging
also uses its subsequent sunlight production; this is not a matched generator
work-count measurement. The original reference Solar at (0,101,0) is untouched.

Actor `NeoForgeInfuser` begins with one empty tablet and the two circuits from
the previous checkpoint. Native Solar insertion/charging/pickup gives the tablet
**115,168.7250 J**. The temporary Solar is replaced by the owned, initially empty Infuser fixture;
its remaining energy is discarded as fixture cleanup, outside the tablet/Infuser
ledger below. Native tablet insertion supplies exactly **20,000 J**;
native pickup leaves **95,168.7250 J** in the tablet. It is removed before recipe
work begins, so the subsequent batch has a fixed isolated energy supply.

Four explicitly granted redstone dust supply 40 infusion units. Two explicitly
granted osmium ingots and those infusion units produce two more Basic Control
Circuits. No redstone energy fuel is used in this batch. At 177 ticks in its
first operation, the source reports 11,150 J, exactly `20000 - 177 × 50`. Two
200-tick operations at 50 J/t leave zero stored energy and zero infusion. Native
output pickup retains the two old circuits and the two newly produced circuits.

The energy balance is exact:

`115168.7250 = 95168.7250 + 20000.0000`

The tablet's remaining charge and complete player inventory survive client
rejoin byte for byte. The rejoined Infuser also reports empty inventory, energy
and infusion. This qualifies these original-authority native interactions; it
does not implement a local-authority transaction or prove cross-mod unit
conversion, cable transfer, acquisition/crafting or server-restart persistence.

## Verification and restoration

- `DebugInventoryCaptureIntegrationTest`: exact hotbar binding/slot identity,
  bounded/truncated snapshots, no alias of later mutations, unchanged revision
  and counts, rejection of extra fields/nonobject requests, paired-query
  registration rollback and repeated cleanup.
- `InputManagerTest`: the real input handler suppresses exactly the initial
  warp, routes the primed pointer and key, preserves suppression semantics on
  re-open and does not rearm for the same active handler. Existing input tests
  pass.
- `MekanismTabletCaptureIntegrationTest`: saved native focus evidence, capability
  descriptor and endpoint cleanup, exact original-server charge/transfer/recipe
  ledger, input/output and client-rejoin evidence. Accepted PNGs contain 604
  tablet-green pixels in charging, 409 circuit-green pixels in output, and 413
  in the rejoined new-output slot. These are presence checks, not upstream
  pixel parity or human approval.
- Existing machine-screen, Infuser, three-processor, Solar, five-cube-tier and
  Fabric registry synchronization regressions pass on Java 25. Structural and
  compliance guardrails pass without a baseline increase.

The emptied Infuser fixture is removed with a guarded command. Both sampled
positions (0,100,-2) and (0,101,-2) again match their original air/light samples.
The probe actor retains the 95,168.7250 J tablet and four circuits and is stopped.
The normal Solar client is restored at `client-51934-1-66f20cff`, joined/render-ready,
original sixteen-item inventory, creative pose (0.5,100,-3.5), yaw 0, pitch 4,
clear frozen authoritative noon, no presentation overrides and built-in shaders.
The main Fabric crescent island remains separately running and untouched.

The full adapter goal remains open: managed NeoForge server provisioning,
complete contribution-generation transactions, survival acquisition/crafting,
remaining menus/models/controls, common native transfer transactions, combined
pack operation and cross-mod energy interoperability still need acceptance.

Artifacts remain outside source under the configured modpack store's
`inspection/`, prefix `neoforge-tablet-`: acceptance JSON, client/input snapshots,
endpoint/capability receipts, original-server inventories/blocks, accepted PNGs,
focused test/install logs and guardrail output.
