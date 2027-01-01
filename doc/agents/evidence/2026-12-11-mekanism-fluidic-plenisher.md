<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Fluidic Plenisher native state and world filling

LOADOUT-7 remains partial. The Fluidic Plenisher now opens a native machine
screen with fluid/energy storage, discovery phase, activity, security, redstone
and its original speed/energy upgrades. Native bucket transfer, contained world
filling, maintenance, reset, accelerated operation and restart are verified.

The source remains Mekanism 10.5.20.41, commit
`b66db9e2592b7f848b1379521926c3e17a965223`, original artifact SHA-256
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
The opt-in reference helper observes original detached menus and serializers;
its seeded fixtures are separate from native gameplay evidence.

## Shared contracts and source semantics

`MekanismPlenisherProperties` decodes the original ten trackers into existing
native machine state: access/security/redstone, a 10,000 mB input buffer, four
energy values, discovery completion and activity. The new optional common
`scanComplete` field describes completed world-node discovery. It does not imply
that the device is idle: original maintenance can continue refilling the cell
below it. The existing `operating` field remains independent. No fabricated
recipe progress or selected-resource state is supplied.

The shared environment panel displays discovery and activity independently;
there is no loader or Plenisher check in the screen. Quantities retain the
existing exact four-decimal joule domain and ordinary millibucket storage.
Reported consumption follows the original activity flag and synchronized rate.
The native fluid-device layout shares the Pump's real slots 2/3/4 and hidden
upgrade slots 0/1. Source IDs are retained while native placement of controls
keeps labels clear of inventory slots.

The original attribute supports only speed and energy upgrades, both maximum
eight; neither filter nor muffling is exposed. Existing owned upgrade commands,
security normalization, redstone requests, placement rules and native inventory
actions are reused. Energy enters from the back, fluid enters from the top,
and the sides are fixed rather than configurable. Original world filling runs
on the remote authority; no local simulation is inferred from these checks.

## Automated validation

Three integration tests replay original initial, seeded water, completed
discovery, active lava-maintenance and reset packets. They verify ten trackers,
41 source slots, separate phase/activity state, reset retaining stored fluid,
the two original upgrade kinds/counts, rejected unsupported removals, owned
retirement, bounded storage, both Boolean boundaries, duplicate/trailing input
rejection, accepted-state preservation after failure, native slot hit testing,
consumption labels and discovery-label changes. Lava here is seeded original
serializer evidence, not a claim of native lava-world acceptance.

Java 25 checks pass: 280 integration tests in 83 classes without skips; 3,365
root tests in 383 classes with 804 optional skips; 116 launcher tests in 23
classes without skips. There are no failures/errors. `installDist`, reference
helper build and guardrails pass. Guardrails cover 4,787 source files, unchanged
361 accepted-debt entries, four compliance matrices, 41 rows and 46 pinned
artifacts. No baseline edit is made for this checkpoint.

## Native authority checks

The isolated original Core+Generators+Immersive Engineering authority runs on
25570/25580. Client 50841/generation 61 places the Plenisher natively using a
granted item. A single temporary cavity below it is enclosed by four original
grass blocks and original dirt below, all checked before filling. This bounds
the world changes. Authority-created energy cubes are power fixtures, not native
placement evidence. Source clock queries verify completion of each requested
tick interval before quantities are compared.

Three native water-bucket insertions supply 3,000 mB, with all three empty
buckets recovered through ordinary inventory clicks. The wrong east-side
energy cube cannot charge the machine or fill the cavity over twenty ticks.
A correct north/back cube then supplies power from a 100,000 J boundary.

| Operation | Result | Exact energy cost |
| --- | --- | --- |
| First twenty-tick exploration cycle | Place 1,000 mB water in the cavity; buffer becomes 2,000 mB | 2,000 J |
| Next twenty ticks | Discover no further reachable cells; search becomes complete | 2,000 J |
| Twenty maintenance ticks with cavity full | No fluid change; idle | 0 J |
| Empty the owned cavity, then twenty maintenance ticks | Refill 1,000 mB; buffer becomes 1,000 mB | 100 J |
| Twenty ticks under native HIGH without signal | No fluid/energy change | 0 J |

