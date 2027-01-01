<!-- Copyright (C) 2026 Jacob Repp -->
# NeoForge reference exporter

Opt-in evidence helper for the pinned Minecraft 1.20.4 / NeoForge 20.4.253
reference server. It runs with the original Mekanism 10.5.20.41 artifact and
exports upstream data; it is not installed in Minosoft or the ordinary Fabric pack.

```sh
JAVA_HOME=/path/to/jdk25 ./gradlew -Pminosoft.neoForgeReference=true :reference-server-neoforge:jar
```

Compile against NeoGradle's renamed vanilla bytecode and the published NeoForge
binary API. This avoids rebuilding upstream game sources. Java 25, warnings as
errors, Error Prone and structural gates still apply to this module's own code.
No upstream binaries or generated exports are tracked in this directory.

Install the built helper only in the isolated reference server's `mods/` directory
while it is stopped. At the end of the first completed server tick it atomically writes:

- `minosoft/registry-snapshot.json`: all built-in registry IDs, complete ordered
  block states and each block's explicit default state; capped at 32 MiB.
- `minosoft/recipes.bin`: exact original recipe synchronization packet payload;
  capped at 16 MiB and 65,536 recipes.
- `minosoft/ingredient-declarations.bin`: deduplicated original ingredient codec
  declarations, with first recipe/slot provenance. At most 4,096 records, one MiB
  each and eight MiB total payload; enumeration is limited to 250,000 ingredient
  slots. Each record uses a codec-test envelope (`-1` plus unnamed codec NBT).
  This is a declaration fixture, not a packet capture: IE 11.7 sends these fluid
  ingredients as expanded display stacks in the normal recipe packet.

- `minosoft/recipe-declarations.bin`: every custom crafting ingredient slot with
  recipe/serializer identity, shape, output, matching catalog hash and original
  single-record wire hash. This separate receipt includes loaded datapack
  overrides, is capped at eight MiB of records and 4,096 recipes, and requires
  explicit trusted provenance when used by an adapter. It is not a network sync.

- `minosoft/multiblock-sync.bin`: when exact IE 11.7.0-184 is present, the original
  template API and message serializer export the same template inventory used at
  player login. Capped at one MiB, without bundling IE or creating a player.

Exports describe the exact installed server generation and must be fingerprinted
with the corresponding artifact and loader pins. They establish wire fixtures,
not rendered fidelity or gameplay parity. The default exports use public upstream APIs;
its original implementation is covered by the repository's GPL-3.0-or-later license.

Export waits until after all `ServerStarted` callbacks and the first tick's
ordinary listeners. This matters for original mods that populate generated
recipe lists during those callbacks, including Immersive Engineering. Exports
run once per server lifetime and reset after server stop. A failed serialization
still fails explicitly; no recipe is omitted to manufacture a successful fixture.

The helper also offers optional version-1 configuration channels
`minosoft_reference:recipe_declarations` and `recipe_declarations_ack`.
When both are negotiated it captures fresh registry and per-slot recipe data on
the server thread, sends ordered 32 KiB chunks with a transfer UUID and SHA-256,
and waits for the matching UUID/digest acknowledgement. Clients without those
optional channels keep their existing configuration flow. This is initial
configuration synchronization; recipe reload/revision handling remains separate.

For isolated factory-menu fixtures only, launch with
`-Dminosoft.reference.exportFactoryMenus=true`. The default is off. This requires
exact Mekanism 10.5.20.41 artifact SHA-256
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
It reflectively constructs all 36 original factory menus around unattached block
entities and an unjoined fake player, observes their slot/tracker layouts, and
serializes initial and seeded original container payloads. No blocks are placed
and no player joins. A unique `minosoft/factory-menus-*/` directory contains
36 factory records and 15 supported single-machine records, with additional
fluid/chemical storage and security observations, at most 128 slots
and 1,024 trackers per record, and 64 KiB per packet.
`manifest.json` is published last and records each payload's length and SHA-256;
a directory without that manifest is incomplete. The seeded progress, errors,
sorting and energy are synthetic fixture values, not observed gameplay. Private
reflection is confined to this explicit reference-fixture helper, never the
production adapter.

The same opt-in export now records each supported machine's upgrade set and
maximums, tracker-extension start index, original initial/seeded extension
payloads and a combined payload after synthetic installation. The optional
Generators records require its exact pinned artifact hash too. The `machines`
array is separate from the 36 `factories` records. Original component tracking
and synthetic installation are reflected only in this fixture JVM; no runtime
adapter depends on reflected source classes. Seeded upgrade installation
progress and counts are fixture data, not an observed player action.

The opted-in machine corpus includes the Gas-Burning Generator's ten base trackers and muffling-only extension, bringing the upgrade corpus to 50 records (36 factories plus 14 single machines). The gas generator's energy capacity derives from general energy conversion configuration rather than generator-storage.toml.

The opted-in corpus also includes the Bio-Generator's six base trackers and muffling extension at indices 6/7, bringing upgrade coverage to 51 records. Its production display combines synchronized configuration with separately replicated active block state; a fixture payload alone does not establish that presentation path.

