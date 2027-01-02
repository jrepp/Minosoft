<!-- Copyright (C) 2026 Jacob Repp -->

# Mod-workflow evidence map

Mod screens draw through `modding/api/ui`, which no loader owns. `UiCanvas` has
rectangles, lines, textures, text, items, clipping and nested transforms; a
`UiView` has a size, an `update` each tick and a `draw`. `ModOverlays` keeps a
view on screen while playing and switches off one that throws. One that is
`animated` draws every frame; `UiWorld.project` tells it where a place in the
world is on the screen. Fabric adapters
register through `FabricHudLayers`, which adds diagnostics, and call
`FabricClientPayloadChannels.announce` so that a server's `canSend` is true.
`ContentForgeJetpack` is the first user.

`ReportPictures` is built in: a server with Content Forge's `forge_bridge` mod may ask
for the view of the world when a player reports something. It is read between the
world and the interface (`FramebufferManager.onView`), and a setting turns it off.

`UiScreens.open` shows a `UiScreen`, which covers the window and gets the
pointer, keys and text. One that throws is closed. For larger contents there
are `UiViewport` (drag and zoom), `UiScrollArea` and `UiTextField`; they hold
state and draw through the canvas, and the screen passes them its input. Mod art
is a `UiSprite`; its image has to be in `UiImages` before the window opens.
Container screens do not use the kit yet. Tests: `UiScreenTest`,
`UiControlsTest`, `UiCanvasTest`.

The [shared menu routing checkpoint](../evidence/2026-12-11-neoforge-container-routes.md) adds bounded, owned ContentContainerFactories under existing contribution publication. Remote menu types resolve callbacks at build time; retirement closes surviving containers and prevents retained types from calling retired source callbacks. The pinned IE frontend registers the ordinary 27-slot crate route; the normal packet handler and engine UI have no new source-format branch.

The [upgrade checkpoint](../evidence/2026-12-11-mekanism-upgrades.md) adds shared
immutable upgrade counts, typed controls and a native inventory panel. All 49
supported processor/factory/generator upgrade streams pass original fixtures;
native installation, faster processing, exact energy accounting, one/all removal,
output pickup and new-menu resubscription are verified. The updated user client
adopts this without inventory or pose changes. Other configuration panels and
complete machine/mod behavior remain open.

The [factory checkpoint](../evidence/2026-12-11-mekanism-factories.md) adds native
parallel-operation state, bounded variable-size machine layouts and sorting
controls. All 36 Mekanism factory variants pass original serializer fixtures;
isolated native processing verifies three- and nine-lane machines, chemical
storage and secondary outputs. The updated user client adopts the candidate
with unchanged pose and inventory. The later upgrade checkpoint above supplies upgrade controls; other configuration
screens and complete Mekanism behavior remain open.

The [item-view checkpoint](../evidence/2026-12-10-neoforge-item-views.md)
adds native per-context item choices, child graph/predicate preparation and
pre-mesh selection. Original Meka-Tool geometry renders in inventory and both
first-person hands; its authored naming mismatch receives a pinned correction.
Player-held third-person attachments remain unavailable.

The [transmitter checkpoint](../evidence/2026-12-10-mekanism-transmitter-models.md)
normalizes all 22 pinned transmitter items into native alternatives and materials.
Replicated connections, larger shapes and transporter glass colors work through
shared state; isolated native captures verify items, connected rows and a live
color update. The verified candidate is adopted by the running native user client. Source transfer/routing simulation remains remote-authoritative.

The [fluid-sprite checkpoint](../evidence/2026-12-10-neoforge-fluid-sprites.md)
adds bounded native masked item layers and pre-upload alpha snapshots. The
NeoForge edge translates all 22 pinned Mekanism/Generators fluid buckets; CPU
checks include actual static-buffer disposal, animation and predicate overrides.
A separate native client visibly renders all 22 inventory buckets and the held
heavy-water bucket; the user client retains its previous binary and state.

The [framework-assets checkpoint](../evidence/2026-12-10-neoforge-loader-assets.md)
adds a separately pinned loader resource dependency through existing asset
publication. New Core/Generators/IE views prepare successfully; native bucket
parents/masks are available; the fluid-sprite checkpoint above supplies their frontend.

The [composite checkpoint](../evidence/2026-12-10-neoforge-composite-models.md)
adds native named assemblies and exact inline parent resolution; all 87 pinned
composites CPU-render, and the updated native Mekanism client renders a Quantum
Entangloporter in the world and hand with fixture restoration verified.

The [static split checkpoint](../evidence/2026-12-10-ie-static-split-models.md)
adds native cell fragments and seven replicated device hosts: all 44 static
split definitions pass bounded original-splitter comparisons and CPU rendering.
The later composite checkpoint covers Mekanism's 83 composite definitions.

The [configurable-side checkpoint](../evidence/2026-12-10-ie-configurable-models.md)
adds immutable native model alternatives, weighted-state composition and owned
IE side-data hosts; all eight original definitions and 144 alternatives CPU-bake.
Rendered IE activation and native power transfer remain open.

The [static OBJ checkpoint](../evidence/2026-12-10-neoforge-obj-models.md)
adds owned raw-model normalization in the existing model service and native
explicit corners. All 127 pinned IE static OBJ definitions CPU-bake 10,488 faces;
resource-stack overrides and model lifecycle checks pass. Dynamic/split models,
framebuffer fidelity and normal three-mod activation remain open.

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

The [IE ingredient checkpoint](../evidence/2026-12-10-ie-ingredient-declarations.md)
adds shared contained-resource demands and immutable exact NBT independently of
representative stacks. An owned source codec normalizes all seven original IE
fluid declarations. The normal IE packet sends only expanded examples; the
separate declaration fixture is not network or native gameplay evidence.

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

The [Separator checkpoint](../evidence/2026-12-10-neoforge-separator.md)
adds a source fluid input and two independent gas outputs through the shared
machine state. Native chemical and fluid panels stack without overlap and use
matching hit-test offsets. The source edge owns the nineteen trackers and exact
six-slot inventory; no source identity enters the presentation layout.

The [gas processor checkpoint](../evidence/2026-12-10-neoforge-gas-processors.md)
extends the shared chemical screen to the source Osmium Compressor, Purification
Chamber and Chemical Injection Chamber. The source edge supplies gas identity,
210-unit capacity, fifteen trackers and six-slot layout; gas remains distinct
from infusion, fluid and electrical domains.

The [Configurator checkpoint](../evidence/2026-12-10-neoforge-configurator.md)
adds shared owned item-mode controls and a native selector on R. Handles bind to
one held stack and registration identity; Apply requests a source change and
reopening reads server state. The exact tool adapter alone owns all eleven source
ordinals, attachment decoding and radial-mode payloads.

The [contextual cable shape checkpoint](../evidence/2026-12-10-neoforge-cable-shapes.md)
adds a shared opt-in shape snapshot and resolver ahead of full-block shortcuts.
The source edge supplies exact center/arm/connector unions for all four tiers;
movement, world intersection, targeting and displayed outlines consume the same
native shapes. Ordinary static blocks retain their previous path.

The [Universal Cable checkpoint](../evidence/2026-12-10-neoforge-cables.md)
normalizes the original small-transmitter OBJ into bounded native quads with
independent UV corners. All four tiers use shared item/world rendering and
six-side variant selection from source connection tags. Network simulation,
energy glow, source collision and broader interoperability remain unqualified.

The [Precision Sawmill checkpoint](../evidence/2026-12-10-neoforge-sawmill.md)
adds its distinct fourteen-property source schema and six-slot native layout,
including two remove-only outputs. Native bookshelf processing consumes exactly
10,000 J and yields six planks plus three books, collected separately through
the normal slot pipeline. Other machines and broader interoperability remain open.

The [Wind world checkpoint](../evidence/2026-12-10-neoforge-wind-world.md)
normalizes the original Java body/rotor into a shared retained skeletal renderer
with native lightmap shading and explicit extended bounds. A source-owned 20 Hz
visual clock preserves whole-tick rotation independently of world simulation
range. Shader-pack parity and broader mod support remain partial.

The [Wind screen checkpoint](../evidence/2026-12-10-neoforge-wind-screen.md)
adds a source Wind menu through the shared machine screen, with synchronized
limits and a distinct potential-energy rate. Its dimensionless multiplier stays
in the source adapter; shared presentation labels potential separately from
actual production. Other generator/machine behavior remains partial.

The [Advanced Solar checkpoint](../evidence/2026-12-10-neoforge-advanced-solar.md)
extends the existing shared Solar screen and trackers to its distinct source menu,
using synchronized wide capacity/input state. Native sunlight blocking, tablet
charging and a bottom-side Smelter recipe pass; broader generator support remains
partial.

The opt-in `character-lab` pack is built by `modpacks/character-lab/prepare.py`.
It cache-pins the server-only `character-test-fabric` JAR and content-forge's
wizard resource pack, keeping exports and server state out of source. It reuses
the exact `fabric-stack` Bliss 2.1.0, Iris 1.7.2, Sodium 0.5.8, and Distant
Horizons 2.4.4-b manifests as its default client shader setup; preparation regenerates their index hashes.
See the
pack README for the isolated-server identity, build, and command contracts.

The isolated [Blockbench Gecko acceptance fixture](../../src/integration-test/resources/content_fidelity/blockbench-gecko/README.md) exercises an actual editor export through the content loader, timed loop and trigger evaluation, and retained bone hierarchy. The opt-in `geckoReferenceTest`, `geckoGeometryReferenceTest`, and `geckoAnimationReferenceTest` compare the pinned GeckoLib 4.4.4 easing, stage builder, exported geometry, and linear animation samples directly with upstream code and pinned Minecraft 1.20.4 classes. This found and fixed exact step boundaries. The opt-in `geckoControllerReferenceTest` executes upstream controller state against the retained fixture and currently exposes a trigger completion timing mismatch; it uses a synthetic animatable with upstream baked bones and exposes sampled pose timing differences. Upstream controller and rendered parity remain open (FORGE-4, FORGE-12).

The Gecko world acceptance lane records the actual server-created entity spawn
payload and replays it after synthesized Fabric registry synchronization in a
Minosoft test session. For a registered non-living Gecko route, the normal
entity renderer manager selects `RoutedSkeletalEntityRenderer`; an unregistered route
continues to select the dummy renderer. The test discovers and bakes the fixture through the normal content loader in a dummy render context, then
checks retained pose matrices, content replacement, and a synthesized removal
packet. This is not a live Minosoft socket or framebuffer test (FORGE-4,
FORGE-12).

LOADOUT-7 now has a [tracked NeoForge client pack checkpoint](../evidence/2026-12-10-neoforge-managed-pack.md):
normal preparation, pure inspection and managed launch against a separately
provisioned matching server. Shared remote mapping includes block-entity wire
identities while preserving native factories; unavailable factories do not imply
implemented behavior. The [three-processor checkpoint](../evidence/2026-12-10-neoforge-electric-processors.md)
extends the same native screen contract to Crusher and Enrichment Chamber.
The [managed server checkpoint](../evidence/2026-12-10-neoforge-managed-server.md)
now verifies pinned NeoForge provisioning, normal two-module join, native
Solar-powered processing and save/restart. Remaining menus/models and combined
Fabric/NeoForge gameplay authority remain open.

The [Generators reference lane](../evidence/2026-12-10-neoforge-generators.md)
adds an exact optional second NeoForge artifact through common dependency
validation, owned asset providers and shared inventory. Typed addon dependency
metadata can identify NeoForge transitively; classic Forge remains rejected.
Supported processors declare a native interaction-consumption capability to
avoid duplicate main/off-hand use. The [Solar screen checkpoint](../evidence/2026-12-10-neoforge-solar-screen.md)
normalizes its exact eight source trackers and synchronized capacity into the
shared machine screen. Native clicks charge a tablet; a covered/uncovered check
verifies production changes. Other generator menus remain open work.

The [tablet power checkpoint](../evidence/2026-12-10-neoforge-tablet-power.md)
qualifies native Solar charging and Infuser discharge on the fresh actor, with
20,000 J supplied and consumed by two recipes and exact remaining tablet charge
across client rejoin. Bounded, read-only `inventory.inspect` exposed the initial
GUI cursor-warp transition; checked gestures prime it and verify native focus.
The previously unqualified tablet gestures are resolved. Native cross-store
transactions and broader full-pack support remain open.

The [Metallurgic Infuser checkpoint](../evidence/2026-12-10-neoforge-infuser.md)
adds shared replicated chemical identity/quantity state distinct from fluids and
energy, and a native chemical gauge panel. The NeoForge edge supplies its exact
fifteen trackers and six machine slots. Native infusion/fuel/input actions produce
two Basic Control Circuits, with exact energy/recipe accounting and client-rejoin
retention. The initial new-actor tablet gestures were unqualified at that checkpoint;
full machine acquisition, chemical transactions and broader pack support remain
open.

The [disassembler item checkpoint](../evidence/2026-12-10-neoforge-disassembler-item.md)
adds common per-part RGB blend conventions to retained items. GUI output uses
premultiplied RGB with a reserved material bit while preserving the existing
vertex/cache layout; ordinary opaque and glass icon pixels remain exact.
Source disassembler geometry, inflation and blade material stay at the adapter
edge. Native inventory/hand/drop/pickup/rejoin checks pass. The current special
item audit has nineteen partial contributions and zero unresolved identities;
full gameplay and upstream shader/lighting parity remain open.

The [wind item checkpoint](../evidence/2026-12-10-neoforge-wind-item.md)
adds shared animated rigid item parts with retained 3D meshes and copied local
pose snapshots. Only animated GUI entries request revision-driven redraws;
fixed envelopes keep their projection stable. Source wind geometry, tick and
synchronized dimension rules remain at the adapter edge. Native GUI/hand/drop
checks pass. Allocation tracing also exposed missing final GUI-mesh retirement:
identity/epoch ownership now rejects late work and releases meshes on close,
reopen and terminal teardown. The exercised traced close/GC run reports no
buffer leaks; this is not a global lifecycle claim.

