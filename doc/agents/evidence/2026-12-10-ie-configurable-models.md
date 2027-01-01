<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: configurable-side models through shared native alternatives

## Boundary and implementation

The pinned IE 11.7.0-184 `conf_sides` frontend now translates its four naming
schemes into shared model parts. All eight original definitions (four capacitor
tiers, pump bottom, fluid placer and two barrels) use six groups of three face
alternatives. Particle texture, source item transforms, attached UVs, clockwise
native corners, face normals and directional culling survive normalization.
The frontend preserves the declared render-type hint; exact material-layer and
lighting parity remain unqualified.

`ModelPartVariants` is a source-independent immutable model description, bounded
at 64 groups, 16 alternatives per group and 4,096 aggregate faces. It validates
and detaches default selections, nested lists and JSON data. `BlockModel` and
`ItemModel` preserve inherited alternatives and clear them when explicit geometry
replaces the parent. Ordinary item loading bakes default alternatives; ordinary
blockstate loading composes existing `VariantPartsBlockStateApply` and
`VariantPartsBlockRender`. A generic state interface supplies world selections.
Weighted blockstates now accept any native `BlockRender` and conservatively
avoid fixed occlusion if any alternative cannot supply it.

`ImmersiveEngineeringSideState` translates the pinned source's per-side capacitor
integers, pump/barrel integer arrays and placer compound into detached native
selections. Defaults include the creative capacitor's six output sides. Candidate
validation precedes publication, so malformed updates preserve the last good
snapshot. `ImmersiveEngineeringSideBlockEntity` hosts only replicated appearance;
it grants no local storage, fluid simulation, capability or energy execution.
Its eight factories use the existing owned block-entity contribution family.

The normalizer is owned by ordinary NeoForge pack activation alongside the static
OBJ frontend, through the existing model contribution family. IE factories are
conditional on the catalog's IE identity. The normal three-mod preflight still
rejects IE; this checkpoint does not loosen its unsupported-content gate.
There remain twelve publication families.

## Evidence

Original artifact SHA-256:
`7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795`.
Source inspection uses commit
`5066ce9b4e47e1732a0a4b53b78f1e3119ffecff`, particularly
`ModelConfigurableSides`, `ModelUtils`, `IEEnums` and the relevant block entities.
The integration fixture checks the artifact hash and verifies every referenced
original texture path exists. All eight item models CPU-bake six faces each;
all 144 individual alternatives CPU-bake one face each with dummy textures.
The fixture needs no empty vanilla parent for these eight definitions.

A native session imports the original login catalog
`d987fa99564cfa9019b1bca1d8dc1c2b63f95b361c79fa22538f24a999c736b4`.
Normal chunk entity data creates the registered capacitor host; world rendering
emits the six expected original texture objects for NONE/INPUT/OUTPUT selections.
An invalid update preserves them; weighted blockstates emit the same selections.
Staged normalizer invisibility, retirement, child inheritance, schema budgets,
source defaults and detached NBT inputs have dedicated checks. Geometry checks
also assert exact UP corner/UV correspondence and clockwise winding on all faces.

Java 25 root suite: 3,336 cases, 2,532 passing, 804 configured skips and zero
failures/errors. The broadened integration selection passes 79 cases without
skips. Logs and continuity receipts are stored outside the checkout under the
inspection prefix `neoforge-ie-sides-`. CPU texture identities and original PNG
path existence are distinct from decoding/sampling PNGs, framebuffer validation,
catalog grading and human approval.

## Remaining scope and continuity

This is adapter and native CPU evidence. No rendered IE session has adopted the
implementation. IE callback OBJ, split geometry, conveyors, composites and other
specialized models remain open, along with in-world declaration revisions,
normal activation adoption, multiblock formation, interaction and shared energy
ports/conversion/rate policy. Capacitor appearance does not prove FE/J transfer.

No running client or source authority was mutated or restarted. Native Mekanism
client 27246 and the separate Fabric island client 27900 remained joined and
render-ready. The running native binary predates these model changes; readiness
receipts establish continuity only.
