<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Chemical Oxidizer and Chemical Infuser

LOADOUT-7 remains partial. The pinned Chemical Oxidizer and Chemical Infuser now
open native menus and run an original-authority chemical processing chain.
This extends the [Security Desk checkpoint](2026-12-11-mekanism-security-desk.md);
other machine menus, tools/modules and broader compatibility remain open.

## Adapter boundary

`MekanismChemicalProcessingProperties` translates exact source tracker order into
ordinary machine energy, chemical, progress, redstone and access snapshots. The
Oxidizer has one 10,000-unit output tank, four error flags and a real 100-tick base
operation. The Infuser has three separate 10,000-unit tanks, six error flags and
reported energy use; it does not fabricate a tick-progress gauge for an
instantaneous source operation. Capacities/rates of energy storage come from
original replicated trackers. Both reuse common upgrade and routing controls.

`NeoForgeMachineAdapter` validates the loaded block against the requested menu
before publication, preserves the original wire slots (including two hidden
upgrade slots), and supplies native layouts. There are 41 original Oxidizer slots
and 42 original Infuser slots, of which 39/40 are normally visible. Native energy
slots move from source y=14 to y=18 to clear the heading. Native inventory moves
to y=100/110 with 184/194-high panels so the original low container slots do not
overlap the common energy bar. These are native presentation coordinates, not
claims of identical source screen geometry.

`MekanismMaterialPorts` maps original INPUT_1/INPUT_2 to existing common
PRIMARY_INPUT/SECONDARY_INPUT roles. Gas input permission remains input-only;
the Infuser's item routes are bidirectional because containers can be inserted
and recovered. The Oxidizer retains input-only item feed and output-only item
recovery. No new loader branch enters the engine or shared UI. Accepted route
snapshots remain immutable and serialize back to equivalent source state.

Original ejection tracker order differs between the two machines: the Oxidizer
is item/gas/energy; the Infuser is gas/item/energy. Their source definitions retain
that order at the edge while exposing typed domain controls. Both allow item and
gas ejection, not energy ejection. Existing quiescent request ownership, block and
container validation, security controls, placement and mining services apply.
The pack inventory now reports eleven supported single processors rather than nine.

## Original fixtures and automated checks

The opt-in reference helper adds a separate `chemicalProcessors` manifest array,
leaving the earlier fixed machine/factory fixture arrays intact. Two unattached
original machines export exact slot/tracker declarations, initial and seeded
resource/energy/progress/error state, all supported item/gas side modes, original
side-command serializers, upgrades and both ejection subscription orders.
The seeded quantities and errors are fixture values, not native gameplay.
Reflection is confined to this isolated original JVM.

`NeoForgeChemicalProcessingIntegrationTest` goes through public content factories,
open/update payload handlers and typed native controls. It checks 14/17 base
trackers, original initial/seeded quantities, real Oxidizer progress, no invented
Infuser progress, both upgrade/ejection orders, and malformed over-capacity updates
preserving the accepted snapshot. All 18 original item/gas route states and 72
side command payloads match source permissions, roles and exact bytes. Eight
ejection requests across the two subscription orders match source serializers.
Wrong material data cannot partially replace energy/route state; retired menus
reject commands. The earlier fixture upgrade observation seeds upgrades again
for its before-upgrades branch, so that branch intentionally reports 2/4/1 rather
than 1/2/1; neither is claimed as native installation history.

The broader regression passes 245 integration tests in 72 classes without skips,
3,365 root tests in 383 classes (804 optional skips), and 116 launcher tests in
23 classes. All have zero failures/errors. Guardrails pass 4,755 sources and four
matrices (41 rows / 46 pinned artifacts) at the unchanged 361-entry baseline.
No source suppression, baseline relaxation or tightening is added.

## Native chemical chain

Client 87934/generation 33 connects to isolated Core+Generators+IE authority 83480.
The owner places both new machines normally, in sequence at the same owned cell.
A source-fixture cube supplies exactly 100,000 J for each run; setup values are
separate from actual native ingredient, redstone, container and policy actions.

The Oxidizer holds one sulfur dust without progress for at least 40 active server
ticks under HIGH redstone control with no signal. Native Previous selects ignored
control. The real operation advances through 100 ticks, consumes the dust and
produces 100 sulfur dioxide. Source machine+cube energy decreases by exactly
20,000 J. A native empty tank drains all 100 units and is recovered into inventory.

The same sulfur tank supplies the Infuser's left input. A physically filled tank
supplies 50 oxygen to the right input. Both remain unchanged for at least 40
active ticks under the same redstone gate. Native input enables the machine;
50 original operations consume all inputs and produce 100 sulfur trioxide at
exactly 10,000 J. Active reported energy use is observed. The original sulfur
container is then used to recover the complete product; the oxygen container is
recovered empty. Original item NBT independently records the exact quantities.

Native Infuser controls cycle the left gas route from input 1 to input 2 and back,
toggle gas ejection off/on, install one speed upgrade, remove it and recover it.
No policy change remains. Source save/stop and fresh authority 96381 plus client
96966/generation 34 preserve byte-for-byte the account inventory and all three
fixture block records. A new native Infuser window opens with the restored
energy, owner, input roles and ejection state.

An initial command-created oxygen item carried plausible serialized NBT but was
not accepted by the original machine. It was recovered on menu close and removed.
The accepted run instead physically fills a tank through an original chemical
storage menu before insertion. This diagnostic fixture attempt is excluded from
chemical-chain acceptance. Held placement also opened the Infuser before a later
click; the recorded carried sulfur tank was recovered into the input, rather than
replaced. The workflow is staged with recorded resumptions, not one uninterrupted
automated end-to-end run. A truncated full-entity response from the old RCON helper
is also diagnostic; subsequent checks use bounded multi-fragment collection.

Nineteen accepted PNGs pass 765 exact slot-border checks and 19 Inventory-label
checks, including both upgrade slots when expanded and five tank equipment slots.
A clean world-only frame fails the same screen oracle. The rejected oxygen-item
diagnostic PNG is not among accepted frames. These establish named menu/workflow
visibility, not broad render parity or human approval.

## Cleanup and user adoption

All three final fixture cells return to air; the replaced Oxidizer and first cube
were already compare-owned and removed. Test inventory/cursor is emptied,
advancements revoked and original spawn pose restored. Stopped player NBT verifies
position (3.5, -60, 5.5), rotation (0, 0), selected slot 0 and empty inventory.
Both probe clients and both isolated authorities exit through zero-player guarded
shutdown; the native debug endpoint disappears. General config hash is unchanged:
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

User client 98328/generation 20 adopts immutable `chemical-processing-20261211`,
main JAR SHA-256
`43e3be59a3e42d44916ce87ade85c4dbecb8bd891768d22a0d13c145744aab1b`.
The exact 16 occupied native slots, pose/health and eleven complete source account
fields match before/after. Authority 6148 is not restarted; previous client 79166
exits. Fabric island client 27900 remains render-ready without mutation.

Raw evidence lives under `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-chemical-processing-`. The original corpus is
`neoforge-chemical-processing-original-20261211`; the acceptance JSON hashes
source, fixtures and artifacts. Full-goal completion and human approval remain
false. Remaining work includes additional machines/reactors, tools/modules and
equipped gear, remaining dynamic/render features, IE formation/wires/local
simulation, arbitrary source execution and combined Fabric/NeoForge authority.
