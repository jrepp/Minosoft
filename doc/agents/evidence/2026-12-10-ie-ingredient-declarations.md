<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: contained-resource ingredients and original IE declarations

IE crafting ingredients can require fluid inside an item, with a particular
fluid selection, quantity and optional exact NBT. Bucket examples alone do not
express that condition. This checkpoint adds a shared retained condition and
verifies it against original IE 11.7.0-184 codec declarations. It does not enable
IE native activation or implement item-fluid capability extraction.

## Exact source evidence and changed approach

The pinned source `IngredientFluidStack` exposes `FluidTagInput.CODEC`, with a
tag or explicit fluid list, integer amount and optional compound NBT. The
NeoForge dispatch codec wraps this as `type` plus `value`. Original IE does not
override `Ingredient.synchronizeWithContents()`: the normal recipe packet sends
expanded item-stack examples instead of the declaration. There are no IE
`fluid_stack` codec records in the complete original packet. The first helper
scan of ordinary ingredient network serialization consequently produced zero
records; that result is retained externally, not relabeled as success.

`IngredientDeclarationExport` now invokes the original public ingredient codec
and deduplicates custom declarations with first recipe/slot provenance. Its
binary file carries schema/count, recipe ID, slot and bounded payload. Each
payload uses an explicit codec-test envelope (`-1` plus unnamed codec NBT).
This is a source declaration fixture, not an on-wire packet capture. The
reference helper still writes the separate unmodified recipe packet.

The original three-mod server exported seven distinct declarations, all requiring
1,000 mB: `forge:concrete`, `forge:creosote`, `forge:redstone_acid`, `forge:plantoil`,
`forge:phenolic_resin`, `forge:ethanol` and `minecraft:water`. The fixture is
1,052 bytes, SHA-256
`c7e80e39da9b12bdaaf261edd571c4b88b21a62476cfccf7c94f376aa2c6b810`.
Its bytes are pinned in the integration test. These are deduplicated declaration
variants from ordinary recipe ingredient lists, not a count of all IE recipes
or proof about every nested machine ingredient.

The exporter limits enumeration to 65,536 recipes/250,000 ingredient slots,
4,096 captured records, one MiB each and eight MiB total payload. Buffers release
in `finally`, output uses temporary-file atomic replacement, and no gameplay or
player state is exported. The helper remains external to the Minosoft client.

## Shared normalization and ownership

`ContainedResourceCondition` retains registry, quantity unit, explicit resources
or a tag selector, amount and optional exact NBT. Resource choices are copied
and unmodifiable. `ExactRecipeNbt` privately snapshots bounded nested values,
including numeric types and array-versus-list identity; caller mutation cannot
change the accepted condition. Its exact metadata check neither acquires a
container capability nor simulates/commits a drain. Those authority and access
requirements remain separate.

`Ingredient` and processing item inputs carry the condition independently of
representative stacks and item NBT constraints. Previous Java constructor arities
remain available and tested. Mekanism item-ingredient normalization propagates
the condition rather than silently dropping it. No source mod identity enters
these shared data classes.

The NeoForge ingredient edge dispatches custom codec types through the existing
owned ingredient-decoder service. It checks exact record consumption and rejects
the reserved `minecraft:item` type to prevent recursive marker dispatch. The IE
callback owns only its exact type/version; closing it withdraws support while
leaving common ingredient decoding registered. Existing contribution publication
and quiescent callback retirement are reused; no new global decoder table or
service family was introduced. Ordinary Mekanism activation does not register IE.

The IE decoder accepts the exact original `type`/`value` wrapper and validates
selectors, amount type/bounds, optional NBT and unknown fields. An initial flat
wrapper assumption failed the original fixture and was corrected, preserving
strict field checks. Representative stacks are empty for these declarations:
there is no fabricated whitelist of permissible container items.

## Verification

Three new unit cases check units/domains/tags/amounts, exact immutable NBT,
array/list distinctions, malformed/oversized values and retained constructors.
Two integration cases check owned custom dispatch, full record consumption,
malformed fields and post-retirement rejection, plus all seven pinned original
declarations. The first Java exporter design used an array record component;
the lint gate rejected it and it became a privately owned class without a
suppression. A nullable-property test compilation error was also corrected.

Final Java 25 root suite: 3,319 cases, 2,515 passed, 804 configured skips, no
failures/errors. All 43 configured integration cases pass with no skips, including
complete original Core recipe decoding and the preceding session-ID/machine
coverage. The reference helper build passes. Guardrails cover 4,591 source files,
13 rules and unchanged 361 accepted debts; four matrices cover 41 rows/46 pins.

## Normal native regression and restoration

The updated ordinary Mekanism client rejoined the separate two-module authority
on 25568 and negotiated 24 registries, 29,360 states and ten configurations.
Its Solar menu synchronized 96,000/96,000 J and was captured/inspected in the
native framebuffer. The shared ingredient additions did not require IE to be
registered or weaken the existing pack preflight.

Original inventory and Solar/Smelter/Cube authoritative NBT matched exactly.
Player pose/health/mode, world and presentation state, and ten selected shader/
substrate fields matched the pre-restart receipt. Both existing clients remain
render-ready with their server ports open. The separate declaration reference
server was saved/stopped with zero players; its three former energy-fixture
cells were still air. No new gameplay fixture or resource injection was used.

The final identifier dispatch check also rejects a bare `item` alias, preventing
it from resolving to the reserved `minecraft:item` decoder. Its two focused
integration cases pass after the 43-case broad run. External receipts/captures
use `neoforge-ie-ingredients-`; the final `acceptance.json` distinguishes original
codec declarations, synthetic malformed/NBT cases and normal native regression.

## Remaining scope

The live IE packet is intentionally less expressive than the original declaration.
A complete IE recipe adapter must import or otherwise resolve the pinned source
declarations and retain them while consuming the source wire projection. This
checkpoint does not pretend the wire contains those missing conditions.
Recipe serializers, nested machine inputs, native condition presentation and
actual capability access/drain still need implementation. IE remains unsupported
for native activation; the active goal and broader interoperability remain open.
