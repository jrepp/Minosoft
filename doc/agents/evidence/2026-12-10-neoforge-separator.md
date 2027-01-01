<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: Electrolytic Separator

The Separator previously imported recipes/resources but rejected its source
menu. Its adapter now normalizes the pinned source fluid input, two independent
gas outputs and electrical state into the existing native machine container.

## Source and shared boundary

The exact source hierarchy contributes nineteen trackers: access/security/
redstone, left/right gas, fluid input, four energy values, six recipe errors,
two dumping modes and measured energy usage. Gas capacities are 2,400 each;
the fluid input is 24,000 mB. There is no fabricated progress gauge: this
machine performs instantaneous source operations rather than a 200-tick recipe.
Dumping modes are decoded and validated but this checkpoint adds no dump controls.

`MekanismSeparatorProperties` publishes `left_output`/`right_output` as distinct
`mekanism:gas` chemical stores, `input` as fluid, and J4 electrical quantities.
Its six source slots preserve two hidden upgrade slots and fluid/gas/gas/energy
identities 2/3/4/5. Both gas-output inventory slots accept receiving containers;
they are not remove-only recipe-result slots. Placement/mining uses the existing
exact supported-machine registration, without a new survival acquisition claim.

The common screen previously rendered fluid and chemical side panels at the
same origin. It now stacks fluid/thermal state below chemical state with a gap,
and positions redstone controls below both. Single-panel screens keep their
existing positions. Rendering and hit testing use identical offsets. Source
machine identity does not enter this native presentation layout.

## Automated evidence

The new original-artifact integration case verifies exact slots, independent
chemical identities, capacities, fluid updates, instant-operation semantics,
invalid dumping modes, gas bounds and cross-domain tags. A mixed packet with
an initially valid gas update followed by invalid fluid overflow must preserve
both accepted gas stores and fluid state. Later accepted updates prove no hidden
candidate leaked through. Registration retirement closes the active container.

## Native separation and container chain

The original pinned reference server on port 25568 owned all processing. Operator
setup granted only input items and empty chemical tanks; no commands injected
machine fluids, gas, energy or outputs. Native container clicks supplied a water
bucket and eight redstone. The bucket returned empty. At an early processing
snapshot, water was 992, hydrogen 8, oxygen 4 and stored energy 38,400 J with four
redstone still converting. Completion left 600/24,000 mB water, 400/2,400 hydrogen,
200/2,400 oxygen and zero energy. This is 200 source operations at 400 J each:
400 mB input consumed and the exact 2:1 gas output ratio, for 80,000 J.

Both empty Basic Chemical Tanks were inserted into their respective output slots.
They received all 400 hydrogen and 200 oxygen; the source machine tanks became
empty. Both items were collected, and authoritative inventory NBT confirmed each
separate chemical identity/quantity. The original empty bucket was also collected.

The oxygen tank was then inserted into a separate Purification Chamber through
the same normal slot pipeline. The accepted snapshot held 200 oxygen with the
empty tank in its gas-conversion slot. After collecting that shell, eight flint
supplied an 80-oxygen reserve and four redstone supplied 40,000 J. One iron ore
produced three iron clumps; final oxygen was 103 and energy zero, so this observed
statistical recipe consumed 177 oxygen. Native collection and source inventory
NBT confirmed the clumps. This is a source-authoritative container transfer,
not native gas network simulation or second-mod interoperability.

The root suite records 3,314 cases: 2,510 passing, 804 configured skips and no
failures/errors. The 37 configured integration cases have no skips/failures/errors.
Guardrails cover 4,583 source files with 13 rules and the unchanged 361-entry debt
baseline; four matrices cover 40 rows and 43 pinned artifacts. Native captures
show both gas rows, fluid row and redstone controls separated. These are developer
fixture results and inspected screenshots, not human artistic approval.

External evidence uses `neoforge-separator-` under the inspection directory;
`complete`, `filled-tanks`, `chain-oxygen-transfer` and `chain-complete` identify
the significant native snapshots/captures. `final-products` and `chain-products`
contain authoritative inventory and machine NBT.

## Reconnect and restoration

After a source save/flush, the native client stopped normally and rejoined the
same running server. Player inventory NBT was byte-identical, including the
400-hydrogen tank, empty oxygen shell and three collected clumps. Fresh native
menus retained 600 mB in the Separator and 103 oxygen in the Purifier. The
repositioned water gauge returned its water/quantity tooltip, exercising the
matching hit-test offset. This is client reconnect evidence; no dedicated-server
restart was performed in this checkpoint.

Both owned fixture cells returned to air, verified with explicit `execute if
block ... air` test results. Only originally empty test inventory slots were
cleared. Original inventory and the three baseline Solar/Smelter/Cube NBT
receipts matched exactly. Player position/orientation/health/mode, noon/clear
presentation and ten shader/substrate fields also matched. Both clients were
render-ready with both corresponding server ports open. The updated source
client remains running; the separate Fabric island was only observed.

`neoforge-separator-acceptance.json` records the final assertions and remaining
scope. Raw receipts remain outside the source checkout; this durable checkpoint
records what they actually establish.

## Remaining scope

Source authority still owns recipes, chemical conversion and storage. Dumping,
other side/upgrade/eject/security controls, native gas transactions, broader
chemical machines and second-mod interoperability remain unqualified. Overall
NeoForge/Mekanism support remains partial.
