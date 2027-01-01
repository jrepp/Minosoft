<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Environmental and far-terrain acceptance — LANTERN-1–6

Established 2026-12-07 against source `6789839a14bb3be3ed85d1d307f44cc1f2ec0698`.
Primary deliverable: LANTERN-5; scene definition feeds LANTERN-1, pack comparison
LANTERN-2, water LANTERN-3, performance LANTERN-4 and native fallback LANTERN-6.
The [grounding map](../areas/05-environmental-rendering.md) describes owners,
program routes, distance semantics and depth boundaries.

This is a **target acceptance specification**, not a new passing run. Existing
checks are mapped below, but no row is closed by this audit. A historical pass
retains its original commit, driver, pack and scene scope. The GeckoLib ledger
supplies the useful separation between reference controls, production draws,
live pixels and compatibility claims; its results do not transfer to terrain.

## Basic validation checkpoint

The [completed basic validation](../evidence/2026-12-08-far-terrain-basic-validation.md)
records 426 passing JVM checks, 11 verifier tests, production GPU batching,
shared native depth/fog controls, bounded arena migration, three same-process
transition rounds, after-pressure recovery, native/Bliss environment captures
and verified depth/fault probes. The initial failures remain linked with their
follow-up explanations. **Basic validation passes; full environmental acceptance
is incomplete and human visual acceptance is unreviewed.** `farTerrainBasicTest`
runs the foundational checks; it does not close the entire matrix below.

## Evidence and completion rules

Each gate reports `PASS`, `FAIL`, `INCOMPLETE` (missing/skipped/underpowered),
or `NOT APPLICABLE` with a reason and supported-profile scope. No aggregate
pass is allowed while a required gate is incomplete. Record separate statuses
for CPU contracts, actual production GPU execution, live composition, temporal
behavior, performance and human visual review. Human approval cannot replace
failed numeric controls; a passing numeric crop cannot claim artistic approval.

Every run retains:

- Commit and dirty patch digest; Java/runtime, OS/GPU/driver/OpenGL capability
  tier; client/server trajectory, endpoint generations and selected backend.
- Exact Minecraft/protocol, world identity/seed/dimension and snapshot/cache
  boundary; source authority/provenance and network/local source mode.
- Pack, mod and resource hashes, shader options, active fixture list and
  resolved program/fallback inventory, graph/shader/material/layout generations.
- Framebuffer and logical window size, content scale, render scale, viewport,
  FOV/near/far planes, current/previous matrices, coordinate origins, camera eye,
  yaw/pitch, media/effects, time/weather, gamma and relevant material settings.
- Native/configured/effective distant distances, selection quality and budgets,
  warm-up/cold-cache policy, readiness boundary, frame IDs and capture phases.
- Gate IDs, expected inventory, commands, raw structured samples, artifact
  hashes and independent verification outcome. Retain source fingerprints for
  verifiers and production code used by the measurement.

Runtime output stays under `.run/acceptance/` or the configured external review
store. Commit only durable summaries and deliberately reviewed baseline inputs
with provenance, hashes, crop, tolerances and reproduction instructions.

A valid image proves that the intended contributors were actually visible.
Require a positive known-color/known-geometry control, and a removed/disabled
control whose measured effect differs. Blank, stale, all-sky, hidden-object or
camera-embedded captures are invalid. Pair image and buffer readback with the
same completed frame, camera, draw counts and phase; do not assume a tick-time
screenshot is a complete frame. Extend capture tooling if these bindings cannot
be proven. Mutation controls must reject missing cases, altered matrices,
wrong snapshots and changed source/artifact hashes.

## Required profiles and scenes

Run base native, selected optimized-near/native-presentation, Iris candidate A
and Iris candidate B where those combinations are supported. Record the actual
provider selection rather than inferring it from mod names. Pin Bliss and
Complementary candidates by exact bytes/options before comparison; the capstone
pack choice remains the program's decision. For each, include DH on and off;
use near-only and distant-only diagnostic controls without treating those as
complete-world acceptance. A second driver has its own lane; unsupported
capabilities are explicit exclusions, not passing fallback tests.

