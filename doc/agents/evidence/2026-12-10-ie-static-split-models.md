<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: static split geometry and replicated device ownership

## Implementation boundary

All 44 static `immersiveengineering:basic_split` definitions in pinned IE
11.7.0-184 now normalize into native cell-indexed fragments. Thirty wrap ordinary
NeoForge OBJ geometry; fourteen wrap mirrored OBJ geometry. Seven dynamic split
definitions explicitly reject until their source callbacks are adapted.

`ModelFragments` owns detached immutable cell/quad mappings, bounded at 512 cells,
4,096 quads per cell and 65,536 aggregate quads. Full default geometry is required.
Shared block/item models inherit fragments and clear them on explicit replacement;
fragment and alternative declarations cannot coexist. Items bake the full default
geometry. `FragmentBlockStateApply` prepares all native alternatives; the shared
world renderer chooses a local cell through `ModelFragmentState`. Absent cell data
uses full geometry, while an unknown requested cell emits nothing, matching the
source distinction. Runtime rendering has no IE branch or foreign runtime object.

`QuadCellSplitter` partitions geometry in X/Z/Y order with bounded work and linear
position/UV/normal interpolation, re-forms quads after each axis and assigns
undeclared cells to the nearest declared cell. Record-compatible hash traversal
preserves the source's nearest-distance tie order. Final geometry uses local cell
coordinates, endpoint snapping and unculled shaded quads. Mirroring reflects
geometry/normals and face directions around block-center X and repairs winding.
This frontend translates pinned static OBJ declarations; dynamic callbacks,
arbitrary inner model formats and arbitrary NeoForge bytecode are not supported.

Seven source-owned block entity hosts select device parts using the source's
`dummy` integer or `multiblockslave` blockstate: sample drill, blast-furnace
preheater, MV/HV transformers, current transformer, Tesla coil and circuit table.
Invalid part updates preserve the previous snapshot. Hosts grant no device
storage, energy execution, wire network, interaction, formation or native simulation.

The split normalizer is owned alongside static OBJ and configurable-side frontends
in normal NeoForge activation. Device factories use the existing owned factory
family and are conditional on IE catalog identity. There remain twelve publication
families. The normal three-mod preflight remains closed.

## Original comparison and native evidence

The original artifact hash remains
`7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795`.
Source inspection uses commit `5066ce9b4e47e1732a0a4b53b78f1e3119ffecff`, including
`SplitModelLoader`, `UnbakedSplitModel`, `AbstractSplitModel`, `BakedBasicSplitModel`,
the mirror package and device offset providers.

A test-only classloader invokes the original `malte0811.modelsplitter` classes
bundled inside that hash-checked artifact. Guava 32.1.2-jre and commons-lang3
3.12.0 are integration-runtime-only dependencies for that oracle. Production does
not load or depend on the bundled implementation. The oracle receives the native
normalized geometry as input; it does not validate the preceding original
Minecraft OBJ bake or its packed-normal/atlas quantization.

For every static definition, native and original splitters agree on nonempty cell
ownership, material sets, per-material surface area and first spatial/UV moments
within the declared tolerance `0.0002 * (1 + abs(expected))`. This is a bounded
geometric differential, not proof of identical triangulation, corner ordering,
packed normals, PNG samples or pixel output. The complete corpus has 1,400
declared cells and 10,370 native fragment quads. Every cell's CPU world-render
selection emits its expected face count; missing-cell fallback and unknown-cell
empty behavior are checked. All full item models and native world assemblies bake.
The corpus fixture supplies an empty vanilla block parent, so it does not qualify
vanilla parent display defaults.

Normal blockstate loading and chunk data create the seven registered device hosts.
All 124 original blockstates produce native fragment renderers; 444 source-default,
replicated part and invalid-update selections pass, including mirrored and rotated
states. Fresh placement tests remove/recreate the block because ordinary state
changes correctly retain existing entity data. Factory retirement is checked.
Unit cases cover immutable ownership, inheritance/replacement, malformed schemas,
missing default geometry, interpolation, clumping, duplicate/out-of-range cells,
and input budgets.

Java 25 root suite: 3,338 cases, 2,534 passing, 804 configured skips, zero failures
or errors. Broadened integration selection: 81 passing, zero skipped/failed.
Guardrails cover 4,643 source files and 13 rules, unchanged 361 accepted debts,
and four compliance matrices with 41 rows/46 pins. Raw artifacts use the external
inspection prefix `neoforge-ie-split-`. Native CPU baking uses dummy textures.

## Remaining work and continuity

Original-server multiblock master/dummy offset hosts remain to be adapted for the
larger formed structures. Geometry alone does not establish formation or device
execution. IE callback OBJ, seven dynamic splits, conveyors, composite and other
specialized models remain open, as do live declaration revisions, normal adapter
adoption, rendered three-mod play and native shared energy execution.

A fresh artifact inventory also identifies 82 Core and one Generators model using
`neoforge:composite`, for which normal activation has no general normalizer yet.
This is a direct Mekanism model-coverage gap and the next priority. The external
`neoforge-mekanism-model-loader-inventory.json` pins the full inventory; a loader
count does not itself establish which model is visible in a particular scene.

Neither existing game nor any original authority was mutated/restarted. Native
Mekanism client 27246 and separate Fabric island client 27900 remained joined and
render-ready. The running native binary predates these frontends; continuity
receipts do not establish adoption or framebuffer correctness. No catalog grade
or human approval is implied.
