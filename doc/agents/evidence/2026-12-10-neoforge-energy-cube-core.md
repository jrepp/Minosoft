<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Energy cube world core checkpoint

LOADOUT-7, following [world cube geometry](2026-12-10-neoforge-energy-cube-world.md)
and [native cube menus](2026-12-10-neoforge-energy-cube-menu.md). World cubes now
render the source's rotating, bobbing, translucent energy core. Inventory/held
cores remain open. Mekanism activation remains partial.

## Source normalization and common rendering

`MekanismEnergyCore` translates the pinned `ModelEnergyCore` unit box, original
32x32 texture net, default tier colors and `RenderEnergyCube` pose. The source
texture is `mekanism:render/energy_core.png`, outside `textures/`. Face-local
wrapping happens before native texture-array UV scaling. Geometry has six
outward faces; source opacity is synchronized scale multiplied by texture alpha.
The pose uses block center, 0.4 scale, sinusoidal vertical motion, Y rotation and
rotation about the source diagonal axis. Its combined period is 360 client
ticks. Unit checks cover winding/net wrapping, fixed dimensions, period, bob
bounds, tier colors and invalid quantities. Source identities remain those of
the [Generators checkpoint](2026-12-10-neoforge-generators.md), including source
revision `b66db9e2592b7f848b1379521926c3e17a965223`.

`AnimatedTexturedBlockEntityRenderer` owns one retained mesh, a local-pose
callback and dynamic opacity. It handles normal upload/drop/unload, validates
finite poses/opacity and restores render state in `finally`. Empty state skips
the draw. Source names, NBT and tier rules do not enter it. It submits to the
existing translucent block-entity pass, with full-bright textured shading,
source-alpha blending, culling and depth writes. The common monotonic
`RenderAnimationClock` also backs the existing Gecko clock facade.

`TexturedModelShader` supplies a model matrix and opacity over ordinary textured
RGBA vertices. Its `TEXTURED_MODEL` scene ABI retains those values in the Iris
entity bridge. Host-state uniform contracts and local textured-model vertex
inputs now have focused owners, `IrisSceneUniforms` and
`IrisTexturedModelInputs`, rather than extending the two oversized orchestrators.
Existing Iris transformation regressions and the new ABI/unit checks pass.
Actual shader-pack pixel parity is not established here.

The new shader opts into `MATERIAL_ALPHA_FOG`. Shared texel application calls
`fog_set_translucent`, preserving material alpha while applying distance fog.
The ordinary opaque fog helper mixes material opacity into fog color and forces
alpha to one; reusing it made half-energy cores opaque. Other shaders retain
their existing fog route. The corrected normal OpenGL captures exercise the
actual common include, texture alpha, energy opacity and framebuffer blending.

## Live data updates

The initial implementation rendered chunk-load scale but missed subsequent
source changes. Original Mekanism sends those changes through
`mekanism:update_tile`, not only vanilla block-data packets. `MekanismTileUpdates`
now decodes pinned `PacketUpdateTile`: packed position and unnamed network NBT,
with a 64 KiB payload limit, bounded NBT and no trailing bytes. It consumes only
explicitly adapted cube hosts in loaded chunks. The host validates and publishes
a coherent side/scale snapshot; malformed input retains the accepted state.
Core alpha reads that snapshot without a terrain rebuild. Changed static port
selection emits the common `BlockEntityDataUpdate`; unchanged ports do not.
No client energy simulation or implicit unknown-host support is introduced.

`MekanismTileUpdatesIntegrationTest` checks scale 1 -> 0.5 -> 0 -> 1, atomic
rejection, repeated/changed port events, trailing/oversized payloads, unloaded
positions without chunk creation and receiver cleanup. Exact-JAR world/menu
regressions still cover all five tiers and all 90 world states. The texture
path is checked against the original JAR, preventing the initial incorrect
`textures/render/` lookup from returning as an accepted fallback.

## Consumer evidence and final state

On the isolated original server at 25568, an owned basic cube at (-1,100,0)
was temporarily set to all NONE ports to expose its interior. The ordinary
front port otherwise covers most of the core. Original-server commands set
4,000,000 J, 2,000,000 J, zero and full again. Captures wait for the source's
scale easing to settle. These are rendering fixtures, not obtaining/placing
or native energy-transfer evidence; the latter remains the separate menu
conservation checkpoint. The actor inventory was not modified.

`MekanismEnergyCoreCaptureIntegrationTest` uses only the final `rgba-*` captures.
It compares original opaque texture texels multiplied by Basic's source tint,
and compares half-energy texels with their blend against the actual empty
background at each pixel. This avoids confusing rotating projected area with
opacity. Full/restored/rejoined captures contain 1,233/1,297/1,423/1,578 matching
opaque pattern pixels. Half energy has 1,445 matching blended pixels and zero
opaque pattern pixels. A rejected pre-fix fog capture has zero matching blends.
Two full frames differ at 6,446 pixels inside the cube and zero outside it.
Draining reproduces the entire initial empty framebuffer with zero changed
pixels. The charged original-server state also renders after client rejoin.
These are bounded native-view gates, not upstream matched pixels or human approval.

Java 25 unit checks, core/two-module activation and rollback, exact-JAR
world/menu/update integration tests, the native
capture gate, installation and structural guardrails pass. Guardrails retain
361 accepted-debt entries, with three entries improved, 40 compliance rows and
43 pinned artifacts. Out-of-source evidence is under
`inspection/neoforge-energy-core-*`. Earlier unqualified, `live-*` and `alpha-*`
captures/logs retain the failed path/update/fog investigations; only `rgba-*`
passes the final visual gate.

Final client endpoint is `client-71023-1-b3af8069`, trajectory
`mekanism-solar-20261210`. The original basic cube is empty, default front-output
and five-input configuration restored, with no machine-slot items. All sixteen
actor items byte-match the canonical inventory receipt. Pose remains
(0.5,100,-3.5), yaw 0, pitch 4; arm and HUD are restored, menus are closed and
no time/weather override is active. The main Fabric island is preserved.

## Remaining acceptance

Charged cores for inventory, hand and dropped/display items still require a
dynamic item path. Custom tier color atlases, fluid-logged rendering, broader
shader/material parity, cube configuration controls, other special item models,
other machine menus and broad survival behavior remain open. Consolidating the
Fabric/NeoForge stack and engine-owned cross-mod energy interoperability remain
separate requirements of the full adapter goal.

## Later item-core qualification

The [charged item core checkpoint](2026-12-10-neoforge-item-energy-cores.md)
qualifies all five tiers in native inventory and first-person held views. This
advances the earlier item-core gap; broader model/material parity remains partial.