The [glass gear checkpoint](../evidence/2026-12-10-neoforge-glass-gear.md)
adds common packed RGBA item geometry, shared GUI alpha projection and explicit
translucent hand routing. Native block/flashing/held shaders agree on RGBA;
existing Iris bridges already use it. Source mask/jetpack parts, plane geometry,
repeat-edge UV splitting and material rules stay at the adapter edge. Real
menu/rejoin and rejected-RGB hand controls pass; two special models remain
unresolved. Gear gameplay, blurred sampling and upstream parity remain open.

The [opaque gear checkpoint](../evidence/2026-12-10-neoforge-opaque-gear.md)
adds source Java-part normalization for scuba tank, both free-runner variants
and flamethrower items through existing native geometry. Owned rollback and
source-parent integration tests pass; live inventory/rejoin pixels reduce the
special-item audit to five unresolved models. Gear gameplay and equipped armor
remain unqualified.

The [survival mining checkpoint](../evidence/2026-12-10-neoforge-survival-mining.md)
adds source-normalized hardness/drop requirements for nine adapted blocks and
qualifies native Energized Smelter placement, owner-bound menu, correct-tool
drop/pickup and bare-hand no-drop behavior in an isolated survival fixture.
Acquisition/crafting, other machines and broader survival fidelity remain open.

The [placement checkpoint](../evidence/2026-12-10-neoforge-placement.md) adds owned,
quiescent native-state prediction through a common content seam. The NeoForge
edge supplies facing/source-fluid rules for nine supported blocks. Native
survival smelter east and basic-cube up/down placement agree with the original
server; harvest/pickup restores the granted items. Wet gameplay and broader
machine placement remain unqualified.

The [world core checkpoint](../evidence/2026-12-10-neoforge-energy-cube-core.md)
normalizes source core geometry/pose into a shared retained translucent renderer.
The bounded source `update_tile` receiver updates adapted loaded cube hosts;
only changed static ports invalidate section geometry. Native core motion,
energy opacity, empty state and charged rejoin pass. The
[item core checkpoint](../evidence/2026-12-10-neoforge-item-energy-cores.md) adds
all five charged tiers in native inventory and held views. Broader
material/shader parity remains open.

The [cube world checkpoint](../evidence/2026-12-10-neoforge-energy-cube-world.md)
adds explicit owned content data hosts and model normalization callbacks before
shared baking. Source custom groups become native variant parts; reduced side
tags select world geometry and trigger normal section invalidation. Original
server updates and save/rejoin remove/restore ports without camera movement.
Animation and broader gameplay remain partial. The [cube menu checkpoint](../evidence/2026-12-10-neoforge-energy-cube-menu.md)
adds all five tiers through the common machine layout and bounded wide gauges,
with synchronized source capacities, native tablet/cube conservation and
43-slot equipment mapping. Side/security/redstone controls remain unavailable.

The [energy cube item checkpoint](../evidence/2026-12-10-neoforge-energy-cube-items.md)
normalizes original custom frame/port/LED groups into ordinary model elements
and shared variant parts. Saved side configurations retain source ordinal and
LED UV rules. All five tiers render in native inventory and a basic cube in
hand across save/rejoin. The later item-core and world checkpoints extend these
initial shell results; broader model fidelity remains partial.

The [tank model checkpoint](../evidence/2026-12-10-neoforge-tank-models.md)
adds owned item-model preparation through a common callback registry. The
NeoForge edge supplies five original tier-colored fluid tank shells; these
remain fallback models pending gaseous contents/color-atlas support. The
[liquid contents checkpoint](../evidence/2026-12-10-neoforge-tank-contents.md)
adds exact source attachments, synchronized tier capacities and a shared
contained-cuboid item primitive. Preparation precedes config sync; capacity is
resolved when rendering contents. Original-server loot items render distinct
water/lava fills and survive rejoin. Explicit
resource-pack replacements retain priority. Other custom item renderers remain
open. The observed terrain publication stall is traced to a
[missing deferred-work wakeup](../evidence/2026-12-10-neoforge-terrain-wakeup.md);
the shared scheduler now responds to work arrival with a stationary camera.

The [shared activation ownership checkpoint](../evidence/2026-12-10-mod-activation-ownership.md)
uses the same lifecycle owner for Fabric, NeoForge and their external bootstrap
edge. Stale handles cannot retire newer packs; acquisition/cleanup run outside
the owner lock, and failed cleanup prevents another activation. Original-artifact
Fabric → NeoForge → Fabric activation and late competing-candidate rollback pass.
The [asset/catalog checkpoint](../evidence/2026-12-10-asset-catalog-publication.md)
adds shared staged publication, conflict detection and identity-owned withdrawal
for those two services. The [model/world contribution checkpoint](../evidence/2026-12-10-model-contribution-publication.md)
extends the same revision to item/block models, block-entity factories and
placement rules, with deferred quiescent retirement and dependency-ordered
resource cleanup. Other registries and complete generation replacement stay open.

The [redstone control checkpoint](../evidence/2026-12-10-neoforge-redstone-control.md)
adds native forward/reverse controls through shared container requests and typed
replicated modes. Original-server clicks verify supported mode cycling and
Smelter HIGH/LOW processing with exact recipe cost; other machine controls remain open.

The [energy-port checkpoint](../evidence/2026-12-10-neoforge-energy-ports.md)
adds shared immutable six-side policies and optional container controls. Native
cube screens consume these host types; the NeoForge edge maps exact source data
and requests. A Basic cube input/output fixture verifies blocked flow and exact
4,891.1500 J transfer conservation; broader port and machine support remains open.

The [Heat Generator checkpoint](../evidence/2026-12-10-neoforge-heat-generator.md)
adds shared finite thermal state and native fluid/thermal presentation, with exact
source tracker and synchronized-limit translation. Native coal fueling powers
a Smelter recipe for exactly 10,000 J and survives client rejoin. Other Heat
features and broader machine support remain unqualified.

The [protocol publication checkpoint](../evidence/2026-12-10-protocol-contribution-publication.md)
adds configuration/play receivers and three typed decoder services to the same
eleven-service revision. Fabric payload receivers now use that common boundary,
including existing-channel rollback and grouped delivery/diagnostics. Other hooks,
session migration and full generation/resource replacement remain open.

The [atomic energy checkpoint](../evidence/2026-12-10-energy-atomic-transfers.md)
adds explicitly typed, bounded 128-bit local stores and ordered two-store commits.
Legacy native/Fabric facades delegate to the same store; undeclared units cannot
transfer. Mekanism snapshots declare electrical energy in exact 1/10000-J quanta,
and cube ports identify the electrical domain separately from its unit. This
establishes local conservation, not remote authority or second-mod interoperability.

The [heater checkpoint](../evidence/2026-12-11-mekanism-heaters.md) adapts Fuelwood
and Resistive Heaters beside existing machine menus. Original 8/12-tracker and
37/39-slot schemas, exact unsigned demand commands, fixed sides and muffling-only
support normalize into common state. Native twenty-tick fuel/energy accounting,
zero capacity, upgrade recovery and source restart pass; user generation 29
adopts the tested build. Other machines and the wider deliverable remain partial.

The [tier palette checkpoint](../evidence/2026-12-11-mekanism-tier-palettes.md)
normalizes initial selected resource-pack tier markers into ordinary native
RGB/RGBA during model preparation. World/item cores and tank item shells honor
overrides; source marker opacity remains independent of charge opacity. Original
assets, all-five item checks and native override/normal-stack pixel controls
pass. Same-session reload and broader palette/rendering parity remain open.

## Seven Kettles dojo

The opt-in `sevenKettlesDojoClient` acceptance task mounts the Content Forge
dojo artifact and installs its seven Fabric remote living factories, model
routes and numeric action predicates in a loopback-only trajectory
(FORGE-4, FORGE-12). The startup verifies the local JAR hash. The join payload
checks the synchronized registry and the server's tracked-data layout and
resource provenance digest. Run instructions and capture state live in
Content Forge's `docs/seven-kettles-dojo.md`. The adapter does not load the
Minecraft/Fabric mod binary and does not establish gameplay or shader parity.

## Boundary

This layer owns mod discovery, metadata and dependency resolution, isolated code
loading, entrypoints, lifecycle/ownership, resource registration, developer
rebuild/watch/reload, and compatibility adapters. Fabric is the first ecosystem
bridge, not a promise that arbitrary Minecraft Fabric mods can run unchanged.

The owner-directed [loader-independent adaptation plan](../backlog/loader-neutral-mod-adaptation.md)
(LOADOUT-7) extends that boundary to NeoForge: loader-specific importers and exact
behavior adapters should publish shared host contributions before engine/tool
consumption. Shared primitives now cover energy storage, world content, ordered
remote state palettes, registration ownership and packet-decoder hooks. Bounded
external discovery normalizes native, Fabric and NeoForge metadata into
`ExternalModDescriptor`; shared dependency validation consumes source-specific
version predicates. `ExternalPackLoader` chooses the source adapter at boot.
Fabric retains source-compatible facades over extracted content contracts.

The exact Mekanism 10.5.20.41 adapter has joined an isolated NeoForge 20.4.253
server with a real headless Minosoft client. It negotiated configuration channels,
validated 24 synchronized registries against an authoritative exporter, and
installed all 29,124 block-state IDs, including explicit upstream default states.
The joined session loaded 313 chunks and exposed owned debug diagnostics. This
is partial compatibility. The complete exported original recipe packet now
decodes into native recipes, and a normal OpenGL client renders the original
Energized Smelter model. Remaining play payloads, broader rendering fidelity,
additional machine screens and broader gameplay remain open. The processor,
Solar and cube menu checkpoints above record the supported screen/processing/save checks. See [discovery and server evidence](../evidence/2026-12-10-neoforge-discovery.md)
the [client join checkpoint](../evidence/2026-12-10-neoforge-client-join.md), and
[recipe/render evidence](../evidence/2026-12-10-neoforge-recipes-render.md).


The [shared pack inventory checkpoint](../evidence/2026-12-10-external-pack-inventory.md)
adds source-owned immutable activation metadata consumed by the pause/menu UI
and paginated `mods.inventory` tooling. Both external source edges publish it;
active metadata does not imply server negotiation or complete feature support.

## Current evidence

