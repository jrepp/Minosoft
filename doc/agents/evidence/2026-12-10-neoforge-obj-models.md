<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: static OBJ frontend and native explicit model corners

All 127 static `neoforge:obj` definitions in the pinned IE artifact now load
through the native item frontend and CPU-bake 10,488 faces. The 31 block-model
definitions also pass the block frontend. This establishes geometry, material
reference and model-inheritance acceptance, not rendered IE gameplay or complete
support for its other model loaders.

## Native boundary and owned model publication

`ModelQuad` describes four explicit native corners with positions, UVs and
retained normal vectors, a texture reference, face direction, shade and optional
cull face. Its numeric fields and collection sizes are bounded; corner data is
copied/read-only. Namespaced `minosoft:quads` JSON keeps this representation
separate from unrelated external metadata. Explicit quads replace inherited
cuboid geometry; descendants can inherit quads and override their texture slots.
`BlockModel` and `ItemModel` retain the data and their existing JVM constructors.
`SingleBlockStateApply` prepares textures and bakes it through ordinary native
faces, including block-state rotations. UVs remain attached to their explicit
corners. Current terrain lighting still uses face directions; retained normals
do not establish arbitrary per-vertex lighting parity.

Both model frontends use `ModelData` for bounded JSON bytes/depth/strings/numbers,
duplicate rejection and root validation. They invoke owned normalization before
shared model deserialization and parent/override inheritance. The existing
`block-models` contribution family now distinguishes block callbacks and frontend
formats with private typed keys. No thirteenth global contribution family was
introduced. Existing block callbacks retain their public registration/lookup
interfaces, and normalizers use the same staged publication and quiescent
retirement. Version lookup is deferred until a format is actually claimed.

The ordinary NeoForge pack scope registers `NeoForgeObjModels` and withdraws it
with the pack. Existing Mekanism model fallbacks now recognize explicit native
geometry as well as cuboid elements, preserving resource-pack overrides rather
than replacing them with a procedural fallback. The supported artifact set and
normal three-mod activation gate are unchanged.

## Exact source frontend

`NeoForgeObjModels` recognizes the pinned 1.20.4/20.4 static OBJ model fields and
resolves geometry/material dependencies through the consumer's complete asset
stack. It does not rewrite the JAR or precompile against only its private files.
Material-slot references remain symbolic until native parent/child texture
binding. Relative/absolute material-library overrides are supported; resource
traversal paths, unsupported directives/fields, malformed indices/flags and
excessive input reject explicitly. Material grammar supports the texture-map
libraries actually shipped in these targets. An untextured material declaration
uses the upstream `minecraft:missingno` identity.

`NeoForgeObjGeometry` bounds bytes, lines, vectors, groups, libraries and output
faces, validates finite data and supports positive forward and relative negative
indices. The original bucket-wheel file contains forward UV references, so a
single-pass range check was insufficient. Three-corner faces retain the source's
repeated final corner. Five-corner faces deliberately retain NeoForge 20.4's
first-four-corner baking behavior instead of inventing a new triangulation.
Winding becomes native clockwise order, with source UV flipping and automatic
boundary cull metadata. Non-axis normals remain in the native corner data.

The standard `none` display context is now retained. It was present in the
original definitions but absent from the native display-position enum; adding
it at the end preserves earlier ordinal values.

## Original corpus and regression evidence

The artifact is official IE 11.7.0-184, SHA-256
`7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795`.
Its 127 static OBJ definitions all pass native item loading, inherited data and
CPU baking; all 10,488 faces survive texture-slot resolution. Block loading also
accepts the 31 block definitions. The source geometry files use texture-map-only
MTL data; the largest original OBJ is 156,579 bytes and 1,271 faces, within the
new budgets. The additional original Mekanism `meka_tool_left` OBJ definition
normalizes its 102 faces and accepts its unused untextured material declaration.
This protects the new generic pack registration's existing Mekanism lane.
The corpus fixture supplies an empty vanilla block parent; vanilla display defaults
and actual PNG decoding are outside this CPU check.

Integration cases prove source OBJ overrides from a higher-priority asset layer,
relative material-library overrides, inherited child texture rebinding,
untextured material fallback, duplicate registration rejection, hidden staged
registration, callable staged withdrawal and retired fallback. Pack activation
also proves the codec is installed only after publication and removed on close.
A native quarter-turn bake also verifies transformed corner positions, face
direction and attached UVs. Unit cases cover corner immutability/round trips, invalid native geometry,
ambiguous/excessive JSON, forward/negative OBJ references, triangle/polygon source
behavior, unsupported directives, invalid/nonfinite/out-of-range geometry and
input budgets. Existing model publication, ownership, vanilla block/item/variant
and Mekanism machine/model/pack cases remain green.

Java 25 root suite: 3,334 cases, 2,530 passing, 804 configured skips, zero
failures/errors. The broadened 77-case integration selection passes without
skips; final focused activation/model/ownership checks pass all ten cases after
the explicit-null geometry validation cleanup and quarter-turn check. Guardrails
cover 4,626 source files and 13 rules with unchanged 361 accepted debts; four
compliance matrices cover 41 rows and 46 pins. Raw logs use `neoforge-ie-obj-`
in the external inspection store. Dummy textures were used for the native CPU
bake: this is not a framebuffer, PNG-sampling, lighting/translucency, catalog-grade
or human-approval result.

## Remaining scope and continuity

IE's 58 callback-driven OBJ, 51 split, configurable-side, conveyor, composite,
fluid-container and other specialized model definitions remain separate work.
Source callback state, split geometry selection, explicit render-layer parity
and native interaction/formation behavior are not established by this static
corpus. A rendered three-mod Minosoft join remains unverified. Normal activation
still needs the remaining model support and declaration/revision handling.

Neither running game client nor any original authority was restarted or mutated
for this checkpoint. Both native Mekanism and the separate Fabric island remain
joined/render-ready. The running native binary predates this frontend, so those
statuses prove continuity, not adoption of the new model implementation.
