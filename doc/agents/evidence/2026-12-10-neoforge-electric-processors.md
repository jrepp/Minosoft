<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Three native Mekanism processor screens

Owner: LOADOUT-7. The exact Mekanism 10.5.20.41/NeoForge 20.4.253 adapter
now supports Energized Smelter, Crusher and Enrichment Chamber menus through
the same native machine container, inventory actions and replicated screen
state. This extends the [managed client checkpoint](2026-12-10-neoforge-managed-pack.md);
it does not establish arbitrary machine-menu support or native local authority.

## Source contract

The pinned source revision `b66db9e2592b7f848b1379521926c3e17a965223`
defines all three machines as direct `TileEntityElectricMachine` subclasses.
They differ in recipe lookup, while inventory construction, energy-container
tracking, error flags and progress tracking come from the same class hierarchy.
`MekanismTileContainer.addSlots` adds two upgrade slots before the three
inventory slots: input 2, output 3, energy item 4. The tracker contract remains
the same exact 13-field schema already accepted for the smelter.

`MekanismElectricMachineProperties` is the renamed shared source codec.
`NeoForgeMachineAdapter` explicitly allows these three identities, checks that
the requested menu matches the loaded block at the supplied position, and
translates updates into native `MachineScreenSnapshot`. Source packet IDs,
tracker ordering and floating-long codecs remain confined to this edge. The
engine and screen consume no additional NeoForge-specific types. Other menu
identities still reject explicitly before replacing an open container.

## Actual upstream processing chain

The existing isolated reference server and unmodified original JAR/catalog
pins were retained. The new fixture places a north-facing Crusher at
`(-1,100,0)` and Enrichment Chamber at `(1,100,0)` beside the existing smelter.
Both positions were air and placement was conditional on that check. The
main Fabric crescent game was not modified.

The managed actor began with eight iron ingots. Operator fixture setup added
two redstone and one cobblestone to previously empty hotbar slots. Native
screen clicks then performed the entire chain, including output retrieval
and movement between the machines:

| Machine | Input | Replicated processing sample | Result |
| --- | --- | --- | --- |
| Crusher | 1 cobblestone + 1 redstone | 8,800 J, tick 24/200, cost 50 J/tick | 1 gravel, 0 J, input empty |
| Enrichment Chamber | The Crusher's gravel + the remaining redstone | 9,300 J, tick 14/200, cost 50 J/tick | 1 flint, 0 J, input empty |

These values agree with the pinned original recipes
`crushing/cobblestone_to_gravel` and `enriching/conversion/gravel_to_flint`.
The original server supplied gameplay and authoritative inventories; no debug
operation directly filled a machine or fabricated its result. Each redstone
provided 10,000 J and each process consumed 200 × 50 J. Native clicks took the
final flint into hotbar slot 2. Server NBT confirmed exactly the original eight
ingots plus one flint, with both machines empty and progress zero. The actor
was restored to `(0.5,100,-3.5)`, yaw 0, pitch 16, and the server saved/flushed.

The normal managed parent/client then stopped and rejoined against the unchanged
server. The eight ingots and single flint persisted, and both machines remained
empty with zero progress. The client was left running at the restored pose,
with no presentation time/weather override. The updated ladder produced immutable
view `6fcf6db4b4733f27cda1440d172837a3d0064edaf74359693f6adf70eee0c4b4`;
JAR/catalog hashes did not change. Rejoin receipts are
`neoforge-electric-chain-rejoined-*`.

## Verification

- `NeoForgeMachineIntegrationTest` now runs the full envelope, prelude, tracker,
  rollback, fractional energy, security, stale-window and repeated-cleanup
  assertions for all three identities. Unsupported menus and mismatched loaded
  block/menu contexts leave the previous container intact.
- The direct saved-PNG gate passes 35 captures, all 1,365 slot-border samples,
  and both labels per image. The initial Enrichment Chamber ready capture
  contains an ordinary gravel tooltip over slots and is intentionally excluded;
  its processing/completed captures have the pointer outside the panel.
- Java 25 compilation, normal immutable preparation and pure pack inspection
  pass. The common inventory now names the three supported menus and retains
  partial availability. Structural guardrails pass with 361 accepted-debt
  entries and all four compliance matrices.

Local out-of-source receipts include `neoforge-electric-machine-checks.log`,
`neoforge-electric-capture-checks.log`, `neoforge-crusher-*`,
`neoforge-enrichment-*`, `neoforge-crusher-output-taken.txt` and
`neoforge-electric-chain-final-server.txt`. Saved JSON pairs assert the exact
processing samples and final results. Raw runtime logs and screenshots are not
tracked in source control.

## Open acceptance

The new fixture machines have not established generator behavior, sided
automation, upgrade slots, side/security configuration controls, break/drop
fidelity or a second mod's energy interoperability. Remaining machine menus and
specialized item models are unavailable. The existing smelter full-server
restart evidence must not be read as a full-server restart of this new chain.
Automatic NeoForge server provisioning and combining the main Fabric pack with
NeoForge authority remain separate open work.
