<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: native item-view models and Meka-Tool presentation

## Behavior and architecture

The pinned Meka-Tool declares `neoforge:separate_transforms`: a right/base OBJ
model and separate first/third-person left-hand models. Treating this as a plain
generated item lost its geometry. `NeoForgeItemViews` now converts this format
into native `minosoft:item_views`, containing a base model and choices keyed by
common display position. Each child resolves its own parents, owned normalizers,
textures, display transforms and predicates. Engine consumers retain native
`ItemModel`/`ItemRender` objects, not source model-loader objects or IDs.

`ModelItemViews` copies and validates its choices. Ordinary item inheritance
retains views; explicit geometry or sprite layers replace them, and mixed
explicit representations reject. The item loader resolves complete inline/file
graphs and exposes `prepare` for the same child/predicate preparation used by
registry loading. `ContextItemRender` handles GUI selection, while held rendering
and the shared entity-item feature select a native view before mesh caching and
transform application. Selection preserves actor predicate context through child
models. Item-display NONE now maps to native NONE rather than FIXED.

Graph boundaries include 64 reference levels, 4,096 resolution nodes and 128
internal resolution frames, plus 32 view/geometry levels, 512 counted native
item/geometry nodes, 65,536 aggregate explicit faces and 32 sprite-mask layers.
Each sprite child additionally retains the existing bounded alpha/extrusion
limits. Selection accepts 64 predicate/context wrappers and rejects 65. Texture
dependencies prepare before upload; child baking consumes registered materials.
The existing `block-models` contribution family owns and retires the source
normalizer. No publication family or source-specific engine renderer was added.

## Pinned source naming correction

The official NeoForge 20.4.253 loader bytecode calls
`ItemDisplayContext.getSerializedName()`. The 1.20.4 enum uses serialized hand
names such as `firstperson_lefthand` and `thirdperson_lefthand`. The pinned
Meka-Tool JSON instead uses `first_person_left_hand` and
`third_person_left_hand`; those authored choices are ignored by that original
loader. This was checked against the original framework artifact's class and
NeoGradle's pinned named enum source, not inferred from Minosoft's own aliases.

The generic frontend accepts the nine canonical source names and rejects unknown
or duplicate choices. The pinned pack explicitly enables enum-style aliases only
for `mekanism:models/item/meka_tool.json`. It therefore honors the authored left
model through a deliberate, resource-scoped compatibility correction rather than
reproducing the original ignored-key behavior. Alias collisions reject. This
policy ends at the adapter boundary; native item-view keys have one common form.
The original-bytecode listing and hashed source-name observation are retained
with the external inspection evidence.

## Validation and limits

Pinned-artifact tests prepare and bake the actual right/base OBJ (107 faces) and
left OBJ (102 faces), decode original PNGs, dispose static image buffers at the
upload boundary and render every native display position. Ten native positions
produce 1,060 aggregate faces; GUI projection emits 107 faces. Tests check distinct
geometry and independent authored transforms. Synthetic cases check canonical
names, the scoped alias policy, duplicate/unknown keys, child parent resolution,
actor predicates, selection-depth boundaries, cyclic preparation failure,
immutable choices, inheritance/replacement and aggregate graph limits.

Java 25 final root suite: 3,345 cases, 2,541 passing, 804 configured skips, zero
failures/errors. Launcher suite: 116 passing. Broadened integration: 94 passing
across 44 classes. Guardrails: 4,673 sources, 13 rules, unchanged 361 accepted
debts; four compliance matrices cover 41 rows and 46 mod pins. External artifact
prefix: `neoforge-item-views-`.

A separate `ItemViewProbe` client joined the existing original authority on 25568.
Inspected final-binary captures show the inventory icon and both first-person
models (`neoforge-item-views-accepted-inventory.png` and
`neoforge-item-views-accepted-held.png`). Two tagged original item-display entities
also render the left/right third-person context choices in
`neoforge-item-views-display-separated.png`; that capture uses the preceding
candidate before the selection-depth boundary correction. Their authored left
translation initially overlaid the two models, so fixture positions were spaced
farther apart. A falling-camera capture was inconclusive. One default-range
renderer was reported out of distance; the display fixtures used explicit
`view_range=4`, and default-range visibility remains unqualified.

A third-person player capture shows no held attachments. The general player
attachment path remains unavailable; successful item-view selection does not
establish equipped third-person tool rendering. Tool use, module behavior,
emissive/foil effects, original-client shader/lighting pixel parity and broader
Mekanism gameplay are also unqualified. This checkpoint establishes native item
presentation and its data boundary, not full mod execution.

The two source entity UUIDs were ownership checked and removed. Probe inventories
were cleared, probe advancements revoked, and probe clients disconnected. No
blocks were edited and the original authority was not restarted. The verified
candidate distribution is `build/install/minosoft-hot-reload/item-views-accepted-20261210`.
The native user session adopts it as generation 3; preserve that live classpath
while its client runs. Player pose, health/game mode and inventory contents are
checked across reconnect, excluding expected GUI/input/revision changes. The
Fabric/Naturalist island is observed only. Runtime hashes, final readiness and
cleanup results are retained in `neoforge-item-views-acceptance.json`. LOADOUT-7
remains open for the remaining format, behavior and interoperability work.
