<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Energy cube world model checkpoint

LOADOUT-7, extending [cube item geometry](2026-12-10-neoforge-energy-cube-items.md).
Original cube frames, ports and LEDs now render in the world, including live
side-configuration changes. World charged cores are covered by the subsequent [core checkpoint](2026-12-10-neoforge-energy-cube-core.md). Subsequent [cube menu evidence](2026-12-10-neoforge-energy-cube-menu.md)
adds the main storage/charging view for all five tiers.

## Shared boundaries and source normalization

`ContentBlockEntities` registers explicit source-owned data hosts by block
identifier. `SessionContentBridge` materializes an `EntityContentBlock` only
for those registrations, preserving the source's interaction declaration.
Existing plain and Gecko routes remain the fallback choices. This does not
turn every remote wire identity into implemented block-entity behavior.

`BlockModelContributions` supplies a source-owned normalization callback before
ordinary texture preparation and model baking. The callback sees a parsed
state-model selection; unregistered blocks pass through unchanged. Both new
registries invoke callbacks outside their locks and remove entries by registration
identity. Focused red/green tests prove that repeatedly closing an old handle
cannot remove a newer registration with the same owner and callback object.

`VariantPartsBlockStateApply` prepares and bakes a fixed assembly plus bounded
part alternatives. `VariantPartsBlockRender` selects those parts from entity
state, validates every selector before emission, and retains native face
culling, lighting, AO, materials and GUI projection. It conservatively declines
fixed side-occlusion metadata because the chosen geometry can change. These
classes contain no NeoForge or Mekanism names, config keys or side rules.

`MekanismEnergyCubeGeometry` now normalizes the original custom JSON once per
preparation call for both item and world paths. Its byte/group bounds are
retained, with finite coordinate, rotation and UV checks. The world adapter
copies the original state rotations and texture mappings onto the normalized
frame and part variants, reusing six prepared orientations across fluid-logged
states. Explicit resource-pack element models bypass custom decoding.

`MekanismEnergyCubeBlockEntity` accepts reduced source tags:
`componentConfig.config0` and finite `scale` in 0..1. It publishes a coherent
snapshot only after validation and preserves omitted fields during partial
updates. World ConfigInfo supports INPUT, OUTPUT and INPUT_OUTPUT; other saved
DataType values lack slot info and render inactive. That differs intentionally
from item-side classification. The existing native block-data update event
invalidates the section mesh when side data changes. No client machine
simulation is introduced.

## Tests and live evidence

The exact two-module JAR/catalog fixture exercises normal block-state loading,
shared texture preparation/baking, state-owned entity creation and chunk data
application. All five tiers and 18 states each pass: six orientations times
empty/water/lava logging. Active models emit 222 faces, inactive models 156,
and a partial one-side update 167. Lit front LED vertices reach the correct
physical side for every facing. Invalid array lengths, nonfinite scale and
nonfinite geometry are rejected; invalid updates retain the last good model.
Explicit geometry and registration cleanup are checked.

Item/fluid model and core-only/two-module activation/rollback regressions pass.
Shared block-model tests pass. Content interaction and the opt-in authoritative
core catalog regression pass, retaining native identities and all remote state
mappings. Guardrails remain at 361 accepted entries, 40 compliance rows and
43 pinned artifacts without raising debt.

The normal client joined the isolated 25568 server at the recorded pose
(0.5,100,-3.5), yaw 0, pitch 4. A conditional original-server command placed an
owned basic cube into verified air at (-1,100,0), facing north, fluid logging
empty and default front-output/five-input configuration. This is a placement
fixture, not native obtain/place/break/drop qualification. The frame and ports
appear through normal chunk rendering with built-in shaders.

Original-server `data merge block` updates set every port to NONE. Without
moving the camera or reloading chunks, the ports disappear while the frame
remains. Save/client stop/rejoin preserves NONE and reproduces the open frame.
Restoring front OUTPUT/five INPUT redraws the ports. PNG checks report 3,815
classified green front-port pixels active/restored versus 22 inactive/rejoined;
whole-cube green pixels are 5,508 versus 1,584. The prior air control yields zero.
Existing machine, tank, hand and stationary-terrain screenshot gates still pass.
These bounded stills do not claim upstream matched pixels, motion fidelity or
human approval.

The final installed candidate rejoined as `client-17887-1-7ded3221` and passes
the same active frame/port pixel gate, with no generation errors or block-model
load failures. All sixteen inventory items match the prior receipt byte for byte. The owned
cube remains as a demonstration block with its default configuration. Arm
suppression used during captures is restored; no time/weather override remains.
The main Fabric island remains separate, joined/render-ready and unchanged.
Out-of-source receipts use `inspection/neoforge-energy-cube-world-*`: exact
placement ownership JSON, server data/save receipts, player/substrate samples,
PNG captures, regression/install/launch logs and guardrail output.

## Remaining work

Item-core animation, broader alpha/emissive parity, fluid-logged contents, cube configuration controls,
energy interoperability and broader gameplay fidelity remain open. Item audit
classification stays partial, with nine other special item models unresolved.
The new world host retains synchronized scale for subsequent core rendering;
accepting the field alone does not render or simulate stored energy.
