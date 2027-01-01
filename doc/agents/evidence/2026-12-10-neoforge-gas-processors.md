<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: gas-consuming processor menus

Osmium Compressor, Purification Chamber and Chemical Injection Chamber imported
recipes and resources but rejected their source menus. All three now map the
pinned AdvancedElectricMachine hierarchy into the existing native machine
container, chemical panel and slot/energy/progress pipeline.

## Exact source boundary

The source class declares a 210-unit gas tank, 200 base ticks and five tracked
recipe errors. The fifteen properties match the Infuser's ordering with a gas
stack instead of an infusion stack: access/security/redstone, chemical, four
energy values, five errors, progress and duration. Slot identities are two hidden
upgrades followed by primary input, gas-conversion item, output and energy
(2/3/4/5). The output retains the shared remove-only policy.

`MekanismChemicalMachineProperties` replaces the Infuser-only normalizer and
serves both source profiles. It publishes gas as `mekanism:gas`, distinct from
`mekanism:infuse_type`, fluid storage and electrical energy. A full gas property
uses exact type 10; infusion uses 11. Both use a source Long size-only update.
The bounded source decoder shares complete-candidate validation and atomic
publication, with explicit per-profile capacity. It rejects size-before-type,
unknown/empty-present identities, cross-domain property tags and overflow without
replacing accepted energy/chemical/progress state.

No gas-specific branch was added to the engine or screen. Namespaced chemical
identity and quantities use the existing `MachineChemicalState`. The source edge
supplies menu identity, schema, registry and tank limit. Their identities join
the existing exact placement/mining registration; this does not independently
qualify survival acquisition or harvesting.

## Automated checks

The original-artifact Infuser integration case remains green. Three new
parameterized cases verify menu/slot identity, full and amount-only gas updates,
capacity 210, empty/nonempty transitions, rejection/rollback, cross-domain tags,
existing energy/progress retention and registration cleanup. Root and configured
machine/pack/physics tests are recorded with the final native evidence below.

## Native recipe evidence

The isolated NeoForge reference server on port 25568 owned all recipe and fuel
processing. Native source slots and normal container clicks supplied inputs;
no operator command injected machine energy, gas or recipe output.

- Osmium Compressor: one glowstone dust, one osmium ingot and two redstone.
  The ingot converted to 200 osmium gas. At progress 4, the native snapshot
  held 19,600 J and 196 gas; completion produced one refined glowstone ingot,
  with zero energy/gas and cleared progress. Total consumption was 20,000 J
  and 200 gas.
- Purification Chamber: one iron ore, 32 flint and four redstone produced three
  iron clumps. All flint converted to 320 oxygen; final gas was 137, so this
  observed statistical recipe consumed 183 oxygen and 40,000 J. Early snapshots
  caught conversion in progress rather than assuming the tank filled instantly.
- Chemical Injection Chamber: one iron ore, 128 salt and eight redstone produced
  four iron shards. The first fixture interaction tried adding a second stack
  before the first finished converting; normal inventory rules retained 59 salt
  in the player inventory. The recipe paused at tick 132 with no gas and
  27,200 J. Moving that retained salt into the gas slot resumed the same recipe.
  Final gas was 54 hydrochloric acid, energy zero and progress zero. All 128 salt
  converted to 256 gas, with observed consumption 202 gas and 80,000 J. The
  initial `injection-complete` receipt records the paused attempt; the accepted
  completion is `injection-recovered`, not that earlier receipt.

All three outputs were collected through the native screen and confirmed in
server inventory NBT. Screenshots and source authority receipts use the prefix
`neoforge-gas-` under the external inspection directory. These are developer
fixture results, not survival acquisition or human visual approval.

The root suite records 3,314 cases: 2,510 passing and 804 configured skips.
All 36 configured integration cases pass, including the original Infuser and
three new gas profiles. Guardrails cover 4,581 source files, 13 rules and four
compliance matrices (40 rows, 43 pinned artifacts), with the existing 361-entry
debt baseline unchanged. The final slot layout was also compiled by normal
native preparation and exercised in the recipe checks above.

## Rejoin and restoration

After `save-all flush`, the native client stopped normally and rejoined the
same running source server. Inventory NBT was byte-identical, including four
collected iron shards. The reopened Injection Chamber synchronized its retained
54 gas, zero energy/progress and empty slots. This qualifies client reconnect;
the dedicated server was not restarted in this checkpoint.

The owned fixture cell returned to air, and only the originally empty test
inventory slots were cleared. Original inventory plus the Solar Generator,
Energized Smelter and Basic Energy Cube NBT matched the pretest receipt exactly.
Player position/orientation/health/mode, noon/clear presentation and ten selected
shader/substrate fields matched. Both native clients were render-ready at the
end. The source client remains running with the updated adapter; the separate
Fabric island process was only observed, never rebuilt or restarted.

External `neoforge-gas-processors-acceptance.json` records these assertions and
remaining scope. `neoforge-gas-injection-rejoined` captures the fresh native
screen. The durable source implementation and this checkpoint do not depend on
raw external receipts being committed.

## Remaining scope

Source authority owns fuel conversion, statistical gas usage and recipes. Gas
networks, chemical automation, upgrade/eject/security controls, native gas
transactions, broader machines and actual second-mod interoperability remain
unqualified. Overall NeoForge/Mekanism support stays partial.
