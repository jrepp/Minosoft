<!-- Copyright (C) 2026 Jacob Repp -->

# Server-boundary evidence map

The [current normal three-module activation](../evidence/2026-12-11-neoforge-immersive-activation.md) qualifies source declarations/templates and remote cross-mod transfer; the subsequent [remote menu checkpoint](../evidence/2026-12-11-neoforge-container-routes.md) maps ordinary menu IDs and verifies native IE crate storage. These supersede earlier checkpoint statements that all native IE activation is unavailable. Specialized machine menus, wires, formation and local IE simulation remain open.

The [native structure checkpoint](../evidence/2026-12-10-ie-native-structures.md)
normalizes the original IE login payload into shared per-session structure
catalogs and immutable typed NBT. All 22 templates/1,364 parts/52 NBT entries pass
native dispatch and lifecycle checks; formation and presentation remain open.

The [session energy-config checkpoint](../evidence/2026-12-10-ie-session-energy-config.md)
adds synchronized FE/J rate and interoperability permission ownership. IE recipe
costs use the selected session's rate; missing configuration rejects before wire
consumption. Live payload replay and independent-session costs pass; port execution
and three-mod native activation remain open.

The [live declaration checkpoint](../evidence/2026-12-10-ie-live-declaration-sync.md)
adds an optional original-server configuration task, bounded session-bound
transfer and canonical NeoForge module channel composition. Original live payload
replay restores 15 fluid recipes; native IE activation and reload handling remain open.

The [server fluid-recipe checkpoint](../evidence/2026-12-10-ie-server-fluid-recipes.md)
adds a bounded per-slot original-server receipt and verifies a real datapack
override through the native decoder. Catalog and individual wire hashes reject
mismatched snapshots; live provenance/transport and IE activation remain open.

The [IE source-fluid checkpoint](../evidence/2026-12-10-ie-source-fluid-recipes.md)
adds named recipe decoder context and optional pinned-JAR enrichment for 15
fluid crafting declarations. Full original-packet fixtures pass; live activation
still requires authoritative declaration provenance and container execution.

The [IE recipe packet checkpoint](../evidence/2026-12-10-ie-recipe-packet.md)
decodes every original three-mod recipe record into shared processing, crafting,
recovery, cultivation and world descriptions, with explicit energy conversion.
Generated children and retained tools remain distinct. Fluid-aware projection
limits are marked; packet data acceptance does not enable native IE gameplay.

The [ingredient declaration checkpoint](../evidence/2026-12-10-ie-ingredient-declarations.md)
adds bounded original-codec fixtures distinct from recipe packet captures. IE's
ordinary ingredient synchronization sends expanded examples and omits the full
fluid predicate; the helper exports declarations separately and changes no gameplay.

The [session registry checkpoint](../evidence/2026-12-10-session-registry-identities.md)
separates pinned logical content from validated per-session numeric IDs. Complete
identity/ID permutations publish with the native registry palette; machine and
recipe adapters use the accepted session snapshot. Block IDs/palette remain
pinned, and missing/added identities and aliases still reject configuration.

The [IE interoperability checkpoint](../evidence/2026-12-10-neoforge-immersive-energy.md)
stages a separately pinned three-mod authority and verifies original Mekanism/IE
FE/J transfers, disabled-side behavior and a bounded receiver. Native IE
activation remains unsupported. The reference exporter now observes the end of
the first completed server tick, after generated-recipe startup callbacks.
A cold restart also exposed numeric item-ID drift; native activation requires
validated per-session mapping rather than assuming permanent source numbers.

LOADOUT-7 now has a [tracked NeoForge client pack checkpoint](../evidence/2026-12-10-neoforge-managed-pack.md):
normal preparation, pure inspection and managed launch against a separately
provisioned matching server. Shared remote mapping includes block-entity wire
identities while preserving native factories; unavailable factories do not imply
implemented behavior. The [managed server checkpoint](../evidence/2026-12-10-neoforge-managed-server.md)
now verifies pinned NeoForge provisioning, normal two-module join, native
Solar-powered processing and save/restart. Remaining menus/models and combined
Fabric/NeoForge gameplay authority remain open.

