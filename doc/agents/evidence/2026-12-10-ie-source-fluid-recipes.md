<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: restore pinned IE crafting fluid declarations

The complete original three-mod packet now supports optional source enrichment
for all 15 IE crafting recipes whose fluid requirements disappear from ordinary
ingredient synchronization. This is fixture-validated source normalization;
native IE activation, container capability execution and datapack authority
remain separate unfinished work.

## Boundary and ownership

`PacketDecoderRegistry` adds named registration and decoding while retaining
existing unnamed methods and owned publication/retirement. Named collections can
provide a resource identity without any external-format state in the engine.
`RecipesS2CP` offers each identified record to the owned decoder service before
its standard factory fallback. A declined decoder must leave bytes untouched.
There is no new service family or thread-local recipe context.

`ImmersiveEngineeringCraftingDeclarations.read` accepts only the official IE
11.7.0-184 JAR, 13,774,359 bytes, SHA-256
`7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795`.
It bounds archive entries, individual/aggregate recipe bytes and JSON nesting,
strings and numbers; duplicate JSON keys reject. Exact recipe IDs, serializers,
trimmed shaped layouts or shapeless positions, output identities/counts and
contained fluid conditions become copied adapter data. The fluid condition
parser is shared with the original ingredient codec decoder.

The optional declarations constructor argument on
`ImmersiveEngineeringRecipeDecoders` enables enrichment. Ordinary callers keep
existing behavior. This also handles IE recipes using vanilla crafting
serializers, such as capacitors. It checks source serializer, ingredient layout
and output before restoring conditions alongside the expanded display stacks.
Supported crafting wrappers preserve their copying/rotation/remainder rules and
clear their missing-declaration marker only after restoration. Unknown identities
and unnamed calls receive no guessed requirements.

A pinned JAR does **not** prove that a server has no datapack override. Structural
checks cannot detect a changed fluid predicate with the same layout and output.
Consequently this provider remains explicitly supplied in fixtures, and is not
registered by ordinary pack activation. Live use requires authoritative recipe
provenance or synchronized declarations before this optional source fallback can
be considered complete. No native IE preflight gate was loosened.

## Validation and observations

The exact 490,501-byte original packet and matching catalog from the
[previous checkpoint](2026-12-10-ie-recipe-packet.md) decode with and without
source enrichment. All 3,890 records consume their full unframed bytes. Fifteen
recipes acquire contained fluid demands. Semantic checks include 1,000 mB
redstone acid for the HV capacitor, creosote for treated wood and water for
concrete, with display containers retained. Invalid shaped layout rejects;
wrong serializers and absent IDs cannot claim a declaration. Closing the source
registration removes its callback. Named callbacks also retain identity across
publication views, while legacy calls receive no identity and retired callbacks
cannot run.

Java 25 root suite: 3,322 cases, 2,518 passing, 804 configured skips, zero
failures/errors. All 54 configured integration cases pass without skips, including
complete original packets, ingredient declarations, machine/pack/session mapping,
protocol publication and existing Fabric registry synchronization. External raw
receipts use `neoforge-ie-source-` under the modpack inspection store.

Both existing clients were observed joined and render-ready: native Mekanism
client PID 27246 on port 25568 and the separate Fabric island PID 27900 on 25566.
Neither client nor any authority was restarted or mutated for this checkpoint.
The running native client predates this optional source-enrichment implementation;
its status is continuity evidence, not evidence of live source restoration.
