<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism Electric Pump through common machine state

LOADOUT-7 remains partial. The Electric Pump now opens a native machine screen
with original fluid/energy state, security, redstone and speed/energy/filter
upgrades. Native water and heavy-water production, fixed power/output faces,
Configurator reset, save/restart and filter recovery are verified. This does
not establish all Mekanism behavior or combined Fabric/NeoForge authority.

## Source and boundary

Pinned source commit `b66db9e2592b7f848b1379521926c3e17a965223`, release
10.5.20.41, defines ten base trackers in `TileEntityElectricPump` and its base:
access/security/redstone, a fluid buffer, four energy values, activity and a
selected fluid. Original detached menus are observed by the opt-in reference
helper, including original serializers, 41 slot identities and the exact three
upgrade kinds. These seeded original-code fixtures are distinct from gameplay
evidence. The helper does not implement pump behavior.

`MekanismPumpProperties` translates this schema into common native state. The
buffer is 10,000 mB. `MachineResourceTarget` holds a domain and optional selected
resource independently of stored quantities; `operating` reports authoritative
activity independently of recipe progress. An empty buffer can retain a selected
resource. Reset clears selection without deleting buffered fluid. No fictitious
second tank or fabricated operation-progress gauge is published. Energy uses
the existing exact four-decimal joule domain, including actual consumption
derived from the source activity flag and configured energy-per-tick value.

The native environment panel displays selection and activity; ordinary machine
screens also display reported consumption when no maximum output rate occupies
that line. There are no loader or pump checks in the common screen. The pump
uses real slots 2/3/4, with hidden upgrade slots 0/1. Its native layout moves the
three visible slots to keep quantities and rate labels clear; source wire IDs
remain intact. Fixed source sides are not presented as configurable ports.

The pump upgrade definition is speed/energy/filter, with source ordinals 0/1/2
and maxima 8/8/1. It does not expose muffling. Existing owned upgrade commands,
native inventory actions, access normalization and redstone controls are reused.
The normal interactive block set also supplies existing placement/mining rules.
No source machine class or packet schema reaches engine/tooling decisions.

## Validation

Three integration tests cover the original ten-tracker/41-slot schema, initial
and seeded states, selected-but-empty fluid, heavy water, reset retaining output,
upgrade subscription/counts/removal, ownership retirement, bounded buffer and
Boolean validation, duplicate/trailing rejection, accepted-state preservation
after failure, native slot hit testing and visible consumption text.

Java 25 checks pass: 277 integration tests in 82 classes without skips; 3,365
root tests in 383 classes with 804 optional skips; 116 launcher tests in 23
classes without skips. There are no failures/errors. `installDist`, the reference
helper build and guardrails pass. Guardrails cover 4,785 source files, unchanged
361 accepted-debt entries, four compliance matrices, 41 rows and 46 pinned
artifacts. No guardrails baseline changes are made for this checkpoint.

## Native source-authority behavior

An isolated original Core+Generators+Immersive Engineering authority runs on
25570/25580. Native client generation 57 places an Electric Pump facing south
using a granted item. A temporary source water cell is created below it after
recording the original grass block. Authority-created energy cubes are power
fixtures, not native placement evidence.

| Check | Observed result |
| --- | --- |
| Wrong energy face | Nineteen ticks leave the east cube at 100,000 J, pump empty and unpowered. |
| Correct energy face | The north/back cube supplies energy; its first transfer is limited to 4,000 J rather than filling the pump's 40,000 J capacity immediately. |
| First pickup | Nineteen operation ticks produce 1,000 mB water for exactly 100 J. The source charges only the first successful pickup tick until an active fluid is selected. |
| Steady pickup | The next nineteen ticks produce another 1,000 mB for exactly 1,900 J. The infinite water source remains present. |
| Native redstone hold | HIGH without signal prevents production and energy consumption for nineteen ticks. |
| Fixed fluid output | A temporary tank above receives all 2,000 mB over eight ticks at up to 256 mB/t. The pump becomes empty while retaining water selection. |
| Filter and reset | Native insertion installs one filter; the original installation reaches progress 20 before committing on the next tick. A native sneaking Configurator interaction clears selection. |
| Heavy water | An initial filtered pickup produces 10 mB heavy water from the original water source. |