## Boundary

Minosoft is a client. This layer maps what it treats as “the server”: the
`ServerConnection` port, the remote Netty-backed connection, protocol state and
packets, plus the in-process `LocalConnection` used for a local world. The
repository also contains a development-only Fabric bridge for an external
pinned server; that bridge is not a Minosoft server implementation.

## Evidence map

| Status | Claim | Evidence |
| --- | --- | --- |
| Observed | The opt-in `character-test-fabric` module loads bounded content-forge catalogs and drives temporary vanilla item-display rigs through operator-only `/character` commands. The `character-lab` pack prepares a separate loopback server/world; rigs do not persist. Rendered fidelity requires the separate live gate. | `CharacterCatalog`, `CharacterTestMod`, focused tests, and `modpacks/character-lab/README.md`. |
| Observed | `ServerConnection` is the common boundary for connect, disconnect, detach, and clientbound sending. | `protocol/ServerConnection.kt`. |
| Observed | `NetworkConnection` adapts that boundary to the Netty client. | `protocol/network/NetworkConnection.kt`. |
| Observed | `LocalConnection` implements the same port without a socket and populates a play session directly. | `local/LocalConnection.kt`. |
| Observed | Local generation/storage is small and client-hosted. | `local/generator/`, `local/storage/`, and `LocalChunkManager.kt`. |
| Observed | `server/` at the repository root is local runtime state, not product source. | It is outside Gradle source sets and is excluded by the root agent contract. |
| Verified | `LocalConnection` can act as the authority for an adapted Tech Reborn registry snapshot and deterministic ore-generated chunks without a socket. | `LocalConnection`, `TechRebornGenerator`, `FabricSessionContentBridge`, and [live evidence](../evidence/2026-07-21-tech-reborn-worldgen.md). |
| Verified | The launcher can run a pinned Minecraft 1.20.4/Fabric Loader 0.19.3 server on Java 25 with an owned bridge that exposes status, player/world state, loaded-only blocks/AOI, and Fabric loader diagnostics through `debug-core`. Loader 0.15.11 is not a valid Java 25 runtime because its ASM/Mixin stack cannot read class-file major version 69. | `debug-server-fabric/`, `Play.prepareFabricServer`, [Java 25 baseline](../evidence/2026-07-30-java-25-baseline.md), and [debug control-plane evidence](../evidence/2026-07-22-debug-control-plane.md). |
| Verified | The managed Fabric bridge can advertise a versioned source-native distant-LOD channel and authoritatively generate requested unexplored chunks. Requests are payload/count/radius checked, each player queue is capped at 128 tiles, dispatch defaults to one tile per player per 20 server ticks, and responses carry bounded material palettes. `DistantLodDispatchConfig` exposes validated environment controls for interval (1–20 ticks), pages per player (1–32), global in-flight pages (1–128), and a soft main-thread dispatch budget (1–8 ms); the budget does not bound asynchronous generation/capture completion. Player priority rotates between intervals. This is a Minosoft acceptance/managed-server protocol, not the upstream Distant Horizons wire protocol. | `DistantHorizonsLodServer`, `DistantLodProtocol`, bridge codec tests, live request/tile/queue counters, and [DH/Bliss integration evidence](../evidence/2026-07-29-distant-horizons-bliss-integration.md). |
| Verified | Managed server-mod cleanup accepts the `+` character used by valid Fabric artifact versions while still rejecting separators and other unsafe filename characters. A clean acceptance launch installed Fabric API, Inventory Management, and JEI and reported JEI 17.3.1.5 through server Fabric Loader diagnostics. | `Play.SAFE_MANAGED_FILENAME`, `Play.prepareFabricServer`, focused utility tests, and [Iris/JEI behavioral acceptance](../evidence/2026-07-23-iris-jei-acceptance.md). |
| Verified | The attach-entity protocol boundary preserves version semantics: pre-15w41a packets honor their explicit vehicle/leash flag, while modern packets update leash-holder state and do not create a vehicle mount. | `EntityAttachS2CP`, `EntityAttachment`, `LocalDisplayEntityFactoryTest`, and [content-fidelity adapter evidence](../evidence/2026-07-24-content-fidelity-native-adapters.md). |
| Verified | The owned Fabric 1.20.4 server installs the pack's server-only Terralith 2.4.11 artifact, exposes it through live Fabric Loader diagnostics, and loads its datapack before new-world creation. The Terralith artifact remains outside the Minosoft client classpath. | `Play.prepareFabricServer`, `mods.debug`, and [Terralith world-generation evidence](../evidence/2026-07-23-terralith-worldgen.md). |
| Verified | Server support-pack selection is explicit through `MINOSOFT_SERVER_MODPACK`, defaulting to `fabric-stack`. The focused DH/Bliss acceptance server therefore installs only that pack's server-compatible Fabric API, Terralith, Tectonic, and managed debug bridge instead of inheriting unrelated Naturalist registry content. | `Play.serverModpackName`, `Play.prepareFabricServer`, focused pack manifests, live loader inventory, and [DH/Bliss integration evidence](../evidence/2026-07-29-distant-horizons-bliss-integration.md). |
| Verified | The managed server lane distinguishes port-open, debug-ready, and game-ready; exact-PID Fabric readiness requires `core.status.ready`, while external readiness uses a Minecraft status handshake. JSON scenarios can gate server state, collect metrics/JUnit/JFR, and guarantee deadline-bounded observations. | `Play.startServer`, `Play.waitForPredicate`, checked scenarios, and [automation evidence](../evidence/2026-07-23-automation-observability.md). |
| Verified | The explicit NeoForge server flavor provisions the pinned 1.20.4/20.4.253 loader and server-side pack artifacts in a selected instance; a normal two-module Minosoft join, native Solar-powered Smelter recipe and managed save/restart pass. Readiness uses the Minecraft status handshake without a NeoForge debug bridge. Arbitrary loaders and combined Fabric/NeoForge authority remain open. | `NeoForgeServerPreparation`, `ManagedServerMods`, `ServerEula`, `Play.startServer`, focused process/publication tests, and [managed server evidence](../evidence/2026-12-10-neoforge-managed-server.md). |

