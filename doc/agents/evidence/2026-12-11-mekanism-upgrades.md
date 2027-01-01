<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: upgrade tracking and native machine controls

## Missing behavior and common contracts

The preceding factory checkpoint exposed source upgrade slots as hidden and
rejected their additional tracker indices. Machines could run, but users could
not install or retrieve speed/energy/gas/muffling upgrades through native menus.
Source upgrade counts, installation progress and derived storage/tick changes
needed to remain authoritative, with source window selection at the adapter edge.

Shared `MachineUpgradeEntry` validates counts against bounded maxima.
`MachineUpgradesState` detaches and exposes an unmodifiable 1–16-entry inventory,
with unique resource identities and a typed installation gauge. The optional
`MachineUpgradeControl` supplies input/output slot identities and owned open/remove
requests. `MachineContainer` enables those slots/sections only after the accepted
upgrade snapshot arrives; output uses the existing remove-only policy. Native
screens remain independent of source ordinals and packet channels.

`MachineUpgradePanel` uses ordinary ContainerItemsElement inventory actions,
separate installed counts, progress, remove-one/all controls and paging beyond
four entries. Slot and button hit testing shares the native container pipeline.
Panel height participates in vertical placement so the four-row Ultimate panel
fits beside both the main inventory and the chemical sidebar. Existing layouts
and machines without this optional contract retain their previous behavior.

The first native probe caught stale retained waiting geometry after a successful
source acknowledgement. The panel's apply step now invalidates its cache. The
regression renders and retains the waiting state before supplying the accepted
snapshot, then requires the expanded panel geometry and typed targets. The fixed
candidate visibly renders the acknowledged state in the later native captures.

## Source boundary and ownership

`MekanismUpgradeDefinition` describes only the 49 supported blocks: 36 factories,
nine single processors and four generators. All processors/factories accept speed,
energy and muffling; only purifying/injecting variants add gas. Compressing does
not support gas upgrades in this pinned original build. Generators accept muffling
only. Energy cubes have no upgrade panel. Counts and allowed sets were observed
from original component constructors, not inferred from machine display names.

`MekanismMachinePropertyState` can append the one original upgrade stream while
preserving the base schema. Progress and supported counts are INT fields after
the base tracker range; installation progress is 0..20 source ticks. The combined
schema stays within 128 fields (the largest supported stream uses 70). Complete
candidates validate before publication. While awaiting the upgrade extension,
complete base values still validate before partial decoder state is retained.
Bad counts, types, indices, security/progress or trailing data preserve accepted
state. Derived energy capacity, per-tick usage and required recipe ticks continue
to come from the ordinary source trackers.

`MekanismUpgradeCommands` permits one subscription per current owned menu. It
validates synchronized state, protocol, active connection and exact loaded block
identity, selects the source upgrade window, then starts the source component
stream. WindowType.UPGRADE ordinal 8, UPGRADE_WINDOW key 2, interaction ordinals
3/28/29 and source upgrade ordinals remain at this boundary. Remove requests only
name supported installed entries and never predict a changed count. The common
machine command owner retires the quiescent subscription owner and weak maps
before its container/state registrations. Closing/reopening a menu creates a
fresh decoder/subscription instead of appending the same stream twice.

## Original fixtures and automated verification

The explicit reference-only factory export now also observes upgrade components
and 13 supported single-machine menus. It checks the exact Core artifact and,
for generator records, the exact Generators artifact. Reflection constructs
unattached original block entities and an unjoined fake player; it does not
place blocks. Each record retains allowed upgrade identities/ordinals/maxima,
tracker start index, initial/seeded extension payloads and a combined source
payload. Counts and progress in these fixture packets are synthetic. Source
reflection is confined to the opt-in helper and never enters the production
adapter or common engine/UI.

