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

# Small Survival depth and distance follow-up

## Iris `far` distance ABI

The Small Survival Bliss baseline showed a broad uncovered band between native
terrain and the distant horizon. The exact Bliss 2.1.0 pack enables
`DH_OVERDRAW_PREVENTION` by default. Its solid DH fragment discards geometry
inside `far - 32` blocks when `OVERDRAW_MAX_DISTANCE` is zero, which is also the
pack default.

Minosoft previously populated the standard Iris `far` uniform from the host
projection far plane. That plane is deliberately inflated for Minosoft's fog and
frustum calculations and was about 239.54 blocks at the reviewed pose. It is not
the native terrain distance. The dedicated server advertised an effective native
view distance of six chunks, or 96 blocks. The incorrect value therefore moved
Bliss's DH near cutoff from 64 blocks to about 207.54 blocks and could discard
the complete currently hydrated distant frontier.

Pinned Iris 1.7.2 behavior was checked from the exact cached
`iris-1.7.2+mc1.20.4.jar`, SHA-512
`3c2f88abfa60c7e46c720663511a4f2ac7c4b3f59ce9af8d0d5d2d48b109310aade0128c8e24313ee8ec46094659eac525eed7cecd6d4eb85c0822942b30cc0c`.
`CameraUniforms.addCameraUniforms` registers `far` as a per-frame integer
supplier. Its `getRenderDistanceInBlocks()` implementation calls Minecraft's
effective/clamped render-distance accessor and multiplies the result by 16.
Minosoft now follows that ABI using the server-authoritative effective native
view distance. The host projection matrix retains its independent far plane,
and the separate DH projection and `dhFarPlane` remain unchanged.

## Bliss hand lighting depth

The DH-enabled baseline also showed a pale scene-shaped imprint on the
first-person hand that was absent with DH disabled. Source inspection found that
Bliss's forward composite classified the 0.75 hand marker using the pre-hand
native depth. On a hand pixel over DH-only background, that depth remains 1.0
even though current `depthtex0` contains the hand at a depth below 1.0. The
classification therefore rejected the hand and selected DH background depth and
normals before temporal processing.

The exact-Bliss correction reads current hand depth during lighting setup,
validates the marker against current depth, and selects current depth and normals
for the forward-lighting path. The existing stale-marker guard and temporal
history rejection remain in place. Source and transformer tests establish the
depth-selection contract. Warm live DH-on/off captures and a six-block
forward/backward motion confirm a clean hand with distant geometry actively
drawing. The `current_color` semantic tap occurs at composite-family entry and
reads retained previous-frame `colortex3`; it does not identify a current-frame
lighting pass writer.

## Shared distant face winding

The warm built-in and Bliss captures both showed distant forest and isolated
terrain fragments above a broad sky-colored ground void. This common failure
preceded either shader's material logic. The shared distant artifact encoder
listed each quad's four vertices in outward-facing order, but emitted the
opposite triangle winding. For example, an UP quad's vertices produce a +Y
cross product while its former `[3,2,1, 3,1,0]` indices produce -Y. The same
inversion affected all six directions, so the geometric face opposed the packed
normal used for lighting.

Opaque world passes enable face culling. Minosoft does not override OpenGL's
default counter-clockwise front-face convention. The inverted indices therefore
culled exterior ground tops and exposed inward-facing underside or wall
fragments, which accounts for retained canopy and strips above missing ground.
The encoder now emits `[0,1,2, 2,3,0]`. Its byte baseline decodes the actual
first triangle for every direction and requires the geometric normal to have a
positive dot product with the corresponding packed normal.

## Distant water ordering

The winding repair exposed a blue water plane across native foreground trees
and land. The graph submitted distant water before native opaque terrain.
Bliss's exact `DH_translucent.fsh` samples `depthtex0` to suppress distant water
where native geometry is present. That depth was still clear at the old phase,
so the pack wrote translucent color into shared buffers without native
occlusion information.

`DISTANT_WATER` now runs immediately before `WORLD_TRANSLUCENT`, after native
opaque depth production and deferred lighting. This follows the pinned DH 2.4.4
`MixinLevelRenderer` injection at the start of the native translucent layer.
The independent DH solid-depth snapshot remains immediately after distant solid
terrain. A headless graph-ordering regression covers both depth producers and
the opaque/deferred/water dependencies; the adapter's old assertion requiring
water before opaque terrain was corrected.

## Verification

With Java 25 and the exact immutable Bliss archive configured, the complete
root unit suite reports 2,288 tests, zero failures/errors and three skips; all
204 `render-contracts` tests pass. The skipped checks require separately
configured real-OpenGL or additional external shader-pack inputs. The exact
Bliss planner check executes in this gate. The full integration suite was not
rerun for this slice; production validation uses the live Apple OpenGL client.