## Stable contracts

- Keep remote transport and local connection interchangeable at the
  `ServerConnection` boundary where their semantics overlap.
- Never make local behavior evidence for all remote-server behavior; protocol
  ordering, authentication, compression, encryption, and disconnects differ.
- Treat recorded packet fixtures as test inputs, not permission to embed
  copyrighted server code or assets.
- Preserve clear ownership of server processes and test data. Tooling may start a
  disposable server only when the task explicitly scopes and cleans it up.
- Do not describe the local authority as a Fabric dedicated server. External
  multiplayer requires an explicit registry/network synchronization protocol
  and matching authoritative gameplay implementation.

## Trajectory

The managed Fabric lane now has semantic readiness, client scenarios, captured
diagnostics, and normal parent-owned shutdown. **Target:** generalize it into a
disposable compatibility matrix with isolated working directories, explicit
online/offline policy, representative server implementations/versions, and
guaranteed cleanup. Keep it optional for fast unit/mod reload loops.

The local adapter should remain useful as the zero-network simulation host; it
should not grow into a second full protocol implementation.

## Next evidence

1. Map `ServerConnection` lifecycle and disconnect/error cleanup in both adapters.
2. Inventory supported protocol boundary versions and representative fixtures.
3. Define disposable server-harness inputs without depending on the developer's
   root `server/` directory.
4. Add smoke scenarios for login, spawn, movement, chunk/light update, and clean
   disconnect before using the harness as a compatibility gate.

## Validation

- Protocol integration tests and packet fixtures
- Local generator/storage integration tests
- Future external-server checks must report server type/version, auth mode,
  client protocol version, ports, and retained logs

## References

