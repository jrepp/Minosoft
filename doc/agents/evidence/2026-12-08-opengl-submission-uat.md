<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# OpenGL submission retention and natural-world UAT

LANTERN-1 / LANTERN-5 / LANTERN-6. OpenGL remains the active backend.
Full environmental/visual acceptance remains **INCOMPLETE**. User acceptance
has reported geometry popping, holes, blur and bloom; these findings remain open.

The probe submission path now consumes the GUI-independent `SceneProbeDevice`
contract, with immutable mesh inputs, fixed limits and typed residency metrics
in `render-contracts`. Terrain capture no longer imports the OpenGL engine.
Device realization, GL bindings and resource cleanup remain backend-owned.

OpenGL caches its 15 linked-program parameter locations at initialization;
no subsequent submission queries are needed. Separate ray and raster targets
retain storage, grow to bounded capacities and reuse attachments across mode
switches. Sampler parameter assignment occurs per request rather than per mesh.
This removes repeated driver lookup/allocation work from diagnostic submission;
it does not establish a whole-world frame-rate gain or change terrain culling.

Real-GPU checks retain the independent opaque/cutout/translucent/foreground
comparisons and removed-mesh, suppressed-draw and corrupt-depth controls. Warm
alternating requests keep two target storage allocations; one deliberate size
increase raises this to three, and returning to the smaller viewport allocates
nothing. Parameter queries remain 15; geometry uploaded during reuse is zero;
all managed GPU names retire on close. The new measurements are retained at
[submission GPU report](../../../.run/acceptance/opengl-submission-20261208/gpu/report.json).
Historical scene-probe evidence remains separate.

Validation: `compileKotlin`, six focused render-contract tests, the real-GL
control matrix and `:guardrails:check` pass. Structural checks cover 4,352
sources with existing baseline/compliance gates unchanged. No throughput or
frame-time improvement is claimed without a matched workload measurement.

## User acceptance session

The natural-world server copy is running under the existing isolated trajectory
`whole-scene-environment-20261208`, on `127.0.0.1:25566`. The source snapshot and
main/original worktrees remain untouched. Client/server readiness, active Bliss
fingerprint and near/distant providers were inspected before handing control to
the user. The configured stack includes Terralith/Tectonic terrain, Naturalist/
GeckoLib, Bliss, distant terrain and composed resource packs; the standalone
content layer still has ordinary-asset coverage gaps.

The client and server are intentionally left running for UAT. Use the same
server directory/address when querying status or stopping the owned session:

```sh
MINECRAFT_SERVER_DIR="$PWD/.run/acceptance/whole-scene-20261208/natural-server" \
MINECRAFT_SERVER_ADDRESS=127.0.0.1:25566 ./play.sh status --json
```

User-reported failures are preserved under
[UAT observations](../../../.run/acceptance/opengl-submission-20261208/uat/).
The first feedback capture is a pause-menu frame at night; it cannot qualify
world-space blur, bloom or geometry pixels. Read-only sampling confirms the
player's feet and eye cells are air and nearby chunks are loaded. Current world
rendering is 75% of framebuffer resolution. Shader-pack defaults include TAA and
bloom, with motion blur and depth of field disabled by default; active option
attribution still needs a matched gameplay capture/control. No shader options,
view distance, time, weather, camera or user controls were changed during this
feedback capture. That initial capture alone established no renderer fix.

## Gameplay reproduction and correction

The user confirmed the defects occur during gameplay. Reversible fixed-camera
controls then reproduced a renderer failure: changing only bloom triggered a
shader reload, dropping visible sections from 65 to 2 and resident columns from
341 to 41. The framebuffer exposed caves and lava through missing ground.
Restoring shader options did not repair the missing resident geometry.

Two related surface-readiness defects were corrected. Invalidation discarded
in-range hidden resident sections, including canopy sections required to publish
the visible ground. It now retains their old drawable until replacement.
Retention alone was insufficient: a cold load at the same downward camera angle
never requested the hidden canopy dependency. Direct invalidation and culled
promotion now request heightmap surface sections for in-range frustum columns,
even when section culling rejects that canopy. Empty sections and out-of-range
geometry retain their removal behavior. Iris attach/reload invalidations now
identify their resource-generation cause explicitly.