Focused checks also pass: 32 frame-state tests, seven hand-transformer tests,
four distant encoder tests, ten graph tests and 14 DH adapter tests. These
include the six-chunk/96-block uniform upload, all six outward face windings,
hand lighting over DH background, and native-depth-before-distant-water order.

## Live acceptance

All four changes are running in the `small-survival` creative trajectory with
Bliss and DH enabled. The restored pose is `(1.2384954965, 77,
-26.3799366729)`, yaw `67.00009`, pitch `7.7000103`, overworld, health 20.
The immutable pack view and shader options match the baseline; the final
fingerprint is `470f848b4aef17276579e132370d27989171d3b4524fe3f91794e901c019da2e`.
There are zero mounted acceptance fixtures. Captures use 1800×1000 framebuffer
pixels and 1350×750 shader-buffer pixels.

The warm final DH-on capture reports 6,154,716 submitted distant vertices,
458 selected pages, no queued builds/uploads and an effective hydrated distance
of 11 chunks. Its sampled DH depth minimum is 0.99985003, confirming that the
hand comparison includes actual distant geometry. The configured distance
remains 128 chunks; this is not full-distance streaming acceptance. Live frame
inputs report standard Iris `far = 96.0`, and the graph query confirms distant
water follows native opaque depth and deferred lighting.

- The broad sky-colored missing ground beneath distant trees is repaired in
  Bliss by the combined distance and winding corrections.
- The conspicuous blue water plane across foreground trees and land disappears
  after the water-order correction.
- The hand remains clean with DH enabled/disabled and while moving forward and
  backward across camera chunk X=0. Final sampled X positions range from
  +0.1791 to -3.9600; the server compare-and-restore returns the original pose.
- Strong dark hillside bands and a gap in the built-in renderer remain visible.
  These are separate open acceptance items. The built-in coarse-page radial
  guard can still discard uncovered portions of a partially native-owned page;
  removing it alone risks coarse surfaces intruding into native terrain. Exact
  ownership/refinement and matched lighting isolation need further evidence.
  No additional native visibility-traversal change was made.

Reviewed references and their hashes, capture state and reproduction plans are
in [the artifact record](artifacts/2026-09-07-depth-and-distance/evidence.json):

| Reference | Purpose |
| --- | --- |
| [Before](artifacts/2026-09-07-depth-and-distance/before-bliss.png) | Missing ground and hand imprint before this slice |
| [Before water ordering](artifacts/2026-09-07-depth-and-distance/before-water-order.png) | Winding repaired, foreground water plane still present |
| [Final Bliss](artifacts/2026-09-07-depth-and-distance/after-bliss.png) | Repaired ground, clean hand and foreground |
| [Final native](artifacts/2026-09-07-depth-and-distance/after-native.png) | Remaining native coverage gap |
| [Forward](artifacts/2026-09-07-depth-and-distance/motion-forward.png) / [backward](artifacts/2026-09-07-depth-and-distance/motion-backward.png) | Cross-boundary motion with clean hand and foreground |

All warm A/B probes pass their orchestration/restoration checks; those statuses
are not automatic judgments that every pixel is correct. Cold captures with
zero distant vertices were excluded. Different hydration frontiers prevent a
pixel-exact whole-frame comparison, and no performance claim is made.

Final readiness confirms parent 58903, server 58935 and client 59134 are alive,
joined and render-ready. HUD and ordinary entity/particle/cloud presentation are
restored; no time, weather, reference-hand, pass-cutoff, DH-presentation or input
schedule override is left active. Server saves and endpoint cleanup were checked
at each restart. One launch raced an unnecessary concurrent test compilation;
it failed before client startup, then succeeded after exclusive build ownership
was restored. The final full unit gate and live results above use the completed
candidate build.

## Tooling follow-up from this slice

The new restoring probes, frame-correlated captures and graph query localized
independent defects without manual GUI automation. Three observed gaps should
shape the next tooling slice:

1. Add typed range predicates or a native `terrain-ready-for-reference` query
   that requires actual draw work, sufficient hydrated distance and a stable
   generation. Empty queues alone accepted several visually empty cold runs.
2. Name semantic captures by exact producer boundary and logical resource.
   `current_color` currently reads retained `colortex3` at composite-family
   entry; a query must distinguish that from current-frame output after a
   particular lighting pass. Add bounded requested pass/resource taps only
   where a named probe needs them.
3. Give build and launch operations one exclusive lease across agents. The
   observed compile/launch race demonstrates that informal ownership messages
   do not enforce the lifecycle invariant.
