<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: shared remote menu routing and native IE crate storage

## Working common boundary

Remote registry preparation previously mapped blocks, items, block entities,
sounds and arguments, while ordinary open-screen packets still used local menu
IDs. Supported Mekanism screens bypassed that gap through their custom framework
payload, so the preceding three-module join did not qualify ordinary mod menus.

`RemoteRegistryMapping` now prepares the optional `minecraft:menu` wire palette
with the other unpublished session registries. Existing native types/factories
retain identity. New remote types retain their logical resource identity; known
native factories remain native, and external types use `ContentContainerFactories`.
Catalogs without a menu registry retain the earlier behavior. The generic packet
parser and native screens contain no NeoForge, IE or source-menu branches.

`ContentContainerFactories` participates in the existing shared contribution
publication. Registrations are bounded and identity-owned, reject replacement of
built-in factories and reject duplicate routes. A retained session factory resolves
the current route on every build rather than holding the previous source callback.
Quiescent retirement waits for active builds, closes the route's surviving
containers and removes their opened/container references. Unqualified or retired
routes retain the existing UnknownContainer fallback; no supported UI is fabricated.
This does not add arbitrary source menu bytecode execution.

The IE edge registers the pinned `immersiveengineering:woodencrate` menu only.
Original `CrateMenu`, `IEMenuTypes` and `WoodenCrateBlockEntity` define 27 ordinary
slots followed by the 27 player inventory and nine hotbar slots. Both wooden and
reinforced blocks use this same menu. The route validates the session version
and catalog fingerprint, then builds the existing native `Generic9x3Container`.
Ordinary slot packets, revision handling, inventory synchronization and actions
remain owned by the existing container pipeline. The original authority enforces
crate item predicates; no independent local IE crate simulation or crate-renaming
control is claimed. Specialized IE machine menus remain outside this route.

## Native rendering defect resolved

The first acceptance capture showed all items and working slot positions, but
only the first crate row background. `GenericContainerScreen` passed an unsafe
view of a mutable offset into child render caches, then mutated the same offset
for later rows. Cached offset equality therefore reused the first row geometry.
It now supplies immutable offset values for each child placement. This fixes the
shared generic screen used by ordinary containers, without a source-specific UI.
A CPU GUI fixture checks distinct row geometry for one, three and six rows across
three cache rebuilds. It uses fixture UV bands; actual resource fidelity is
qualified separately by native captures.

## Native acceptance and evidence boundaries

An isolated original Core+Generators+IE authority ran on 25570 (PID 79144), using
the pinned helper and source artifacts from the preceding activation checkpoint.
Account CombinedProbe joined the same prepared mixed pack. The first client
81381/generation 4 exposed the row defect and was retired. The corrected immutable
client 94881/generation 5 used
`build/install/minosoft-hot-reload/immersive-containers-fixed-20261211`, main JAR
SHA-256 `c2fe75a1573e3bf6257075fb37d46011cb8cd6ea1140213519f1c4875c3ce7a4`.

The wooden fixture at (4,-60,3) contained 24 copper ingots in slot 0 and eight IE
electrum ingots in slot 26. The reinforced fixture at (6,-60,3) contained 12 iron
ingots. Both cells were verified air before placement. Native captures show the
correct titles, three complete rows and item contents. Ordinary native shift-click
moved all 24 copper into player hotbar slot 8; both source NBT and native inventory
agreed. Shift-clicking the hotbar stack returned all 24 to the crate, leaving the
player empty and the eight electrum untouched. Closing/reopening produced a new
window and the same two original stacks. The reinforced block opened through the
same normalized type and showed its 12 iron ingots.

The corrected client retained the hardware-bounded nine static texture pages and
had no prior OpenGL 1281/1282 or unusable-array warnings. These are correctness
captures, not performance measurements. Darkness in the surrounding world is the
recorded source night/thunder state, not a new terrain qualification claim.

## Checks and restoration

- Java 25: 3,349 root cases (804 skipped), 116 launcher cases, 188 integration
  cases across 50 classes; zero failures/errors. Original source/artifact fixture
  environment was enabled for the opt-in integration suite.
- The expanded normal-activation integration exercises every mapped menu ID,
  preserves the native chest type, decodes an ordinary open-screen packet into
  the native 27-slot crate, and verifies opened-container/retained-route retirement.
- `installDist`, `git diff --check` and guardrails pass: 4,695 source files,
  361 accepted-debt entries. No debt baseline changes in this checkpoint.
- Reference GUI was closed, both owned crates restored to air and verified,
  actor inventory verified empty, advancements revoked and actor returned to
  (3.5,-60,5.5), yaw/pitch zero. The probe was disconnected; authority shutdown
  was requested only after zero players. Endpoint retirement and process exit
  were checked separately.
- Existing user Core+Generators client 34037/authority 6148 and Fabric island
  client 27900 stayed running; neither user world was migrated or restarted.

Durable receipts and PNGs are under the configured out-of-source modpack store:
`inspection/neoforge-ie-containers-acceptance.json` and the matching
`neoforge-ie-containers-*` artifacts. This is remote source-authoritative storage
acceptance, distinct from local simulation, Content Forge grades or human approval.
IE machine menus, wires, formation, source rendering parity and broader Mekanism
behavior remain open. LOADOUT-7 and the full compatibility goal remain active.
