<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Rotary conversion and pressurized reactions

LOADOUT-7 remains partial. Rotary Condensentrator and Pressurized Reaction
Chamber now use native machine fundamentals, extending the [ore-refining
checkpoint](2026-12-11-mekanism-ore-refining.md). This qualifies two more original
menus and actual recipes, not complete Mekanism or arbitrary NeoForge execution.

## Adapter and shared presentation

`MekanismConversionReactionProperties` translates the pinned original 18/19
trackers into ordinary energy, gas/fluid, redstone, access and upgrade state.
Rotary exposes reported energy use and typed conversion direction without
inventing a progress gauge. PRC preserves independent input/output gas and the
original variable progress duration and configured energy rate. Its configured
rate is not represented as measured consumption while idle. Each gas/fluid store
has original 10,000-unit capacity.

The shared `MachineConversionDirection` and optional `MachineConversionPanel`
contain no source protocol or branding. The button requests a direction change;
accepted state changes only after authoritative synchronization. The adapter
encodes original NEXT_MODE interaction 33 behind the existing current-menu,
known-state and quiescent request gate. Unsupported containers cannot request it.
The generic sidebar layout accounts for conversion controls even without another
control. Existing transfer, disposal, redstone and port controls retain their
own space and state.

Original menu totals are 43/41 slots, including two hidden upgrade slots and
the ordinary 36-slot inventory. Native visible counts are 41/39. Rotary uses a
176×194 panel with inventory y=110 and separate gas/fluid container slots; PRC
uses the ordinary 176×174 panel. Original slot identities remain unchanged while
native coordinates avoid headings and energy captions. Both join existing
placement, harvesting, security and block-entity factories. The inventory reports
sixteen supported single processors and retains partial status.

Port purpose remains separate from permissions. Rotary material and container
routes are bidirectional for both conversion directions. PRC gas input permits
extraction as upstream does; its fluid input remains input-only. Ejection
subscription orders are gas/fluid/item/energy and item/gas/fluid/energy, with
controllable gas/fluid/item and item/gas respectively. Existing upgrade support
is speed eight, energy eight and muffling one for both machines.

## Original fixtures and regression

`ConversionReactionObservation` reuses the original detached-menu observation
kernel and exports a separate `conversionReaction` array. It records exact slots,
trackers, seeded quantities/errors, both direction states and command bytes,
variable PRC duration/rate, routes, upgrades and both ejection subscription orders.
These new observations use checked original stack setters. Gas registry
membership is checked before lookup: a first export used nonexistent `ethylene`,
which the default registry silently mapped to empty gas. That corpus is archived
separately; authority 47130 exited before clients joined. Accepted fixtures use
registered `ethene` and the corrected helper under authority 51026.

`NeoForgeConversionReactionIntegrationTest` covers the public content factories,
open/update handlers, generic controls and source payloads. It checks both
directions, no optimistic mutation, variable 17/60 progress and 123.4567 J/t,
separate gases, invalid flag/duration rollback, retired requests and both
subscription orders. All 24 original item/material route states, 108 exact side
requests and ten exact ejection requests pass. GUI checks exercise every visible
slot target and the shared conversion button without replacing the idle mesh.

The broader regression passes 251 integration tests in 74 classes without skips,
3,365 root tests in 383 classes (804 optional skips), and 116 launcher tests in
23 classes, all with zero failures/errors. Guardrails pass 4,761 sources and four
matrices (41 rows, 46 pinned artifacts) at the unchanged 361-entry baseline.

## Native workflows and conservation

Client 58227/generation 38 joins isolated Core+Generators+IE authority 51026.
CombinedProbe places both machines and a Basic Chemical Tank through native
input. Setup supplies two isolated 100,000 J cubes, PRC water 210 mB and hydrogen
100 units, plus granted recipe items. These are explicit fixture inputs;
resource admission, controls, physical gas transfer and processing remain
original-authority behavior. Inputs are observed under HIGH redstone and held
for an additional 2.1 seconds before native Previous starts each recipe.

- One native water bucket fills Rotary with 1,000 mB. Fluid-to-chemical conversion
  yields 1,000 water vapor for exactly 50,000 J. Reverse conversion yields the
  original 1,000 mB for another 50,000 J; the original bucket is filled and
  recovered. All 45 recorded native snapshots conserve fluid+gas=1,000.
- PRC consumes two bio fuel, 10 water and 100 hydrogen in the original 100-tick,
  5 J/t recipe, producing one substrate and 100 ethene for exactly 500 J.
- Native gas routing sends all 100 ethene into the placed tank, then back into
  PRC's input. The output is recovered and inserted as the next ingredient.
  Original water/ethene processing reports 400 ticks and 205 J/t. It consumes
  one substrate, 200 water and 100 ethene, producing eight substrate and ten
  oxygen for exactly 82,000 J. Native input recovers all eight substrate.

Settled source NBT energy sums independently verify 200,000 → 150,000 → 100,000
→ 99,500 → 17,500 J. The final player holds one water bucket and eight substrate;
PRC holds ten oxygen and no remaining recipe inputs. Minosoft executes no local
processor simulation. Source rate/duration may return to defaults after the
recipe disappears; no stale 400-tick idle guarantee is invented.

Before save, native input changes empty Rotary to nondefault fluid-to-chemical
direction. After source save/stop and authority 64959 plus client 65222/generation
39, inventory and all five block NBT records match byte-for-byte. A fresh Rotary
window 1 retains that direction, zero energy and empty fluid/gas stores.
Twenty-one accepted frames pass 851 exact slot-border and 21 Inventory-label
checks; a world-only negative fails the same oracle. These checks qualify the
named menus and workflows, not broad visual parity or human approval.

## Cleanup and user adoption

All five compare-owned machine/tank/cube cells return to air. Actor inventory is
empty, advancements revoked and pose restored. Stopped player NBT independently
verifies position (3.5, -60, 5.5), rotation (0, 0), selected slot 0 and empty
inventory. Both probe clients and authorities exit through guarded shutdown;
the debug endpoint disappears. Original general config remains exactly
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

User client 66297/generation 22 adopts immutable `conversion-reaction-20261211`,
main JAR SHA-256
`8e085b0ab6ca0508b8c68a1a5062d661f6f9652511b05790516f0bbf3a0b3de7`.
Sixteen native slots, pose/health and eleven complete source account fields match
before/after. Main authority 6148 is not restarted and Fabric island 27900 remains
render-ready without mutation. Previous client 41422 exits. An intermediate
launch 65918 used the same accepted artifact but accidentally retained generation
21; its launch/log are archived and it exits before final generation 22.

Raw evidence uses `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-conversion-reaction-`; accepted original corpus is
`neoforge-conversion-reaction-original-20261211`. The acceptance receipt verifies
and hashes source, fixtures, drivers, captures and preservation records. Full-goal
completion and human approval remain false. Other processors/reactors,
tools/modules and equipped gear, remaining rendering features, IE formation/wires
and local simulation, arbitrary mod execution and combined Fabric/NeoForge
authority remain open.