The first placement attempts were obstructed by `/give` item entities held in
place by the frozen clock. Clearing transient GUI state and advancing five
source ticks lets those temporary entities retire; native placement then passes.
This is not evidence that the failed attempts placed blocks or that placement
code needed changing.

## Persistence qualification and final build

An initial restart retained fluid, filter and selection, but did not retain the
latest HIGH mode. A stopped Anvil inspection found DISABLED on disk despite the
live snapshot showing HIGH. The pinned `TileEntityUpdateable.setChanged` marks
a chunk dirty only once per game tick. A mode edit after an earlier save at the
same frozen game time can therefore fail to mark it dirty again. The initial
restart and its startup energy consumption are retained as failed acceptance
evidence; neither is counted as an exact persistence pass.

The qualified repeat advances the clock, then uses native previous/next controls
to establish HIGH at a fresh dirty boundary. A bounded inspection while the
authority is stopped verifies HIGH, 10 mB heavy water, one filter, selected heavy
water, progress 15 and 40,000 J pump storage. The subsequent original authority
and client generation 60 retain the eight compared source fields per block:
energy, fluid buffer, upgrades, selected fluid, recurring nodes, progress,
redstone mode and security. Startup consumes no further pump energy at this
qualified held boundary.

The final build completes the remaining four ticks for another 10 mB at 400 J,
then a full nineteen-tick cycle for another 10 mB at 1,900 J. Its native screen
shows 30 mB heavy water and 100 J/t consumption. Native removal and inventory
clicks recover exactly one filter. A bounded framebuffer verifier confirms all
41 visible machine/player/upgrade slot borders, with 1,088 matching border
pixels each. Captures are also inspected visually. These are not shader-parity
or performance claims.

All four isolated clients (generations 57–60), their endpoints and four source
authority processes are retired. Four cells return to air and the original
`minecraft:grass_block[snowy=false]` cell is restored. Eleven source actor fields
match the initial recorded snapshot; stopped player NBT confirms its empty
inventory, selected slot zero, position and recorded rotation. That initial
rotation is approximately 58.053127/-19.184376, not a presumed zero pose.

Owned-fixture cleanup explicitly discards the remaining 94,100 J and 30 mB heavy
water. The earlier removed owned receiver contained 2,000 mB water. These are
fixture removals, not resource-transfer conservation results. The resource
profile remains byte-identical and no test palette is mounted. Presentation
overrides are retired with their owning client; source configuration SHA-256 is
unchanged at
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

## Main adoption and limits

Main client 36885/generation 32 adopts the tested immutable distribution
`build/install/minosoft-hot-reload/pump-final-20261211`, main JAR SHA-256
`c5f9c01c69b873cc590f002db5f8f2c75bc870a2f6b4e8443aa24e455c9ac4bb`.
Main authority 22166 and Fabric client 27900/authority 27807 remain running.
The main helper is unchanged; optional reference fixture export is not required
to open a real pump menu. Post-adoption checks confirm joined/render-ready state, zero missing asset-file
lookups, 2,822 recipes including forty generated food declarations, sixteen
preserved occupied inventory slots and eleven unchanged source account fields.

Evidence is retained under `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-pump-`; `neoforge-pump-acceptance.json` indexes source snapshots,
tests, native checks, restoration and main adoption. `MINOSOFT_PUMP_FIXTURES`
selects the retained original fixture directory for integration replay.

This qualifies the named menu, water/heavy-water loop and bounded controls.
Lava/other-fluid collection, complete search-range behavior, every speed/energy
upgrade combination, all drop/attachment variants, other machines/reactors,
multiblocks, tools/modules/equipped gear, remaining renderers, local simulation
and combined Fabric/NeoForge authority remain open. Full-goal completion and
human approval remain false.