| Status | Claim | Evidence |
| --- | --- | --- |
| Observed | Minosoft already has phased discovery, manifests, dependency/provides checks, per-mod classloaders, assets, and `init`/`postInit`. | `modding/loader/` and the dummy-mod integration fixture. |
| Observed | A mod can be removed from `ModList` and its class bytes/assets are asked to unload. | `ModList.remove`, `MinosoftMod.unload`, and `LoaderUtil.unloadAll`. |
| Verified | Native mods have an explicit unload callback that runs before their classloader and asset manager are released; `ModList.clear()` now unloads every distinct generation rather than dropping its maps. | `ModMain.unload`, `MinosoftMod.unload`, `ModList.clear`, and `MinosoftModTest`. |
| Observed | Event listeners can be unregistered, but registrations are not automatically associated with a mod. | `AbstractEventMaster`/`EventMaster` and callback listener helpers. |
| Unknown | No test proves an unloaded mod classloader becomes garbage-collectable or that old callbacks stop. | Existing mod integration test covers initial loading only. |
| Verified | The Java launcher resolves checked-in Packwiz manifests into hash-verified, read-only artifacts outside the source tree and isolates mutable state by trajectory. An optional portable cache uses the same hash-addressed identity and supports cache-only local builds without committing binaries. | `modpacks/`, `util/play/Play.java`, `./play.sh modpack cache add FILE`, and `./play.sh modpack prepare sodium --trajectory <name>`. |
| Verified | Fabric metadata is parsed with Fabric Loader's public version and predicate APIs, and unsupported activation capabilities are reported before native loading. | `modding/loader/fabric/`, its focused test, and `./play.sh modpack inspect sodium`. |
| Verified | Delivery model (COURIER-1): a pack is one manifest with a per-mod `side`. The server view is its `server` and `both` mods; the client view is its `client` and `both` mods; the client view must contain every `both` mod of the server view as the same artifact and may add `client` mods. `./play.sh modpack verify-pair CLIENT_PACK SERVER_PACK [--json]` checks a pair offline from the definitions alone, pairing mods by `mods/<stem>.pw.toml` file stem and comparing download hashes (COURIER-4). | `PackwizManifest`, `ModpackPairVerifier`, `ModpackPairVerifierTest`, and [`modpacks/README.md`](../../../modpacks/README.md#client-and-server-views). |
| Observed | The client pack (`--modpack`) and server pack (`MINOSOFT_SERVER_MODPACK`) are still selected independently and no launch path calls the pair check. With the default server pack, `fabric-stack` pairs with itself, while `distant-horizons-bliss` and `tech-reborn` as client packs do not: each lacks the server's `both` GeckoLib, Inventory Management, JEI, and Naturalist, and `tech-reborn` adds `both` RebornCore and Tech Reborn that the server lacks. | `Play.runModpack`, `Play.prepareFabricServer`, and `./play.sh modpack verify-pair <client> fabric-stack`. |
| Target | Launch refuses an unverified pair and prints the difference, `status --json` reports both pack identities, and the server bridge advertises its pack so the client can compare at join (COURIER-5, COURIER-8). | [Courier workstream](../program/workstreams.md#courier-content-and-pack-delivery-m2-m7). |
| Observed | Sodium 0.5.8 for Minecraft 1.20.4 targets Mojang/Fabric binary APIs and declares entrypoints, mixins, an access widener, and five nested API JARs; those binaries cannot link directly against Minosoft. | `modpacks/sodium/` plus the resolved artifact metadata. |
| Verified | The pinned Sodium surface resolves to an explicit Minosoft compatibility adapter. It selects one frame-pinned, graph-exclusive terrain-provider generation with duplicate-submission checks and bounded timing/resource telemetry. The backend still delegates Minosoft's terrain algorithms, so `ADAPTED` is not full Sodium behavioral ownership. | `FabricPackLoader`, `SodiumCompatibilityAdapter`, `SodiumRendererHook`, `TerrainBackendRegistry`, focused tests, [live activation evidence](../evidence/2026-07-21-sodium-activation.md), and [R0–R7 checkpoint](../evidence/2026-07-24-render-substrate-r0-r7.md). |
| Verified | The delegated terrain core now covers the Sodium visual-fidelity subset: per-vertex packed light/color, corner smooth lighting and continuous AO for solids/fluids, cached bilinear biome tinting, brightness-aware diagonal selection, settings-driven invalidation, and the matching Iris terrain attribute bridge. A supervised combined-stack canary proved swamp/plains grass and water blending plus partial-block/torch lighting while diagnostics retained Sodium terrain ownership and the canonical Iris-material layout. This does not close Sodium scheduler, mesher, upload, visibility, or batching ownership. | `SmoothTerrainLighting`, `TerrainTintCache`, terrain meshers, `IrisLegacyShaderTransformer`, focused tests, and [Sodium visual-fidelity evidence](../evidence/2026-07-27-sodium-visual-fidelity.md). |
| Verified | The exact Distant Horizons 2.4.4-b artifact activates through a source-native adapter with owned chunk/block/world/payload hooks, a bounded detached LOD store, versioned cross-session persistence, local-authority generation, advertised managed-server transfer, native settings, and separate distant solid/water/shadow routes. Every producer publishes the same immutable vertical surface/material/fluid-bed page with provenance; strict-majority parent reduction prevents minority columns from becoming full parent slabs, and the mesher closes only observed neighbouring coverage instead of inventing skirts or an exterior underside at unknown page boundaries. Near/distant ownership is represented by uploaded render-ready native chunks and a frame-pinned three-state page mask; the populated-world foreground overlap is closed by partial-page refinement and near-coverage revision-aware selection. Non-persistent presentation and bounded geometry diagnostics support exact live A/B checks. The renderer, shader, planner, and mesh builder now live in neutral terrain rendering packages; Fabric retains exact-artifact activation, settings, source ingestion, persistence/protocol translation, and registration through neutral render-source/configuration seams. Persistence hydration and an ordered bounded payload-decode drain run away from world join and the Netty event loop; restored pages become renderable only after complete-source replacement checks, and protocol receive callbacks never issue redundant cancellation writes. Its declared break against pinned Iris 1.7.2 is accepted only as one typed exact-version dependency issue because neither binary is linked. The focused pack includes Terralith/Tectonic server support, and real-driver managed-world runs have exercised persistence/native/network sources. Upstream DH database formats, generator/network protocols, binary API, and pixel-identical UI remain unmapped. | `DistantHorizonsCompatibilityAdapter`, `DistantTerrainRenderer`, `DistantTerrainRenderSource`, `DistantHorizonsDebugProvider`, `DistantDirectoryTerrainStore`, `DistantLodNetworkClient`, `DistantHorizonsOptions`, `DistantHorizonsLodServer`, `DistantPageMesher`, `modpacks/distant-horizons-bliss/`, focused tests, live diagnostics, `render.substrate`, and [terrain consolidation evidence](../evidence/2026-07-30-terrain-consolidation-start.md). |
| Verified | Iris distant scene bridges preserve the renderer's region-relative geometry contract by adding the draw-time `uPageOffset` before projection and declaring it in the exact scene-state ABI. Distant shadow collection is separately conditional on a real shadow-phase `dh_shadow` program; packs that provide only `dh_terrain`/`dh_water` no longer receive a fabricated host fallback. Schema-v2 pages retain their remote protocol epoch through request/response admission, then re-key to the monotonic client world epoch before local persistence and render publication. A fixed-pose Complementary replay removed the stacked-region panels and false shadow fallback; a restart with differing server/client epochs retained network pages and replaced the finite pale frontier with a continuous fogged silhouette. Rejected/fallback scene-bind and network-response ledgers remained empty. | `IrisLegacyShaderTransformer`, `IrisWorldShaderPipeline`, `RendererPipeline.shadowCasterEnabled`, `DistantLodNetworkClient`, focused planner/transformer/network integration tests, `render.substrate`, and [DH/Bliss region-origin evidence](../evidence/2026-07-29-distant-horizons-bliss-integration.md#region-origin-absent-shadow-and-network-epoch-follow-up). |
| Verified | Adapter discovery is an owner-keyed registry. Duplicate adapter IDs and multiple matches for one artifact fail deterministically; a native pre-phase mod can register an additional adapter before pack preflight. | `FabricCompatibilityAdapterRegistry`, `FabricCompatibilityAdapters.register`, boot ordering in `Minosoft.preBoot`, and `FabricPackPreflightTest`. |
| Verified | The `fabric-stack` pack pins nine client-visible adapted artifacts plus server-only Terralith and Tectonic. All nine client surfaces activate exact source-native adapters with no preflight blockers. Inventory Management owns reusable container-screen extensions, native sort/transfer/stack controls, operation diagnostics, and the pinned upstream server payload contract. Iris selects a transactional shader-pipeline generation executing typed targets, ordered fullscreen passes, material terrain/shadows, negotiated scene programs, particle ordering, and separate translucent entity/block-entity draws. In addition to the producer-complete project reference, the official Iris example at commit `915c67d5f16584d1a1ec1f71b10c4f4af22939e1` plans and runs through bounded legacy transforms for terrain, clouds, sky/planets, generic and skeletal entities, first-person arms, particles, and final presentation. Its observed main-view scene fallback map is empty; independent shadow/composite-rich pack acceptance remains the broad-support gate. JEI owns a container control and paged viewer backed by the synchronized recipe registry. Naturalist `5.0.0-pre.4` targets 1.20.4, enters through the portable cache, mounts 32 entity routes across 25 Gecko geometry identities, owns 33 remote entity definitions, and runs upstream gameplay on the managed server beside GeckoLib. Fabric API supplies the standard entity registry-sync handshake. The local data-pack authority can materialize only an exact active dependent-mod definition through the same factory without inventing a wire ID; a pinned real-renderer fixture proves the four-controller rattlesnake consumer and reload continuity. Checked remote pixels and broader tracked-data parity remain. The launcher installs only manifest-declared `both`/`server` support mods into its managed Fabric server set; the worldgen pair stays out of Minosoft's client classpath, and Tectonic selects its embedded Terratonic pack when Loader reports Terralith. | `modpacks/fabric-stack/`, the nine compatibility adapters, `ShaderPipelineRegistry`, `IrisLegacyShaderTransformer`, `FabricContainerScreenExtensions`, `NaturalistCompatibilityAdapter`, `FabricRemoteRegistrySync`, `LocalDisplayEntityFactory`, `Play.prepareFabricServer`, focused tests, [R0–R7 checkpoint](../evidence/2026-07-24-render-substrate-r0-r7.md), [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md), [Inventory Management evidence](../evidence/2026-07-22-inventory-management.md), [Terralith evidence](../evidence/2026-07-23-terralith-worldgen.md), [Terratonic evidence](../evidence/2026-07-23-terratonic-worldgen.md), and [Naturalist registry-sync evidence](../evidence/2026-07-26-naturalist-registry-sync.md). |
| Verified | The Iris adapter now consumes the pinned 1.7.2 stage-scoped local-PNG and noise-texture property family through Minosoft-owned planning/upload/binding rather than loading Iris renderer bytecode. Supported PNGs retain `.png.mcmeta` blur/clamp semantics; `noisetex` is always generation-owned from either `texture.noise` or deterministic bounded generation. Raw texture declarations, custom images, non-2D targets, and resource-backed paths remain explicit partial-support gates. | `IrisShaderPackPlanner`, `IrisOpenGlCustomTextures`, `IrisOpenGlRenderTargets`, focused tests, live reload diagnostics, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md). |
| Verified | Iris shader settings consume bounded pack-authored `shaders/lang` metadata with requested-locale plus `en_us` fallback for option comments and option/profile/screen/value labels. Nested authored screens collapse under their main-screen groups rather than producing one tab per subscreen; shader search crosses those groups, and forms with more than four categories use a full-width selector. Human-readable define/value fallbacks, explicit default values, dirty counts, `Reset all`, and post-apply session reload keep packs without complete language metadata and cross-entry profile writes understandable. Exact Iris column grids, spacer cells, and nested navigation remain partial UI parity. | `IrisShaderPackPlanner.settings`, `ShaderPackLanguage`, `ShaderPackSettings.optionGroups`, `IrisPresentationController.schema`, `SettingsFilter`, `SettingsFormMenu`, and focused planner/settings tests. |
| Verified | A second independent community pack, Photon commit `15458c0937f8647c37eb6a501bef5eb3bf3da31b`, crosses the external planner gate and a managed combined Iris/Sodium client when its three compute-dependent options are disabled. Its commented buffer catalog, raw/3D custom textures, 16-unit fragment-sampler budget, shadow routes, ordered deferred/composite chain, final handoff, and intentional no-op scene roots are all consumed through generation-owned Minosoft adapters. Live scene diagnostics have no host fallback binds. The default compute-enabled profile remains a declared partial boundary on the current Apple OpenGL backend. | `MINOSOFT_IRIS_TEST_PACK`, `MINOSOFT_IRIS_TEST_OPTIONS`, `IrisShaderPackPlanner`, `IrisLegacyShaderTransformer`, `render.substrate`, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md). |
| Verified | The Fabric stack's former managed default, official untouched Complementary Unbound r5.8.1, remains a qualified external shader-pack reference. The launcher stages shader packs separately from resource packs, validates the archive, forwards bounded option overrides, and preserves an explicit process-environment override. The managed Apple OpenGL baseline disables `TAA_MODE`: a same-pose live A/B isolated global framebuffer trails and whiteout to the temporal path, while the non-temporal generation retained recognizable terrain and stable main-scene routing. Temporal AA remains an opt-in fidelity boundary until that history path has a checked Apple reference. The exact archive otherwise passes a producer-complete external planner contract: all 24 non-terrain scene-state ABIs and the six entity-shadow caster states have executable pack bridges. Per-program compaction maps only the physical host texture arrays used by each terrain/scene ABI into dense shader sampler indices, while pack samplers fill the remaining sparse hardware units. This keeps Complementary's water and shadow programs below the driver's 16-fragment-sampler limit. Pack-controlled legacy shadow calls are rewritten with a balanced linear scan rather than a backtracking expression, keeping disable/restore planning bounded for deeply nested inputs. Float directives are likewise token-scanned once per expanded stage, retained only for the supported directive catalog, validated as finite, and reused across smoothing and shadow planning instead of rescanning every stage per directive. Iris owns the single shader generation and final presentation; persistent physical buffer-role alternation preserves temporal history for packs and profiles that qualify it. The active `clouds=off` property and sun-scatter specialization suppress duplicate host atmosphere draws through exact retained no-op programs. Calculated PBR consumes exact retained cuboid midpoints for entity, player, arm, block-feature, and held-item geometry; companion normal/specular delivery, temporal pixel parity, and broader driver/profile coverage remain partial. | `util/play/Play.java`, `IrisTextureArrayLayout`, `IrisOpenGlRenderTargets`, `IrisShaderPackPlanner`, `IrisLegacyShaderTransformer`, `IrisCustomUniformEvaluator`, `LocalDisplayEntityFactory`, focused tests, `render.substrate`, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md). |
| Verified | The combined `fabric-stack` now pins the exact Bliss 2.1.0 Modrinth archive as its sole managed default shader pack, reusing the same URL and SHA-512 identity as the focused DH+Bliss pack. Pack preparation and compatibility inspection select Bliss without an environment override; the exact archive crosses its dedicated DH planner contract. A live Apple OpenGL generation compiled 72 main and seven shadow scene programs with empty rejection/fallback ledgers and selected `gbuffers_water` every checked frame. A later untouched Bliss 2.1.2 A/B found and fixed the red/green mottling as an Iris custom-texture bootstrap lifetime mismatch: after Bliss first flips `colortex6`, later bloom passes now sample the render target instead of the original blue-noise custom texture. A source-anchored Bliss presentation transform increases only above-water reflective output, supplies a biome-tinted floor for crushed dark water, and retains a bounded 35 percent share of local color through underwater absorption. The exact 2.1.0 archive planner gate proves both rewrites reach their executable programs; post-audit surface/submerged pixel qualification and dedicated performance remediation remain open. | `modpacks/fabric-stack/shaderpacks/bliss.pw.toml`, `modpacks/distant-horizons-bliss/shaderpacks/bliss.pw.toml`, `Play.preparePack`, `IrisShaderPackPlanner`, `IrisBlissWaterTransformer`, focused transformer/planner tests, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md#bliss-water-presentation-follow-up). |
| Verified | The adapted Iris shadow contract now implements the pinned default-true `shadowTranslucent` terrain boundary without executing upstream renderer bytecode. The graph preserves opaque/entity depth in `shadowtex1` before drawing translucent terrain into `shadowtex0`; the generic `shadow` program is selected for that material. A live untouched Complementary generation reported the separate snapshot and actual translucent shadow submission/bind against non-empty terrain, empty rejection/fallback maps, and stable linked resources. This is execution evidence, not an authored cross-driver pixel reference. | `IrisShadowDirectives`, `RendererPipeline`, `IrisOpenGlRenderTargets`, `IrisWorldShaderPipeline`, focused tests, `render.substrate`, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md). |
| Verified | The adapted Iris shadow contract retains pinned entity and block-entity fallback semantics without executing upstream renderer bytecode. General entity shadows include players, while `shadowPlayer` adds a player-only fallback; general block-entity shadows include emitters, while `shadowLightBlockEntities` adds only positive-luminance block states. Each producer remains one graph pass and filters only physical submissions. Block entities complete explicitly opted-in split Gecko translucent/additive layers inside the same pre-snapshot draw; beacon beams remain excluded exactly as pinned Iris requires. The focused pack now exercises all three independent contracts: a real chest through general block-entity shadows, the first-person local player through player-only shadows, and a real ender chest through light-block-entity-only shadows. The player checkpoint required separating main-camera body suppression from auxiliary shadow eligibility; focused integration coverage protects that boundary. Only a checked translucent-layer shadow pixel remains open. | `IrisShadowDirectives`, `iris-block-entity-shadow`, `EntityRenderFeature.mainViewEnabled`, `FeatureManager.collectShadow`, `LocalPlayerRenderer`, `BlockEntityRenderer.drawShadow`, `GeckoLibBlockEntityRenderer`, `EntityDrawer.drawShadowCasters`, `ChunkRenderer.drawBlockEntities`, focused tests, live `render.substrate`, pinned Iris 1.7.2 source, and the [fallback-only shadow checkpoint](../evidence/2026-07-26-iris-render-pipeline-support.md#fallback-only-player-and-light-block-entity-checkpoints). |
| Verified | The source-native Iris integration now owns every current world producer, including EMF/ETF skeletal replacements, Gecko entity/block-entity/item/armor layers, Animated Java display entities, ordinary vanilla geometry, overlays, terrain materials, particles, hand paths, and all pinned shadow caster subsets. A fresh final-generation sweep physically submitted every compiled scene ABI with no host fallback or rejected bind; every reversible canary restored and no reserved debug entity remained. UI/HUD presentation stays outside the shader-pack world graph exactly as upstream Iris does. Dependent-mod visual parity and cross-driver references remain separate fidelity evidence, not missing Iris hookups. | `GeckoLibModelRouteRegistry`, retained entity/display/block-entity renderers, `ShaderPipelineRegistry`, all semantic registrations, `render.prepare-*`, `render.substrate`, and the [current completion audit](../evidence/2026-07-26-iris-render-pipeline-support.md#current-world-producer-completion-audit). |
| Verified | The adapted Iris plan retains modern and legacy shadow resolution/distance/FOV declarations, planes, interval, distance multipliers, `voxelDistance`, and exact default/advanced/distance/reversed culling choices, and derives graph size from the logical OpenGL buffer. Complementary's 192-block distance replaces the host-camera clamp. Its light view uses Iris's baseline translate/X-Z-X order, authored `sunPathRotation`, float-narrowed stabilization, and a render-origin correction. Advanced culling extrudes camera back/edge planes toward the world-space shadow light; reversed mode combines a voxel core, advanced fringe, and outer distance box. The pack's 1.0 terrain and 0.125 entity multipliers gate sections and entity/block-entity bounds at 192/24 blocks. A separate auxiliary collector traverses loaded sections without main occlusion and retains bounded entity casters independently of main frustum visibility; a nearby TNT selected both routes and an out-of-frustum zombie selected the shadow skeletal route while capture/resource/route gates stayed clean. Loading beyond host distance, perspective-specific checked pixels, and cross-driver references remain partial. | `IrisShadowDirectives`, `IrisShaderPackPlanner`, `IrisFrameState`, `IrisShadowCullingVolume`, `irisShadowModelView`, `LoadedMeshes`, `ChunkRenderer`, `EntityDrawer`, `FeatureManager`, focused tests, `render.substrate`, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md). |
| Verified | The source-native Iris boundary now preserves named OpenGL uniform blocks during scene-state synchronization. Rebuilt official Complementary captures show actual third-person player pixels and the pinned Naturalist Gecko consumer through their main and shadow pack programs after hot reload, rather than only successful route counters; `fallbackSceneBinds` remains empty. This closes the shared skeletal-rasterization gate without executing Iris, GeckoLib, or Naturalist renderer bytecode. Species articulation parity, companion material maps, and cross-driver pixels remain partial. | `NativeShader`, `OpenGlNativeShader`, `SkeletalManager`, `FloatOpenGlUniformBuffer`, `client.entities`, `render.substrate`, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md). |
| Verified | The source-native Iris boundary now maps retained cuboid face centers into Complementary's calculated-PBR midpoint interface. Skeletal entities, players, arms, block features, and held items carry exact quad UV centers; entity/block/hand bridges derive the same signed and absolute local offsets as the pack's `mc_midTexCoord` path. Generic non-face layouts remain explicitly neutral. Focused tests, the untouched archive's producer-complete planner gate, and rebuilt Apple OpenGL player/Naturalist captures pass with 47 main variants, six shadow variants, and no fallback binds. Companion normal/specular maps, full tangent parity, richer block-entity pixels, and cross-driver references remain partial. | `SkeletalMesh`, `PlayerModelMeshBuilder`, `BlockMeshBuilder`, `IrisLegacyShaderTransformer`, focused tests, `render.substrate`, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md). |
| Verified | The source-native Iris boundary now discovers and decodes standard LabPBR `_n`/`_s` resource-pack companions and presents them to untouched pack samplers without adding sampler units or array layers. Three fixed vertical pages retain diffuse/normal/specular alignment; exact-size enforcement and standard neutral values make missing content deterministic. Complementary links the substrate on Apple OpenGL, and its formerly unrouteable skeletal block-entity draws now select the pack's `gbuffers_block` lightmap specialization with empty rejection/fallback maps. This is static material-format support, not OptiFine renderer execution or complete LabPBR parity: animated companion timelines, authored pixel references, full tangent parity, and cross-driver coverage remain partial. | `LabPbrCompanionTextures`, `OpenGlTextureArray`, `IrisLegacyShaderTransformer`, focused real-PNG/transformer tests, official external-pack contract, `render.substrate`, and [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md). |
| Verified | The official Complementary profile has now crossed the live producer-completeness gate: every compiled main-scene vertex/state ABI submitted physical geometry, all populated main/shadow terrain materials and every selected fullscreen stage advanced, and physical entity/player/flame/block-feature shadow casters followed the authored directives. The reversible sweep restored every temporary producer, clear weather, and the exact player pose; rejected/fallback maps stayed empty and linked-resource counts stayed stable. This is execution coverage for the source-native Iris adapter, not a claim that Iris renderer bytecode or OptiFine executes inside Minosoft. | `ClientDebugChannel` render preparations, `render.substrate`, `state.sample`, focused renderer/chunk integration tests, and the [producer-complete checkpoint](../evidence/2026-07-26-iris-render-pipeline-support.md#producer-complete-complementary-execution-checkpoint). |
| Verified | Every built-in Fabric adapter exposes a version-specific catalog of mapped, partial, and unmapped upstream functionality. Preflight and the in-game Mod settings screen consume the same records. | `FabricFunctionalityCatalog`, `FabricPackPreflightCli`, `FabricModSettingsMenu`, and `FabricFunctionalityCatalogTest`. |
| Verified | Process-local diagnostics track per-mod activation state/time and installed host hooks with invocation count plus average/maximum hook cost. The in-game screen adds pack, trajectory, generation, uptime, and global FPS context without attributing whole-frame cost to a mod. | `FabricModDiagnostics`, hook registries/call sites, `FabricModDiagnosticsMenu`, focused tests, and [2026-07-22 evidence](../evidence/2026-07-22-fabric-catalog-diagnostics.md). |
| Verified | Fabric API now publishes a source-level client event bridge with owned client-start/stop, world-render, and HUD phases. Callbacks execute synchronously in registration order on the render thread, isolate failures, expose attributed timing, and disappear when their registration scope closes. | `FabricClientEvents`, render/world/HUD call sites, `FabricClientEventsTest`, and [client-event evidence](../evidence/2026-07-22-fabric-client-events.md). |
| Verified | Fabric API publishes source-level start/end client-tick events around a single ordered, non-overlapping 20 Hz session cycle. Default and extension tasks are snapshot-ordered, a failed task cannot suppress later work or tick end, and the capability is generation-owned and timed. | `FabricClientTickEvents`, `SessionTicker`, `SessionTickRunnerTest`, and [tick evidence](../evidence/2026-07-22-fabric-client-tick-events.md). |
| Verified | Fabric API publishes a generation-owned source lifecycle for session-asset, shader, and texture reloads with prepare/apply/complete/failed phases. Initial assets use candidate-before-apply and clean up failed candidates; graphics applies on the render queue, but shader rollback remains a separate gate. | `FabricResourceReloadEvents`, `PlaySession.load`, `ReloadCommand`, focused tests, and [resource-reload evidence](../evidence/2026-07-22-fabric-resource-reload-events.md). |
| Verified | Fabric API publishes normalized render-thread input observations and a source-native configurable key-binding registry. Definitions can precede render sessions, fan into current/future input managers, reject duplicate IDs, isolate callback failures, and detach per registration and per render context. | `FabricInputEvents`, `FabricKeyBindings`, `BindingsManager`, registry tests, and [input/connection evidence](../evidence/2026-07-22-fabric-input-connection-events.md). |
| Verified | Fabric API publishes generation-owned client connection phases over every play session without assuming a singleton client. | `FabricClientConnectionEvents`, the `PlaySession.state` observer, and [input/connection evidence](../evidence/2026-07-22-fabric-input-connection-events.md). |
| Verified | Fabric API publishes owned world/dimension transitions, chunk lifecycle, post-commit block mutation batches, bounded client payload channels, screens, HUD layers, client commands, entity lifecycle, player interaction policy, particles, and sound at shared local/remote source boundaries. | `FabricWorldEvents`, `FabricClientPayloadChannels`, `FabricUiHooks`, `FabricClientCommands`, `FabricEntityEvents`, `FabricPlayerInteractionHooks`, `FabricMediaEvents`, focused tests, and [world/UI/gameplay evidence](../evidence/2026-07-22-fabric-world-ui-gameplay-hooks.md). |
| Verified | Compatibility adapters can register a rendering-independent typed settings schema through the existing owned-screen boundary, and active registrations appear in the native Mod settings menu. Staged validation, reset/apply/cancel, dependency and restart state, failed-apply rollback, cycle controls, and clipped scrolling remain Minosoft source APIs; Mojang, Cloth Config, MidnightLib, and Mod Menu screen classes still do not link. | `ConfigEntry`, `SettingsSession`, `FabricSettings`, `FabricModSettingsMenu`, focused tests, and [settings-form evidence](../evidence/2026-07-24-settings-forms.md). |
| Verified | Renderer-bound settings factories and atomically persisted adapter values now map Sodium, Entity Culling, ImmediatelyFast, Iris, Distant Horizons, Naturalist, JEI, and Inventory Management controls. Iris profiles apply inherited values and program suppression before generation; DH exposes rendering, local generation, storage, and managed-server transfer categories. Authored sliders and option subscreens map into native controls without claiming exact upstream grid/localization parity. The JEI transfer UI delegates only to supporting container handlers; Xaero terrain/waypoint data and Tech Reborn machine/network authority remain separate non-UI dependencies. | `FabricSettings`, `FabricAdapterOptionStore`, `IrisPresentationController`, `DistantHorizonsOptions`, exact compatibility adapters, focused tests, [Fabric UI evidence](../evidence/2026-07-24-fabric-ui-framework.md), [Iris pipeline evidence](../evidence/2026-07-26-iris-render-pipeline-support.md), and [DH/Bliss integration evidence](../evidence/2026-07-29-distant-horizons-bliss-integration.md). |
| Verified | Phase-7 distant ingestion uses the neutral normalized vertical sampler for observed chunks, fully detached/halo-lit local authority, and managed-server capture. Local preparation remains bounded by actual generated chunks per tick and clears cached/pending builders on world epoch. The schema-v2 directory store writes checksum-protected atomic dirty-page records through a bounded coalescing writer, rekeys restored pages, pins dirty keys, applies distance/recency eviction, migrates readable v1 tiles one-way without retaining a second writer, and exposes deterministic inspection. The shared v2 protocol carries connection/world epochs, normalized level, request identity, exact pages/detail/source revisions and bounded payloads; checked-in goldens pin every message. The client rejects wrong-world, unknown, unrequested, duplicate, and unsupported-detail responses without publication or connection failure; a response superseded by newer local data is consumed page-by-page without publication so the rest of its correlated response stream remains admissible. Terminal receive paths do not write redundant cancellations; timeout and lifecycle retirement still send exact correlated cancellations. Stable persistence identity includes the protocol world fingerprint, so same-address/same-name different-seed reconnects cannot alias stores. The managed server atomically validates admission/completion context, bounds and deduplicates asynchronous FULL-chunk work, shares page results safely across request epochs, and retires cancelled/disconnected/dimension-changed/failed work. Headless normalized network/store parity, live adapter parity, crash regression, 20 TPS sampling, dimension transitions, and same-name different-world reconnect gates pass. | `DistantGeneratedChunkCache`, `DistantDetachedLighting`, `DistantWorldVerticalSampler`, `DistantVerticalPageCodec`, `DistantDirectoryTerrainStore`, `DistantTerrainStoreWriter`, `DistantTerrainProtocolV2`, `DistantTerrainRequestTracker`, `DistantHorizonsLodServer`, focused lighting/codec/store/protocol/server/migration/parity/lifecycle tests, the [terrain consolidation implementation start](../evidence/2026-07-30-terrain-consolidation-start.md), and the [same-name reconnect evidence](../evidence/2026-08-01-terrain-l5-world-reconnect.json). |
| Verified | The Tech Reborn 5.10.4 pack recursively resolves 54 nested provider surfaces and activates three exact source-native adapters in dependency order. Those adapters expose Fabric API module inventory, bounded Team Reborn energy storage, and Tech Reborn's resource catalog in one owned scope; they do not execute upstream gameplay bytecode. | `FabricPackPreflight`, `TechRebornCompatibilityAdapters`, capability tests, `modpacks/tech-reborn/`, and [Tech Reborn activation evidence](../evidence/2026-07-21-tech-reborn-discovery.md). |
| Verified | The Tech Reborn adapter now decodes and fingerprints blocks, items, block properties/states, and ore features; mounts artifact assets; synchronizes the snapshot into a local play session; and drives deterministic authoritative local ore generation. | `FabricWorldContentReader`, `FabricSessionContentBridge`, `ExternalAssetProviders`, `TechRebornGenerator`, and [world-generation evidence](../evidence/2026-07-21-tech-reborn-worldgen.md). |
| Verified | The partial content-fidelity trajectory resolves exact ETF 7.0.13, EMF 3.0.17, GeckoLib 4.4.4, and Fabric API artifacts to source-native adapters without executing their upstream Minecraft bytecode. Headless CEM/ETF/Gecko parsing, transactional generations, live version/entity aliases, per-instance CEM expressions, expanded ETF context, source-native Gecko predicate/layer controllers, owner-scoped custom easings, bounded raw animation queues, owner-scoped custom loop types, generation-owned caches, retained rendering, transactional static texture handles, and the Animated Java runtime foundation exist. Content generations lease stable texture coordinates; dead holes are reused and trailing layers compact without renumbering retained meshes. A durable fixture crosses 1.19.4 and 1.20.4; the exact Animated Java fixture passes checked positive/rejected/recovery real-GL lanes, and a bounded EMF/ETF zombie now passes its own exact positive/rejected/recovery lane. Binary APIs, broader feature and visual coverage, other drivers, and remote-server behavior remain gated. | `modpacks/content-fidelity/`, `assets/model/`, `assets/datapack/`, `local/datapack/`, `ContentFidelityCompatibilityAdapters`, `GeckoLibRawAnimation`, `GeckoLibEasingRegistry`, `GeckoLibLoopTypeRegistry`, `StaticTextureSlotOwnership`, `SkeletalLoader.reloadContentFidelity`, `ContentGenerationStore.reloadLeased`, `ContentFidelityMultiVersionTest`, focused tests, launcher prepare/inspect validation, the [native adapter evidence](../evidence/2026-07-24-content-fidelity-native-adapters.md), and [EMF/ETF render evidence](../evidence/2026-07-26-emf-etf-render-reference.md). |
| Verified | The managed EMF/ETF living fixture keeps the two expression domains exact: ETF property chaining accepts `textureRule`/`texture_rule`, while pinned EMF 3.0.17 exposes the selected texture rule to CEM as `rule_index`. One health-selected zombie CEM replacement composes into the native rig, reaches the production renderer, remains pixel-exact after spawn lighting settles, retires every typed candidate OpenGL object at both rejection checkpoints, recovers through accepted reload, and removes through the retained data pack. This is consumer/render evidence, not a claim that Blockbench exported the fixture. | `emf-etf-zombie-render-reference.json`, managed fixture and baseline, `CemExpressionVariableCatalog`, `CemEntityExpressionContextFactory`, focused tests, and [EMF/ETF render evidence](../evidence/2026-07-26-emf-etf-render-reference.md). |
| Verified | The exact EMF adapter accepts raw `nbt(key,query)` expressions without executing upstream code. Escaped arguments resolve against the same bounded nested-entity context and existence/range/wildcard-path/pattern matcher used by ETF rules, keeping one predicate boundary and one per-session entity truth. | `SkeletalExpression`, `CemExpressionEvaluator`, `SkeletalFeature`, `EntityTextureContextFactory`, `EntityTextureConditions`, focused tests, and the [native adapter evidence](../evidence/2026-07-24-content-fidelity-native-adapters.md). |
| Verified | OptiFine's runtime is not a viable ordinary-mod path because it transforms a Mojang/Forge class surface Minosoft does not provide. The selected compatibility trajectory is Minosoft-native ingestion and rendering for selected OptiFine formats, surfaced behind exact EMF/ETF adapter identities; OptiFine itself remains a non-redistributed format reference. | `ContentFidelityCompatibilityAdapters`, `SkeletalContentParsers`, `EntityTextureRuleParsers`, `modpacks/content-fidelity/ladder.tsv`, [content-fidelity foundation evidence](../evidence/2026-07-24-content-fidelity-foundation.md), and [native adapter evidence](../evidence/2026-07-24-content-fidelity-native-adapters.md). |
| Verified | The exact EMF adapter's model-driven shadow and leash outputs reach native Minosoft render features without executing EMF or OptiFine renderer bytecode. Publication is identity-owned so retiring a replaced CEM instance cannot clear the replacement's outputs. The bounded shadow path projects across lit full-collision outline surfaces with size/opacity/offset/distance/light/vertical falloff, baby scaling, terrain-mutation invalidation, and the resource-pack shadow texture using audited UV/clamp/LOD/blend behavior. The leash path applies EMF additions in mob-local space, distinguishes generic, fence-knot, and player-pose holder anchors, and emits the vanilla two crossed 24-segment ribbons with quadratic sag and alternating colors. Mob roots and anchors share previous/current vanilla body-control interpolation; ribbon vertices independently interpolate endpoint block/sky light through the renderer lightmap. Dummy-GPU tests cover mesh/light replacement and retirement. Exact player-holder body-yaw dynamics, non-default shadow sampler-metadata overrides, configuration, and visual parity remain partial. | `EntityBodyRotation`, `EntityRenderInfo`, `EntityRenderEffects`, `EntityShadowProjector`, `EntityShadowFeature`, `EntityLeashProjector`, `EntityLeashFeature`, `LightColorMeshBuilder`, `LightColorShader`, `EntityRenderFeatures.SHADOW_TEXTURE`, `ShaderManager.entityShadowTextureShader`, `ShaderManager.entityLeashShader`, `SkeletalFeature`, `World.blockRevision`, `FabricBlockMutationEvents`, focused tests, and the [native adapter evidence](../evidence/2026-07-24-content-fidelity-native-adapters.md). |
| Verified | An active adapted Fabric pack publishes one immutable, pack-scoped mod-ID snapshot for ETF `modLoaded` predicates and removes exactly that snapshot on scope closure. Blocked/inactive candidates are excluded, so render predicates cannot mistake discovered metadata for active compatibility. | `EntityTextureRuntimeEnvironment`, `FabricPackLoader`, `FabricRegistrationScope`, and `FabricPackPreflightTest`. |
| Verified | Gecko dependent-mod adaptation has an owner-scoped, target-isolated route boundary for entities, block entities, items, and armor. Routes refer to stable content identities and retain no generation themselves; each renderer instance acquires the baked model's lease. Closure removes only the exact target route. This is a Minosoft source API, not GeckoLib/Mojang binary linkage. | `GeckoLibModelRouteRegistry`, its four target facades, `SkeletalLoader.contentModel`, focused route and loader tests, [native adapter evidence](../evidence/2026-07-24-content-fidelity-native-adapters.md), and [content-system documentation](../../Assets.md). |
| Verified | Gecko entity routes now have an independent owner-scoped source-texture boundary. Each definition declares a bounded candidate set plus fallback before bake, receives only immutable entity identity/name/baby/aggressive and bounded raw tracked-data reads, and may select only its declared resources. Registration tokens prevent a replacement generation from driving an old baked model. Naturalist supplies all 25 identities; a live remote rattlesnake resolved `geometry.snake` and `rattlesnake.png` through rejected and accepted content transactions. This is a Minosoft source API, not GeckoLib/Mojang binary linkage. | `GeckoLibEntityTextureRegistry`, `SkeletalLoader.entityTexture`, `EntityData.raw`, `NaturalistCompatibilityAdapter`, focused registry/loader tests, and [Naturalist registry-sync evidence](../evidence/2026-07-26-naturalist-registry-sync.md). |
| Verified | Gecko dependent-mod adapters can own handler-defined sound/particle aliases independently from controller JSON. One bounded resolver per content identity returns map, ignore, or pass-through; retained entity/item/armor/block-entity consumers bind the exact quiescent owner generation and fail closed after replacement. Naturalist uses this boundary to reproduce the pinned snake sound handler rather than treating `idle` or `rattle` as resource locations. This is a source API and does not imply GeckoLib/Mojang binary linkage. | `GeckoLibRuntimeEffectRegistry`, `GeckoLibEventPlayback`, `NaturalistCompatibilityAdapter`, focused unit/integration tests, [content-system documentation](../../Assets.md), and [Naturalist registry-sync evidence](../evidence/2026-07-26-naturalist-registry-sync.md). |
| Verified | Blockbench/Bedrock Molang `math.*` trigonometry is degree-based without changing EMF's bare radian functions. Gecko controller play/stop/queue transitions preserve the last evaluated pose, so an outgoing expression clip is not reevaluated without `query.anim_time`. Runtime and inspection expression contexts expose both `query.anim_time`/`q.anim_time` and `query.is_moving`/`q.is_moving`, while preview supplies bounded defaults. The live Naturalist snake now animates without the former `math.cos` or transition-context crash, and the short-alias transition regression is focused-tested. This covers the source constructs observed in the pinned Naturalist animation set; it is not a full Molang language claim. | `SkeletalExpression`, `SkeletalAnimationController`, `GeckoLibAnimationState`, `GeckoLibControllerSet`, `SkeletalPreviewPlayer`, focused expression/controller/preview tests, and [Naturalist registry-sync evidence](../evidence/2026-07-26-naturalist-registry-sync.md). |
| Verified | Adapted Gecko entity controllers can declare bounded numeric/boolean protocol tracked-data inputs plus immutable bounded random, exact-entity-type, and nearby-player host-state inputs. The renderer reads only declared indices/queries, defaults missing or non-finite values, and rejects conflicting names. The pinned Naturalist snake primary controller matches stopped-default, move, climb, and sleep using exact 1.20.4 indices 17 and 19; independent tongue and rattle controllers reproduce its exact random/age play-once and rattlesnake/nearby-player loop predicates. Base entities also retain a bounded sequence journal of protocol animation events; owner-scoped host-event mappings deliver only fresh events to declared same-controller triggers. Naturalist maps main/off-arm swing to its separate exact 0.25-second attack clip, and owner closure suppresses retained triggers. Checked live controller timing remains gated. | `EntityAnimationJournal`, `GeckoLibTrackedDataInput`, `GeckoLibHostStateInput`, `GeckoLibEntityHostStateResolver`, `GeckoLibHostEvents`, `GeckoLibControllerSet`, `SkeletalFeature`, `NaturalistCompatibilityAdapter`, focused API/adapter and entity-integration tests, and [Naturalist registry-sync evidence](../evidence/2026-07-26-naturalist-registry-sync.md). |
| Verified | Gecko generic object adaptation mirrors the pinned `GeoAnimatable` manager boundary without Mojang types: exact snapshot content creates a quiescent controller manager with typed data tickets, trigger forwarding, first-tick/update time, compatible snapshots, shared instanced ownership, and a bounded singleton per-ID LRU. Closing a registration suppresses callbacks; eviction and cache closure clear managers deterministically. This remains a Minosoft source API, not GeckoLib binary linkage. | `ContentFidelitySnapshot.geckoAnimatableManager`, `GeckoLibAnimatableManager`, `GeckoLibInstancedAnimatableInstanceCache`, `GeckoLibSingletonAnimatableInstanceCache`, focused API/loader tests, and `ContentFidelityMultiVersionTest`. |
| Observed | RealisticCraft is an upstream Fabric modpack rather than a mod and has no 1.20.4 release; official Mekanism 1.20.4 targets NeoForge rather than Fabric. | `modpacks/catalog.tsv` and upstream project/version metadata checked on 2026-07-21. |
| Verified | A source-native canary compiles separately, is published as an immutable content-addressed JAR, loads through Minosoft's existing `pre` phase, and reports its new marker after a supervised recompile. | `dev/canary-mod/`, `canaryModJar`, and [2026-07-21 canary reload evidence](../evidence/2026-07-21-canary-reload.md). |
| Verified | Adapted Fabric generations register typed namespaced `summary` operations through cleanup handles; reload removes the old endpoint/provider surface and re-registers it for the replacement generation. Bounded metric/AOI provider types remain target work. | `ModDebugProvider`, `FabricDiagnosticDebugProvider`, `FabricRegistrationScope`, and [debug control-plane evidence](../evidence/2026-07-22-debug-control-plane.md). |

| Verified | Complementary Unbound r5.8.1 passes the populated diverse-world Apple OpenGL 4.1 gate twice across fresh client generations plus a five-minute soak. The adapter retains the exact managed fingerprint/options and empty fallback/rejection maps. Generic host fixes provide player-relative fullscreen matrices and program-scoped mipmap minification; the acceptance-only pass cutoff remains generation-scoped and resets with its Fabric owner. | `IrisCompatibilityAdapter`, `IrisFrameState`, `IrisOpenGlRenderTargets`, `IrisPassCutoff`, exact-pack/focused/real-GL tests, checked Iris scenarios, and [root-cause completion](../evidence/2026-08-03-recent-terrain-visual-root-cause.json). |
| Verified | The separate DH foreground ownership failure is closed downstream of adapter activation and hydration. Three-state page coverage drives partial refinement, settled full masking, and conservative missing-child fallback; fixed-camera selection includes near-coverage revision. The adapter's same-pose scenario proves the foreground fix while requiring positive distant rendering, masked pages, zero missing pages, and zero terrain failures, then restores the null presentation override and configured enabled state. | `DistantHorizonsDebugProvider`, `TerrainCoverageMasking`, `DistantPageSelector`, `DistantHierarchicalTerrainRuntime`, `terrain-dh-near-mask-diverse-medium`, and [root-cause completion](../evidence/2026-08-03-recent-terrain-visual-root-cause.json). |
| Verified | Mods of every loader declare their keys with `ModKeys` (mod, title, default). Settings show them with the mod, next to its simple options from `ModOptions`; screens and hints ask `ModKeys` for the key the player chose. Keys inside the JAR of a Fabric mod are not read. | `ModKeys`, `ModOptions`, `ModSettings`, `SchemaSettings`, `SettingsTest`, `KeyCombinationTest`. |

## Loader invariants

- Every side effect created by a mod generation has one owner and a deterministic
  cleanup handle: events, observers, commands, channels, ticks, tasks, threads,
  assets, files, UI, renderers, and GPU resources.
- A reload creates a new classloader generation. Never redefine mod classes in
  place or reuse a classloader after structural changes.
- Host API packages load parent-first; mod implementation/dependency packages are
  isolated according to an explicit policy. Split-package and host-class shadowing
  failures are rejected during preflight.
- Activation is transactional. Build/resolve/construct the candidate first; if it
  fails, keep the previous generation active. Once swap begins, quiesce old
  callbacks, activate the candidate, dispose old resources on their owning
  threads, and release the old classloader.
- No old-generation callback may run after quiescence. No host/global collection
  may retain an old-generation object after disposal.
- Production reload is opt-in. Development reload may trade continuity for speed,
  but never hide a leak or half-activated generation.

## Target loader shape

Keep these concepts behind interfaces; names are descriptive, not mandated:

| Concept | Responsibility |
| --- | --- |
| `ModDescriptor` | Normalized identity, version, environment, dependencies, entrypoints, resources, compatibility flags |
| `ModCandidate` / resolver | Discovery plus deterministic dependency/conflict resolution before code loading |
| `ModGeneration` | One immutable artifact set, classloader, entrypoint instances, state, and ownership scope |
| `ModContext` | Stable host services exposed to the generation; no raw service locator |
| `RegistrationScope` | Collects idempotent cleanup handles and closes them in reverse order/on owning threads |
| `ModEntrypoint` | `prepare`, `activate`, `deactivate`, and `dispose`; activation may return state explicitly supported for migration |
| `ReloadCoordinator` | Watches staging artifacts, debounces/hashes, finds a safe point, swaps atomically, and diagnoses failure |

Lifecycle:

```text
discover -> resolve -> prepare -> activate
                              old active
watch -> stage -> resolve -> prepare candidate -> quiesce -> swap -> dispose old
                                      failure --------^ keep old active
```

Load only complete, immutable staged artifacts. A build writes elsewhere and
publishes by atomic rename (or equivalent), so the watcher never opens a partial
JAR/directory. Resource/GPU cleanup is queued to the render thread; simulation
callbacks swap at a tick safe point.

## Fabric adaptation strategy

Fabric Loader is Apache-2.0 and largely version-independent, making its metadata
and resolution design valuable. Fabric normally has to launch/transform a
compiled Minecraft client. Minosoft owns its source and can add explicit hooks,
stable service interfaces, and disposal points instead of depending on runtime
patches for its native mod API.

Adapt Fabric Loader by capability, behind Minosoft-owned interfaces:

| Adapt/reuse candidate | Minosoft treatment |
| --- | --- |
| Metadata parsing and schema | Normalize into `ModDescriptor`; preserve unknown/unsupported fields for diagnostics |
| Semantic versions and dependency resolution | Reuse as a library or port with upstream conformance fixtures |
| Candidate discovery and nested JAR handling | Adapt to immutable staged artifacts and generation ownership |
| Environment and entrypoint keys | Map into Minosoft host capabilities and lifecycle entrypoints |
| Language adapters | Permit only adapters whose instances/resources belong to a generation scope |
| Knot launcher, target-classpath mutation, runtime remapping | Do not use for native Minosoft loading |
| Mixins/access transformation | Replace native use cases with source-level hooks; compatibility translation is separate and restart-bound |

Fabric Loader's normal runtime freezes after loading and adds mod paths to one
target classpath. That global lifecycle must not become Minosoft's reload
coordinator. If upstream code is forked, keep it in a visibly isolated adapter
module/package with its Apache notices and conformance tests so the divergence is
understandable and can be rebased.

### Client source event bridge

`FabricClientEvents` is the first general-purpose Fabric-shaped source API. It
does not load Fabric callback binaries or expose Mojang classes. Compatibility
adapters register ordered callbacks per owner and phase through their
`FabricRegistrationScope`; the host invokes those callbacks at explicit source
boundaries:

| Phase | Host boundary |
| --- | --- |
| `CLIENT_STARTED` / `CLIENT_STOPPING` | Immediately around the active render loop |
| `BEFORE_WORLD_RENDER` / `AFTER_WORLD_RENDER` | Around the world renderer pipeline. The before phase runs before a shader-pipeline generation is acquired for the frame, so transactional reload consumers can publish a complete replacement; the after phase runs at world completion while that frame's generation remains pinned |
| `BEFORE_HUD_RENDER` / `AFTER_HUD_RENDER` | Around the HUD draw, before screens and popovers |
| `START` / `END` tick | Around one ordered play-session tick cycle on its worker thread |
| `PREPARE` / `APPLY` / `COMPLETE` / `FAILED` reload | Session assets on the loading worker; shader/texture apply on the render queue |
| key / char / mouse move / scroll | After Minosoft's normalized input routing on the render thread |
| session created / state changed / joined / disconnected | On the thread that mutates the play-session state |

All phases run synchronously on their host boundary's initiating thread in
registration order. Render phases use the render thread; tick phases use the
session tick worker; session assets use the loading worker; shader/texture
reload and normalized input use the render queue/thread. Connection callbacks
use the thread changing session state. An owner may register multiple callbacks; its
diagnostic hook remains installed until its last registration closes. A
throwing callback is logged and timed but cannot abort the host boundary or
prevent later callbacks. Closing an owner registration prevents later
invocation. Preserve these ordering, thread-affinity, isolation, and ownership
semantics when adding payload or world-change phases.
Render phases and tick phases intentionally have different thread affinity.
Adapters must not perform OpenGL work from a tick callback; use a render-phase
callback or enqueue onto the render context instead.

World, chunk, block, entity, payload, command, interaction, and media callbacks
run on the thread that owns the corresponding native operation. Chunk/world
locks are released before lifecycle callbacks. Screens and HUD add/remove work
always cross the render queue. Payload callbacks receive an immutable view and
must request a copy before decoding mutable bytes. The client payload source API
is capped at one MiB; its bound does not retroactively change legacy vanilla
channel handlers.

Hook families that lack a symmetric owner/removal or candidate-swap boundary
remain in the [Fabric hook backlog](../backlog/fabric-hooks.md). Do not advertise
those families as mapped until their listed acceptance gate passes.

## Fabric bridge: compatibility levels

| Level | Meaning | Initial position |
| --- | --- | --- |
| Metadata | Read `fabric.mod.json`: ID/version, environment, entrypoint keys, dependency/conflict/provides predicates, and recursive nested-JAR providers | **Verified parser and pinned-pack resolution subset** |
| Source API | A native Minosoft mod can register a pinned-version compatibility adapter and owned host hooks before pack preflight | **Verified adapter subset; stable external API remains** |
| Binary API | Classes compiled against selected Fabric API interfaces link unchanged | Later, per explicitly implemented API module |
| Behavior | Semantics match Fabric/Minecraft closely enough for the mod to behave correctly | Must be proven feature by feature |

First bridge slice:

1. Normalize `fabric.mod.json` into `ModDescriptor`; retain Minosoft's manifest
   through a separate adapter. Start with upstream metadata fixtures.
2. Support `main` and `client`-shaped entrypoint keys through Minosoft-owned
   interfaces/context. A Fabric class name in metadata alone does not create
   binary compatibility with `ModInitializer`.
3. Reuse or adapt Fabric version/dependency semantics behind the resolver API.
   Prefer direct dependency on stable public pieces; otherwise isolate a small
   maintained fork and retain required Apache notices.
4. Map `assets/<namespace>/...` into the mod generation's assets manager.
5. Reject unsupported features with structured diagnostics.

Initially unsupported/restart-required:

- Mixins, access wideners/class tweakers, or arbitrary host-class transformation.
  They alter already loaded host classes and are not a clean unload boundary.
- General Fabric API or Minecraft binary compatibility. Minosoft reimplements the
  client and does not expose Mojang/Fabric runtime classes.
- `server` entrypoints until Minosoft defines an actual server host; the current
  local connection is not a Fabric dedicated server.
- Native libraries, unmanaged threads, and unscoped global mutation.

## Trajectory

Rendering compatibility follows the
[render-substrate target architecture](../backlog/render-substrate.md).
`ADAPTED` continues to mean that an exact artifact reached an owned native
boundary; it does not mean the mod owns the behavior expected by its render
contract.

Advance the render-mod ladder in this order:

1. Keep the completed canonical graph, typed program/target generations, and
   built-in providers green across base, headless, and multi-version profiles.
2. Treat SM0–SM6 as reported support work absorbed into the production substrate
   and dated checkpoint. Do not retain synthetic duplicate graph or matrix APIs.
3. Move scheduling, meshing, upload, visibility/batching, and graph-view
   submission behind the exclusive optimized terrain backend.
4. Expand the official-example legacy transform across the remaining exact
   scene ABIs, then add shadow/composite-rich independent packs without
   weakening active compute/custom-image rejection.
5. Use the completed texture candidate swaps and pinned terrain layout
   declarations with the typed driver-side accounting to accept steady-state
   reload/unload baselines. Prove physical layout-buffer retirement in the
   independently owned terrain backend, then prove the producer-rich visual
   matrix, combined ownership, and percentile performance gates.

Keep Mojang/Fabric type translation at exact compatibility modules. Do not grow
a general Mojang renderer facade in the substrate, run the built-in and
optimized terrain paths concurrently, or generalize shader-pack support from
the bounded project reference pack. The completion function in the target
architecture is the gate for closing this trajectory.

## Compatibility ladder workspace

`modpacks/<pack>/` is the tracked testing space. It contains Packwiz manifests,
an aggregate `fabric.mod.json`, and `ladder.tsv`; it never contains downloaded
mod JARs. `util/play/Play.java` resolves those immutable inputs into an out-of-source
content store:

```text
artifact store
├── artifacts/<hash-format>/<hash>/<file>  # shared, verified bytes
├── packs/<pack>/<manifest-fingerprint>/   # immutable mods + resource-pack view
├── shared/assets/                         # reusable client assets
└── trajectories/<name>/<pack>/            # mutable home/profile state
```

`resourcepacks/*.pw.toml` entries follow the same URL/hash/index contract as
mods but are never inspected as Fabric JARs or placed on a classpath. The parent
atomically writes their immutable staged paths into the selected trajectory's
resources profile immediately before client launch. Later filenames have higher
managed asset priority; existing manual profile packs remain higher still.

Use the ladder as evidence, not a wish list: advance a rung only when its stated
acceptance evidence exists. The pinned Sodium version now activates in
`ADAPTED` mode: its Mojang-targeted bytecode is deliberately not linked.
`SodiumCompatibilityAdapter` validates the known metadata surface and installs
an owned, graph-exclusive terrain provider. Its current implementation delegates
the Minosoft terrain core, so this is source-API adaptation, not a claim of
Fabric/Minecraft binary or full Sodium behavioral compatibility.

The separate `fabric-stack` pack keeps that one-mod baseline intact and adds
Fabric API plus seven different compatibility surfaces. Entity Culling maps to
Minosoft's existing frustum/CPU-occlusion decision; ImmediatelyFast maps to the
retained renderer's bounded queue-flush boundary. Inventory Management maps its
first workflow to an owned container-screen extension and delegates
sort/transfer/stack mutations to the exact pinned upstream mod on the
launcher-owned Fabric server. Iris selects an owned transactional shader
generation and executes the project's bounded terrain/shadow/final reference
pack. The official Iris example independently executes transformed
terrain/cloud/sky/final roots, while its other scene ABIs still fall back and
broader shader-pack compatibility remains gated. For M4, Minosoft owns RecipeBrowser,
IngredientOverlay and the crafting transfer fallback. ContainerScreen hosts
one overlay when recipes exist and there is space. InventoryScreen embeds it
in a creative tab. ItemElement offers R/U over occupied slots with an empty
cursor after registered inventory actions have had first refusal. The Fabric
JEI adapter exposes its screen and settings through the same browser.
ProfileOptionStore preserves existing bookmarks and settings.
Exact item IDs distinguish recipe
outputs from uses, including alternate ingredients. The recipe view preserves
empty cells and the server’s row width. Left click or R follows ingredients
to their recipes. Right click or U shows uses with the matching alternative
in each applicable slot. Backspace restores filters, selection and scroll.
Page Up and Page Down move through long lists. On 1.20.4 the owned
CraftingGridTransfer sends CraftingRecipeC2SP for recipes that fit the active
player grid or table. The server decides whether ingredients can be placed.
Inventory Management owns storage controls independently of JEI. Check
JeiLayoutTest and FastMoveContainerActionTest alongside server readback.
See [M4 browser and callback validation](../evidence/2027-01-02-jei-validation.md) for measured scope and limitations.

For M4, RecipePages is the shared presentation API for registered recipes.
Register a namespaced provider with scope.own(RecipePages.register(...)).
Return an empty list to defer, or one page per direction with a category ID,
row width, ordered ingredients, outputs and optional description. Each menu
takes a provider snapshot. Closing a registration retires its callback even
for old snapshots. Existing pages remain readable until the menu closes.
ProcessingPages adapts ProcessingRecipe and ProcessRequirementsRecipe
when no provider handles them. R and U index every displayed item output
and item alternative. RecipeResource keys include registry, ID and tag
status. RecipeSymbol draws fluid, gas and material symbols. Scoped
RecipeResourceColors providers can supply tints. R and U traverse exact
resource references and middle click cycles alternatives. Quantities retain
source units when supplied. Unresolved tags match only the same tag.
MekanismRecipesIntegrationTest checks the reference packet against resource
inputs and outputs. This verifies data independently of visual acceptance.
RecipePagesTest covers dispatch, retirement, direction and byproducts.
Transfer handlers still receive the original recipe and enforce their own
authority. For a trusted plugin already instantiated by its owner,
`scope.own(JeiPlugins.registerModInfo(ownerId, plugin))` runs only the
standard JEI mod information phase. The caller supplies the owner ID.
The callback can add aliases through either IModInfoRegistration overload.
A new inventory or browser indexes aliases against original mod namespaces.
The plugin class loader must share Minosoft’s registration interfaces.
Minosoft supplies the portable IModPlugin subset and JeiPlugin annotation.
Native callers can use RecipeAliases.registerModInfo
without JEI. Registration does not scan jars or bypass pack preflight.
JeiPluginContractIntegrationTest compiles an example against the pinned
JEI Fabric 17.3.1.5 jar (MINOSOFT_JEI_REFERENCE) and the 1.20.4 Loom
intermediary jar (MINOSOFT_INTERMEDIARY_REFERENCE). Minecraft is excluded
from the fixture runtime.

For M4, a trusted integration may also call
`scope.own(JeiPlugins.registerRecipes(ownerId, plugin, adapter))` for
a session. The plugin uses the string RecipeType.create factory and
IRecipeRegistration.addRecipes. Its loader must share both host types.
The adapter maps each supported record to a Binding with the exact
registered ID, live recipe object and one native RecipePage for that type.
Return null to skip unknown records. Close the registration on session
teardown and register again after replacing recipes. Resolution runs once
during registration. Browser lookups check both ID and object identity.
The bridge grants no transfer rights and creates no server recipes.

The contract test compiles the example against JEI Fabric 17.3.1.5 and
checks atomic failure on duplicate IDs, wrong record types, oversized
lists, a thrown exception and an unsupported helper call. It checks
unload, stale recipe replacement and delayed use of the registration.
Plugins are trusted in-process code. No pack is automatically opted in.

For M4 loaded mods, prefer one scoped call after resolving the session's
recipe registry. A Minosoft ModMain has a protected modRegistrations scope.
Approved Fabric and NeoForge integrations can use their activation scope.

```kotlin
val handle = modRegistrations.registerJei(ownerId, plugin, adapter)
```

The host runs mod info, category and recipe callbacks synchronously.
Only a successful group becomes visible. Close the handle when the session
or recipe registry changes. Mod unload retires any remaining registrations
before class unloading, including when the mod's own cleanup throws.
This is explicit use by trusted code. A marker does not authorize execution.
Content Forge's paired Fabric adapters register search aliases such as
`@machinery` with the module scope, without executing any server jar code.
JeiPluginContractIntegrationTest loads an example archive with the actual
Minosoft class loader and separately verifies the original IModPlugin path.

For M4 categories, use `scope.own(JeiPlugins.registerLayouts(ownerId, plugin, adapter))`
instead of calling registerRecipes separately. This invokes registerCategories
and registerRecipes in order. Implement JeiLayouts.Adapter.resolve against
the live recipe registry and stack against the native item registry. The
adapter receives a null ingredient type for addIngredientsUnsafe and
addItemStacks. Implement JeiLayouts.ResourceAdapter to map fluids and
chemicals to ResourceQuantity before item resolution. A null resource
falls through to stack. A null stack then skips the page. setFluidRenderer validates tank dimensions.
PlatformAdapter resolves mapped item and fluid snapshots against session
items and the owner's chosen fluid unit. Only matching category keys and
record classes reach isHandled and setRecipe with empty focus.

## M4 JEI drawing and hover callbacks

ArchiveSource scans loaded class metadata for modern and legacy JEI
markers without class initialization. MinosoftMod.jei.plugins lists entries.
Call mod.jei.register(modRegistrations, owner, adapter) from a trusted
integration when the recipe registry is ready. Discovery selects Fabric
intermediary, Mojang or JEI 4 descriptors for classes referencing JEI.
Explicit per-entry mappings override inference. Unsupported lifecycle calls
abort the group. No server jar is discovered or activated through this path.
Never load a Minecraft installation into the host to satisfy a missing call.

RecipePage.presentation owns quiescent callbacks through the recipe
registration. Provider retirement clears them even for a card left open.
The browser replays bounded graphics commands against prepared textures.
Missing resources defer to native symbols. Visible cards tick for animation.
Hover passes the displayed choice to the renderer and slot callbacks.
Shift selects advanced details. Layout and transfer authority stay native.

Run JeiPluginContractIntegrationTest with MINOSOFT_JEI_REFERENCE and
MINOSOFT_INTERMEDIARY_REFERENCE. Include Brigadier 1.2.9 on the javac
classpath using MINOSOFT_JEI_BRIGADIER for Minecraft text components.
Set MINOSOFT_MEKANISM_REFERENCE to
Mekanism 1.20.4 10.5.20.41 and MINOSOFT_JEI_GUAVA to Guava 32.1.2-jre
for the isolated ChemicalStackRenderer exercise. MEKANISM_CHEMICAL_105
maps only that class and its TooltipMode and supplies host chemical data
and drawing utilities. NeoForgePackLoader also activates the pinned
MekanismJEI ingredient phase against the catalog. MekanismIngredients
retains the original registration methods and their two lambdas and
substitutes snapshot registries and helper types for game boot. All other
upstream phases remain outside the projected class. Machine recipes use
the existing packet decoders. Unloading withdraws chemical rendering and
tooltips with the pack. No arbitrary NeoForge initializer is called.

Set MINOSOFT_JEI4_REFERENCE to JEI 4.16.1.302 to exercise the legacy API.
Set MINOSOFT_JEI4_AUTOREGLIB to AutoRegLib-1.3-32.jar to run its original JEI plugin against session-supplied LegacyApi.MultiRecipe groups.
Set MINOSOFT_JEI_LIBRARIES to a trusted 1.20.4 library tree to check the
isolated runtime import against the original 17.x interfaces. The test
supplies proxy lookup results. A production caller needs a real runtime.
Use MINOSOFT_JEI_GPU=1 plus MINOSOFT_REFERENCE_CATALOG and the pinned
Mekanism reference to run JeiGpuIntegrationTest. It creates an isolated
OpenGL context and checks the native mesh against a texture frame. It
does not measure a gameplay frame or qualify full plugin compatibility.

JeiRecipeLayoutTest covers native browsing without an external jar.
JeiPluginContractIntegrationTest also compiles a category against the pinned
jar and verifies sparse and shapeless layouts, type mapping, catalysts,
rollback and unload. Neither fixture qualifies a production mod.
Arbitrary entrypoint loading, unrestricted Minecraft rendering,
resource tag expansion and machine-specific transfers
remain open. GeckoLib supplies the exact 1.20.4 content
contract used by Naturalist's adapter. The ported Naturalist `5.0.0-pre.4`
artifact targets 1.20.4 and is hash-pinned through the portable cache. The
managed Fabric server executes its registry, AI, and spawning behavior beside
GeckoLib; the Minosoft client does not execute that Mojang-targeted bytecode.
Instead, its exact adapter filters unsupported geometry, routes 32 animal entity
identifiers across 25 content identities, including the static detached lizard
tail, and selects deterministic idle/movement clips. It also owns all 33 pinned
entity factory definitions. The Fabric API adapter now participates in the
standard Registry Sync v0 configuration handshake and transactionally installs
server-assigned entity wire IDs into the receiving session. Naturalist-specific
tracked-data semantics, state-specific skins, and checked live remote rendering
remain partial. Mojang client bytecode, mixins, access wideners, and
Fabric/Mod Menu entrypoints are not executed.
Other synchronized registry kinds and general binary mod discovery remain
backlog work. The adapted artifacts' upstream bytecode, mixins, access wideners,
nested libraries, and Fabric API modules are inspected but not executed.
The Packwiz hash pins artifact bytes, while the adapter validates the expected
metadata surface. An upstream artifact change therefore needs a manifest update
and adapter review.

```sh
./play.sh modpack list
./play.sh modpack prepare sodium --trajectory sodium-main
./play.sh modpack inspect sodium --trajectory sodium-main
./play.sh dev --modpack sodium --trajectory sodium-main
./play.sh modpack inspect fabric-stack --trajectory compatibility-main
./play.sh dev --modpack fabric-stack --trajectory compatibility-main
./play.sh modpack inspect tech-reborn --trajectory industrial-main
./play.sh dev --modpack tech-reborn --trajectory industrial-main
./play.sh modpack prepare content-fidelity --trajectory content-fidelity-main
./play.sh modpack inspect content-fidelity --trajectory content-fidelity-main
```

The final command keeps the Java utility as Minosoft's parent and cleanly restarts
the client after successful candidate builds. For this pinned artifact it
activates the compatibility adapter and emits machine-searchable pack, hook
installation, hook invocation, and hook unload evidence. Add future mods as
immutable Packwiz entries and separate ladder rungs so failures stay attributable
while the pack grows. Unknown versions or surfaces remain blocked by default.

Generalization boundary: the registry, ownership scope, diagnostics, and hook
lifecycle are reusable. Semantic behavior is not inferred from a mod ID or mixin
name; every advertised capability still needs an explicit host contract and a
behavioral acceptance test. `ADAPTED` must never be reported as Fabric binary or
full upstream behavior compatibility.

`modpacks/catalog.tsv` records requested candidates that cannot enter the active
Minecraft/loader baseline. Do not create fake Packwiz mod entries for a whole
upstream modpack, a different Minecraft version, or a non-Fabric artifact. Give
those candidates a separate trajectory and keep the incompatibility explicit.

The `tech-reborn` ladder remains separate from `fabric-stack`. In addition to
artifact/dependency/capability activation, the exact artifact now supplies a
fingerprinted 310-block, 629-item, 3,814-state registry surface and 15 ore
features to the source-native local authority. This proves registration,
property/palette mapping, deterministic local generation, and standard asset
ingestion. It does not mean full Tech Reborn gameplay is loaded: external-server
agreement, custom model loaders, recipes, machines, persistence, drops, energy
networks, menus, and payload semantics remain separate gates.

The `content-fidelity` ladder is also separate. It pins exact Fabric API,
Entity Texture Features, Entity Model Features, and GeckoLib 1.20.4 artifacts.
All four artifacts now select exact source-native adapters while their upstream
Minecraft bytecode remains inactive. ETF rules/material state, EMF CEM
geometry/expressions, and GeckoLib geometry/animation data cross headless
parsers and generation-owned registries. A bounded Gecko evaluator/controller
can apply matched clips to retained bones; the source-native facade also
provides predicate decisions, concurrent replace/add layers, transitions,
owner-scoped custom easing/loop registration, bounded raw animation stage
queues with stable finished identity and explicit reset, and generation-owned
animatable caches. Stable content identities now route adapted entity types to
owner-scoped controller factories. Generation-baked opaque, translucent, and
additive texture passes evaluate entity-state predicates without retaining a
closed registration or claiming GeckoLib/Mojang binary linkage.
The Gecko reference-client [acceptance guide](../../../acceptance/geckolib-reference-client/README.md)
includes a four-direction live entity-facing capture and review command. Its
bounded non-living fixture and diagnostic color gate do not establish living
entity or custom-renderer compatibility.
Version/entity aliases now affect CEM geometry, transforms, and
expressions. Per-instance CEM evaluation reads live aliased pivot, rotation,
scale, visibility, and box-hidden state, applies ordered absolute writes,
rejects missing targets, and keeps subtree visibility distinct from local-box
hiding. Its centralized live EMF context now owns partial-tick clocks, frame
counters, degree/radian and body-relative rotations, persistent vanilla limb
interpolation, movement projection, dimensions, positions, health and
hurt/death animation timers,
equipment/use, attachment, locomotion, tame/aggressive/anger, bounded
fluid/ground probes, exposed-rain wetness using the pinned altitude/frozen-biome
temperature samplers, hover targeting, and the selected
ETF rule index. A caller-owned context carries first-person, held, item-frame,
GUI, head, and shoulder flags, and stopped colliding arrows expose in-ground
state. Every catalogued input now has an explicit source except the intentional
IEEE `nan` constant; invoking CEM from those non-world render paths,
and entity-specific special cases remain explicit gates. ETF
contexts include bounded entity/client-player/vehicle NBT, biome tags,
pack-scoped active-mod IDs, equipment and item inputs, general mob variants,
genes, inventory/jump/movement attributes, and predicate-gated vertical block
identifiers in addition to team, profession, color, tame, and movement inputs.
Animated Java prerequisites now include last-match
item predicates, arbitrary cuboid item geometry, display rendering, separate
resource/data-pack mounting, a generation-leased local function runtime,
scoreboard/storage/SNBT state, storage/entity macros, bounded
execute/selectors, display/interaction passenger trees, entity
mutation/lifecycle commands, packet-driven reward callbacks, and atomic
failed-load rollback. Item/block/text rendering now shares mapped-1.20.4
view-range and visibility-box semantics plus retained transformation, shadow,
text-style, and teleport-pose interpolation. A reduced fixture pinned to
exporter 1.10.2 proves load,
summon, tween-guarded tick mutation, and removal. Returns reached through
`execute` terminate the owning function without escaping a called function's
boundary; fingerprinted upstream compiler templates drive that regression,
callback, and exact signed UUID conversion tests.
A feet/eyes command anchor and coordinate/entity `execute facing` semantics now
survive nested function context and are covered against real 1.20.4 entities.
A durable headless fixture also verifies one CEM/ETF/Gecko content set across
1.19.4 and 1.20.4, including version-specific aliases, animation evaluation,
and variant/emissive material discovery.
The separate managed EMF/ETF living fixture selects rule 1 from zombie health
NBT, exposes it to the CEM expression as pinned EMF variable `rule_index`,
composes one targeted replacement with the native rig, and passes checked
zero-tolerance real-GL references before/after rejected upload/publication and
accepted recovery transactions. Immediate post-summon tint changes are the
native light interpolator settling; the stable scene has one composed skeletal
draw and pixel-identical adjacent captures.
The render-thread `/reload content` path reparses that registered content,
CPU-bakes and uploads the candidate models and material meshes, acquires the
candidate generation leases during commit, atomically replaces skeletal
model/entity routing, and flags existing source-native entity renderers for
instance recreation. Old retained instances keep their GPU buffers and ETF
catalog/cache alive until release. A candidate that needs a texture absent from
the already-uploaded static array fails before publication and leaves the old
generation active.
This advances artifact adaptation and selected runtime behavior, not full
compatibility: complete broader ETF non-skeletal/block-entity feature textures,
complete EMF catalogs/attachments and the remaining live input semantics, diagnostic parity,
Gecko binary APIs, GUI item
views, exact armor fitting, real dependent-mod fixtures, additional Animated
Java blueprints that expose new command or asset surfaces, remote-server
acceptance, cross-driver references, independent ETF variant/emissive/blink
references, broader EMF entity/attachment references, and Gecko visual fixtures
remain explicit gates.
OptiFine is not staged because it is a non-Fabric transformation runtime and
conflicts with EMF/ETF; it remains a CEM format reference. Animated Java is a
Blockbench export workflow rather than a runtime JAR. Glowing/team outline
semantics, scoped geometry, exact managed fixture mounting, deterministic
default-pose rendering, checked platform-qualified default/walk references,
post-reload walk pixels, and the positive real-GL summon/remove cleanup loop
now pass. Uploaded-candidate and published-candidate rejection also preserve
exact pixels, mounted functions, and generation identity with zero typed live
GPU delta before accepted recovery. Its remaining gates are another driver,
expansion with additional blueprints where they expose new command or asset
surfaces, glowing/team reference pixels, and remote-server behavior. Headless repeated runtime
reload/rollback and CPU-generation cleanup now pass. The exact authoring-side
reproduction and artifact hashes are in
the [Blockbench export evidence](../evidence/2026-07-24-animated-java-blockbench-export.md). The
[display semantics evidence](../evidence/2026-07-24-animated-java-display-semantics.md)
records the implemented renderer-state boundary. The
[content-system contract](../../Assets.md) and tracked ladder define the
acceptance sequence.

## Source-native extension policy

When a mod needs a hook that Fabric would normally obtain with a mixin, first
decide whether it is a generally useful, lifecycle-safe Minosoft hook. If so, add
it to source with:

1. a stable event/service contract owned by the kernel or client API;
2. a registration handle tied to `RegistrationScope`;
3. an explicit execution thread and ordering policy;
4. an exception/isolation policy;
5. a test proving registration, invocation, removal, and generation collection.

Do not mirror every Minecraft internal injection point. Stable domain operations
and events are more understandable and survive Minosoft refactors. A Fabric
compatibility adapter may translate a supported Fabric API event onto one of
these hooks, with behavioral tests documenting the match.

## Developer loop

1. A separate mod project runs its fast compile/test task continuously.
2. Successful output is staged atomically into the watched development directory.
3. The coordinator hashes and preflights metadata/dependencies without disturbing
   the active generation.
4. It prepares the candidate classloader/context, requests a simulation/render
   safe point, and swaps.
5. Diagnostics report generation ID, timings, retained old-generation references,
   and whether restart is required.

Core host code can use the debugger/JBR fast path, but the clean client workflow
uses whole client-generation replacement. Mod-only edits replace affected child
generations as the target architecture. The current canary lane narrows the
compile to the mod but still replaces the whole client process; it is the
acceptance fixture for introducing the disposable mod-generation boundary. This
permits structural edits while keeping loader/API types stable and makes every
retained old-generation reference a diagnosable bug.

## Delivery gates

1. Lifecycle scope: load/unload the dummy mod repeatedly; listener/observer/task
   counts return to baseline and the old classloader is collectible.
2. Atomic reload: valid artifact swaps; invalid artifact preserves the old mod;
   dependency changes resolve deterministically.
3. Resource reload: assets and one render-thread resource swap without leaks.
4. Fabric metadata: fixture coverage for environment, entrypoints, version ranges,
   depends/recommends/suggests/breaks/conflicts/provides, and unsupported features.
5. Developer sample: a minimal external mod rebuilds and reloads during a running
   local session with measured feedback time.
6. Compatibility matrix: every advertised Fabric API surface has binary and
   behavioral tests; everything else fails explicitly.
7. Client generation: reload the client and all child mods together; reconnect
   cleanly and prove every old classloader is collectible.

## References

- [Existing Minosoft modding notes](../../Modding2.md)
- [Content and asset system](../../Assets.md)
- [Fabric Loader overview](https://docs.fabricmc.net/develop/loader/)
- [`fabric.mod.json` specification](https://docs.fabricmc.net/develop/loader/fabric-mod-json)
- [Fabric Loader source and Apache-2.0 license](https://github.com/FabricMC/fabric-loader)
- [Fabric API source](https://github.com/FabricMC/fabric-api)

The [three-module activation checkpoint](../evidence/2026-12-11-neoforge-immersive-activation.md) enables the pinned Core+Generators+IE view through the normal external loader, with separate frontend owners, per-module inventory and bounded signed-manifest main-section reads. Original IE declarations, recipes and structure templates normalize into existing contracts. Ten ordinary IE bucket materials are adapted. Native remote cube-to-capacitor transfer is verified; local IE energy, menus, wires and formation remain incomplete.

The [current user adoption checkpoint](../evidence/2026-12-11-neoforge-current-client-adoption.md) moves the existing Core+Generators trajectory onto the tested common menu/paging binary (client 13401, generation 6), preserving its 16 occupied slots and exact pose while authority 6148 and the separate Fabric island remain running. It records the immediate full-entity RCON truncation limit separately from the verified native before/after and full current inventory reference comparison. The user authority still has two modules; this is not a migration to the separately accepted mixed pack.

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

LOADOUT-7 [Security Desk checkpoint](../evidence/2026-12-11-mekanism-security-desk.md): The source adapter translates original Security Desk trackers and commands to typed common policy controls, and registers the bounded upper-part host through existing content factories. Twenty-one exact request comparisons and native owner/visitor/lock-unlock workflows pass. This extends the NeoForge lane beside existing formats; arbitrary source execution remains unsupported. Final regression: 243 integration checks; the broader deliverable remains partial.

LOADOUT-7 [chemical processor checkpoint](../evidence/2026-12-11-mekanism-chemical-processors.md): Chemical Oxidizer and Chemical Infuser join the source adapter’s ordinary typed machine/port/upgrade path. All 18 original item/gas route states, 72 side requests and both ejection subscription orders pass; native chemical and item recovery plus save/restart are qualified. The adapter still reports partial support. Final regression: 245 integration checks; the wider deliverable remains partial.

LOADOUT-7 [ore-refining checkpoint](../evidence/2026-12-11-mekanism-ore-refining.md): Chemical Dissolution Chamber, Washer and Crystallizer reuse common machine, fluid/chemical, port, upgrade and access services. Original forty route states, 234 side requests and sixteen ejection requests pass; live refining, recovery and save/restart are qualified. Other machines and broader compatibility remain partial. Final regression: 248 integration checks; the broader deliverable remains partial.

LOADOUT-7 [conversion/reaction checkpoint](../evidence/2026-12-11-mekanism-conversion-reaction.md): Rotary Condensentrator and Pressurized Reaction Chamber add original 18/19 tracker schemas through shared machine/port/upgrade/access services. Twenty-four route states, 108 side requests and ten ejection requests match source. Native conversion and variable-duration reactions conserve original energy/material costs; the inventory reports sixteen single processors. Final regression: 251 integration checks; the broader deliverable remains partial.

LOADOUT-7 [pigment-processing checkpoint](../evidence/2026-12-11-mekanism-pigment-processing.md): Original 14/17/15 trackers, 26 item/material route states, 108 side requests and ten ejection requests pass for Extractor, Mixer and Painting. Original-authority native processing conserves pigment and exactly 111,200 J. The inventory reports nineteen single processors; other behavior remains partial. Final regression: 254 integration checks; the broader deliverable remains partial.

LOADOUT-7 [food/Combiner checkpoint](../evidence/2026-12-11-mekanism-food-combiner.md): Combiner and Nutritional Liquifier add fourteen-tracker, 42-slot menus to common fundamentals. Thirteen route states, 54 side requests and six ejection requests match source. Native gravel/paste production, exact 110,000 J accounting and restart pass. The inventory reports twenty-one single processors; full compatibility remains open. Final regression: 257 integration checks; the broader deliverable remains partial.

LOADOUT-7 [generated-food recipe checkpoint](../evidence/2026-12-11-mekanism-generated-food-recipes.md): Optional food snapshots normalize forty original default-stack recipes into existing ProcessingRecipe values through shared owned recipe contributions. Snapshot transport is factored for IE and food without changing the existing IE facade. Atomic publication, alias preservation, live catalog/reconnect and retirement pass; NBT-dependent variants and wider compatibility remain open. Final regression: 260 integration checks; the broader deliverable remains partial.

LOADOUT-7 [main helper rollout](../evidence/2026-12-11-mekanism-main-helper-rollout.md): The optional default-food snapshot is now deployed to the primary matching authority and available in the normal native game. This closes the previous helper-rollout limitation; no client/gameplay mod rebuild is required. Broader adaptation remains partial. This runtime rollout reuses the unchanged implementation with 260 integration checks; the broader deliverable remains partial.

LOADOUT-7 [placed tank tint checkpoint](../evidence/2026-12-11-mekanism-world-tank-tints.md): MekanismFluidTankWorldModels normalizes source block-color handlers into common indexed RGB before rendering; no loader branch reaches the shared renderer. All five tiers/states, explicit geometry, native water and old-build tint regressions pass. Fixtures/profile/actor are restored; main generation 31 adopts while authority 22166 stays running. All 274 integration checks pass; the deliverable remains partial.

LOADOUT-7 [Electric Pump checkpoint](../evidence/2026-12-11-mekanism-electric-pump.md): MekanismPumpProperties translates ten original trackers into common tank, resource selection, activity and exact joule state. Speed/energy/filter upgrades reuse existing controls; fixed sides do not expose configurable port controls. Native water/heavy-water, restart and main generation 32 adoption pass; 277 integration checks pass. The broader deliverable remains partial.

LOADOUT-7 [Fluidic Plenisher checkpoint](../evidence/2026-12-11-mekanism-fluidic-plenisher.md): MekanismPlenisherProperties normalizes ten original trackers into common tank, energy, discovery and activity state. Only original speed/energy upgrades are exposed; fixed sides have no configuration UI. Native fill/maintenance/reset, restart and generation 33 adoption pass; all 280 integration checks pass. The broader deliverable remains partial.

LOADOUT-7 [Solar Neutron Activator checkpoint](../evidence/2026-12-11-mekanism-solar-neutron-activator.md): MekanismSolarActivationProperties normalizes eight trackers and replicated root activity; original item/gas routes and gas/item ejection share existing native contracts. Four new integration tests, native processing/transfer, exact qualified restart and main generation 34 adoption pass. The broader deliverable remains partial.

LOADOUT-7 [Isotopic Centrifuge checkpoint](../evidence/2026-12-11-mekanism-isotopic-centrifuge.md): MekanismCentrifugeProperties normalizes fifteen original trackers, measured energy use, two gas buffers and original speed/energy/muffling upgrades. Original route fixtures and fixed top restrictions span electrical/item/gas domains. Native processing/recovery, restart and main generation 35 adoption pass; all 287 integration checks pass. The broader deliverable remains partial.

LOADOUT-7 [Robit item-skin checkpoint](../evidence/2026-12-11-mekanism-robit-item-skins.md): MekanismRobitSkins validates the synchronized source registry against prepared pinned assets; MekanismRobitModels normalizes the custom loader and source attachment selection into native prepared alternatives. No upstream renderer crosses into engine code. Five new integration checks, native negative/positive frames and main generation 36 adoption pass; all 292 integration checks pass. The broader deliverable remains partial.

LOADOUT-7 [QIO world-model checkpoint](../evidence/2026-12-11-mekanism-qio-world-models.md): The pinned data_based loader and QIO frequency-color tags normalize into native alternatives and palettes. No source renderer crosses the engine boundary. All 297 integration tests and native Adapter transitions pass; specialized QIO gameplay remains unqualified. The broader deliverable remains partial.

LOADOUT-7 [QIO Drive Array checkpoint](../evidence/2026-12-11-mekanism-qio-drive-array.md): Pinned QIO frequency records and exact commands normalize into common named storage-group contracts. Drive Array has twelve physical slots and no fabricated upgrades, energy or progress. Native three-mode controls, restart and cleanup pass; all 304 integration checks pass. The broader deliverable remains partial.

LOADOUT-7 [QIO transfer checkpoint](../evidence/2026-12-11-mekanism-qio-transfer.md): Importer and Exporter now translate into shared immutable item rules, frequency controls and upgrade state. Source codecs/enums stay at the edge; 43 exact original requests and native transfer/restart/cleanup pass. Generation 39 adopts; 325 integration checks pass. The broader deliverable remains partial.

### Content Forge loopback lab (FORGE-6)

Observed in the 1.20.4 Fabric lab. PlaySession calls FabricLabRegistry.preload
before model baking. Both MINOSOFT_LAB_REGISTRY (a local file) and
MINOSOFT_LAB_ADDRESS (the exact 127.0.0.1 endpoint) must be set. The lab
preloads local block and item instances and checks custom registry IDs and
block-state offsets against the handshake before installing the network
palette. Generic entity types supply dimensions and a living or nonliving
factory. This does not activate the original mod code or verify entity models.

Verified with FabricLabRegistryTest, FabricRemoteRegistrySyncTest and
content-forge's e2-runtime.mjs check-gallery. The latter checked 72 placed
block states against Minecraft after reconnect. Inspect a client framebuffer
as well because a late registration can pass state checks with invisible blocks.

The 1.20.4 loopback lab accepts up to 8,192 entries per registry for recovered worlds. The input limit is 4 MiB and the block state limit is 16,384. Content Forge checks these bounds before launching the client.

The optional local registry geometry field selects native 1.20.4 brick stair
or slab state geometry for the corresponding Fabric blocks. The screen geometry
maps the four bits in `links` to dry iron bars in north, east, south, west order. Older exports and
generic blocks retain their original cube behavior. Fabric IDs, model lookups
and property strings stay in the custom palette. The integration test in
FabricRemoteRegistrySyncIntegrationTest compares collision, outline and light
properties for 80 stair states and six slab states. It also checks collision and outline for all 16 screen masks. This covers state geometry
only. Water flow, placement prediction and rendered pixels need separate checks.


### Inventory item actions (M4)

Use `modding.api.item.InventoryActions` for shortcuts on occupied player,
storage and machine slots. Register once in a mod's registration scope.
The same action supplies the tooltip hint and handles the key. For example,

```kotlin
scope.own(InventoryActions.register(
    id = ResourceLocation("example", "inspect"),
    key = KeyCodes.KEY_I,
    label = "Inspect",
    applies = { slot -> slot.item.namespace == "example" },
) { renderer, slot ->
    openInspector(renderer, slot.item, slot.count)
})
```

The example's `openInspector` is supplied by the mod. The predicate receives
a snapshot with the runtime item ID, count, container type, window ID and
window-relative slot. Keep it cheap and side-effect free. The first matching
registration owns the letter until it retires. The tooltip shows up to six
shortcuts. E, Q, F, number keys and nonletters are reserved. The slot must
still belong to the open container, show its current stack and have an empty
cursor. Input travels through the active element, so typing in a search field
does not invoke a hovered-slot command. No global keyboard listener is needed.

Close registrations with the mod scope. Use server requests for mutations and
revalidate the current window before delayed actions. Use the existing
FabricContainerScreenExtensions for panels and FabricRecipeTransfers for
supported recipe handlers. See InventoryActionsTest for collisions and unload,
JeiLayoutTest for item lookup and FastMoveContainerActionTest for chest routing.
