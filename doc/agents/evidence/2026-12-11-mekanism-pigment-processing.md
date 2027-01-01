<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Pigment extraction, mixing and painting

LOADOUT-7 remains partial. Pigment Extractor, Pigment Mixer and Painting Machine
now use existing native machine and chemical services. This extends the
[conversion/reaction checkpoint](2026-12-11-mekanism-conversion-reaction.md), with
actual original-authority recipes, physical pigment transfer and restart checks.
Other machines and the broader loader compatibility objective remain open.

## Source boundary and common fundamentals

`MekanismPigmentProcessingProperties` translates the pinned original 14/17/15
trackers into typed chemical, energy, progress, redstone, access and upgrade
state. Extractor capacity is 20,000; Mixer input capacities are 1,000 each and
output 2,000; Painting input capacity is 15,000. The decoder validates each
physical capacity before publishing a complete candidate. Over-capacity input
cannot replace previously accepted state, even when it would fit the Mixer's
larger output. All identities resolve through the session pigment registry.

Extractor and Painting retain original 100/200-tick base progress. Mixer reports
actual energy use without an invented progress gauge. Source-only errors,
tracker indices, transmission ordinals and command bytes stop at the adapter.
There is no new source-specific UI: existing chemical panels, machine slots,
ports, upgrades and security controls consume the normalized snapshots.

The Extractor reuses the Oxidizer native layout, Mixer the Chemical Infuser
layout; Painting declares an ordinary six-slot layout with a clear energy slot
at y=18 and inventory y=100. Original source menu totals are 41/42/42 slots,
including two hidden upgrade slots. Native visible counts are 39/40/40. Original
slot identities are retained. All three join the existing owned block-entity,
placement, interaction and harvesting definitions. The inventory now reports
nineteen single processors and remains PARTIAL.

Extractor pigment output, dual Mixer input/output and Painting input use the
existing common chemical-port configuration. Mixer container routes retain
bidirectional permissions independently of primary/secondary purpose; Painting
retains its extra pigment-container route. Original ejection subscription order
is item/pigment/energy for Extractor and Painting, pigment/item/energy for Mixer.
Only original controllable families accept toggles. Existing speed/energy/
muffling upgrade support and acknowledged request lifecycle apply unchanged.

## Original observation and tests

`PigmentProcessingObservation` reuses detached original menu observation and
adds a separate `pigmentProcessing` manifest array. Registered red, blue and
purple pigments are checked before registry lookup and inserted with the
original checked stack setters. Energy, progress/errors and Mixer energy-used
values are explicit synthetic observation inputs. They qualify serialization
and schema, not a gameplay run. No source classes initialize in the production
adapter; reflection stays in the opt-in reference fixture helper.

`NeoForgePigmentProcessingIntegrationTest` exercises public content factories,
menu opening and updates, native controls and screen input targets. Three tests
cover quantities and unequal physical capacities, atomic rejection/recovery,
all 26 original item/material route states, 108 exact side requests, ten exact
ejection requests, both upgrade/ejection subscription orders, route NBT
round-trips and retired controls. Every visible native slot remains clickable;
idle screen preparation retains its mesh.

The initial broad regression caught an overlong capability note at the existing
512-character inventory boundary. Splitting the note preserves that limit; no
native client launched the rejected build. The final broader regression passes
254 integration tests in 75 classes without skips, 3,365 root tests in 383 classes
(804 optional skips), and 116 launcher tests in 23 classes, all without failures
or errors. Guardrails pass 4,763 sources and four matrices (41 rows, 46 pinned
artifacts) at the unchanged 361-entry baseline.

## Native chain and independent accounting

Client 73086/generation 40 joins isolated Core+Generators+IE authority 69756.
CombinedProbe places all three machines normally. The Mixer also creates its
original upper bounding block. Setup supplies three isolated 100,000 J cubes
and grants one red dye, one blue dye and one white wool. These are explicit
fixture inputs; admission, route controls, physical transfer and processing use
native input and original source behavior. Each recipe's inputs are observed
under HIGH redstone and held another 2.1 seconds before native Previous starts it.

- Red dye yields 256 red pigment in 100 ticks for exactly 20,000 J. Native
  Extractor output routing moves all pigment into the paused Mixer's right tank.
- Native Mixer routing selects its other input. Blue dye yields 256 blue pigment
  for another 20,000 J; all reaches the left tank through the same physical edge.
- Mixing consumes both 256-unit inputs and produces 512 purple pigment for
  exactly 51,200 J. All thirteen recorded native snapshots preserve equal
  inputs and twice-either-input plus output = 512.
- Native output routing sends all purple to Painting. One white wool consumes
  256 pigment in the original 200-tick recipe for exactly 20,000 J, producing one
  purple wool. Native input recovers that item; 256 purple remains in the machine.

Settled original NBT energy sums independently verify 300,000 → 280,000 → 260,000
→ 208,800 → 188,800 J: exactly 111,200 J consumed. No processing simulation runs
in Minosoft. Original pinned recipe JSON and usage/storage configuration are
retained with the acceptance evidence.

Source save/stop and authority 77592 plus client 77978/generation 41 preserve
inventory and all seven block NBT records byte-for-byte. Fresh Painting window 1
retains 256 purple and 40,000 J. A normal click at the Mixer's upper bounding
block opens exactly native Mixer window 2 through the existing single-hop
interaction handling. Twenty-two accepted PNGs pass 871 exact slot-border and
22 Inventory-label checks; a world-only negative fails the same oracle. These
qualify the named workflows and screens, not general visual parity or approval.

## Cleanup and adoption

Six compare-owned machine/cube cells return to air and source removal also
clears the seventh upper bounding cell. Actor inventory is empty, advancements
revoked and pose restored. Stopped player NBT verifies position (3.5, -60, 5.5),
rotation (0, 0), selected slot 0 and empty inventory. Both probe clients and
source generations exit through guarded shutdown and the debug endpoint
disappears. General config remains exactly
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

User client 78875/generation 23 adopts immutable `pigment-20261211`, main JAR
SHA-256 `2e812f5068ed9c7831f0ec44a0e1e8c6900b4db903849d2b8a15ce04f0b89e7d`.
Sixteen native inventory slots, pose/health and eleven complete source account
fields match before/after. Previous client 66297 exits. Main authority 6148
continues without restart and Fabric island 27900 remains render-ready without
mutation.

Raw evidence lives in `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-pigment-`; accepted original corpus is
`neoforge-pigment-original-20261211`. The acceptance receipt verifies hashes,
conservation, process retirement, restoration and adoption. Full-goal completion
and human approval remain false. Other processors/reactors, tools/modules and
equipped gear, remaining rendering features, IE formation/wires/local simulation,
arbitrary source execution and combined Fabric/NeoForge authority remain open.
