<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Source glass gear and native item alpha

LOADOUT-7, following the [opaque gear checkpoint](2026-12-10-neoforge-opaque-gear.md).
The scuba mask and both jetpack item models now load with their original opaque
assemblies and source-opacity glass layers. The live special-item audit falls
from five unresolved models to two. This is rendering support, not gear gameplay.

## Common rendering boundary

`BlockVertexConsumer` gains an optional RGBA overload. Existing RGB calls remain
available; a legacy consumer rejects unsupported partial opacity explicitly.
`BlockMeshBuilder` preserves old RGB entry points, expands opaque RGB to RGBA,
and retains material alpha in the same packed vertex slot. Its typed mesh
layout and native block/flashing shaders now agree on RGBA. Existing Iris block
and hand bridges already decode this same format. Block material fog preserves
alpha; ordinary opaque output remains opaque.

`BlockGUIConsumer` retains RGBA through projection and GUI emission.
`HeldItemMaterialConsumer` routes partial material opacity into the existing
translucent hand pass, independently of the original texture's transparency.
`AlphaLayersItemRender` composes bounded finite-opacity layers with one shared
GUI projection and existing native item models. Source-alpha blending uses the
normal host path. Material alpha is quantized into the existing eight-bit RGBA
color channel; this is not a new floating-point material or blade-blend contract.

The first real hand capture exposed a distinct shader consumer:
`camera/held_item/held_item.vsh` still decoded RGB after mesh conversion. It
shifted the material alpha byte into blue and made the mask glass green.
That shader now decodes RGBA too. The rejected pre-fix PNG is retained as a
negative control. The native hand shader has no fog; world block/item fragment
shaders opt into material-alpha fog. No loader or Mekanism names enter any of
these common consumers or shaders.

## Source adaptation

`MekanismGlassGearParts` records original `ModelScubaMask`, `ModelJetpack` and
`ModelArmoredJetpack` boxes from revision
`b66db9e2592b7f848b1379521926c3e17a965223`, retaining upstream MIT attribution
and each input Java file's SHA-256. `MekanismGlassGearModels` owns exact identities,
part grouping, material opacity and source renderer transforms.

| Identity | Source boxes | Emitted faces | Glass faces / alpha byte |
| --- | --- | --- | --- |
| `mekanism:scuba_mask` | 28 | 169 | 36 / 76 (source opacity 0.3) |
| `mekanism:jetpack` | 21 | 118 | 4 / 51 (source opacity 0.2) |
| `mekanism:jetpack_armored` | 29 | 166 | 4 / 51 (source opacity 0.2) |

Armored jets replace four source thruster/fuel-tube parts using fuelZ -1.9
instead of -3. Their extra armor/light parts retain the renderer's -1 pixel Z
translation. Both jetpacks use two source wing planes; four degenerate box
faces per wing are omitted, retaining the two opposing nondegenerate faces.

The mask mouth's original UV net crosses the 128-pixel texture edge.
`MekanismJavaBox` splits that face at the repeat boundary, interpolating its
geometry and wrapping each resulting UV tile before texture-array scaling.
This produces seven mouth faces instead of stretching across unrelated array
padding. Per-axis repetition is bounded; nonfinite/degenerate data reject before
publication. Previously adapted opaque gear still passes its source-JAR gate.

Original item JSON display inheritance and explicit resource-pack replacement
priority remain intact. Exact source PNGs are prepared before texture upload;
ordinary native `BakedModel` objects and the common alpha decorator are baked
afterward. Adapter registration rolls back partial setup and owns teardown.
All contributions remain partial. Jetpack glass's source blurred sampling,
matched upstream materials/lighting, equipped armor, foil, dropped/display
pixels and complete hand framing remain separate fidelity gates. The atomic
disassembler's different premultiplied blade blend is deliberately still open.

## Verification and real client

Java 25 focused unit tests cover legacy/translucent hand routing, RGBA retention,
source three-axis transforms, mirrored nets, finite/bounded input, zero-depth
planes and cross-edge UV splitting. Fifty-two existing Iris transformer tests
pass. Exact-JAR integration verifies production model-parent loading, all three
assemblies, source resources, GUI alpha, packed GPU vertex alpha, invalid opacity/
layer bounds, duplicate/partial registration rollback and repeated cleanup.
Opaque gear, core/two-module pack activation and Fabric registry regressions pass.

The existing original server at 25568 remained running. Separate creative actor
`NeoForgeGear`, trajectory `mekanism-gear-20261210`, began with its prior four
opaque-gear fixtures. Commands explicitly granted one mask and one of each
jetpack. No blocks were changed. All seven items persist byte for byte through
client stop/rejoin. The original Solar account receives no new items.

Native Solar-menu PNGs before/after rejoin show all seven icons, with an empty
slot as the negative control. Corrected hand PNGs were inspected: mask glass
shows the platform behind it. `MekanismGlassGearCaptureIntegrationTest` rejects
the prior RGB-decoder output: the sampled hand region's green-biased pixels
fall from 30,727 to 6,363, while cyan-biased pixels rise from 40,382 to 62,734.
This is a bounded color/visibility regression check, not upstream pixel parity
or an exact opacity measurement. Model/mesh tests independently retain the
source alpha bytes. No human approval is claimed.

Final model audit: zero precise, seventeen partial fallback and two unresolved
special models: `mekanism:atomic_disassembler` and
`mekanismgenerators:wind_generator`. Broad gameplay, other machine menus,
managed NeoForge server provisioning, contribution-generation transactions,
combined-pack operation and cross-mod energy interoperability remain open.

## Handoff

The fixture client is stopped, with seven owned fixtures saved separately.
The normal Solar session is restored at endpoint `client-39841-1-d54a989a`,
joined/render-ready, creative pose (0.5,100,-3.5), yaw 0, pitch 4. Its original
sixteen-item inventory, authoritative clear noon, presentation overrides and
built-in shader state are checked against the pre-test receipts. The main Fabric
island remains joined/render-ready and unchanged.

Evidence is out of source under the configured modpack store's `inspection/`,
prefix `neoforge-glass-`: source inventory/player/substrate receipts, native
menu/hand PNGs, audit and build/test logs. Only `rgba-hand-*` qualifies the fixed
native hand shader; earlier `hand-*` files retain the rejected decoder output.

The subsequent [wind item checkpoint](2026-12-10-neoforge-wind-item.md) adds
animated rigid item geometry, fixes final GUI-mesh retirement, and records the
newer one-unresolved-model audit and restored endpoint. This document retains
its earlier mask/jetpack checkpoint identities and counts.