| Scene ID | Controlled scene and variation | Required evidence |
| --- | --- | --- |
| ENV-S01 vista | Four cardinal yaws, upward/downward pitch, flat horizon, mountain, overhang and cliff. Near/far markers at seam and outer horizon. | Full horizon and sky crops, known geometry/metric depth, selection/page inventory. Existing cardinal ground crop is only a control. |
| ENV-S02 seam | Traverse both directions across native chunk and distant LOD boundaries; stop, turn 180 degrees and return. Include partial native columns and delayed uploads. | Every-frame or bounded contiguous capture covering all 24 reveal frames, ownership ages, source/build/upload/publication IDs. No uncovered reference surface after fallback exists. |
| ENV-S03 arrival | Cold source/database, warm source/cold GPU and fully warm arrival; teleport, fast movement and stationary settle. | Separate source-ready, render-idle and visually complete timestamps; timed sequence from arrival through stable frontier. Missing initial source is reported, not hidden by a warm-up crop. |
| ENV-S04 water | Ocean, shoreline, river, submerged view looking toward surface, overlapping native/DH water and solid banks. Include translucent entity and held object. | Color, native/DH depth snapshots, water/material controls, near-bank occlusion and underwater fog. |
| ENV-S05 light | Noon, dawn/dusk facing toward/away from sun, midnight including new/full moon, emissive/block-lit cave exit, biome boundary and weather changes. | Matched lightmap/frame uniforms and stable material swatches on native and distant surfaces; shadows and silhouette. |
| ENV-S06 atmosphere | Clear/rain/thunder, cloud altitude from above/below, horizon/zenith, fog enabled/disabled, water/lava, blindness/darkness, void and powder snow. | Native and pack clouds separately toggled, sky/weather/media state, color/depth controls. Unsupported effect behavior remains open. |
| ENV-S07 composition | Occluder wall, cutout fence/leaves, near and far solids, opaque/translucent entity and block entity, particle, rain, hand and HUD. | Isolated producer controls, per-phase color/depth, draw/program inventory and combined frame. |
| ENV-S08 lifecycle | Resize/scale/FOV changes, valid/invalid shader and resource reload, distance changes, disable/enable DH, dimension/world reconnect and unload. | First and settled frames, current/previous state, last-known-good generation and resource accounting. |

Fixtures must pin world placement and geometry independently of the mesher.
Choose and record exact coordinates/paths before execution; these scene recipes
are not yet runnable scenarios. Retain a disposable authoritative world snapshot
for cold runs. Use a synthetic diagnostic fixture for exact depth/coverage
oracles and a representative capstone world for integrated appearance.

## Geometry, distance, loading and batching gates

| ID | Pass predicate and falsifying control | Existing entry point; remaining evidence |
| --- | --- | --- |
| ENV-G01 source/world identity | Observed/remote/local/cache precedence follows current authority contract; stale epoch, wrong dimension/world and older revisions never publish. Same-name different worlds stay isolated. Reject malformed/truncated network/store data atomically. | `DistantSourceAuthorityTest`, protocol/store tests, `terrain-same-name-different-world-reconnect.json`, `terrain-dimension-transitions.json`; re-run with pinned source modes. |
| ENV-G02 geometry oracle | Independent heightfield and multi-run/overhang fixtures agree on positions, winding, boundary coverage, materials, light and exact packed region representation. Remove a side face or change packing as a failing control. | `DistantPageMesherBaselineTest`, `DistantTerrainRegionArtifactBaselineTest`; historical August oracle is bounded, add actual drawn boundary cases. |
| ENV-G03 distance/selection | Increasing/decreasing distance and FOV produces the expected spatial coverage and main/shadow selection under declared budgets. Hydrated distance, projection and shader uniforms agree in the same frame. A sparse far page cannot expose a broad raw frontier. Wrong units/projection must fail. | `DistantPageSelectorTest`, `IrisFrameStateTest`, runtime effective-distance functions; add live frontier and camera-pitch controls. |
| ENV-G04 visibility/culling | Known visible surfaces survive frustum/connectivity and shadow selection at positive/negative coordinates and camera-origin crossings. Hidden geometry may remain conservatively included; no false-negative fixture holes. | Near visibility and distant selector tests, cardinal scenario; add wall/cave/inside-section reference scenes. |
| ENV-G05 handoff | Native ownership begins only at surface readiness. Fallback remains throughout reveal and pending/failed replacement; all required cells must finish before masking a distant page. Removal exposes available fallback. Delay/fail one surface upload and verify the hole does not appear. | `NearSurfaceCoverageTest`, `TerrainCoverageMaskingTest`, `TerrainLoadingTransitionTest`, `DistantCoverageDrawSelectionTest`; add complete temporal seam captures. |
| ENV-G06 bounded publication | Only current world/provider/material/layout/revision results publish; failed upload/allocation preserves prior geometry. Disabling DH drains completion ownership; unload retires tasks, buffers, submissions and fences. | Publication/storage tests, `terrain-diagnostics-and-upload-fault.json`, transition/reconnect scenarios; add real-GL failure and restored resource baselines. |
| ENV-G07 batching correctness | Production region/multi-draw output equals an independently submitted conventional loop for identical ordered commands, material/view/generation and reveal stage. Nonzero range/base offsets and missing-command controls must change output. No material/view/generation mixing; translucency/reveal order survives grouping. | `TerrainRegionStorageTest`, `TerrainLoadingDrawTest`, region artifact tests and `OpenGlTerrainRegionResources`; missing live batched-vs-loop oracle remains a required implementation lane. |
| ENV-G08 batching efficiency | At fixed visible geometry and state, physical calls follow actual region/material/view/reveal runs, not one call per section. Cached stationary plans avoid rebuild/upload churn; page and section count scaling reports logical commands separately. | Region frame metrics and driver work counters; matched stationary/movement/streaming workloads required. Do not assert a universal draw-count constant. |

