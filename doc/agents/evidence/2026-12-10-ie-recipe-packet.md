<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: complete original three-mod recipe packet

The pinned Mekanism/Generators/IE packet now decodes completely into shared
recipe descriptions. This is original-packet data acceptance, not native IE
activation, local recipe execution, recipe-browser coverage or gameplay parity.
The existing native activation gate remains closed for the three-mod candidate.

## Exact fixture and source boundary

The original reference packet is 490,501 bytes, SHA-256
`3464ee4e19338daea4a3dae9283e5918c97a03778da4725b96a5a06900698aa9`.
Its matching registry export is 5,253,262 bytes, SHA-256
`793765769ac76352f20286edf3b551a81677b076a0e85ccb985105c3360752eb`.
Both came from the original three-mod authority described in the
[IE electrical checkpoint](2026-12-10-neoforge-immersive-energy.md), after the
[ingredient declaration export](2026-12-10-ie-ingredient-declarations.md).
The catalog and packet are from the same server generation. Integration tests
pin packet bytes and map native session IDs from that catalog before decoding.

`ImmersiveEngineeringRecipeDecoders` accepts only IE 11.7.0-184 on Minecraft
1.20.4/NeoForge 20.4.253. It uses the existing owned recipe-decoder publication
service, exact upstream serialization order, bounded collections/text/NBT and
strict booleans. Helpers separate crafting, processor and environmental formats.
Unknown serializers, invalid nested types and identity mismatches fail; unframed
bodies are never skipped. Generated lists allow only the three exact generator/
child-serializer pairs and have depth/node/count budgets. Shared `CompositeRecipe`
children also feed a 65,536-description aggregate budget in `RecipesS2CP` before
publication, so generated lists and wrappers cannot bypass the top-level limit.
The same bounded traversal rejects cyclic native contributions. Failed packet
construction never calls normal recipe-registry publication.

Energy conversion is an explicit constructor input, not an assumed global
constant. The fixture supplies 2.5000 J/FE, verified from the source server's
configuration in the electrical checkpoint. Described costs become joules before
native consumption. Actual activation still needs a synchronized configuration
owner/provider; this does not implement storage conversion or atomic transfer.

## Shared recipe descriptions

The source edge publishes ordinary native processing/crafting data where those
contracts express the source fields. Additional shared descriptions retain:

- Retained molds/catalysts separately from consumed process inputs, plus recipe
  grouping for blueprint selection.
- Ordered sawmill output phases; their output lists do not merge.
- Fractional recycling amounts separately from output probabilities, with
  remaining-durability scaling and material ninths retained.
- Seed/soil as retained cultivation inputs, output quantities, timing and visual
  descriptions. This does not implement cloche rendering or machine behavior.
- Weighted mineral alternatives/spoils, selection weight, failure chance, biome
  conjunction groups and background block. Empty biome groups mean unrestricted;
  groups are OR and tags within a group are AND.
- Block temperatures in kelvin, biome power multipliers, item/fluid fuel duration
  and growth modifiers, without fabricated machine progress.
- Crafting rotations, NBT-copy slots/pattern, damaged tools, dye target/key and
  suppressed remainder rules. Server-defined special crafting remains distinct.
- Generated child recipe collections with their generator identity.

`ProcessInput.Resources` retains registry, unit, selected IDs, amount and exact
NBT. An empty expanded fluid tag stays an unsatisfiable **fluid** selection; it
is not replaced by an unrelated item ingredient. New list/set boundaries copy
caller-owned collections and expose unmodifiable snapshots. Shared descriptions
contain no NeoForge or IE behavior classes. Source names remain provenance.

Fluid-aware crafting descriptions explicitly mark that source declarations are
still needed: their normal wire ingredient projection loses the contained-fluid
condition. The seven original declaration variants are verified separately;
merging them into production recipes by recipe identity remains required.

The native shaped recipe also now retains its serialized notification flag,
including through the normal vanilla factory. The previous Java six-argument
constructor remains available and tested. This retains data; it does not add a
new toast implementation.

## Original-packet evidence

All 3,890 top-level records consume the complete packet with zero trailing bytes.
1,108 top-level IDs belong to IE; that count includes IE recipes using vanilla
serializers. Three generated groups contain another 305 child descriptions.
The typed IE records include 181 ordinary processing descriptions, 89 retained-
requirement descriptions, 72 staged processes, 39 cultivation entries, 32 crafting
rule wrappers, 22 mineral distributions, six temperature entries, seven fuel
entries and five growth modifiers, plus ordinary/special crafting and biome data.

Semantic checks go beyond parsing/counts: cobblestone crushing yields gravel and
costs 4,000.0000 J; pressing five blaze powder retains the rod mold; wheat uses
640 ticks and its crop block; blue ice is 200 K; acetaldehyde uses eight mB input,
a retained catalyst and 300.0000 J. Generated recovery amounts above one remain
quantities rather than probabilities. A synthetic false notification flag is
retained. Invalid flags/counts/negative energy/unknown formats/deep wrappers and
invalid conversion inputs reject. Closing the owned decoder withdraws IE support.

The shared unit tests cover independent stage outputs, retained requirements,
defensive collection copies, unsatisfiable resource selections, the existing
shaped-recipe constructor and aggregate/cyclic description rejection. Source fixtures are developer evidence, not human
approval or native IE gameplay evidence.

## Checks and native regression

Final Java 25 root suite: 3,322 cases, 2,518 passing, 804 configured skips and no
failures/errors. All 44 configured integration cases pass with no skips, including
the complete original IE packet, Core packet, declarations, session-ID mapping
and existing machine/pack/physics cases. Guardrails cover 4,601 source files,
13 rules and unchanged 361 accepted debts; four matrices cover 41 rows/46 pins.

The ordinary updated two-module Mekanism client joined the existing authority on
25568 with the aggregate budget enabled. It negotiated 24 registries/29,360
states and ten configurations and synchronized the Solar menu at 96,000 J.
The separate IE declaration/reference server was not started or mutated in this
checkpoint. No IE gameplay claim comes from the normal Mekanism regression.

Original inventory and Solar/Smelter/Cube NBT matched exactly. Player pose,
health/mode, noon/clear world and presentation state, and ten selected shader/
substrate fields matched the original receipt. The Solar framebuffer was
captured and inspected after the final budget-enabled join. Both existing
clients remain render-ready; the separate Fabric island was only observed.
External `neoforge-ie-recipes-acceptance.json` records final assertions and
remaining scope; raw fixtures/logs/captures use that prefix outside source.

## Remaining scope

IE activation still needs source-declaration restoration, exact payload/command
contracts, native presentation/model contributions, synchronized energy conversion
configuration and actual shared-port consumption. Local machine/crafting/world
execution, native condition display and complete generation replacement remain
separate work. No artifact allowlist was loosened by this packet decoder.
