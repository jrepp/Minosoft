<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: composite models adopted by native Mekanism play

## Model boundary

The ordinary NeoForge adapter now owns a `neoforge:composite` frontend alongside
static OBJ, configurable-side and split frontends. It translates named children,
visibility and item pass order into native `ModelAssembly` data. Child models
retain independent texture namespaces, parent inheritance, geometry, AO and
orientation. Composite world rendering emits children in declaration order;
item rendering uses its separate, possibly repeated pass list. Root display is
applied once to the complete item assembly. There remain twelve contribution
publication families; the frontend shares existing model publication/retirement.

`ModelAssembly` detaches maps/lists and bounds components (64), item passes (256),
recursive depth (32), expanded model work (4,096) and both geometry/pass face work
(65,536). Child geometry must be finite and within the native coordinate budget.
Assemblies, alternatives and fragments are mutually exclusive native composition
forms. Explicit geometry clears inherited composition; explicit empty elements
now mean valid empty geometry rather than an omitted definition.

`BlockLoader.loadInline` resolves inline native child declarations through the
consumer asset stack and owned normalizers. `loadReference` preserves the exact
model reference path, including paths outside `block/`; public `loadBlock` retains
its block-name convenience. Parent/component traversal is bounded and rejects
cycles before publication. The allocation-based model test fixture now initializes
that traversal state explicitly. `ItemLoader` uses the same child resolver, and
`ItemModelPrototype` accepts shared block-state applies so assembled items use the
same native bake as world geometry.

One original child, the Quantum Entangloporter core, uses centered XYZ rotation
`[45,0,-45]`. The frontend converts that exact transform shape into bounded native
`ModelOrientation`; quaternion-compatible Rx*Ry*Rz order acts about the center.
Cuboid and explicit quad baking preserve attached UVs while orienting positions
and lighting directions before blockstate rotation. Oriented geometry declines
fixed culling/occlusion. Other NeoForge affine transforms and assembly-root
orientations are explicitly unsupported. Child render-layer hints continue to
have the native material pipeline's limitations; exact original layer, lighting,
normal packing and translucent pass parity are not established.

The corpus also exercises models extending beyond a single block, notably the
Seismic Vibrator item. Such faces now decline single-block occlusion properties
instead of constructing invalid bounded face properties. Existing side culling
checks pass; the standalone weighted-model fixture now prepares its own dummy
texture render data rather than relying on another test to initialize it.

## Pinned corpus and checks

The exact existing Core/Generators preflight pins are unchanged; IE remains
`7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795`.
The pinned NeoForge 20.4.253 `CompositeModel` and `TransformationHelper` sources
establish child texture scope, parent resolution, component visibility, pass order
and XYZ quaternion order. Production executes no upstream NeoForge Java code.

All 87 original composite definitions load through the native item and model
loaders: 82 Core, one Generators and four IE. Their 174 direct children CPU-bake
and emit all 4,150 expected world faces. Item assemblies also bake. The corpus
uses an empty vanilla block parent and dummy textures, so it does not prove every
vanilla display default, PNG sampling or framebuffer outcome. Original IE OBJ
children use the already-qualified static OBJ normalizer.

Synthetic integration cases verify independent child texture binding despite a
conflicting outer texture key, exact paths outside `block/`, item passes distinct
from world order, root display, centered child rotation and attached UVs, cycle
rejection/recovery, staged publication, duplicate registration, visibility,
invalid transforms/order/schema and retirement. Unit cases cover immutable native
assembly data, inherited composition/replacement, bounds, recursive budgets and
analytical centered XYZ rotation.

Java 25 root suite: 3,340 cases, 2,536 passing, 804 configured skips, zero failures
or errors. The broadened integration selection passes all 84 cases without
skips; the additional focused side-culling/weighted selection passes 12 cases.
Guardrails cover 4,651 source files, 13 rules and unchanged 361 accepted debts;
four compliance matrices cover 41 rows and 46 pins. Logs use the external
inspection prefix `neoforge-composite-`.

## Running native adoption and restoration

Unlike the preceding CPU-only checkpoints, this implementation is adopted by a
running native client. The old native client 27246 was gracefully stopped after
recording its exact endpoint, pose, inventory, source authority state and shader
settings. The same `mekanism-solar-20261210` trajectory rejoined the unchanged
Core+Generators authority at `127.0.0.1:25568` with client 45360/parent 45178.
The running JAR and frontend class digest are recorded in
`neoforge-composite-runtime-artifact.json`. The handshake negotiated successfully,
with 24 registries, 29,360 mapped states, ten configs and no failure.

`neoforge-composite-quantum-clean.png` is an inspected native framebuffer capture
of an original Quantum Entangloporter both placed in the world and held in the
player's hand. Its frame, textured panels and cyan internal core are visible.
This proves a concrete composite consumer path using decoded original textures;
it is not pixel parity for every composite or a shader/material fidelity grade.
The unchanged camera pose is `(0.5,100,-3.5)`, yaw `36.635925`, pitch `1.8070312`.

The temporary block occupied previously verified air at `(-2,100,-1)`. Cleanup
compared the owned block/item identities, restored the cell to air and restored
hotbar slot zero to one iron ingot. The fixture newly awarded Quantum Entanglement;
that one advancement was revoked after removing the fixture item. All three
sampled fixture cells are air, and native inventory slots plus full source
inventory NBT exactly match the pre-reload snapshot. The selected slot remains
zero. Solar/smelter source energy remains at the prepared baseline 96,000/20,000 J.
The player pose, health, creative mode, frozen noon, clear weather, ordinary
presentation and 25-pass built-in shaders match the recorded baseline. GUI
reference preparation retained the HUD and left every reference suppression false.
No presentation-time/weather override was introduced.

The separate primary Fabric/Naturalist island client 27900 remains joined and
render-ready and was not mutated or restarted. The two original authorities and
stopped isolated three-mod reference authority were not restarted. The new native
Mekanism client intentionally remains running with the new implementation.

## Remaining goal scope

The complete mod is still partial. Other source model families include fluid
containers, separate transforms, Robit/data-based/transmitter models and item
layers; their specific existing adaptations do not establish universal coverage.
IE callback models/dynamic splits, formed multiblock offsets, declaration revision
handling, normal three-mod adoption, interaction/formation and native shared
energy execution remain open. The IE artifact gate is unchanged. This checkpoint
establishes the 83-model Mekanism composite gap and one real rendered consumer
case; it does not claim a complete full-mod-stack session, original runtime
execution, catalog approval, human approval or a performance improvement.