## Lighting, sky and atmospheric gates

| ID | Pass predicate and falsifying control | Existing entry point; remaining evidence |
| --- | --- | --- |
| ENV-E01 illumination | Native/distant probes respond coherently to day/night, weather, block/sky light, gamma and night vision under their declared shading models. New moon retains usable native skylight. No unexplained boundary brightness/tint discontinuity. Disable lightmap or swap packed light as a failing control. | `DistantGeneratedLightingTest`, `DistantGeneratedLightingIntegrationTest`, lightmap source; need swatch and live boundary comparisons. LOD simplification is allowed only with a declared reference/error envelope. |
| ENV-E02 sky/celestial/clouds | No duplicate suns/clouds, missing sky, camera-translation parallax in celestial sky, visible clip edge or invalid depth occlusion. Time, dimension, cloud profile and pack switches select intended contributors. Move/disable each contributor as a control. | `SkyRenderer`, `CloudRenderer`, `SkyboxRendererTest`, Iris route tests; require full-sky native and exact-pack images, including cloud-altitude motion. |
| ENV-E03 fog/horizon | Ordinary and restricted-media distance metrics/ranges match their specified models; no unfogged distant leak in water/lava/blindness/void. Sky-to-horizon transitions and changing hydrated frontier remain within predeclared visual tolerances. Disable fog or supply wrong projection/range as a control. | `FogColorReferenceTest`, `FogShapeSelectionTest`, `distantFogRange`; full fog, altitude and effect coverage remains open. Do not extrapolate the 1.20.4 ordinary-air reference. |
| ENV-E04 shadows/materials | Enabled native, distant and object casters agree with the light basis; no detached/inverted/missing silhouette or seam strip in the controlled scene. Pack material/light attributes, cutout and emissive behavior survive batching. Shadow-off / missing-DH-shadow controls distinguish a skipped pass from a passing draw. | `OpenGlIrisShadowParityTest`, `IrisTerrainMaterialTest`, pipeline tests; full exact-pack multi-distance scene required. |
| ENV-E05 water/weather | Bank, terrain, rain, particles and objects compose through water with expected opacity, absorption/fog, reflection and refraction behavior for the selected program. Roof/cave precipitation and dimension restrictions are explicitly tested. Disable water/weather and shift depth inputs as controls. | Water transformer/target tests and `terrain-light-fluid-materials.json`; sky-exposure TODO and multi-pose water acceptance stay open. |
| ENV-E06 temporal atmosphere | Pinned path/time sequence has no unexplained shimmer, banding, history ghosting, one-frame light/fog lag or camera-origin jump. Freeze camera/time independently and disable temporal effects to localize failures. | `IrisTemporalStabilityTransformerTest`, frame smoothing/state tests; require sequential production frames, not isolated stills. |

## Depth gates

Depth acceptance is cross-cutting and mandatory for all geometry/environment
rows. It does not prescribe one physical depth texture: separate projections
are supported when consumers reconstruct and combine them correctly.

