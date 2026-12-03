<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.

  This program is distributed in the hope that it will be useful, but WITHOUT
  ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
  FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

  You should have received a copy of the GNU General Public License along with
  this program. If not, see <https://www.gnu.org/licenses/>.
-->

# Shadow and Bliss fixes

Follow-up implementation to the [audit](2026-09-07-shadow-bliss-audit.md), on
`856ec1b84` plus the existing uncommitted rendering/debug work.

## Corrected contracts

- `EntityShadowFeature` draws black RGBA decals with depth writes disabled and
  polygon offset factor/units `-1/-1`. Geometry still follows the receiving
  block surface; the rasterization policy separates coincident terrain depth.
  Mesh construction now transforms logical mask UVs into the physical static
  texture layout. The generic texture vertex shader decodes all four packed
  color channels, preserving distance/height opacity.
- A frame-pinned `WorldShaderPipeline.suppressEntityBlobShadows` capability
  suppresses the native feature whenever Iris owns an enabled shadow view,
  matching the pinned Iris shadow-renderer policy. Native rendering and packs
  without an enabled shadow view retain blob shadows. Registry tests cover
  provider removal during a frame and the subsequent native generation.
- The dedicated `ENTITY_SHADOW` state ABI retains clamp/no-mipmap semantics
  through Iris program replacement. Both native and Iris mask samplers read
  LOD zero and clamp half a texel inside the static array's diffuse third.
  Normal/specular companion rows cannot bleed into out-of-range projected UVs.
- `IrisShadowVertexInputs` adapts the retained block, flashing-block, flame,
  skeletal, lightmapped-skeletal, and player attribute layouts into the same
  authored shadow vertex body used for terrain. It preserves model/skeletal
  transforms and player visibility/inflation state. The bridge no longer
  invents a radial distortion, depth compression, or pack varyings. Exact
  Bliss's `BiasShadowProjection` and `z / 6` now apply to all six routes.
- Generated compatibility content version 4 emits a black alpha shadow mask.
  The higher-priority source was fixed in the adjacent `content-forge` checkout:
  `producers/raster/shadow-mask.mjs` emits a deterministic 64×64 soft black mask,
  and the shared texture-core wrapper always routes the exact shadow target to
  that recipe. Bulk and reference-closure generation cannot replace it with
  a generic block tile. A focused `--target` synthesis command regenerated the
  affected output, followed by the normal provenance publisher and launcher
  composition. No content-addressed cache files were hand-edited.

## Asset identity

The selected Small Survival resource profile now uses standalone fingerprint
`902a794e39ab982fbc6cc356b91fbc13e5a8db01e1c5895ed3553f0a505b45f2`.
The source output and composed winning `assets/minecraft/textures/misc/shadow.png`
match SHA-256
`2766bd0a0427e9c6dc975a2db2b0517dcca840551e0cb41a8f82d6c1226a73f5`.
The mask has zero RGB, transparent borders, and a symmetric soft alpha center.
The original opaque patterned tile remains only in historical immutable views.

The managed pack remains
`63bc96772499560070c42c4b2a4408abfd7dd1bfc727d981261b1fe05c8e7cd5`;
exact Bliss archive identity is recorded in the audit.

## Verification

All commands used Java 25 on Apple OpenGL 4.1.

- The full root `:test` run passed with no failures. Focused transformer,
  planner, pipeline-registry, and entity-effect tests also passed.
- `OpenGlIrisShadowParityTest` compiled the installed Bliss shadow source for
  terrain and all six retained caster ABIs. Transform feedback compared all
  clip components at 108 caster samples spanning near/edge positions, two
  depths, and three model translations; tolerance is `1e-5`. An independent
  assertion checks authored `z / 6`. The same GPU test checks compact sampler
  slot remapping, center alpha, all four out-of-range UV directions, bright
  companion rows, and an authored mip bias of 10.
- `:render-contracts:test` passed (204 tests), `:play-util:test` passed
  (72 tests), and `assemble` passed. `GeneratedContentPackTest` checks black
  mask color as well as the existing shape/alpha contract. The content-forge
  shadow-mask tests passed (2 tests).
- Full `:integrationTest` reported 2,209 completed, 23 failed, 119 skipped.
  Failures are in `InputManagerTest` and `BindingManagerTest`: their existing
  test fixtures leave `InputManager.physicallyPressed` null. The shadow
  integration tests passed. These input sources and fixtures were not changed
  by this fix.

Reproduce the GPU gate with `MINOSOFT_OPENGL_IRIS_TARGETS_TEST=true` and
`MINOSOFT_BLISS_TEST_PACK` pointing to the pinned archive:

```sh
./gradlew :test --tests '*OpenGlIrisShadowParityTest' \
  --tests '*IrisLegacyShaderTransformerTest' \
  --tests '*IrisShaderPackPlannerTest' \
  --tests '*ShaderPipelineRegistryTest'
./gradlew :integrationTest --tests '*EntityRenderEffectFeatureTest'
./gradlew :render-contracts:test :play-util:test assemble
```

## Live acceptance and handoff

The run started and ended with no parent/client/server, external client, or
open server port. The normal launcher composed the new view and started the
existing Small Survival world. No blocks, entity authority, server level, or
shader options were edited. World simulation advanced normally while running.
An initial generation exited before the A/B probe; the second generation was
resolved explicitly (`client-43096-1-aa717799`, `server-33974-1-c23f7294`).
A stale-pose compare-and-restore rejected without overwriting the new pose;
subsequent probes used the current generation's recorded pose. Early probe
schema errors were corrected before the successful run.

The loaded camera volume contained 72 air blocks, zero unloaded cells, and
full sky light. No content fixtures or material-animation fixtures were active.
The GUI overlay was cleared before captures. The checked view used overworld
position `(-20.9804040622, 82.2271515297, -169.3347785166)`, yaw 52, pitch 18,
creative mode, health 20, presentation time 6000 and clear weather. Entities
were enabled; HUD, clouds, particles and arm were suppressed for the captures.
Five non-player entities were renderer-visible. Terrain includes full blocks
and stepped receivers.

The [Bliss capture](artifacts/2026-09-07-shadow-bliss/bliss.png) and
[native capture](artifacts/2026-09-07-shadow-bliss/native.png) show no patterned
shadow tiles. Live Iris compiled 79 scene programs and seven shadow scene
programs (six retained caster routes plus DH), with empty rejected/fallback
scene maps. The probe completed successfully and all five compensations
restored. Iris enabled state and fingerprint
`470f848b4aef17276579e132370d27989171d3b4524fe3f91794e901c019da2e`
were restored; the recorded baseline yaw/pitch `-44.290222 / 4.0148363` and
position matched afterward. Presentation time/weather and transient reference
fields were restored before the launcher gracefully stopped both processes.
The intentional persistent change is selection of the corrected content view.

[Durable evidence](artifacts/2026-09-07-shadow-bliss/evidence.json) includes
framebuffer hashes, shader generations, pose, route lists, and restoration.
These are reviewed stills and targeted GPU contract checks. Mob motion was
not frozen, and this is not a temporal z-fighting benchmark or second-driver
qualification. Existing hillside/LOD appearance work remains separate.