The opt-in factory-menu export also emits a separate `fluidTanks` array for five tank tiers. It records original registered menu slots, four property trackers, initial/seeded water state and transfer-mode commands. This corpus is source observation; native interaction acceptance is recorded separately in the [fluid tank checkpoint](../doc/agents/evidence/2026-12-11-mekanism-fluid-tank-menus.md).

The tank corpus also records 35 original world-tank update payloads (seven seeded states across five tiers). Each uses getReducedUpdateTag and the original PacketUpdateTile serializer, with byte count/hash. Scales are explicit observation inputs, not measured production history; native render evidence remains separate.

Processor/factory records now include energyPorts observations for all nine single processors and 36 factories: 135 state and 135 command payloads from original serializers. Initial, bottom-disabled and restored policy are separate from menu/upgrade fixtures; scales or inventory data from other observations do not stand in for native gameplay acceptance.

The itemPorts observations retain 250 supported item route states across 45 processors/factories, original access permissions, initial/restored policy and all 810 side/action command payloads. They use original serializers in the isolated source JVM and restore detached route policy afterward. Native hopper execution and capture pixels remain separate evidence.

The opt-in `security` array observes all 66 supported original machine/storage
variants. Each record exports unowned state, three local access modes with an
original owner-frequency tracker, and both original access command payloads.
It observes unattached source tiles; it does not qualify native permission checks
or execute server simulation in Minosoft. Native owner/non-owner input acceptance
is recorded separately in the agent evidence.

Security records additionally include 36 effective-policy observations per variant
(2,376 total), invoking original `SecurityUtils.getFinalData` with a real source
block-security capability. Only cached protection fixture fields are seeded; all
fields are restored and persistent config bytes stay unchanged. The opt-in
operator-only `minosoft_reference_security <x> <y> <z> <PUBLIC|PRIVATE|TRUSTED> <override>`
command seeds policy through original setters on a loaded fixture tile for native
acceptance. It is confined to the isolated reference authority and is not native
Security Desk support.

The same opt-in manifest now includes `securityDesk`: an unattached original
2-tracker/38-slot desk, six mode/override samples, one trusted-player sample,
a nine-row sample, an emptied sample and original policy/add/remove payloads.
Detached trust/mode/override changes restore through an exception-safe scope.
These are original serializer fixtures; [native desk acceptance](../doc/agents/evidence/2026-12-11-mekanism-security-desk.md)
separately exercises ordinary native input, original item metadata and visitor
revocation without the policy fixture command.

The optional `chemicalProcessors` array observes detached original Chemical
Oxidizer and Chemical Infuser menus, 14/17 trackers and 41/42 slots, seeded
chemical/energy/progress/error state, item/gas policies, upgrade support and both
ejection subscription orders. It leaves earlier fixed machine arrays intact.
All seeded values are fixtures; [native chemical processor evidence](../doc/agents/evidence/2026-12-11-mekanism-chemical-processors.md)
separately establishes processing, item recovery and source save/restart.

The optional `oreRefining` array reuses the detached menu observation kernel for
Dissolution Chamber, Chemical Washer and Chemical Crystallizer. It records exact
slots/trackers, material routing, upgrades and both ejection subscription orders.
Merged-family samples explicitly set `fixtureUsesUncheckedStackSeed`: original
unchecked setters qualify serialization even for chemicals without default
recipes. They do not establish input/recipe acceptance. The [native refining
checkpoint](../doc/agents/evidence/2026-12-11-mekanism-ore-refining.md) separately
qualifies actual iron recipes, native routing and source save/restart.

The opted-in `pigmentProcessing` array observes original Extractor/Mixer/Painting menus with 14/17/15 trackers and 41/42/42 total slots. Checked registered pigment seeds, item/material routes, upgrades and both ejection subscription orders remain detached serialization fixtures. Native recipe and upper bounding interaction evidence is separate in the [pigment checkpoint](../doc/agents/evidence/2026-12-11-mekanism-pigment-processing.md).

The opted-in `foodCombiner` array observes Combiner and Nutritional Liquifier menus (fourteen trackers, 42 slots each), item/fluid routes, upgrades and both ejection subscription orders. Liquifier `foodRecipes` invokes the original recipe generator with checked apple/bread/cooked-beef inputs and separately verifies nonfood rejection. These detached observations do not publish a complete food recipe catalog. Native processing and preservation evidence is in the [food/Combiner checkpoint](../doc/agents/evidence/2026-12-11-mekanism-food-combiner.md).

`ReferenceSnapshotSync` now shares the existing bounded version-1 recipe-declaration configuration transport with optional `minosoft_reference:food_recipes` / `food_recipes_ack` channels. `FoodRecipeSnapshot` enumerates checked default food stacks through the original Liquifier recipe generator, captures base settings and publishes a catalog-bound table. Startup skips it when Mekanism is absent. The native adapter exposes these as shared recipe descriptions only after complete verification/acknowledgement; older helpers supply none. See the [generated-food checkpoint](../doc/agents/evidence/2026-12-11-mekanism-generated-food-recipes.md) for exact scope, forty-row acceptance and rollout limits.