| ID | Pass predicate and required control | Oracle / artifact |
| --- | --- | --- |
| ENV-D01 inventory and lifecycle | For every native, DH, shadow, copied and history depth input, bind logical name to physical attachment, owner, format/precision, size/scale, sample count, viewport, projection, clear value/policy, write/test state, producer and consumer phase. Validate FBO completeness, legal copy/resolve compatibility and no illegal read/write feedback. Empty first frame, resize, minimized/restored surface and failed reload never expose undefined/stale depth. | Descriptor plus driver inventory and first/settled buffer readbacks. `IrisOpenGlRenderTargetsTest`, `OpenGlIrisRenderTargetsTest` and native `MainWorldTarget` are entry points, not complete content evidence. |
| ENV-D02 numerical reconstruction | Draw independently known planes/markers near camera, near seam and at far radius. Explicitly test the native shader-off shared-target path as well as Iris separate-depth targets; any shared attachment must receive comparable encoded depths or have an explicit composition strategy. Read raw depth; reconstruct using that buffer's inverse projection and origin. CPU-projected expected window depth must agree within a format-derived quantization/float error bound fixed before the run. Native and distant reconstructions of shared geometry agree in one metric space. | Raw float depth, exact matrices/viewport/convention, expected points and residuals. Wrong inverse projection, near/far units and origin each fail. Include near/far clear values and no-hit classification; do not treat raw depth minimum across projections as an oracle. |
| ENV-D03 snapshot contents/order | `depthtex2` excludes opaque hand; `depthtex1` includes earlier eligible opaque hand/native/object writes and excludes later translucency; `dhDepthTex1` contains distant solid before distant water; `shadowtex1` matches its pre-translucent caster boundary. | Same-frame before/after readback at each graph boundary using disjoint marker regions and positive draw counts. Swapping 1/2, copying after water or omitting a snapshot fails. Graph-order tests alone cannot pass this gate. |
| ENV-D04 visibility and transparency | Nearest valid surface wins across near/far domains; known opaque foreground occludes terrain/water/weather, rejected cutout/dither pixels do not occlude, sky preserves no-hit depth, and translucent depth writes follow declared material/pack rules. Objects behind water remain visible only according to that material model. | Combined and isolated ENV-S04/S07 color/depth/material masks. Put markers in front of/behind each surface; remove the occluder and require the expected pixels to reappear. |
| ENV-D05 consumers and foreground | Fog/scattering, SSAO/SSR/refraction and other enabled depth consumers use the correct scene domain/snapshot and exclude or handle sky/hand explicitly. World water/volumetrics cannot cover the foreground hand incorrectly. HUD/overlay state cannot contaminate the next world frame. | Per-effect enabled/disabled pairs, pre-hand/current/DH taps, hand/material masks and known intersection locations. Record inapplicable effects by exact profile; omitted effects cannot earn coverage. |
| ENV-D06 temporal depth | Reprojection uses matching current/previous projection, view, origin and frame; disocclusion rejects stale surfaces. Teleport, FOV/distance change, resize, dimension/world or shader generation changes initialize/reject history as required by the selected pipeline/pack. | Contiguous frame IDs, depth/history taps and moving occluder controls. Deliberately stale previous matrix/history must fail. Record initialization policy rather than assuming a universal temporal reset. |
| ENV-D07 precision and state restoration | No unintended z-fighting, coplanar stripe, far clipping or depth inversion across the supported distance/coordinate range, scale and FOV. Decal bias is scoped; depth function/mask/range, viewport, FBO and sampling state return to the expected state after producer switches, faults and reload. | Near/seam/far and large-coordinate scene with an independent surface order; driver state at boundaries and subsequent known-depth draw. Deliberately changed depth mask/range/bias must be detected. |

Use bounded scheduled captures/buffer taps where they expose the needed phase.
The current scheduled DH tap maps to distant snapshot 1, not arbitrary current
DH depth; existing tap names must not be relabeled as evidence for another
buffer. Missing phase taps or attachment diagnostics are tooling gaps to close
before their gate can pass.

## Tolerances, performance and operational protocol

Set ROI and tolerances before capturing a candidate. Exact synthetic packing,
command inventory and lifecycle controls use exact checks where representable.
Depth error derives from the actual projection, precision and readback path;
metric tolerance must account for increasing far-depth error. Shading/image
limits require a pinned reference and justified material-specific envelope.
Record maximum and distribution of residuals; no global average can hide a
missing foreground object or a seam hole. Require no missing expected fixture
coverage outside declared geometric exclusions.