The final client was restarted against the same server/world copy, preserving
the player's exact pose. Settled bloom and TAA controls each retain **68 visible
sections and 211 resident columns**, with empty meshing/loading queues on both
sides. Checked frames show the ground present through these reloads. The
intermediate failed retention-only build remains in the evidence gallery.

The bloom-off control removes the strong halo surrounding the selection outline
and foreground hand. A new journaled `worldRenderScale` diagnostic control
compares 1446×839 (75%) with 1928×1118 (100%) without writing the quality profile;
full resolution appears sharper in this stationary view. TAA-off alone does not
qualify movement sharpness. Original shader options/fingerprint, quality scale,
time override and presentation contributors were restored. All seven runner
compensations per control completed, including per-field scale restoration.

[Gameplay gallery](../../../.run/acceptance/opengl-submission-20261208/uat/index.html)
includes original failure, intermediate failure and final bloom/TAA/resolution
comparisons, plans and raw reports. The
[verification manifest](../../../.run/acceptance/opengl-submission-20261208/uat/verification.json)
records report/image/source hashes, matched poses and restoration. Validation:
66 focused checks across terrain, pipeline, target scale and state journals pass;
structural/compliance guardrails pass without baseline changes.

The client and the existing isolated server remain running for further UAT.
These results close the reproduced stationary surface-dependency failure;
movement-route popping, temporal sharpness, preferred bloom strength and full
environmental acceptance remain open. Screenshot FPS text is not performance
evidence. No global quality defaults or persisted user settings were changed.

## Second gameplay hole: unresolved natural block models

The next reported hole selected real mossy cobblestone at (-517, 84, -813),
but its blockstate/model was absent from the standalone pack. The hole persists
with Bliss disabled. Independent loaded-world probes identify 16 missing-cube
rays with `assetResolved=false`, while adjacent resolved cubes match. This is
an asset coverage failure before submission, distinct from surface residency.

`ContentPackAdapter` version 11 emits self-contained six-face models/blockstates
for an explicit natural-cube list, only when its corresponding mapped texture
exists. Shaped/stateful blocks are not inferred from texture names; later
authored sources retain priority. Thirteen adapter/composer tests and guardrails
pass. The recomposed stack is `8b4a12fbdbe7b6f4e42698427de08368e9410e02a25c4fd292224d8941e36c63`.

After restart at the exact same pose/projection, all 16 mossy failures pass:
47 qualified matches, zero failures, 17 unqualified foliage/non-cube rays.
Production captures show the formerly missing cubes. Their day/night lighting
differs; a later clock-matched capture was excluded because the user moved.
Their new pose was preserved. Shader options and transient overrides are
restored; the updated game remains running. The missing-content inventory is
still incomplete and truncated, so this does not close general asset coverage.
See [hole 2 gallery and verification](../../../.run/acceptance/opengl-submission-20261208/uat/hole-2/index.html).

## Underwater block artifacts

At the user's ocean view (-1054.63, 65.91, -942.18), bright rectangular planes
align with a submerged wooden structure. Straight double-precision screen rays
through three bright patches enter spruce-plank voxels at (-1077,54,-961),
(-1071,54,-961) and (-1070,50,-958); all have zero block light. The active pack
has the plank texture but lacks its blockstate/model, plus several stair,
trapdoor and aquatic plant models. Reflection-disabled controls retain the
block-shaped planes. Missing opaque models exposing fluid interfaces is the
leading explanation; exact fluid-pixel attribution remains unqualified.

The bounded GPU probe produced **zero qualified samples**, not a pass: 34
numeric-boundary exits, 21 unsupported surfaces and nine bounded misses. Its
opaque-cube contract does not qualify refracted water or shaped/alpha surfaces.
Supplemental voxel rays ignore optical refraction and non-cube model shapes.
All controls preserve the camera and restore shader/presentation state. No
underwater fix was applied during this diagnosis. See the
[underwater evidence gallery](../../../.run/acceptance/opengl-submission-20261208/uat/water-bright-1/index.html).
