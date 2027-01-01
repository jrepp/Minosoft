<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: native masked fluid-container items

## Behavior and boundaries

The pinned Core/Generators artifacts contain 22 `neoforge:fluid_container` bucket
models. Mounting their framework parent alone did not interpret their contents.
`NeoForgeFluidContainerModels` now translates the source loader into the common
`minosoft:sprite_layers` item description. Original fluid identity, still texture,
tint, emission, gas-flip and cover semantics remain at the adapter edge.
`MekanismFluidMaterials` records the 22 pinned declarations; native rendering has
no Mekanism or NeoForge branch. The existing owned model normalizer family
publishes and retires the frontend alongside other external formats.

Common `ModelSpriteLayers` owns copied, bounded material/mask layers, particle and
flip data. Ordinary item inheritance resolves parent textures and display values;
explicit geometry replaces inherited geometry. Predicate-selected replacements
win over sprite geometry. `SpriteMaskGeometry` extrudes nontransparent pixel
unions with front/back and boundary side walls, preserving sprite coordinates and
source layer depths. Native sampled materials supply tint, alpha and full-bright
behavior. Optional unresolved symbolic layers disappear; unsupported declarations
reject instead of silently claiming support.

Dependencies register before texture upload. Requested `TextureAlphaMask` snapshots
are captured during ordinary texture loading, before GPU upload releases static
image buffers. Only a bounded alpha union survives, rather than retaining the
original image. All animation frames contribute. Snapshots own their pixel array;
readers receive copies. Model baking binds existing uploaded materials and never
allocates late textures. This lifecycle was corrected after an isolated real
client exposed a null image buffer that the initial CPU fixture retained. The
fixture now releases static buffers exactly at its upload boundary.

Bounds include 32 layers, texture dimensions 1..256, at most 256 animation frames,
2,097,152 sampled pixels per mask and assembled item, 16,384 occupied pixels per
layer, and 65,536 aggregate faces. Unknown fields, malformed resource references,
invalid color channels/depths, and mixed explicit geometry reject.

## Checks

Pinned-artifact integration checks decode original framework masks and mod fluid
PNGs with the native reader, combined with the existing generated consumer bucket
shell/water textures. This does not attribute generated consumer textures to
Mojang. All 22 items bake and CPU-render after simulated upload and image disposal:
1,628 fluid faces, 9,196 total faces, one emissive bucket. The original 16x16 mask
has 24 occupied pixels. Fifteen source chemical-enum colors/light/density values
are independently checked using a test-only isolated original-class loader;
production executes no original mod code. The other seven declarations are
pinned source registrations.

Synthetic behavior cases exercise animated alpha union, cover selection, gas
flip, emission opt-out, tint, predicate replacement and unsupported input
rejection. Small unit cases check immutable definitions, schema/inheritance and
extrusion boundaries. Logs and runtime observations use external inspection
prefix `neoforge-fluid-sprites-`.

Java 25 final regression: 3,343 root cases (2,539 passing, 804 configured skips),
116 launcher cases and 90 integration cases, zero failures/errors. Guardrails:
4,663 sources, 13 rules, unchanged 361 accepted debts; four compliance matrices,
41 rows and 46 mod pins. The hand-transform regression checks sprite-facing yaw
without the legacy flat-quad scale. Predicate wrappers preserve both semantics.

An isolated distribution under `build/install/minosoft-hot-reload/fluid-sprites-20261210`
joined the existing original Core/Generators authority using separate account
`FluidProbe` and trajectory `mekanism-fluid-assets-20261210`. The native GPU
capture `neoforge-fluid-sprites-inventory-final.png` visibly contains all 22
colored buckets. `neoforge-fluid-sprites-held-final.png` shows the heavy-water
bucket with its extruded shell and dark-blue contents at corrected hand scale.
An initial real capture exposed legacy flat-quad rescaling on native extrusions;
the common item interface now distinguishes sprite-facing yaw from flat mesh
coordinates. A later dark capture was caused by the falling probe entering terrain;
teleporting only the probe above terrain resolved that fixture issue.
These captures establish visible rendering, not source-client pixel parity or a
performance comparison. Other catalog slots remain visibly missing and require
further model support. Original shader/lighting fidelity is not fully qualified.

The probe inventory was cleared and the probe disconnected. No blocks were edited.
Existing user clients were not restarted; the native user's pose and inventory
match their preceding observations, and its running JAR hash remains unchanged.
The Fabric/Naturalist island remains joined/render-ready. Exact candidate and
preserved-runtime hashes, artifact hashes and checks are retained externally in
`neoforge-fluid-sprites-acceptance.json`.
This checkpoint does not establish arbitrary NeoForge Java execution, native IE
activation, complete Mekanism machinery, formed multiblocks or native cross-mod
energy interoperation. The separate user client predates this implementation;
its running classpath is preserved through an isolated candidate distribution.
