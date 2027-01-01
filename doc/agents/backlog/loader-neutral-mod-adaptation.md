<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Loader-independent mod adaptation

Owner: LOADOUT-7. Decision requested by the owner on 2026-12-09: adapt NeoForge
and Fabric into the same fundamentals before engine and tooling consumption.
This extends the compatibility program; it does not change the active Fabric
pack, its server, or the existing capstone acceptance claims.

## Boundary

```text
Fabric artifacts     NeoForge artifacts     native developer mods
       |                     |                       |
 versioned importer + exact behavior adapter        |
       +---------------------+-----------------------+
                             |
              validated Minosoft contributions
                             |
             engine / local authority / tools
```

Importers decode loader-specific metadata, version predicates, nested libraries,
assets and data. Exact behavior adapters translate operations or implement the
supported subset against host services. Importing metadata or resources does
not execute or reproduce arbitrary Java mod behavior. Unsupported mixins,
access transformers, registries, packets, recipes and model loaders are explicit
blockers. Unknown versions remain blocked pending a behavioral fixture.

The runtime consumes stable namespaced identities and typed capabilities.
Loader, original artifact hash, adapter version and source location remain
provenance for diagnostics. They must not select behavior inside engine, editor,
recipe browser, Bug Gun or content-forge code. Existing Fabric-facing host hooks
are migration inputs, not a template for adding a second NeoForge engine path.

## Shared fundamentals

These are target contracts, not APIs already implemented by this document.

| Fundamental | Normalized meaning and ownership |
| --- | --- |
| Artifact and contribution | Exact artifact hashes, Minecraft version, logical identities, dependencies, side, required host capabilities and owning generation; metadata adapters retain source version rules rather than approximating them with one new version grammar. |
| Block / item / entity | Stable resource IDs, state/property schemas, components, visual resources and behavior handles; runtime palettes and protocol IDs belong to a session generation. |
| Item use / interaction | Action, hand, actor, target and consume/pass result; execution thread, authority and lifecycle are explicit. Bug Gun is a native contributor here. |
| Inventory | Typed stacks, slot policies, revisioned simulation/commit, sided access and conservation; no direct mutation of a remote authoritative inventory. |
| Resource storage | Fluid or chemical identity, bounded integer quantity, explicit unit/scale, sided permissions, simulation and transactional transfer. Chemical properties and reaction rules remain distinct from water-like fluid rendering. |
| Energy | Energy-domain ID, explicit unit/scale, capacity, stored amount, input/output limits and sided ports. Equal integer shapes do not imply equal units. |
| Recipe / machine | Typed ingredients/results, conditions, duration, cost, progress, redstone/side policy and deterministic tick behavior. Unsupported recipe types reject activation rather than disappearing from a browser. |
| Persistence | Namespaced versioned state, bounded codecs, migration/recovery and atomic durable publication; world-owned gameplay state is separate from the user-owned Bug Gun SQLite ledger. |
| Presentation | Owned model/animation/material/UI contributions rendered through native services. No arbitrary NeoForge renderer or screen objects cross this boundary. |
| Network | Explicit handshake, registry agreement, payload schema/size/version and handler ownership; source packet codecs stay in the adapter. |

Registrations return generation-owned cleanup handles. Prepare and validate a
complete candidate before publication. Callback thread and ordering are part of
each contract; user code runs outside mutable-state locks. Quiesce callbacks,
retire resources on their owning thread and prove repeated cleanup. Keep
render-only declarations in `render-contracts`; these gameplay contracts must
not make that module depend on Minecraft state.

## Energy interoperability

