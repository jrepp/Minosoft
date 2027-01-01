<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: original server recipe declarations and datapack override

The original three-mod authority now exports all per-recipe custom crafting
slots. The native recipe adapter consumes this trusted server receipt and retains
a real datapack override, instead of substituting the JAR's default requirement.
This establishes an offline authoritative snapshot path. Live declaration
transport/authentication and native IE activation remain unfinished.

## Original export

`RecipeDeclarationExport` runs on the same first completed server tick as the
existing registry/recipe exports. It uses the live recipe manager, public
ingredient codecs, original serializers, result items and vanilla/NeoForge shape
interfaces. It keeps every custom slot rather than deduplicating declarations.
The separate existing seven-declaration codec fixture remains unchanged.

`minosoft/recipe-declarations.bin` schema 1 contains a registry-catalog SHA-256,
recipe count and records. Each record retains recipe/serializer IDs, dimensions,
ingredient count, result ID/count, the SHA-256 of an original single-record recipe
packet, and indexed codec-test ingredient envelopes. Exports bound recipes,
inspected slots, per-ingredient bytes, aggregate bytes and identifiers, then use
atomic file replacement. Original jars and exports stay outside source control.

Two fresh isolated server generations produced 4,120-byte receipts with 15 recipe
records. The override generation loaded a temporary world datapack changing only
`immersiveengineering:crafting/capacitor_hv` to require 250 mB redstone acid;
the official JAR still declares 1,000 mB. The helper retains the loaded value.

| Receipt | Baseline SHA-256 | Override SHA-256 |
| --- | --- | --- |
| Registry catalog | `18b3da0fc9dc624581f23bb9452d559d619edd60a66db20251ef0b1284465163` | `793765769ac76352f20286edf3b551a81677b076a0e85ccb985105c3360752eb` |
| Original recipe packet | `b0df7587186a02ff17cc38430d38381a8999c125d920221d489bf4a06fdee9f3` | `c1b42308ec6d3fe95f5909c723e6789b59c42ac0b18278852655537db54427f8` |
| Recipe declarations | `4d7d8c62300b3b002a311d666fcc5de7b59a1d7f33759f0de4db1f1822fe8232` | `c43e8ed8e36aee7bb2a5aa84e0cdaf5104248148c50e1864113e16a751d8364a` |

Registry numeric permutations can change between generations. Each receipt uses
its matching original catalog and packet; cross-generation hashes are not treated
as an authoritative identity mapping.

## Native normalization

`ImmersiveEngineeringRecipeDeclarations` separates source providers from shared
recipes. The pinned-JAR provider from the
[previous checkpoint](2026-12-10-ie-source-fluid-recipes.md) remains optional.
`ImmersiveEngineeringServerDeclarations` validates bounded receipt syntax,
resource IDs, catalog fingerprint, shapes, slot uniqueness, supported ingredient
codec and exact NBT consumption. The owned IE decoder fingerprints each selected
wire body with its recipe ID/serializer before restoring conditions. A changed
serializer for a declared identity is still intercepted and rejected. Layout and
result checks remain in the common restoration path. Existing two-argument and
pinned-source JVM constructors remain available.

No source-format fields enter engine recipes, and there is no new service family.
Both providers retain shared fluid conditions alongside display containers and
preserve crafting rules. The server receipt is explicitly trusted by its caller;
a matching wire digest detects mismatched records but cannot authenticate the
receipt or prove freshness. A fluid predicate can change without distinguishable
display examples. This implementation therefore does not automatically attach a
receipt to a live session or enable IE pack activation. Those gates still require
authoritative session transport/revision handling and native execution support.

## Evidence and restoration

The integration test pins all six original files above and decodes the full
3,890-record packet in both generations, consuming every byte and restoring 15
recipes each time. The capacitor reads 1,000 mB in the baseline and 250 mB under
the real datapack override. Wrong catalog/schema/count, truncated/trailing bytes
and a corrupted per-record digest reject. The last case rejects an otherwise
structurally valid original packet before recipe publication.

Java 25 root suite: 3,322 cases, 2,518 passing, 804 configured skips and no
failures/errors. All 55 configured integration cases pass without skips.
Guardrails cover 4,605 source files and 13 rules with unchanged 361 accepted
debts; four compliance matrices cover 41 rows and 46 pinned artifacts.
The opt-in reference helper builds under Java 25 with lint/Error Prone gates.
External logs and fixtures use `neoforge-ie-authority-` in the modpack inspection
store; the override JSON is retained there separately.

The isolated authority had zero players. The temporary datapack was disabled,
normal enabled packs were verified as `vanilla` and `mod_data`, the world was
saved, the server stopped, and only the created fixture directory was removed.
The authority remains stopped; disabled-pack bookkeeping may retain its removed
fixture ID. Existing Core/Generators authorities and both running native/Fabric
clients were not restarted or mutated. Both clients remain joined/render-ready;
that is continuity evidence, not live declaration-transport evidence.
