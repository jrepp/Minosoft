<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism Generators reference lane

Owner: LOADOUT-7. This checkpoint extends the source-format edge from one core
artifact to the exact core/Generators pair. The subsequent [Solar screen
checkpoint](2026-12-10-neoforge-solar-screen.md) adds its native menu and tablet
charging; other generator menus remain open. Importing an artifact does not
implement its Java behavior in Minosoft.

## Exact inputs and isolated authority

The matching [official Generators release](https://modrinth.com/mod/mekanism-generators/version/s68xuFXt)
is MekanismGenerators-1.20.4-10.5.20.41.jar, 1,066,222 bytes, MIT-licensed.
The Modrinth version API identifies the required core release as `CzRJjYwn`.
Downloaded bytes match the API's SHA-1 and SHA-512; the retained SHA-256 is
`5c6fd7349fde737544a3db6b1ed2ac1e9b768e5c849ac60b75655cf823cfbf30`.
The core JAR remains
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.

A second isolated Java 25 / Minecraft 1.20.4 / NeoForge 20.4.253 server runs
the pair and existing bounded registry/recipe exporter. Game/RCON loopback
ports are 25568/25578; world `mekanism-generators-reference`, seed 728104.
The existing core reference world/server and the main Fabric crescent world
were not repacked. The owned core test client was stopped before replacing its
installed distribution; its ingots/flint and world remain saved separately.

The new catalog SHA-256 is
`149c59301512a2d15b75fdb5be83b9ad557ada2455740043b72ade95ae8e46a1`:
1,286 blocks, 1,726 items, 29,360 states, including 228 external blocks and
414 external items. The original recipe packet SHA-256 is
`d54cefae854baa0e1fcd2e592f43d401d2e58f6bd9373114a855efa72b2d1ff7`.
Both exports were archived outside source under
`inspection/generators-reference-fixtures/<catalog-hash>/`.

## Source edge and shared consumption

`NeoForgePackPreflight` accepts the exact core artifact, optionally with the
exact matching Generators artifact when the catalog includes that module. It
requires the complete matching artifact set, checks duplicates/hashes/version
and dependency closure, and rejects any other content namespace. Activation
owns both asset providers and publishes both mods in the common inventory;
engine consumers retain the same shared content/recipe/container contracts.
The original core-only pack remains valid.

Generators' legacy `META-INF/mods.toml` names only its required core dependency.
Metadata discovery now recognizes NeoForge's explicit `type` dependency schema
without requiring every addon to repeat a direct platform dependency. Classic
Forge IDs, legacy `mandatory` dependencies, ambiguous empty legacy metadata
and mixed-format archives still reject. The common dependency validator rejects
an addon whose required core is absent. No upstream class is initialized.

The selected two-module handshake adds exactly the original Generators
serverbound `gui_interact` and `tile_button` channel declarations. Channel
negotiation does not claim implementation of their GUI actions. A real managed
client join negotiated 9 configuration and 65 play channels, 24 registries,
29,360 states and 10 config files with no handshake failure. The source-controlled
pack view is `b5c7115764ad236c1fe8b427989141e919c1d272e3984c8a9700106db6ce548a`.

## Live fixture and open acceptance

Solar Generator is the selected first generator. Pinned source declares its
energy output on the bottom relative side. In this fixture it sits at
`(0,101,0)` over the existing processor type at `(0,100,0)`. A second solar at
`(1,100,0)` sits beside an empty smelter at `(2,100,0)` to check the wrong side.
The new server's authoritative daylight/weather cycles are frozen for controlled
tests; the main and original processor worlds retain their own settings.

Upstream NBT initially showed the bottom-connected smelter charging to 20,000 J
and the solar buffer filling to 96,000 J. The side-adjacent smelter stayed empty
while its solar's buffer grew. These are upstream authority observations;
the client-driven recipe and generator-menu acceptance are separate checks.

The client then used the native smelter screen to insert one raw iron, with no
fuel item in either machine. At authoritative time 18000 (production stopped),
it received 50 J/tick from the solar buffer throughout the 200-tick process.
The native snapshot at tick 14 showed 20,000 J, last input 50 J/tick and the
expected raw iron. Completion yielded one ingot. Stable upstream buffers were
20,000 + 86,000 J afterward versus 20,000 + 96,000 J before: exactly 10,000 J
consumed, without loss/duplication. The side-adjacent smelter remained at zero.
Native clicks took the output into the initially empty actor inventory.

The owned client stopped, the server saved/flushed with zero players, and its
actual process terminated before restart. At the new server generation, the
20,000/86,000 J buffers and empty wrong-side machine persisted; the catalog
hash stayed identical. This is upstream server persistence, not a native local
transfer transaction. The final ladder prepared view
`db759070816928ea7dc2327f325d5def1d944b63ef0edcd07e4571b4f83d2d1c`.
The earlier b5c711... view records the initial ladder before gameplay acceptance.
The rejoined actor retained the ingot and the exact 20,000/86,000 J state.
The server was then restored to frozen noon/clear weather; the client remains at
(0.5,100,-3.5), yaw 0, pitch 16, with no client presentation override. The
original solar model renders in `neoforge-solar-final-world.png`; this does not
establish all generator models.

The live interaction check exposed duplicate main/off-hand block-use packets
for generic adapted machine blocks. A shared `ContentDefinition.consumesInteraction`
declaration now tells `ContentBlock` to consume normal use while preserving
pass-through for undeclared/crouched interactions. The source adapter declares
this initially for the three supported processors; the Solar screen checkpoint
extends the declaration to Solar Generator. Existing skeletal block interaction
behavior is retained. After replacement, one click opened exactly window 1
and the native container remained synchronized/open. Unsupported menu identities
retain no consumption declaration.

## Checks

Java 25 focused discovery/network tests cover transitive addon dependencies,
classic Forge rejection and the conditional channel offer. Exact-pack integration
covers the two-module catalog/counts, repeated asset/inventory ownership cleanup,
missing/duplicate addon rejection and the unchanged core-only lane. The interaction
fixture covers normal, plain, crouched and skeletal behavior. The complete
pinned two-module recipe packet decodes with no trailing bytes: 2,782 recipes,
1,253 processing recipes and 26 serializers, including independent fusion-fuel
input/output assertions against the original recipe JSON. The existing direct
PNG gate now passes 37 captures and all 1,443 slot-border samples plus labels.
Structural guardrails pass with 361 accepted-debt entries and four compliance
matrices covering 40 rows and 43 pinned artifacts. A final focused regression
run also passes the Fabric registry bridge, original core-only recipe packet and
all three processor packet fixtures (`neoforge-generators-core-fabric-regressions.log`).

Local receipts include `mekanism-generators-10.5.20.41-version.json`,
`neoforge-generators-pack-*`, `neoforge-generators-preflight.json`,
`neoforge-content-interaction-checks.log`, `neoforge-solar-sided-charged.txt`
and `neoforge-solar-*`. The night conservation snapshots are
`neoforge-solar-night-before.txt`, `neoforge-solar-night-completed-server.txt`
and `neoforge-solar-processing.json`; restart persistence is in
`neoforge-solar-after-server-restart.txt`. Runtime files, third-party artifacts and screenshots
remain outside source control. Remaining generator screens, upgrade/configuration controls,
cross-mod interoperability, break/drop fidelity and managed NeoForge server
provisioning remain open.