The new authoritative fixture directory contains 49 menu records and 232
original-serializer payloads totaling 25,322 bytes. It has 36 `factories` and 13
`machines` records, with manifest-last publication and individual payload hashes.
Core SHA-256 remains
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`;
Generators remains
`5c6fd7349fde737544a3db6b1ed2ac1e9b768e5c849ac60b75655cf823cfbf30`.

All 49 source cases open the native menu, decode the original base and extension,
verify supported counts/maxima, exact source command bytes, duplicate-open
rejection, invalid-count/base-state rollback, combined updates, changed-context
rejection and retirement. Shared tests check detached/immutable bounded entries
and exercise waiting-to-ready retained geometry, real slot identities, disabled
controls, typed one/all commands, paging and idle mesh reuse. Prior factory,
protocol, energy, model and Fabric bridge checks remain in the broader run.

Final Java 25 validation: root 3,346 cases, 2,542 passing and 804 configured skips;
launcher 116 passing; integration 185 passing across 48 classes, no skips,
failures or errors. Guardrails preserve 361 accepted debts, without tightening.
External logs/receipts use `neoforge-upgrades-`; the acceptance JSON pins the
accepted binary, source fixture manifest, captures, ledgers and cleanup.

## Native installation, processing and recovery

The isolated original authority ran the existing flat
`mekanism-transmitters-reference` world on 25572/25582, PID 50293. Only its private
reference-helper artifact was replaced, after unlinking the prior hard link.
The original user authority on 25568/PID 6148 and its helper stayed untouched.
Three positions were verified air before placing the owned Basic Smelting
Factory, Ultimate Purifying Factory and Solar Generator fixtures.

A separate UpgradeProbe native client used the normal Core/Generators prepared
view. The rejected first candidate was client 85808; the cache-fixed accepted
candidate was client 1343, generation 2. Through a primed pointer and ordinary
hotbar slot actions, the Basic factory accepted two speed and three energy
upgrade items. Their source-count acknowledgements and the rendered panel agree;
capacity rose from 30,000 to 71,142 J. Three granted iron ores were inserted via
the normal input slot, with native sorting enabled. Every lane reported 112 ticks
instead of 200 and produced one iron ingot. The source-authority energy ledger
is exact: 50,000.0000 - 27,597.2000 = 22,402.8000 J, matching the observed aggregate
200.0250 J/t times 112 ticks. The source config has maxUpgradeMultiplier=10;
these values are observed original behavior, not a guessed power-of-two rule.

After explicitly draining the owned fixture's remaining energy to avoid a
capacity-shrink loss, native remove-one/all controls and ordinary output pickup
returned all two speed and three energy upgrades. The source component became
empty and the original 30,000-J capacity/200-tick duration returned. Player NBT
and native inventory independently account for all five recovered upgrade items.
The three recipe ingots remained in the owned machine output slots.

The nine-lane Ultimate Purifying factory then accepted one gas and one muffling
upgrade through its virtual input. Its 70-field combined stream, 1,890-unit gas
tank, four-row panel and full-width inventory/sidebar visibly work. Closing and
reopening the menu re-created the subscription and retained both installed
counts. Solar Generator offered only muffling and accepted one item through its
native upgrade slot. These runs qualify installation/counts/removal and remote
processing, not native looping-sound parity or a separately executed upgraded
gas recipe for every factory type.

The inspection directory retains accepted installed/processing/output/removal,
Ultimate and generator captures plus a checked normal-input driver. Captures
are native consumer evidence, not original-client pixel parity, performance
benchmarks, catalog grades or human approval. Grants and the recipe energy charge
are explicit isolated fixtures, not survival acquisition evidence.

## Cleanup, adoption and limits

The probe inventory was cleared and advancements revoked. All three fixture
blocks were compare-owned restored to air and verified. Both probe clients exited
and the isolated authority saved/stopped with zero players. No blocks or upgrade
items were introduced into the user's world.

Previous user client 41758 was gracefully disconnected after fresh observations
and exited before replacement. Native client 34037, trajectory
`mekanism-solar-20261210`, generation 5, adopts
`build/install/minosoft-hot-reload/upgrades-accepted-20261211`.
Main JAR SHA-256 is
`d414c3977fd2cbe5950e6541d648e10674c65e1b25b1e5a659cd849a90c68156`.
It is joined/render-ready on the unchanged authority PID 6148. Player position,
rotation, health/game mode and all 16 occupied slots agree before/after;
independent source inventory NBT agrees in full. No pose/inventory mutation was
issued to the user account. The Fabric/Naturalist island is observed only.
Preserve this isolated distribution while the user JVM lives.

Other configuration/security/side panels, additional machine menus, full item
modules/audio behavior, formed multiblocks, native local machine simulation,
cross-mod energy execution, IE activation and a combined Fabric/NeoForge server
remain incomplete or unqualified. Mod availability remains partial and LOADOUT-7
stays open.
