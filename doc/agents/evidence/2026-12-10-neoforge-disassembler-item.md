<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Native atomic disassembler item checkpoint

Workstream: **LOADOUT-7**. This closes the last unresolved special-item model
identity in the two-module reference pack. It does not establish full Mekanism
gameplay or upstream pixel parity. The current audit is zero precise, nineteen
partial contributions and zero unresolved special-item identities.

## Source boundary

Pinned Mekanism `b66db9e2592b7f848b1379521926c3e17a965223`, version
10.5.20.41, NeoForge 20.4.253. `MekanismDisassemblerParts` retains the original
MIT notice, source-file hash and sixteen box definitions from
`ModelAtomicDisassembler.java`. The source renderer's outer center/180-degree
Z transform, 64×32 box UV net, eleven body parts and five blade parts become
ordinary native faces: 66 opaque body faces and 30 blade faces. The original
`render/atomic_disassembler.png` and item display transforms come from the exact
prepared JAR. Explicit resource model replacements retain priority.

`MekanismJavaBox` now accepts bounded, finite nonnegative deformation. Source
`bladeFrontLower` inflation is 0.01 model pixels; vertex positions expand while
the undeformed UV net remains unchanged. No original Java renderer is loaded.

The source `BLADE_TRANSPARENCY` uses RGB `ONE, ONE_MINUS_SRC_ALPHA`, with blade
opacity 0.75 (191 in the native alpha byte). Treating it as ordinary glass would
attenuate its source RGB again. `MekanismDisassemblerModels` supplies this
material through common item parts. Source-specific names and rules remain in
the NeoForge adapter.

## Common rendering contract

`AnimatedPartsItemRender` owns an immutable bounded blend list alongside its
rigid parts and poses. A static part uses identity pose and revision zero.
`RetainedItemParts.drawMaterials` passes the part blend to ordinary held/entity
consumers while retaining mesh ownership and the existing draw API. Held draws
change the blend function without resetting the surrounding translucency state;
entity draws restore their layer state in `finally`.

`PremultipliedTexture` reserves texture ID bit zero for GUI material metadata;
array bits 28–31 and layer bits 12–27 remain unchanged. Other native texture
consumers ignore these low reserved bits. The GUI retains its six-float vertex
ABI and per-element cache layout. Its fragment shader converts ordinary
straight-alpha output to premultiplied RGB; source-one materials retain their
RGB. The GUI uses `ONE, ONE_MINUS_SRC_ALPHA` for both kinds in the same mesh.
GUI fading scales source-one RGB separately from source material opacity.

This qualifies the source RGB blend convention and alpha through native
materials. Equipped effects, foil, source eyes-shader lighting/fog/depth parity,
and disassembler tool behavior remain unqualified. Existing glass/gear fidelity
limits continue to apply. No additional performance or global memory-lifecycle
claim is made.

## Verification

- `MekanismJavaBoxTest`: deformation changes geometry without changing UVs;
  NaN, infinity, negative and excessive deformation reject. Existing box, plane,
  mirror, pose, repeat-edge and bounds regressions pass.
- `MekanismDisassemblerModelsIntegrationTest`: exact JAR through production
  item loading, source texture size/display, registration ownership/duplicate
  rejection/repeat close, replacement priority, 96 finite projected faces,
  separate alpha/blend routing, exact texture-ID preservation, six-float cached
  vertex layout, GUI fading, retained upload/draw/teardown and blend-list bounds.
- Wind/glass models, core/two-module pack activation/rollback, native machine
  screen caching and retirement, item-feature predicates and Fabric registry
  synchronization regressions pass.
- `MekanismDisassemblerCaptureIntegrationTest`: real OpenGL inventory, held,
  dropped and rejoined views contain the source cyan blade and orange body.
  Menu color counts are 168 cyan/46 orange; held 29,854/48,227; settled dropped
  region 176/1,609. These are presence checks, not upstream pixel parity.
- Seven prior gear icons, including ordinary glass, retain exact pixels after
  the GUI output change. All static Solar inventory pixels also match exactly.
  The first whole-inventory comparison correctly detected 530 differences;
  investigation found 177 water and 353 lava pixels, all inside the two animated
  liquid interiors and matching their fluid color predicates in **both** frames.
  The final gate checks that every other inventory pixel remains unchanged.
- Java 25 compile/install and structural/compliance guardrails pass without a
  baseline increase.

## Native fixture and restoration

The original Generators server at 25568 stayed running. Separate creative actor
`NeoForgeGear` began with its eight retained gear/wind fixtures. An explicit
original-server grant added one Atomic Disassembler in slot 8. Native Q removed
exactly that item and created the original-server item entity. Native walking
recovered it. Its complete nine-item inventory survives client rejoin byte for
byte. This is granted-fixture rendering/drop/pickup evidence; acquisition,
crafting, charged tool operation and mining behavior are not qualified.

The fixture client is stopped, selected slot 0 and pose restored to
(0.5,100,-3.5), yaw 0, pitch 4. The normal Solar client is restored at endpoint
`client-90717-1-5ebc19ea`, joined/render-ready, original creative pose, sixteen-item
inventory, clear authoritative frozen noon, no presentation overrides, built-in
shaders and no GPU allocation tracing. The main Fabric crescent island remains
separately joined/render-ready. No world blocks were changed.

The [previous wind checkpoint](2026-12-10-neoforge-wind-item.md) describes retained
animation and the independently traced GUI ownership fix. Other machine menus,
placed-model fidelity, survival acquisition/crafting, managed NeoForge server
provisioning, complete contribution-generation transactions, a combined
Fabric/NeoForge pack and cross-mod energy interoperability remain open.

Out-of-source receipts are under the configured modpack store's `inspection/`,
prefix `neoforge-disassembler-`: acceptance JSON, exact inventory/player/shader
receipts, final model audit, native PNGs, focused test logs and guardrail output.
No human approval is implied by this agent-run validation.
