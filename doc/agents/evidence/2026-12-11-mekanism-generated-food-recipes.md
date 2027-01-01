<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Authoritative food recipes in the shared catalog

LOADOUT-7 remains partial. Nutritional Liquifier default-food descriptions now
reach the native recipe catalog through an owned, source-independent recipe
contribution service. This extends the [food/Combiner gameplay
checkpoint](2026-12-11-mekanism-food-combiner.md), whose actual apple/bread outputs
and energy costs agree with these descriptions. Generated descriptions require
the updated optional reference helper; the main server still uses its older
helper and correctly receives none.

## Shared recipe ownership

`ExternalRecipeContributions` registers session-specific providers through
`PublishedCallbacks` and `ContributionPublication`. Providers publish with the
same activation revision as other external services. Preparation stays invisible;
withdrawal quiesces callbacks. Candidate merging bounds named entries and nested
recipe descriptions and rejects collisions before ordinary recipe-packet
mutation. These primitives contain no NeoForge, Mekanism or food dispatch.

`RecipeRegistry` binds a contribution view when handling the ordinary recipe
packet. Supplemental descriptions remain separate from base wire entries, so
retiring an adapter removes their visibility immediately on the next lookup,
iteration or size query. They are not copied into permanent wire storage.
Registry clearing unbinds the view. Weak session/cache references avoid extending
session lifetime; stable provider maps cache the combined named view. Existing
numeric/base behavior remains intact.

`namedSnapshot()` preserves exact local name associations, including distinct
IDs whose recipe values compare equal. This matters because reverse lookup by
recipe object/value can collapse aliases. The generic `recipes.inspect` operation
uses that snapshot rather than reverse lookup. It is read-only on the render
owner, accepts bounded prefix/offset/limit parameters, and returns at most 64
named rows with typed processing inputs, outputs, duration and explicit energy
units. Item alternatives are bounded in its presentation. It does not dispatch
on importer identity or claim complete bodies for every nonprocessing recipe.

## Optional authoritative snapshot

`NeoForgeSnapshotSync<T>` factors the existing declaration transport into a
bounded, session-bound receiver. The public IE declaration facade retains its
API and version-1 protocol. `ReferenceSnapshotSync` similarly factors original
server configuration transport. IE and food use separate optional channel pairs
and task identities; their acknowledgements cannot satisfy each other's tasks.
Existing original IE captured-transfer and malformed-payload tests still pass.

Food uses `minosoft_reference:food_recipes` and `food_recipes_ack`, protocol 1.
Ordered 32 KiB chunks contain a transfer nonce, catalog/declaration sizes,
offset, total digest and chunk length. Native reception validates budgets,
ordering, peer content and negotiated registry IDs, then decodes a complete
candidate. Acknowledgement must succeed before publication. Duplicate, corrupt,
unmapped or failed transfers do not expose a partial candidate. The transport
has the original sixteen-session bound, 32 MiB catalog and 10 MiB declaration
limits; the food decoder further limits its table to one MiB and 4,096 foods.

`FoodRecipeSnapshot` runs on the original server thread. It constructs an
unattached original Liquifier and invokes its validator and actual `getRecipe`
for registered default item stacks using checked slot setters. It records actual
output fluids/amounts, base duration and the configured base energy rate. It
bounds inspected items and encoded data, rejects tagged defaults requiring a
richer declaration, and clears the detached input afterward. Startup export is
skipped when Mekanism is absent. Source reflection never reaches the client
adapter, engine or tools.

`MekanismFoodDeclarations` checks table version and catalog hash before accepting
registered item/fluid identities, unique inputs, bounded positive quantities,
duration and a bounded decimal energy rate. It produces ordinary
`ProcessingRecipe` descriptions, with strict empty tag/attachment predicates for
plain default stacks. Fractional energy arithmetic remains exact. These are base
descriptions, not upgraded runtime rates, arbitrary NBT-dependent food rules,
source recipe-book execution IDs or local processing simulation.

## Regression and native evidence

Three integration tests cover the original forty-food table, apple/bread/beef
yields, exact fractional rate conversion, malformed/duplicate/foreign data,
transfer ordering/digest/acknowledgement failure, session isolation, provider
publication/rollback, collision rejection before mutation, retirement and alias
preservation. Native recipe inspection is exercised through the same common
registry, including invalid pagination rejection. The existing two-module
publication regression now includes recipe providers and both configuration
handlers in one publication boundary.

The final broader run passes 260 integration tests in 77 classes without skips,
3,365 root tests in 383 classes (804 optional skips), and 116 launcher tests in
23 classes, all with zero failures/errors. Guardrails pass 4,771 sources and four
matrices (41 rows, 46 pinned artifacts) at the unchanged 361-entry baseline.

Final isolated authority 10263 runs the updated helper with pinned Core,
Generators and IE. Client 11696/generation 48 completes a normal join and exposes
3,930 named recipes: the original 3,890 plus forty food descriptions. Native
`recipes.inspect` returns all forty, with source amounts and 100-tick/200 J/t
base settings: apple 200 mB, bread 250 mB and cooked beef 400 mB, each with exactly
20,000 J base cost. All forty normalized rows independently match the original
binary table, not just the three examples.

After client retirement, client 12223/generation 49 receives a fresh source
snapshot from the same live authority. All forty rows match the first session
exactly. Three pages return 16/16/8 rows and concatenate to the full response.
Both source catalog/table exports remain byte-identical across those logins.
The normal negotiated session retains 41,659 states, 24 registries and eleven
configs without a handshake failure. `core.capabilities` advertises the generic
inspection operation. This is native metadata-consumer evidence; no screenshot,
new artistic grade or additional gameplay execution is claimed.

The earlier immutable build is archived separately. Review found the generic
inspection alias issue after its successful food joins; final code exposes exact
named associations, adds the alias regression, and repeats all native checks on
the final build. The source helper also gains the Mekanism-absent startup guard.

## Preservation and rollout boundary

The metadata acceptance grants no items, places/removes no blocks and changes no
actor pose or inventory. Eleven complete actor account fields match before/after;
seven known fixture cells remain air. Stopped player NBT verifies (3.5, -60, 5.5),
rotation (0, 0), selected slot 0 and empty inventory. Both final clients and the
isolated authority exit; zero-player guarded shutdown and endpoint disappearance
are verified. General config remains
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

User client 12767/generation 26 adopts immutable `generated-food-catalog-20261211`,
main JAR SHA-256
`eda6ad6c5057d9a65e8510c39a27165c6e13b5536517d77373917f869af303e5`.
Its sixteen occupied native slots, pose/health and eleven complete source
account fields match before/after. Main authority 6148 remains running without
helper update or restart; Fabric island 27900 remains render-ready without
mutation. The older main helper supplies no food snapshot, and the common
catalog correctly shows zero food descriptions there while ordinary recipes
remain available. Earlier main clients 92968 and 7372 exit.

Raw evidence is in `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-generated-food-`. The acceptance receipt hashes source,
original tables/catalogs, drivers and native responses and verifies retirement,
preservation and the older-helper negative control. Main helper rollout remains
open, alongside NBT-dependent food variants, other machines/reactors,
tools/modules and equipped gear, remaining rendering, IE formation/wires/local
simulation, arbitrary source execution and combined Fabric/NeoForge authority.
Full-goal completion and human approval remain false.