For animated sky/clouds/water, pair at the same animation phase or compare a
predeclared temporal metric/mask. Preserve unmasked full frames; masks must not
exclude the horizon or seam being accepted. Do not raise a threshold or replace
a baseline just to turn a failure green. A reference can be Minecraft/Iris/DH
only with exact versions/options and matched camera/projection/world; a native
simplified LOD renderer requires its own declared fidelity contract.

Measure stationary vista, moving seam, cold arrival, repeated edit/invalidation,
shader/resource reload, and 30-minute ENV-S04/S05 mixed soak separately. Use the
[scenario performance protocol](scenarios.md#performance-measurement-guidance):
warm-up is separate; at least 100 comparable samples for any p95 claim; report
count, median, p95, maximum and histogram bounds plus before/after deltas.
Report CPU preparation/build/visibility/upload, GPU pass timings when available,
frame time, queues/outstanding work, worker utilization, cancellations/stale
rejections, selection/visible geometry, bytes, logical commands/physical calls,
resident/retired resources and fence backlog. Unsupported GPU timing stays
unknown rather than being replaced by FPS.

LANTERN-4 retains its named-reference-machine 60 FPS / 30-minute requirement.
Freeze its precise frame-time statistic with LANTERN-1 before executing;
do not invent a p95 budget or claim the target from mean FPS. Queue drain,
arrival completeness and p95 regression limits must also be fixed per named
workload before comparison. Current per-frame scheduler budgets are not measured
frame-time guarantees. Check telemetry overhead separately using the root
AGENTS.md 10% + 100 microsecond p95 rule at an idle boundary.

Before live mutation, resolve exact trajectory/roles with `./play.sh status
--json` and retain restoration state. Use isolated world/server instances; a
trajectory alone does not isolate the default dedicated server. Prepare a valid
camera with sampled loaded blocks before renderer diagnosis. On success or
failure, restore presentation, camera, time/weather, fixture/entity state and
owned overrides, re-resolve changed endpoints, confirm readiness and leave no
transient reference controls active. A restore failure is a failed operational
gate even if the measured images passed.

## Existing scenarios and execution order

Historical definitions available for reuse (audit their actual assertions,
profile assumptions, cleanup and baseline scope before running):

- Geometry/view: `terrain-distant-cardinal-views.json`,
  `terrain-base-near.json`, `terrain-optimized-near.json`,
  `terrain-distant-only.json`.
- Seam/materials: `terrain-seam-built-in-macos-retina.json`,
  `terrain-seam-bliss-macos-retina.json`,
  `terrain-dh-near-mask-diverse-medium.json`,
  `terrain-fast-seam-movement.json`, `terrain-light-fluid-materials.json`.
- Lifecycle/source: `terrain-distant-database-cold-load.json`,
  `terrain-shader-resource-view-transition.json`,
  `terrain-dimension-transitions.json`,
  `terrain-same-name-different-world-reconnect.json`,
  `terrain-diagnostics-and-upload-fault.json`.
- Churn/soak: `terrain-continuous-block-invalidation.json`,
  `terrain-resource-soak-30m.json`.

For repeated actual upload-fault testing use
`acceptance/probes/far-terrain-basic-upload-fault.json` and
`dev/far-terrain-fault-verify.py`; the legacy scenario assumes first-generation
process-local tokens and is unsuitable for repetition.

Definitions live under `acceptance/scenarios/`. Their presence does not mean
all profiles, new depth gates or environmental scene recipes are implemented.
In particular, nonzero shadow selection is not proof of a `dh_shadow` draw.

Implement/execute in this order:

1. Freeze ENV-S01–08 fixtures and run identity; bind depth/phase captures to
   completed frames and implement independent numeric/mutation controls
   (LANTERN-1, ENV-D01–03).
2. Re-run headless geometry/authority/coverage/publication checks, then actual
   production GPU depth reconstruction and batching equivalence
   (ENV-G01–07, ENV-D02–04).
3. Qualify native whole-scene environment and motion, then each exact Iris pack
   using identical fixtures and isolated producer controls
   (ENV-E01–06, ENV-D04–07; LANTERN-2/3/5/6).
4. Execute matched loading/performance/lifecycle runs and soak, then second
   driver and human visual review. Publish per-gate results with remaining
   exclusions; update milestone status only for its actual exit evidence.

No one-command consolidated environmental report exists as a result of this
specification. Its future verifier must require the exact scene/profile/gate
inventory, verify artifacts independently and keep measurement success separate
from acceptance thresholds. Missing inputs, skipped profiles, stale source or
invalid captures must prevent a complete result.