- [Architecture: Networking](../../Architecture.md#networking)
- [Minecraft versions](../../MinecraftVersions.md)
- [Bannability and server caution](../../Bannability.md)

The [Gas-Burning Generator checkpoint](../evidence/2026-12-11-mekanism-gas-generator.md) adds the fifth generator through shared machine energy/chemical state, source-derived config limits, native redstone and muffling controls. All 50 source upgrade cases pass. Native hydrogen production conserves 3,600,000 J into a cube, with upgrade install/retrieve and rejoin acceptance. User client 78815/generation 7 adopts the tested binary while authority 6148 remains running. Additional menus/tools, local authority and broader loader compatibility remain incomplete.

The [Bio-Generator checkpoint](../evidence/2026-12-11-mekanism-bio-generator.md) adds the sixth standalone generator using native fluid/energy state and an owned activity observer. Independent block activity refreshes accepted snapshots and diagnostic revisions without an inventory packet. All 51 source upgrade cases pass. Two native fuel-item cycles each produce exactly 70,000 J into a cube. User client 36666/generation 8 adopts the final binary with exact source inventory/pose preservation; authority 6148 and the Fabric island remain running. Reactor/multiblock and broader compatibility work remain open.

LOADOUT-7 [fluid tank checkpoint](../evidence/2026-12-11-mekanism-fluid-tank-menus.md): five original tier menus map to shared fluid storage and typed container-transfer controls. Native Basic tank bucket conservation and fresh-window mode persistence are accepted; 198 integration checks pass. The live Core+Generators client adopts this build; broader compatibility remains partial.

LOADOUT-7 [placed tank fluid checkpoint](../evidence/2026-12-11-mekanism-world-tank-fluid.md): bounded original tags now drive shared contained-fluid geometry and retained translucent meshes. All 35 original five-tier payloads and 199 integration checks pass; native Basic tank water/lava/steam, rejoin and clearing are accepted. User generation 10 adopts the build with exact source inventory/pose preservation. Tier shell tint and broader compatibility remain open.

LOADOUT-7 [processor energy-port checkpoint](../evidence/2026-12-11-mekanism-processor-energy-ports.md): nine processors and 36 factories now reuse native energy-side controls through owned source hosts. Original state/command fixtures pass for all 45; native Smelter gating conserves 100,000 J, and Infuser sidebar PNG checks retain all slots. User generation 11 adopts the build with inventory/pose preservation. Item/fluid/chemical routing and broader compatibility remain open.

LOADOUT-7 [item-port checkpoint](../evidence/2026-12-11-mekanism-item-ports.md): bounded native domain selection and typed route purpose/access now serve energy and item policy on nine processors and 36 factories. All 250 supported original route states and 810 command payloads pass. Native Smelter hopper gating, exact 10,000 J recipe cost and one-ingot recovery are accepted; 205 integration checks pass. User generation 12 adopts the build with source inventory/pose preserved. Fluid/chemical routing and broader compatibility remain open.

LOADOUT-7 [material-port checkpoint](../evidence/2026-12-11-mekanism-material-ports.md): 21 processors/factories expose declared fluid, gas and infusion policies through the existing neutral domain selector. All 65 original route states and 396 commands pass. Native Separator input/output gating converts 10 mB water to 10 hydrogen/5 oxygen at exactly 2,000 J, with fresh-menu retention and cleanup. User generation 13 adopts the build with inventory/pose preserved; 206 integration checks pass. Ejection/security, other machine behavior and broader compatibility remain open.

LOADOUT-7 [automatic-output checkpoint](../evidence/2026-12-11-mekanism-automatic-output.md): original menu subscriptions now drive acknowledged item ejection on all 45 processors/factories and Separator gas ejection. Both subscription orders compose with upgrades (224 Boolean bindings/92 exact toggles), with serialized allocation/send order under concurrency. Final native Smelter/Separator checks hold output for 41 active ticks before exact transfers; user generation 14 adopts with inventory/pose preserved. All 208 integration checks pass. Security, more machines and broader fidelity remain open.

LOADOUT-7 [chemical-storage checkpoint](../evidence/2026-12-11-mekanism-chemical-storage.md): all five chemical tank tiers now expose four typed storage families, source routing/ejection and noncreative disposal. Exact creative Long.MAX_VALUE capacities use the pinned source numeric parser after bounded validation. Original 40 quantity states, 100 route states and 450 route commands pass; final native fill/drain, all-family transfer and disposal checks pass. Drag cursor replacement now retires its GPU mesh; allocation-traced repeat is clean. User generation 15 adopts with inventory/pose preserved; 211 integration checks pass. The later model-lighting audit confirms opaque chemical shells are the original behavior; security and broader compatibility remain open.

LOADOUT-7 [element-lighting checkpoint](../evidence/2026-12-11-neoforge-model-lighting.md): owned NeoForge document normalization translates element/face light and AO into shared native face minima before item/world parsing. Original 512 codec values, all five chemical shells, 20 world orientations and five item bakes pass. A native nighttime A/B changes 1,326 LED-region pixels and zero elsewhere. User generation 16 preserves 16 occupied slots, pose and eleven source fields; 218 integration checks pass. Chemical tanks are opaque with authored tier valve textures. Item-layer ExtraFaceData, security and broader compatibility remain partial.

LOADOUT-7 [access-mode checkpoint](../evidence/2026-12-11-mekanism-security-controls.md): 66 supported machine/storage variants expose owner-only local access controls through shared native snapshots and request callbacks. Original 198 states / 396 exact commands and 396 rejected non-owner requests pass. World initialization now retains the login UUID instead of falling back to a different offline account identity. Native owner modes, reopen persistence, non-owner denial and tank equipment separation pass; twelve PNGs retain 480 slot borders. User generation 17 preserves inventory/pose and eleven source fields; 236 integration tests pass. Owner policy/desk editing and wider compatibility remain partial.

LOADOUT-7 [effective-policy checkpoint](../evidence/2026-12-11-mekanism-security-policy.md): synchronized protection and original restriction ordering become typed local/effective access state before native consumption. All 2,376 original cases across 66 variants pass. Native owner-policy changes, private-vs-trusted ordering, reopen and non-owner denial pass; twelve PNGs retain 476 slots and effective captions. Config hash and original policy are restored; user generation 18 preserves inventory/pose and eleven source fields. 238 integration checks pass. Security Desk/trust editing and broader compatibility remain partial.

LOADOUT-7 [Security Desk checkpoint](../evidence/2026-12-11-mekanism-security-desk.md): Original authority validates native Security Desk policy/trust requests and item lock/unlock. The reference helper exports detached two-tracker/38-slot and nine-row fixtures; it is not a Minosoft simulator. Native revocation and original denial are observed separately, without a policy fixture command. Final regression: 243 integration checks; the broader deliverable remains partial.

LOADOUT-7 [chemical processor checkpoint](../evidence/2026-12-11-mekanism-chemical-processors.md): Two original chemical processor fixtures retain exact tracker/slot, routing and subscription order. Native original authority processes sulfur dust to sulfur dioxide and then sulfur trioxide with exact 20,000 J / 10,000 J costs. Save/stop/restart preserves exact source inventory and all three fixture records. Final regression: 245 integration checks; the wider deliverable remains partial.

LOADOUT-7 [ore-refining checkpoint](../evidence/2026-12-11-mekanism-ore-refining.md): Original authority executes the entire three-machine iron chain with exact 40,000/200,000/400,000 J costs and stochastic acid use observed rather than replaced. Original save/restart preserves exact inventory and all six fixture NBT records. Synthetic unchecked fixture states are explicitly separate from recipe-valid native play. Final regression: 248 integration checks; the broader deliverable remains partial.

LOADOUT-7 [food/Combiner checkpoint](../evidence/2026-12-11-mekanism-food-combiner.md): The detached reference helper observes actual Liquifier getRecipe outputs for three foods and the original nonfood validator. Final source-authority native runs qualify two-item processing and food-dependent fluid output, separately from synthetic menu seeds and generated-food catalog publication. Final regression: 257 integration checks; the broader deliverable remains partial.

LOADOUT-7 [generated-food recipe checkpoint](../evidence/2026-12-11-mekanism-generated-food-recipes.md): A shared optional reference snapshot task now carries IE declarations and source-generated default-food recipes on separate channels. Food capture invokes actual source recipe generation on the server thread, with content/size/digest/ack gates at the client. Main helper rollout is pending; no main authority restart occurs. Final regression: 260 integration checks; the broader deliverable remains partial.

LOADOUT-7 [main helper rollout](../evidence/2026-12-11-mekanism-main-helper-rollout.md): The primary authority now uses the tested helper. Exact Core+Generators validation precedes save/stop, independent forty-nine-file world backup and helper-only atomic replacement. Gameplay mod/config/property identities remain exact. This supersedes prior main-authority continuity statements: active authority is 22166, old 6148 retired. This runtime rollout reuses the unchanged implementation with 260 integration checks; the broader deliverable remains partial.

LOADOUT-7 [Electric Pump checkpoint](../evidence/2026-12-11-mekanism-electric-pump.md): Original pump authority verifies wrong/correct energy faces, water and heavy-water pickup costs, fixed upward emission and Configurator reset. A qualified stopped-world/restart boundary preserves all compared source state. Frozen-clock edits after an earlier same-tick save require a fresh original dirty boundary; a live snapshot alone does not prove disk persistence. The broader deliverable remains partial.

LOADOUT-7 [Fluidic Plenisher checkpoint](../evidence/2026-12-11-mekanism-fluidic-plenisher.md): Original Plenisher authority performs bounded world filling and distinguishes 2,000 J exploration cycles from a 100 J successful maintenance refill. Native Configurator reset, fourteen-tick upgraded filling, exact stopped/restarted state and the explicit 31,132 J energy-capacity clamp pass. The broader deliverable remains partial.

LOADOUT-7 [Solar Neutron Activator checkpoint](../evidence/2026-12-11-mekanism-solar-neutron-activator.md): Original lithium-to-tritium processing passes noon, roof, night, redstone and ejection boundaries with 1,000 units conserved. A failed frozen same-tick redstone save is retained; a single final edit on a fresh source tick then persists exactly across a qualified restart. The broader deliverable remains partial.

LOADOUT-7 [Isotopic Centrifuge checkpoint](../evidence/2026-12-11-mekanism-isotopic-centrifuge.md): Original UF6-to-fissile-fuel processing passes exact 1,000 J baseline and 2,000 J upgraded costs, disabled-power routing, redstone hold and gas ejection. A controlled save boundary suspends autosave across frozen edits, flushes and restores autosave; stopped/restarted source and native state compare exactly. The broader deliverable remains partial.

LOADOUT-7 [Robit item-skin checkpoint](../evidence/2026-12-11-mekanism-robit-item-skins.md): The actual 46,155-byte configuration packet contains thirteen Robit skin declarations. A common owned synchronized-registry handler dispatches claimed documents before ordinary native registry updates; source-specific validation and immutable session state remain in the adapter. Native before/after keeps one authority and exact source chest/account state. The broader deliverable remains partial.

LOADOUT-7 [QIO world-model checkpoint](../evidence/2026-12-11-mekanism-qio-world-models.md): Original reduced packets qualify five QIO visual hosts. Separate original frequency APIs and ticks drive native Adapter state and a source-verified signal lamp; the owned frequency is removed before cleanup. The broader deliverable remains partial.

LOADOUT-7 [QIO Drive Array checkpoint](../evidence/2026-12-11-mekanism-qio-drive-array.md): Native rejection exposes ignored global cursor corrections. Shared signed special-window handling preserves carried state and revisions; modern empty full snapshots clear the cursor while legacy absent fields preserve it. Stopped source checks verify three frequency files and original drive persistence. The broader deliverable remains partial.

LOADOUT-7 [QIO transfer checkpoint](../evidence/2026-12-11-mekanism-qio-transfer.md): Original Importer/Exporter packets, physical chest-to-drive-to-chest conservation, speed-only upgrades and saved UUID/type-cache recovery pass. Both measured upgraded attempts transfer 96 items; all 192 saved items recover after restart. Index-based source filter commands retain their original concurrency limits. The broader deliverable remains partial.