The maintenance result is intentionally distinct from exploration: once search
is complete, the original source charges only a successful refill tick. Both
phases normalize into the same common screen while remaining visibly distinct.

Native upgrade insertion installs one speed and two energy upgrades. Stored
energy is transferred from the cube into the increased 71,132 J machine
capacity without changing the combined 95,900 J total. The source is held under
HIGH; advancing the clock before the final native previous/next edit establishes
a fresh dirty boundary, following the Pump's frozen-clock persistence finding.

## Restart, reset and accelerated operation

Authority 46455 and client 50841 are retired. A bounded stopped Anvil inspection
verifies completed discovery, the used node, 1,000 mB water, upgrades 1/2,
71,132 J machine storage and HIGH mode. Authority 57541 and client
57744/generation 62 rejoin the same tested binary. Nine relevant source fields
per block compare exactly: energy, fluid buffer, upgrades, discovery completion,
active/used nodes, progress, redstone mode and security. Native storage,
capacity, phase and activity also match the pre-restart snapshot.

A native sneaking Configurator interaction clears traversal completion and
active/used nodes while retaining 1,000 mB stored water. After emptying the owned
cavity, the upgraded machine has not filled it at thirteen ticks and has filled
it at fourteen, consuming exactly 1,400 J. The source's one-speed/two-energy
combination retains 100 J/t while reducing the operation interval to fourteen
ticks. An additional fourteen ticks with the buffer empty consume zero energy.

Native removal recovers one speed and two energy upgrades, alongside the three
empty buckets. Removing the energy upgrades lowers capacity to 40,000 J and
clamps the stored amount, explicitly discarding 31,132 J. This source capacity
clamp is accounted separately from operation costs; it is not a transfer loss
or unexplained missing energy. The combined remaining fixture storage is
63,368 J. A framebuffer verifier confirms all 41 visible machine, player and
upgrade slot borders, each with 1,088 matching pixels. Captures are also
inspected visually; this is not shader-parity or performance evidence.

## Restoration and main adoption

Both isolated clients, both source authorities and their endpoints are retired.
Four cells return to air, the original cavity grass block is restored, and five
surrounding cells are verified unchanged. Eleven actor fields match their
initial snapshot. Stopped player NBT confirms the recorded position/rotation,
empty inventory and selected slot. The resource profile is byte-identical and
has no acceptance palette. Source general configuration SHA-256 remains
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

Cleanup explicitly removes the remaining 63,368 J in owned power fixtures and
1,000 mB of owned world water. Two earlier owned water cells of 1,000 mB each
were emptied for the maintenance/reset checks. Those fixture removals are
separate from the measured machine-operation and transfer boundaries.

The tested immutable distribution is
`build/install/minosoft-hot-reload/plenisher-20261211`, main JAR SHA-256
`3167a9c3f7772da1e7e459677e14709f54b8184bb6941d58f48aa1fe17d7742e`.
Main client 65475/generation 33 adopts it while authority 22166 and the original Fabric
client 27900/authority 27807 remain running. Post-adoption checks confirm joined/render-ready state, zero missing asset-file
lookups, 2,822 recipes including forty food declarations, sixteen occupied
inventory slots and eleven source account fields preserved exactly. The main helper is unchanged; fixture export is not needed by gameplay.

Evidence is retained in `~/Library/Caches/Minosoft/modpacks/inspection/`, prefix
`neoforge-plenisher-`; `neoforge-plenisher-acceptance.json` indexes source,
checks, native boundaries and restoration. `MINOSOFT_PLENISHER_FIXTURES` selects
the retained original serializer fixtures for integration replay.

Larger/mixed-fluid traversal, native lava placement, the configured 4,000-node
limit, every upgrade combination, all attachment/drop variants, other machines,
reactors/multiblocks, tools/modules, remaining renderers, local simulation and
combined Fabric/NeoForge authority remain open. Full-goal completion and human
approval remain false.
