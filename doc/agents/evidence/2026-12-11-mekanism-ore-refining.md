<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Dissolution, washing and crystallization

LOADOUT-7 remains partial. Chemical Dissolution Chamber, Chemical Washer and
Chemical Crystallizer now use native machine fundamentals and complete an
original-authority iron-refining chain. This extends the [chemical processor
checkpoint](2026-12-11-mekanism-chemical-processors.md), not arbitrary NeoForge
execution or complete Mekanism parity.

## Source boundary and native presentation

`MekanismOreRefiningProperties` translates the pinned 20/17/17 trackers into
ordinary energy, chemical, fluid, progress, redstone, access and upgrade state.
Dissolution has an independent gas input plus a four-family merged output.
Crystallization has one four-family merged input. Each physical merged store may
hold at most one nonempty family; malformed or incompatible candidates cannot
replace accepted state. All chemical stores have original 10,000-unit capacity.
Washing has separate input/output slurry and a 10,000 mB fluid input. It exposes
reported energy use rather than a fabricated tick-progress gauge. Dissolution
and crystallization retain their original 100/200-tick base progress.

Exact source slot IDs, two hidden upgrade slots and the ordinary 36-slot inventory
are preserved. Original slot counts are 42/42/41; normally visible native counts
are 40/40/39. Native coordinates deliberately differ from original screen art:
energy slots move below the heading, the Crystallizer output clears the energy
caption, and the Washer fluid slots fit inside the standard 176-wide panel.
The Washer panel is 228 high with inventory y=144; other refining panels are
194 high with inventory y=110. These layouts keep the common energy bar and all
sidebars usable without source-specific branches in engine or native UI.

Existing shared port roles distinguish permissions from purpose. The Washer's
item routes are bidirectional for bucket insertion/recovery, while its fluid
input is input-only. Dissolution supports gas input/output plus infusion,
pigment and slurry output. Crystallization accepts all four chemical domains
but only ejects items. Source ejection tracker order is preserved independently:
item/gas/infusion/pigment/slurry/energy, slurry/fluid/item/energy, and
item/energy/gas/infusion/pigment/slurry respectively. The Dissolution Chamber
also declares the original gas-efficiency upgrade. Existing owned factories,
quiescent requests, placement, mining and access controls apply to all three.
The inventory now reports fourteen supported single processors.

## Original fixtures and regression

`OreRefiningObservation` reuses the detached original menu observation kernel
and adds a separate `oreRefining` array. It exports exact slots, trackers,
initial/seeded quantities and errors, material and item routing, upgrades and
both ejection subscription orders. Sixteen merged-store snapshots cover four
families at two quantities in Dissolution and Crystallization. These deliberately
use the original unchecked stack setter in the isolated fixture JVM; the manifest
marks that fact. They qualify original serialization, not default recipe validity.
The native chain uses only actual pinned iron recipes and ordinary source checks.
An initial checked fixture seed was rejected for a non-recipe chemical; authority
3307 shut down before any client joined. Its failed export is excluded.

`NeoForgeOreRefiningIntegrationTest` exercises public content factories,
open/update handlers and typed native controls. It checks quantities, progress,
merged exclusivity, over-capacity rollback, both subscription orders, original
upgrade support and sixteen exact ejection requests. All forty original item and
material route states and 234 side-command payloads match permissions, roles and
bytes; native snapshots round-trip to equivalent source policy. Retired menus
reject requests. A GUI regression verifies every visible slot's input target and
that the access tab fits the viewport without energy-gauge interception.

The final regression passes 248 integration tests in 73 classes with no skips,
3,365 root tests in 383 classes (804 optional skips), and 116 launcher tests in
23 classes. All have zero failures/errors. Guardrails pass 4,757 sources and four
matrices (41 rows / 46 pinned artifacts) at the unchanged 361-entry baseline.
No suppression, baseline relaxation or tightening is added.

## Final native chain and conservation

Final client 28289/generation 36 joins isolated Core+Generators+IE authority 4692.
The owner places all three machines normally. Setup supplies three isolated
1,000,000 J cubes and 5,000 acid units; these are explicit fixture inputs, separate
from native ore/bucket admission, controls and actual source processing.
Each stage holds its inputs under HIGH redstone for at least forty source ticks,
then starts through native Previous control. Slurry output is gated separately.

- One native iron ore produces 1,000 dirty iron slurry in 100 ticks for exactly
  40,000 J. Original stochastic acid consumption is retained: this final run
  consumes 81 acid units, leaving 4,919. No fixed acid cost is invented.
- Native routing transfers all dirty slurry to the Washer. Five native water
  buckets supply exactly 5,000 mB. Washing produces 1,000 clean slurry for exactly
  200,000 J. All 23 recorded snapshots conserve dirty+clean=1,000 and water=5×dirty;
  all five empty buckets are recovered.
- Native slurry output transfers all clean slurry to the Crystallizer. Five
  200-tick operations consume the 1,000 slurry and exactly 400,000 J, producing
  five iron crystals. Native input recovers all five alongside the five buckets.

Original source inventories/tanks and six-store energy sums independently verify
the settled stages: 3,000,000 → 2,960,000 → 2,760,000 → 2,360,000 J. No processor
simulation is executed in Minosoft. Source save/stop and new authority 39302 plus
client 39884/generation 37 preserve the inventory and all six fixture block NBT
records byte-for-byte. A new Crystallizer window opens with the expected owner,
empty input/output and 160,000 J storage.

The wider Washer prototype clipped its access tab and was retired; six cells
were cleared before rerunning the entire chain on the final build. Its evidence
is archived separately. The source's south-facing RIGHT is east; the first
prototype's westward-transfer assumption was corrected through native ports.
During the final run, the driver also assumed switching resource tabs resets the
selected domain. The retained selection cycled back to energy; the saved diagnostic
and resumed native slurry selection explain the interruption. The final chain is
staged with recorded resumptions, not an uninterrupted passing driver.

Twenty-four accepted PNGs pass 953 exact slot-border checks and 24 Inventory-label
checks; a world-only frame fails the same screen oracle. The final Washer access
panel also fits visibly. These qualify the named native menus/workflows, not
broad world-model parity or human approval.

## Cleanup, adoption and remaining scope

All six compare-owned machine/cube cells return to air. Actor inventory/cursor
is empty, advancements revoked and spawn restored. Stopped player NBT verifies
(3.5, -60, 5.5), rotation (0, 0), selected slot 0 and empty inventory. Final and
prototype clients exit; zero-player guarded shutdown retires both accepted
source generations and the debug endpoint disappears. General config hash stays
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

User client 41422/generation 21 adopts immutable `ore-refining-fit-20261211`,
main JAR SHA-256
`d92be96db396631bf1fa085f587ddf90ac1fc8695bf41a356233918d9794a859`.
Its sixteen occupied native slots, pose/health and eleven complete source account
fields match before/after. Authority 6148 is not restarted, previous client 98328
exits, and Fabric island client 27900 remains render-ready without mutation.

Raw evidence is under `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-ore-refining-`; the original corpus is
`neoforge-ore-refining-original-20261211`. Acceptance hashes source, fixtures,
drivers and captures. Full-goal completion and human approval remain false.
Other processors/reactors, tool/module behavior and equipped gear, remaining
render features, IE formation/wires/local simulation, arbitrary mod execution
and combined Fabric/NeoForge authority remain open.