NeoForge 1.20.4 exposes `IEnergyStorage`, `IFluidHandler` and `IItemHandler`
capabilities on blocks, entities and items. Block lookups can be sided and must
respect invalidation. Its energy interface is based on Redstone Flux. See the
[version-specific capability contract](https://docs.neoforged.net/docs/1.20.4/datastorage/capabilities/).
Do not implement 1.20.4 using the newer NeoForge resource-transfer API.

`modding.api.energy.AtomicEnergyStorage` now owns bounded 128-bit quantities,
explicit domain/reference/rational quantum metadata, coherent snapshots and
ordered two-store atomic commits. Native `BoundedEnergyStorage` and the Fabric
facade preserve their two-Long constructors and delegate to it. Legacy stores
have no declared unit and reject transfers; new typed constructors support
identical-unit local transfers. Simulation does not mutate either endpoint;
retirement rejects commands while retaining quantities for inspection. See the
[atomic transfer checkpoint](../evidence/2026-12-10-energy-atomic-transfers.md).
This provides no cable network, rate policy, conversion, NeoForge ABI, automatic
capability-generation binding, persistence or remote machine authority.

Before connecting ports, declare an energy-domain ID and an exact rational unit
scale. Normalize compatible electrical energy using checked integer arithmetic
and retained conversion remainder. Conversion policy must define overflow,
rounding, limits and configuration ownership. Never silently assume Team Reborn
units, FE and Mekanism's internal energy representation are 1:1. Pin and verify
the actual upstream conversion/configuration in the selected version.

The shared local transfer locks both stores in stable identity order, validates
both quantity revisions and commits once. Port policies and generation ownership
still need to wrap this primitive before network use. Simulation followed by independent extract and
insert calls is not atomic and can duplicate or lose resources. A remote client
only shows authoritative replicated state and sends approved commands.

Magic systems such as mana keep their own domains and mechanics. A bridge to
electrical energy is a declared converter recipe/device with specified costs,
not a global equivalence rule. Select additional mods only after exact version,
dependency, authority and capability checks.

## First target: Mekanism

Use the official Minecraft 1.20.4 NeoForge release
[Mekanism 10.5.20.41](https://modrinth.com/mod/mekanism/version/CzRJjYwn)
as the first candidate, keeping the Minecraft version aligned with the current
stack. Pin exact main/dependency artifact hashes and upstream source revision
before adapter implementation; do not mistake the separate API JAR for the mod.
The [discovery evidence](../evidence/2026-12-10-neoforge-discovery.md) now pins the
candidate's exact bytes and source revision and records a Java 25 reference-server
boot. The subsequent [machine checkpoint](../evidence/2026-12-10-neoforge-machine-interaction.md) verifies one client-driven processor; Crusher and Enrichment Chamber now also pass a [native processing chain](../evidence/2026-12-10-neoforge-electric-processors.md); the [factory checkpoint](../evidence/2026-12-11-mekanism-factories.md) adds all 36 factory menu variants to shared parallel-operation state and native variable-size screens, with original-fixture coverage and isolated three-/nine-lane processing; the [upgrade checkpoint](../evidence/2026-12-11-mekanism-upgrades.md) adds native insertion/removal/counts across 49 supported machines and factories, including live upgraded processing and exact power accounting; broader support remains partial.

There are two distinct lanes:

1. An isolated NeoForge reference server runs the original behavior for fixtures
   and eventual multiplayer authority. Its loader is selected explicitly by pack
   manifest; [managed pinned NeoForge provisioning](../evidence/2026-12-10-neoforge-managed-server.md) and tracked client preparation/launch now work.
2. A Minosoft adapter translates the exact supported resources, registry sync,
   machine screen/state and payloads into shared contracts. A source-native local
   authority may later implement those contracts, but cannot be inferred from
   the server's existence or resource imports.

Fabric and NeoForge JARs cannot simply be combined on the present Fabric server.
A future large pack needs compatible server-side versions/ports or explicit
native implementations of all required gameplay. The client can normalize
both ecosystems without claiming its dedicated server runs both loaders.

## Delivery order and acceptance

| Slice | Concrete acceptance | Current state |
| --- | --- | --- |
| Shared storage | Native/Fabric facades share bounded storage; typed two-store transfers conserve 128-bit quantities, simulate without mutation and reject incompatible units or retired endpoints. | Verified locally: [atomic transfer evidence](../evidence/2026-12-10-energy-atomic-transfers.md). Remote interoperation remains separate. |
| Artifact preflight | Bounded Forge/NeoForge TOML, nested JAR and dependency discovery, exact hashes/version rules, duplicate rejection and unsupported surface report; no upstream class initialization during inspection. | Native/Fabric/NeoForge discovery and common dependency checks tested; actual Mekanism inspection passed. Classic Forge rejected explicitly. ExternalPackLoader selects the source edge; common [pack inventory](../evidence/2026-12-10-external-pack-inventory.md) now serves UI/tooling; [tracked NeoForge client preparation and pure preflight](../evidence/2026-12-10-neoforge-managed-pack.md) now pass; [managed pinned server provisioning](../evidence/2026-12-10-neoforge-managed-server.md) now passes for the two-module pack; arbitrary loader provisioning remains open. |
| Neutral publication | One contribution generation for both importers; invalid candidate preserves old registry/state; unload collects callbacks/resources. Existing Fabric behavior remains covered. | Shared content/state, recipe, play-payload and machine-state primitives now serve both source edges; focused rollback/unload and Fabric bridge regressions pass. Both source loaders and their normal external edge now use [shared identity-owned activation leases](../evidence/2026-12-10-mod-activation-ownership.md); original-artifact Fabric → NeoForge → Fabric lifecycle and competing-candidate rollback pass. The [asset/catalog publication checkpoint](../evidence/2026-12-10-asset-catalog-publication.md) now stages those two services in one shared snapshot, including conflict/withdrawal handling and an independent reader of the original two-module candidate. The [model/world contribution checkpoint](../evidence/2026-12-10-model-contribution-publication.md) extends the shared revision to item/block models, block-entity factories and placement rules, with quiescent callbacks and dependency-ordered retirement. The [protocol publication checkpoint](../evidence/2026-12-10-protocol-contribution-publication.md) adds configuration/play receivers and three typed decoder services to the same eleven-service revision, including Fabric payload staging/retirement. The [item-mode checkpoint](../evidence/2026-12-10-neoforge-configurator.md) adds a twelfth published service with identity-bound stack controls and native selection UI. Other hooks, session/GPU lifetime and complete generation replacement remain open. |
| Reference provisioning | Explicit NeoForge server kind, isolated directory/ports, loader/version lock and negotiated client/server capability matrix. Existing Fabric launch still passes. | The isolated upstream server and real normal/headless Minosoft joins negotiate 24 registries and 29,124 states on Java 25. A typed client-driven smelter screen/process is verified. Managed client preparation/launch and isolated client stop/rejoin pass; [explicit managed NeoForge server provisioning, normal two-module join, native Solar-powered Smelter processing and save/restart](../evidence/2026-12-10-neoforge-managed-server.md) now pass. A complete capability matrix and combined gameplay authority remain open. |
| First machine | One explicitly named Mekanism generator and processor: obtain/place, sided input/output, energy costs/rates, recipe result, GUI, save/restart and break/drop behavior match pinned upstream fixtures. | Processor chosen: Energized Smelter. Energy/progress sync, redstone fuel conversion, input/output clicks, save/rejoin and full server restart pass. Repeated GUI processing captures pass the direct pixel gate. Crusher/Enrichment Chamber menus and a client-driven cobblestone → gravel → flint chain also pass. The [Solar Generator lane](../evidence/2026-12-10-neoforge-generators.md) now verifies upstream bottom-side power, a zero-power wrong-side control, exact recipe energy conservation and server restart persistence. The [Solar screen](../evidence/2026-12-10-neoforge-solar-screen.md) adds synchronized storage/rates, native tablet charging and a sunlight A/B check. The [survival checkpoint](../evidence/2026-12-10-neoforge-survival-mining.md) adds native smelter placement, harvesting, pickup and a bare-hand no-drop control using explicitly granted ingredients; the [placement checkpoint](../evidence/2026-12-10-neoforge-placement.md) adds source-facing prediction and native east-smelter/up-down-basic-cube placement. The [Infuser checkpoint](../evidence/2026-12-10-neoforge-infuser.md) adds replicated chemical state, native redstone infusion/fuel conversion, two circuit recipes and client-rejoin retention; the [tablet power checkpoint](../evidence/2026-12-10-neoforge-tablet-power.md) resolves the fresh-actor cursor transition and qualifies native Solar/tablet/Infuser power with exact transfer and recipe accounting. The [redstone control checkpoint](../evidence/2026-12-10-neoforge-redstone-control.md) adds native forward/reverse source-authoritative modes and a 225-tick HIGH hold / LOW recipe acceptance with exact 10,000 J consumption. The [energy-port checkpoint](../evidence/2026-12-10-neoforge-energy-ports.md) adds shared replicated port modes and native cube controls, with disabled-input and exact 4,891.1500 J upstream transfer acceptance. The [Heat Generator checkpoint](../evidence/2026-12-10-neoforge-heat-generator.md) adds a second generator menu with shared fluid/thermal state, native coal conversion, front power and a 10,000 J Smelter recipe plus client rejoin. The [item core checkpoint](../evidence/2026-12-10-neoforge-item-energy-cores.md) adds all five charged cube tiers in native inventory and held views, with exact source NBT decoding and shared animated material rendering. The [Advanced Solar checkpoint](../evidence/2026-12-10-neoforge-advanced-solar.md) adds its distinct menu through the shared Solar decoder, native sunlight blocking, tablet charging and bottom-side Smelter processing. The [Wind screen checkpoint](../evidence/2026-12-10-neoforge-wind-screen.md) adds its exact menu/config/tracker boundary and distinct shared potential-rate semantics. The [Wind world checkpoint](../evidence/2026-12-10-neoforge-wind-world.md) adds source-normalized world body/rotor geometry through native retained skeletal rendering, a visual clock and extended bounds. The [Precision Sawmill checkpoint](../evidence/2026-12-10-neoforge-sawmill.md) adds its distinct fourteen trackers, six-slot layout and native dual-output bookshelf recipe/collection with exact energy accounting. The [Universal Cable checkpoint](../evidence/2026-12-10-neoforge-cables.md) adds original OBJ-to-native quad normalization, item geometry and connection-selected terrain models for all four tiers. The [contextual shape checkpoint](../evidence/2026-12-10-neoforge-cable-shapes.md) supplies shared collision/targeting shape resolution with exact source cable center/arm/connector unions. Native network simulation, Configurator use and energy glow remain open. The [gas processor checkpoint](../evidence/2026-12-10-neoforge-gas-processors.md) maps all three gas-consuming processor menus and their explicit gas domain/210-unit tank through the shared chemical container. The [Separator checkpoint](../evidence/2026-12-10-neoforge-separator.md) adds its nineteen trackers, fluid input and independent dual-gas state through the shared container, with stacked native panels. Survival acquisition/crafting and further machines remain open. Other generator menus, processor/item/fluid/chemical ports, eject/security/upgrade controls, native transfer transactions and sided item automation remain open; see [machine evidence](../evidence/2026-12-10-neoforge-machine-interaction.md). |
| Interoperation | A second electrical mod transfers power through the same port contract; failed/partial transfers conserve energy; stale generations and unsupported servers reject actions. | The [original Mekanism/IE checkpoint](../evidence/2026-12-10-neoforge-immersive-energy.md) stages exact IE 11.7.0-184 and proves original FE/J transfer, disabled-side rejection and bounded-receiver conservation. The [session registry checkpoint](../evidence/2026-12-10-session-registry-identities.md) now handles validated numeric identity permutations in separate native sessions, including both original IE exports; block palettes remain pinned. The [ingredient checkpoint](../evidence/2026-12-10-ie-ingredient-declarations.md) retains contained fluid demands and verifies seven original codec declarations, separate from IE's lossy expanded-stack wire projection. The [complete recipe packet checkpoint](../evidence/2026-12-10-ie-recipe-packet.md) decodes all 3,890 top-level records and 305 generated children into typed shared descriptions. The [source-fluid checkpoint](../evidence/2026-12-10-ie-source-fluid-recipes.md) restores 15 pinned-JAR crafting declarations in the full packet fixture through named decoder context. The [server declaration checkpoint](../evidence/2026-12-10-ie-server-fluid-recipes.md) adds bounded per-slot original-server receipts and proves an actual datapack fluid override with catalog/record hash checks. The [live declaration checkpoint](../evidence/2026-12-10-ie-live-declaration-sync.md) sends initial declarations through an optional original-server configuration task, validates session registry IDs and restores 15 recipes from captured live payloads. The [session energy-config checkpoint](../evidence/2026-12-10-ie-session-energy-config.md) retains synchronized FE/J rate and disabled interoperability independently and normalizes IE recipe costs per session. The [native structure checkpoint](../evidence/2026-12-10-ie-native-structures.md) normalizes the original login payload into shared session catalogs (22 templates/1,364 parts/52 NBT entries), with immutable typed NBT and owned data retirement. The [static OBJ checkpoint](../evidence/2026-12-10-neoforge-obj-models.md) adds owned model normalization and native explicit corners; all 127 pinned static IE OBJ definitions CPU-bake 10,488 faces, with stack overrides and model lifecycle checks. The [configurable-side checkpoint](../evidence/2026-12-10-ie-configurable-models.md) translates all eight original configurable definitions into immutable native alternatives, verifies all 144 faces and chunk-data-selected capacitor textures, and preserves weighted state composition. The [static split checkpoint](../evidence/2026-12-10-ie-static-split-models.md) translates 44 original static splits into shared cell fragments, compares 1,400 cells/10,370 quads with the original splitter, and verifies seven devices across 124 blockstates/444 selections. A fresh inventory identifies 83 Mekanism composite definitions as the next general loader gap. The [composite checkpoint](../evidence/2026-12-10-neoforge-composite-models.md) closes that corpus gap with native named assemblies: 87 pinned definitions (83 Mekanism/Generators plus four IE), 174 children and 4,150 faces, with scoped textures, item pass ordering, orientation and owned lifecycle tests. The updated native Core/Generators client adopts it and visibly renders the Quantum Entangloporter world/held fixture, then restores source inventory, air cells and live state. The [framework-assets checkpoint](../evidence/2026-12-10-neoforge-loader-assets.md) adds the pinned original NeoForge namespace and locale resources through existing asset publication, verifies the bucket parent/defaults and 24-pixel mask, and prepares all three updated views; masked fluid-item rendering remains open. Native declaration/structure-loader adoption, recipe revision/reload handling, remaining dynamic/split/specialized models and rendered fidelity, native IE activation, container execution, template formation/presentation and shared port consumption, lifecycle/rate policy and local storage conversion remain open. |
| Full-pack claim | Pinned client/server pair, per-feature compliance rows and repeated gameplay acceptance including save/rejoin. Magic domains tested separately. | Planned. |

The Bug Gun's evidence should name contribution IDs, generation, adapter/source
provenance and capability state alongside the player, screenshot, loaded block
and entity dumps. It must work identically for native, Fabric-adapted and
NeoForge-adapted content. A screenshot or loaded resource catalog is evidence of
that surface only; neither establishes working Mekanism gameplay.

The [native fluid-sprite checkpoint](../evidence/2026-12-10-neoforge-fluid-sprites.md)
adds the common masked-layer item primitive and source frontend for all 22 pinned
Core/Generators buckets, including pre-upload alpha capture and image-disposal
regression coverage. Full loader-neutral mod adoption remains open.

The [transmitter presentation checkpoint](../evidence/2026-12-10-mekanism-transmitter-models.md)
normalizes the three source transmitter roots and all 22 item derivatives through
native alternatives, materials and replicated state. Source-authority/native-client
captures verify connected geometry and a live glass-color update. Cross-mod
transfer and full loader-independent gameplay remain open.

The [item-view checkpoint](../evidence/2026-12-10-neoforge-item-views.md)
adds the shared item-context primitive and source separate-transform frontend,
with a resource-scoped correction for the pinned Meka-Tool's ignored context
names. Native inventory/both-hand captures pass; player third-person held
attachments and full tool/module mechanics remain open.

The [normal three-module activation checkpoint](../evidence/2026-12-11-neoforge-immersive-activation.md) now joins and renders Core+Generators+IE through the normal pinned external frontend. Native structure inspection reports 22 templates/1,364 parts/52 NBT parts, ten IE bucket materials render, and remote source transfer converts 10,000 J into 4,000 FE. Hardware-bounded static texture paging resolves the combined pack black-terrain failure. IE local simulation, menus, wires, formation and arbitrary/combined loader execution remain open; LOADOUT-7 is not complete.

The [remote container checkpoint](../evidence/2026-12-11-neoforge-container-routes.md) maps ordinary menu IDs through shared owned native container factories. Wooden/reinforced IE crate opening, exact copper transfer round trip and close/reopen are verified against the original authority. Shared generic row-cache aliasing is fixed and covered for one/three/six rows. Specialized IE machine menus, wires, formation and local simulation remain open.

The [Gas-Burning Generator checkpoint](../evidence/2026-12-11-mekanism-gas-generator.md) adds the fifth generator through shared machine energy/chemical state, source-derived config limits, native redstone and muffling controls. All 50 source upgrade cases pass. Native hydrogen production conserves 3,600,000 J into a cube, with upgrade install/retrieve and rejoin acceptance. User client 78815/generation 7 adopts the tested binary while authority 6148 remains running. Additional menus/tools, local authority and broader loader compatibility remain incomplete.

The [Bio-Generator checkpoint](../evidence/2026-12-11-mekanism-bio-generator.md) adds the sixth standalone generator using native fluid/energy state and an owned activity observer. Independent block activity refreshes accepted snapshots and diagnostic revisions without an inventory packet. All 51 source upgrade cases pass. Two native fuel-item cycles each produce exactly 70,000 J into a cube. User client 36666/generation 8 adopts the final binary with exact source inventory/pose preservation; authority 6148 and the Fabric island remain running. Reactor/multiblock and broader compatibility work remain open.

LOADOUT-7 [fluid tank checkpoint](../evidence/2026-12-11-mekanism-fluid-tank-menus.md): five original tier menus map to shared fluid storage and typed container-transfer controls. Native Basic tank bucket conservation and fresh-window mode persistence are accepted; 198 integration checks pass. The live Core+Generators client adopts this build; broader compatibility remains partial.

LOADOUT-7 [placed tank fluid checkpoint](../evidence/2026-12-11-mekanism-world-tank-fluid.md): bounded original tags now drive shared contained-fluid geometry and retained translucent meshes. All 35 original five-tier payloads and 199 integration checks pass; native Basic tank water/lava/steam, rejoin and clearing are accepted. User generation 10 adopts the build with exact source inventory/pose preservation. Tier shell tint and broader compatibility remain open.

LOADOUT-7 [processor energy-port checkpoint](../evidence/2026-12-11-mekanism-processor-energy-ports.md): nine processors and 36 factories now reuse native energy-side controls through owned source hosts. Original state/command fixtures pass for all 45; native Smelter gating conserves 100,000 J, and Infuser sidebar PNG checks retain all slots. User generation 11 adopts the build with inventory/pose preservation. Item/fluid/chemical routing and broader compatibility remain open.

LOADOUT-7 [item-port checkpoint](../evidence/2026-12-11-mekanism-item-ports.md): bounded native domain selection and typed route purpose/access now serve energy and item policy on nine processors and 36 factories. All 250 supported original route states and 810 command payloads pass. Native Smelter hopper gating, exact 10,000 J recipe cost and one-ingot recovery are accepted; 205 integration checks pass. User generation 12 adopts the build with source inventory/pose preserved. Fluid/chemical routing and broader compatibility remain open.

LOADOUT-7 [material-port checkpoint](../evidence/2026-12-11-mekanism-material-ports.md): 21 processors/factories expose declared fluid, gas and infusion policies through the existing neutral domain selector. All 65 original route states and 396 commands pass. Native Separator input/output gating converts 10 mB water to 10 hydrogen/5 oxygen at exactly 2,000 J, with fresh-menu retention and cleanup. User generation 13 adopts the build with inventory/pose preserved; 206 integration checks pass. Ejection/security, other machine behavior and broader compatibility remain open.

LOADOUT-7 [automatic-output checkpoint](../evidence/2026-12-11-mekanism-automatic-output.md): original menu subscriptions now drive acknowledged item ejection on all 45 processors/factories and Separator gas ejection. Both subscription orders compose with upgrades (224 Boolean bindings/92 exact toggles), with serialized allocation/send order under concurrency. Final native Smelter/Separator checks hold output for 41 active ticks before exact transfers; user generation 14 adopts with inventory/pose preserved. All 208 integration checks pass. Security, more machines and broader fidelity remain open.

LOADOUT-7 [chemical-storage checkpoint](../evidence/2026-12-11-mekanism-chemical-storage.md): all five chemical tank tiers now expose four typed storage families, source routing/ejection and noncreative disposal. Exact creative Long.MAX_VALUE capacities use the pinned source numeric parser after bounded validation. Original 40 quantity states, 100 route states and 450 route commands pass; final native fill/drain, all-family transfer and disposal checks pass. Drag cursor replacement now retires its GPU mesh; allocation-traced repeat is clean. User generation 15 adopts with inventory/pose preserved; 211 integration checks pass. World/held chemical visuals, security and broader compatibility remain open.

The [element-lighting checkpoint](../evidence/2026-12-11-neoforge-model-lighting.md) preserves authored NeoForge element/face light and AO through native item/world models. Original chemical tanks are opaque with tier-specific valve textures, rather than visible contents or synthetic shell tints. Five tiers and their source lighting pass original/headless/native checks; item-layer ExtraFaceData, security and the wider compatibility scope remain open.

The [local access-mode checkpoint](../evidence/2026-12-11-mekanism-security-controls.md) adds owner-gated native controls across 66 supported machine/storage variants, fixes loss of the login UUID at world initialization, and verifies native owner/non-owner behavior. Owner policy overrides and Security Desk/trust editing remain open alongside additional menus/tools and broader loader compatibility.

The [effective-policy checkpoint](../evidence/2026-12-11-mekanism-security-policy.md) closes owner-policy normalization with 2,376 original cases and native policy updates/denial. Shared UI distinguishes local from effective access and disabled/unknown protection. Security Desk/trust editing and wider compatibility remain open.

The [Security Desk checkpoint](../evidence/2026-12-11-mekanism-security-desk.md) closes native owner-policy/trust editing and lock/unlock. Original 2-tracker/38-slot and nine-row fixtures, 21 exact requests, native visitor revocation and 243 integration checks pass. Shared input/container fixes preserve one open and source-forced close. User generation 19 adopts with inventory/pose/source fields preserved. Additional menus/tools/modules and the broader compatibility scope remain open; LOADOUT-7 is not complete.

The [chemical processor checkpoint](../evidence/2026-12-11-mekanism-chemical-processors.md) adds the Chemical Oxidizer and Chemical Infuser to shared machine fundamentals. Original 14/17-tracker and 41/42-slot fixtures, 18 route states and 72 exact commands pass. Native sulfur → sulfur dioxide → sulfur trioxide processing conserves quantities and exact 20,000 J / 10,000 J costs, including item recovery and source save/restart. User generation 20 adopts; 245 integration checks pass. Other machines/reactors, tools/modules and the broader compatibility scope remain open.

The [ore-refining checkpoint](../evidence/2026-12-11-mekanism-ore-refining.md) adds Dissolution Chamber, Chemical Washer and Chemical Crystallizer through shared fundamentals. Original 20/17/17 trackers, forty route states, 234 side requests and sixteen ejection requests pass. Native one-ore → five-crystal processing conserves slurry/water and exact 640,000 J total, with original stochastic acid consumption, item recovery and source save/restart. Compact Washer layout fixes clipping; user generation 21 adopts and 248 integration checks pass. Other machines/reactors, tools/modules and the broader compatibility scope remain open.

LOADOUT-7 [conversion/reaction checkpoint](../evidence/2026-12-11-mekanism-conversion-reaction.md): Rotary Condensentrator and Pressurized Reaction Chamber now complete native reversible water/vapor conversion and two substrate reactions with physical ethene shuttling. Exact costs are 50,000 J each conversion, 500 J first reaction and 82,000 J second reaction; variable 100/400 ticks and 5/205 J/t remain source-authoritative. Original fixtures, restart, cleanup and generation 22 adoption pass. Other processors/reactors, tools/modules and broader compatibility remain open. Final regression: 251 integration checks; the broader deliverable remains partial.

LOADOUT-7 [pigment-processing checkpoint](../evidence/2026-12-11-mekanism-pigment-processing.md): Pigment Extractor, Pigment Mixer and Painting Machine now use common machine/chemical services. Native dye extraction, sided transfer, mixing and wool painting conserve original recipe quantities and 111,200 J total. Original fixture routes, atomic capacity rejection, source restart, upper bounding interaction, cleanup and generation 23 adoption pass. Other machines/reactors, tools/modules and broader compatibility remain open. Final regression: 254 integration checks; the broader deliverable remains partial.

LOADOUT-7 [food/Combiner checkpoint](../evidence/2026-12-11-mekanism-food-combiner.md): Combiner dual inputs and Nutritional Liquifier food/fluid state now use common machine services. Native gravel production, apple/bread paste yields, bucket recovery, exact 110,000 J consumption, source restart and generation 24 adoption pass. Generated food catalog publication, other machines/reactors, tools/modules and broader compatibility remain open. Final regression: 257 integration checks; the broader deliverable remains partial.

LOADOUT-7 [generated-food recipe checkpoint](../evidence/2026-12-11-mekanism-generated-food-recipes.md): Default food recipes now reach common engine/tooling catalogs through owned recipe providers and optional authoritative snapshot transport. Original forty-row declarations, exact decimal cost, malformed-transfer/ack rejection, alias preservation, retirement and native reconnect pass. Main client generation 26 is compatible, but the older main helper supplies no food snapshots; helper rollout and broader machines/behavior remain open. Final regression: 260 integration checks; the broader deliverable remains partial.

LOADOUT-7 [main helper rollout](../evidence/2026-12-11-mekanism-main-helper-rollout.md): The generated-food helper is now installed on the primary Core+Generators authority after exact two-module validation and a stopped-world backup. Actual main-game catalog grows 2,782→2,822 with forty source food descriptions. User generation 27 preserves inventory/pose/account; authority 22166 replaces retired 6148. Main helper rollout is complete; wider compatibility remains open. This runtime rollout reuses the unchanged implementation with 260 integration checks; the broader deliverable remains partial.

LOADOUT-7 [common model parent checkpoint](../evidence/2026-12-11-mekanism-common-model-parents.md): Missing shared cube/post and generated/handheld templates now resolve through authored default assets; the sprite generator resolves as an engine builtin. Six original block models and 184 sprite items pass inheritance checks. Primary generation 28 improves five missing model lookups to zero while preserving sixteen inventory slots and eleven source account fields; authority 22166 stays running. All 263 integration checks pass. Other machine menus, reactors, tools/modules, rendering fidelity and the broader deliverable remain partial.

LOADOUT-7 [heater checkpoint](../evidence/2026-12-11-mekanism-heaters.md): Fuelwood and Resistive Heaters now use shared thermal/fuel/demand state, exact source commands and native controls. Zero-capacity storage is preserved without weakening recipe-duration validation. Original fixtures, twenty-tick 2,510.002 J electrical accounting, fuel burn/heat, zero-demand capacity clamp, muffling recovery, source restart and actor cleanup pass. User generation 29 adopts while authority 22166 remains running; all 267 integration checks pass. Other machines/reactors, tools/modules, rendering and the broader deliverable remain partial.

LOADOUT-7 [tier palette checkpoint](../evidence/2026-12-11-mekanism-tier-palettes.md): Initial selected tier palettes now color native world/item energy cores and tank item shells through common RGB/RGBA. Original assets, all-five model/opacity checks and native override/normal-stack pixel controls pass. Fixture/profile/actor cleanup is exact; user generation 30 adopts the tested build while authority 22166 remains running. All 270 integration checks pass. Same-session reload retention, other palettes/renderers and the broader deliverable remain partial.

LOADOUT-7 [placed tank tint checkpoint](../evidence/2026-12-11-mekanism-world-tank-tints.md): Placed fluid-tank tier colors and opaque black now render through common fixed palettes. Original all-tier/state geometry, flat/smooth shading and native previous-build pixel comparisons pass; the water menu retains 16,000/32,000 mB. Main generation 31 adopts with sixteen occupied slots and eleven source fields preserved. Isolated fixtures/profile/actor are restored and retired. All 274 integration checks pass. Other palettes/renderers, machines/reactors, tools/modules and combined Fabric/NeoForge execution remain open.

LOADOUT-7 [Electric Pump checkpoint](../evidence/2026-12-11-mekanism-electric-pump.md): Electric Pump now has a native menu, selected-fluid/activity state and speed/energy/filter upgrades. Native fixed energy/output faces, 100 J initial pickup, 1,900 J steady pickup, 2,000 mB upward transfer, heavy-water production, Configurator reset, qualified persistence and filter recovery pass. Main generation 32 adopts with the primary authority unchanged; 277 integration checks pass. Wider machines/reactors, renderers, tools/modules and combined authority remain open. The broader deliverable remains partial.

LOADOUT-7 [Fluidic Plenisher checkpoint](../evidence/2026-12-11-mekanism-fluidic-plenisher.md): Fluidic Plenisher now has native fluid/energy, discovery/activity and speed/energy upgrade state. Native bucket transfer, fixed power face, contained filling, maintenance, redstone hold, Configurator reset, fourteen-tick accelerated filling and exact restart pass. Upgrade recovery and capacity clamp are explicitly accounted; main generation 33 adopts with source inventory/account preserved. All 280 integration checks pass. Wider traversal, machines/reactors, renderers, tools/modules and combined authority remain open. The broader deliverable remains partial.

LOADOUT-7 [Solar Neutron Activator checkpoint](../evidence/2026-12-11-mekanism-solar-neutron-activator.md): Native placement/bounding interaction, lithium/tritium storage and processing, fixed top masks, redstone, item transfer and chemical ejection pass. All 284 integration checks pass. A failed frozen-clock mode save is retained; the qualified single-edit restart preserves source/native state and 1,000 chemical units. Main generation 34 adopts. Rain/biome rates, other machines, reactors/multiblocks, tools/modules, remaining renderers, local simulation and combined authority remain open. The broader deliverable remains partial.

LOADOUT-7 [Isotopic Centrifuge checkpoint](../evidence/2026-12-11-mekanism-isotopic-centrifuge.md): Powered gas conversion, exact measured consumption, fixed top restrictions across all three domains and source upgrades now use native contracts. Native placement, bounding-block interaction, input/output container transfer, 1,000/2,000 J baseline/upgraded costs, ejection, upgrade recovery and exact qualified restart pass. Main generation 35 adopts with inventory/account preserved; all 287 integration checks pass. Radioactive paths, other machines/reactors, tools/modules, remaining renderers, local simulation and combined authority remain open. The broader deliverable remains partial.

LOADOUT-7 [Robit item-skin checkpoint](../evidence/2026-12-11-mekanism-robit-item-skins.md): Fixes a native loading defect where thirteen occupied Robit slots render no icons. The source skin registry now reaches an owned adapter consumer; thirteen prepared material variants, Allay geometry, original light/display state and native item take/return pass. Thirteen corrected crops are distinct and fourteen empty slots remain unchanged. Main generation 36 adopts, with 292 integration checks passing. Symbolic-texture warnings drop from 128 to 62; zero missing files never established complete visual coverage. Remaining bindings, Robit entity/menu behavior, other machines/reactors, tools/modules, renderers, local simulation and combined authority remain open. The broader deliverable remains partial.

LOADOUT-7 [QIO world-model checkpoint](../evidence/2026-12-11-mekanism-qio-world-models.md): Active QIO Adapter geometry, source emission and frequency colors are verified through a native negative/positive comparison. Five QIO visual hosts and all eighteen colors pass original-packet tests. Main generation 37 adopts the verified build; QIO menus and network/storage gameplay remain unqualified. The broader deliverable remains partial.

LOADOUT-7 [QIO Drive Array checkpoint](../evidence/2026-12-11-mekanism-qio-drive-array.md): The native twelve-drive menu now supports public/private/trusted frequency creation/selection, owner colors/deletion and source capacity. A real rejected-slot cursor failure is fixed in shared protocol handling, including modern empty snapshots and legacy preservation. Native drive recovery, original restart, exact cleanup and generation 38 adoption pass; 304 integration checks pass. Dashboard/search, importer/exporter transfer, drive-status geometry and broader compatibility remain open. The broader deliverable remains partial.

LOADOUT-7 [QIO transfer checkpoint](../evidence/2026-12-11-mekanism-qio-transfer.md): Native Importer/Exporter item, tag and namespace rules, unfiltered policy, speed-only upgrades and shared ghost metadata preserve real source transfers. Two 192-item fixtures, 96-item upgraded attempts, original storage restart, recovery and cleanup pass. Main generation 39 adopts with inventory/account/pose preserved; 325 integration checks pass. Dashboard/search, transporter-network routing, new-device placement/security, wider machinery/renderers, local execution and combined authority remain open. The broader deliverable remains partial.
