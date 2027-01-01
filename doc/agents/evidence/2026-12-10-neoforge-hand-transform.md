<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# NeoForge held-item presentation checkpoint

LOADOUT-7. The isolated Mekanism/Generators adaptation remains partial. This
checkpoint fixes cropped held tanks and generated-item visibility/material UVs;
it does not establish complete NeoForge execution or main Fabric-stack support.

## Shared rendering changes

`FirstPersonItemTransform.displayMatrix` applies the raw item display as
`T * Rx * Ry * Rz * S`, followed by geometry centering in the hand transform.
The previous `ModelDisplay.matrix` is designed around a centered block pivot;
using it here applied a second pivot and scaled the display translation.
Authored left displays and right-display fallback both receive the source
left-hand X-translation/Y-Z-rotation reflection, preserving winding.
`ArmRenderer.handPerspective` uses the source 70-degree hand FOV. The retained
hand depth compression and shader ABI remain unchanged. Source grounding is
Minecraft 1.20.4 transformed NeoForge 20.4.253 `ItemTransform.apply` and
`GameRenderer.getFov(..., false)` in the local Gradle reference cache.
NeoForge right-rotation extensions are not adapted by this checkpoint.

Generated flat items still use Minosoft's single plane, normalized from its
0.3-block dropped size with the existing 45-degree hand yaw compensation.
They require two-sided rasterization. `HeldItemRasterState` disables culling
only around a flat held mesh and restores the incoming state in `finally`.
Nonflat meshes retain their authored culling and material routing. Unit tests
cover both incoming culling states and an exceptional draw.

That visibility fix exposed a separate UV defect: `FlatItemRender` emitted
logical 0..1 UVs directly, sampling diffuse, normal and specular planes across
the packed static texture. A lavender polygon below the ingot was the normal
plane, followed by a black material plane. Each layer now uses its physical
`Texture.transformUV` mapping before entering the shared 3D vertex stream.
The focused regression first failed on the unmodified implementation, then
passed for full, reduced and identity texture regions. GUI projection uses its
existing path. No textures were regenerated or replaced.

## Verification and live boundary

Java 25 transform, material-routing, culling cleanup, physical-UV and Iris hand/
frame-state checks pass. Direct PNG checks pass for current right-hand water
(16,711 classified pixels), left-hand water (16,140), lava (20,894) and ingot
(79,699 bright neutral pixels). The candidate has zero normal-plane pixels in
the checked region; the rejected intermediate candidate has 127,776. Saved
prior cropped-water and invisible-ingot captures each produce zero target
pixels and must fail the corresponding acceptance condition. Masks exclude
inventory icons. These are bounded same-pose visual checks, not upstream
matched-pixel parity, motion qualification or human approval.

Existing saved machine, Solar, filled-icon and stationary-terrain capture
regressions pass: 37 processor captures/1,443 slots and five Solar captures/
185 slots retain their prior gates. Structural guardrails pass at 361 accepted
entries, 40 compliance rows and 43 pinned artifacts, without raising debt.

Normal managed candidate endpoint `client-85983-1-64d9d8d6` joined the isolated
25568 server at (0.5,100,-3.5), yaw 0, pitch 4, clear frozen authoritative noon,
with built-in shaders and air around the camera. Native F swaps exercised the
left tank and were reversed. Before/after upstream inventory receipts match
byte for byte: nine items, water 16,000 mB, lava 64,000 mB, tablet 107,631.4900 J,
no offhand item. Slot 0/ingot is selected at handoff. HUD/arm are visible and no
reference skin, time or weather override remains active. The main Fabric
trajectory remains joined/render-ready and separate.

Out-of-source receipts are under the configured store's `inspection/`, using
`neoforge-hand-transform-*`, `neoforge-hand-raster-*` and `neoforge-hand-uv-*`.
The last prefix contains candidate PNGs, original/restored inventory, red/green
unit logs, install/launch logs, pixel checks and guardrail output.

## Remaining integration gaps

The runtime still explicitly reports `partial`: 228 external blocks and 414
external items, 29,360 total mapped states, ten synchronized configs. Fourteen
special item renderers are unresolved: five energy cubes, atomic disassembler,
flamethrower, two free-runners variants, two jetpacks, scuba mask/tank and Wind
Generator. Five fluid tank renderers retain fallback classification because
steam opacity and custom color atlases are unsupported. Other generator menus,
tank automation, native atomic energy/cross-mod interoperability, broader
placement/mining/drop fidelity and managed NeoForge server provisioning remain
open. Mekanism is running in its isolated compatibility lane, not merged into
the main Fabric island's full stack.
