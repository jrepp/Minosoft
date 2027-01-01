<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Far terrain and environmental rendering grounding

Source audit: 2026-12-07, Minosoft `6789839a14bb3be3ed85d1d307f44cc1f2ec0698`.
Program: LANTERN-1–6, primarily LANTERN-5. This map records observed source
contracts and historical evidence; it does not renew runtime acceptance.
The [acceptance ledger](../acceptance/environmental-rendering.md) defines the
remaining gates, evidence identities and workload matrix.

The [completed basic validation](../evidence/2026-12-08-far-terrain-basic-validation.md)
records execution, fixture repair and shared native depth/fog and bounded arena
changes after this audit. It links the original failed checkpoint and preserves
the distinction between basic validation and full environmental acceptance.

## Ownership and data flow

```mermaid
flowchart TD
    W[World blocks, light, biomes and dimensions] --> N[Near snapshot, mesher and surface readiness]
    W --> O[Observed distant source]
    A[Local or remote authority and persisted source] --> H[Distant vertical pages and hierarchy]
    O --> H
    H --> S[Independent main and shadow selections]
    S --> U[Bounded build, upload and atomic publication]
    N --> C[Frame-pinned native coverage and reveal age]
    C --> M[Distant page coverage mask]
    U --> M
    M --> B[Region, material and view draw batches]
    N --> NB[Near region batches]
    E[Time, weather, biome, media and vision state] --> L[Lightmap, sky, fog and Iris frame state]
    L --> G[Canonical render graph and shader generation]
    B --> G
    NB --> G
    P[Entities, block entities, particles and hands] --> G
    G --> F[Depth snapshots, deferred, translucency and composite]
```

These are distinct ownership stages. A source record is not a selected page;
a selected page is not necessarily GPU-resident; GPU residency does not prove
that a page was drawn or contributed visible pixels. Native chunk receipt does
not establish native surface readiness. Loading, visibility, residency,
publication and submission each need their own evidence.

| Boundary | Observed implementation and invariant | Source anchors |
| --- | --- | --- |
| Source identity | Source records carry world epoch, authority, revision, completeness, provenance and semantic digest. Authority ordering is cache < local < remote < observed; do not equate a cached tile with current authoritative data. | `terrain/distant/DistantSourceAuthority.kt` in render-contracts; application `terrain/distant/DistantLodData.kt` and `store/DistantTerrainPageStore.kt` |
| Source adapters | The DH compatibility adapter connects observed data, persistence, network and local generation to Minosoft-owned rendering. Local generation produces distant data without publishing generated native chunks. Remote availability is a separate server/protocol gate. | `modding/loader/fabric/DistantHorizonsCompatibilityAdapter.kt`, `DistantHorizonsLodGeneration.kt`, `DistantHorizonsLodNetworkClient.kt`, `DistantHorizonsLodPersistence.kt` |
| Hierarchy | Vertical runs, sampling, hierarchy and selection are headless contracts. Meshing and region encoding are separate stages; heightfield and multi-run cases have retained baselines. | render-contracts `terrain/distant/hierarchy/`; application `gui/rendering/terrain/distant/DistantTerrainRegionArtifact.kt` |
| Near geometry | `ChunkRenderer` selects the terrain backend and owns an OpenGL near region runtime when available. A bounded `TerrainRegionPool` permits several physical arenas per spatial key, publishes replacements before retiring the former arena's ranges, and uses pool-wide publication versions. Translucent batches preserve contiguous distance order across arena owners. Capacity admission is reported as a deferral; true allocation/upload failures remain failures. Geometry has opaque, cutout, translucent and emissive material routes. | `gui/rendering/chunk/ChunkRenderer.kt`, `gui/rendering/terrain/near/OpenGlNearTerrainRegionRuntime.kt` |
| Near readiness | Outdoor column publication waits for uploaded heightmap surface sections. Filtering surfaces on section boundaries require different height interpretation from opaque surfaces. Existing replacements retain ownership; removal withdraws it. | `gui/rendering/chunk/LoadedMeshes.kt`, `gui/rendering/terrain/near/NearSurfaceCoverage.kt` |
| Handoff | The page mask excludes distant geometry only after every contributing native cell completes its reveal. Absent cells, wrong epochs and unsupported spans keep distant fallback eligible. Screen-space reveal lasts 24 frames; replacement and related-page appearance clocks can be retained. | render-contracts `terrain/model/coverage/TerrainCoverageMasking.kt`, `TerrainLoadingTransition.kt`; application `gui/rendering/terrain/TerrainLoadingDraw.kt` |
| Distant lifecycle | Preparation resets on world epoch, checks shader generation, ingests sources, drains completions, selects, uploads, promotes and evicts. Disabling presentation still drains completions so shared capacity is released. | `gui/rendering/terrain/distant/DistantHierarchicalTerrainRuntime.kt`: `prepare`, `invalidateChangedPipelineGeneration`, `promoteSelections` |
| Submission | Draw plans are cached by GPU revision and selection; grouped by region and material generation. Submission keys include view, layout and material generation. Reveal runs split ordered batches, and shadow draws use full visibility. | Same runtime: `drawPlan`, `draw`; `gui/rendering/terrain/storage/TerrainRegionFrameSubmission.kt` |
| GPU storage | Region resources upload ranges, cache native packets and use grouped multi-draw; submission completion fences protect retired storage. Logical commands and physical driver calls are different metrics. | `gui/rendering/terrain/storage/OpenGlTerrainRegionResources.kt`, render-contracts `terrain/runtime/storage/` |

Application paths above are relative to `src/main/java/de/bixilon/minosoft/`;
headless paths are relative to `render-contracts/src/main/kotlin/de/bixilon/minosoft/`.

## Distance is several contracts

1. **Native view distance:** chunk visibility and near coverage; the seam input
   to the distant renderer is native world view distance plus one chunk.
2. **Configured distant distance:** the requested maximum source/render radius.
3. **Hydrated effective distance:** estimated from selected page coverage in
   64 angular sectors, using a low frontier percentile. Sparse far outliers do
   not establish a complete horizon. This is a conservative heuristic, not a
   proof that every ray is covered.
4. **Projection distance:** Iris separate-depth rendering preserves host angular
   projection terms and uses `(renderDistanceBlocks + 512) * sqrt(2)` as far
   plane. Shader-off rendering instead extends the host far plane to enclose
   the configured distant radius and uses that identical host projection for
   near terrain, objects and distant geometry. `WorldViewDistance` owns the
   checked distance calculation. Effective selection changes do not change the
   native projection. The distance uniform and projection far plane differ.
5. **Fog distance:** ordinary-air distant fog starts at the greater of the seam
   and 85% of effective distance, with a positive-span clamp. In native mode
   `FogManager` adopts this frontier range; near/object and distant programs
   use the same interpolated bounds/color and weighted squared-distance law.
   Restricted media/vision fog retains the camera's short range. Iris retains
   its separate distant fog and pack-owned composition.
6. **Selection quality and budget:** screen error, hysteresis, main/shadow
   budgets and source availability govern refinement. Increasing distance is
   not permission to increase per-frame work without bounds.

Anchors: `DistantTerrainRenderer.kt` (`prePrepareDraw`,
`distantCoverageRenderDistanceChunks`, `distantFogRange`,
`distantFrontierDrawable`), `IrisFrameState.kt` (`IrisDistantFrameState`), and
render-contracts `DistantPageSelector.kt`.

The source sets nominal main/shadow selection budgets of 512/256 pages, then
raises each to at least `minimumBalancedPageBudget` so all balanced source roots
can be covered. These are not unconditional page-count caps: the retained live
rerun selected 512 pages in each view. It retains 256 warm derived CPU pages,
separately from strongly required source/selection data. Source/artifact
submission limits are 32/6 per frame; upload admission uses a 32-item limit,
8 MiB byte budget and 2 ms estimated CPU budget. These are implementation
settings, not measured latency promises. Selection budgets do not directly
bound physical draw calls or every retained page category. See
`updateSelections`, the runtime companion constants and the upload scheduler.

## Environment and shader programs

| Producer or state | Native behavior | Iris route and integration concern |
| --- | --- | --- |
| Sky and celestial bodies | `SkyRenderer` registers skybox, sun scatter, sun and moon; uses rotation-only view and disables depth writes. Dimension effects and presentation time drive updates. | Sky basic/textured program families select `gbuffers_skybasic` / `gbuffers_skytextured` with declared fallbacks. Fullscreen pack sky/scattering can coexist with host producers; visible duplicate sky must be checked. |
| Clouds | `CloudRenderer` is a SKY semantic producer with a CLOUDS shader family. Dimension, profile, view distance and reference suppression can skip it; motion uses elapsed time. | `gbuffers_clouds` family. Pack-authored volumetric clouds and native geometry need separate enabled/disabled controls. A reference capture that hides clouds cannot qualify them. |
| Ambient/block light | `NormalLightmapUpdater` combines block and sky light, time, rain/thunder, gamma and night vision. Night terrain light is intentionally not extinguished by new moon. | Pack programs receive common frame/celestial/weather state and material/light attributes. Matching a normal or light input is not shaded pixel parity. |
| Ordinary fog | `FogManager` samples biome/sky color and weather; cylindrical ordinary-air fog is specifically scoped to 1.20.4 Overworld without darkness. Other conditions retain spherical selection. Interpolation is 300 ms. | Frame ABI carries fog shape, range and color; scene synchronization must upload to the selected program without rebinding a host shader. Sunrise direction, altitude and cubic biome color blending remain outside the bounded approximation. |
| Camera media / visibility effects | Fluid, blindness and below-world void can override sky color and short-range fog. Powder snow remains a TODO in `FogManager`. | Distant fog must honor restricted range as well as color. Darkness, underwater and dimension variants need independent controls. |
| Distant solid | Native vertex shader applies tint, packed lightmap and directional face shade. Fragment shader applies loading reveal, coverage flags, coarse-page radial guard and far/environment fog. | Dedicated `dh_terrain`; it does not use the ordinary terrain fallback chain. Projection, depth and surface ABI must match the pack's DH expectations. |
| Distant water | Separate material and translucent pass. Coarse pages fade in over up to 32 blocks at the seam; exact base pages rely on ownership masking. | Dedicated `dh_water`, separate distant depth buffers and native opaque depth must be correctly consumed. Water opacity under fog is part of composition acceptance. |
| Shadows | Near material/entity/block-entity casters obey graph directives. Distant solid supports the shadow view; distant water does not declare it. | Distant casting additionally requires `dh_shadow` and terrain shadows enabled. A selected shadow page with no enabled shadow pass is not an executed shadow draw. |
| Weather | `WeatherOverlay` selects precipitation from dimension, biome/profile and presentation weather. Source still notes sky exposure as TODO. | `gbuffers_weather`; roof/cave occlusion, water and foreground intersection remain explicit acceptance questions. |
| Objects and foreground | Entities, block entities, particle materials and hands have independent semantic routes and scene contracts. | Entity/block, particles, `gbuffers_hand` and `gbuffers_hand_water` programs share graph generation, scene targets and depth boundaries. Gecko acceptance does not qualify these environmental intersections. |

Source entry points: `gui/rendering/sky/`, `gui/rendering/light/`,
`gui/rendering/camera/fog/FogManager.kt`,
`gui/rendering/framebuffer/world/overlay/overlays/weather/WeatherOverlay.kt`,
`gui/rendering/shader/pipeline/IrisProgramFallbacks.kt` and `IrisFrameState.kt`.
Native distant GLSL lives in
`src/main/resources/assets/minosoft/rendering/shader/distant/terrain/`.
Fallback lists describe requested program selection; missing-program runtime
behavior must be tested rather than inferred from the list.

## Graph and depth intersections

`RenderPhase` in render-contracts and application `RendererPipeline.rebuild`
are the ordering authority. The relevant main sequence is:

`begin → shadow → shadow composite → prepare → sky/clouds → distant solid →
distant depth snapshot → native opaque/cutout/emissive → entities/block entities
→ opaque hand → native pre-translucent depth snapshot → deferred → later
objects/particles/weather → distant water → native translucency → late hand →
overlay → pack composite → HUD → presentation composite`.

This is a reading aid, not an unconditional execution trace. Particle placement,
translucent entity/block placement and opaque-hand placement depend on the
plan; shader-off hands remain late. Shadow snapshots have their own dependency
edges. Only declared and enabled passes execute. Use an actual graph and bound
program inventory for each acceptance profile.

Distant and native projection depths are not directly interchangeable.
`IrisOpenGlRenderTargets` owns DH depth clear/copy/capture and native depth
snapshots; `IrisFrameState` supplies current, inverse and previous projections.
Depth reconstruction, temporal reprojection and foreground occlusion therefore
require controlled geometry with known positions and matching frame evidence.
Camera-relative origins must agree across distant page offsets, native meshes,
objects, shadows and current/previous frame matrices.

## Holistic depth contract

The shader-off route deserves an explicit cross-projection check. The default
`WorldShaderPipeline.bindViewTarget` binds the host main target, its
`snapshotDepth` is a no-op, and scene selection returns the native shader.
The native distant shader now receives the identical host projection; the host
far plane encloses configured distant geometry. The production GL basic test
reproduces incorrect surface ordering with the former mismatched projections
and verifies the corrected common projection. Iris still owns separate native
and DH attachments and their reconstruction/composition semantics. Anchors:
`ShaderPipelineRegistry.kt`, `RendererPipeline.kt`, `WorldRenderPass.kt`,
`MatrixHandler.kt`, `DistantNativeWorldView.kt` and `DistantTerrainRenderer.kt`.
This bounded control does not qualify precision throughout the supported range
or all downstream depth consumers.

Depth belongs to the entire frame, including shader-off rendering. A buffer
name alone does not define its meaning: retain its physical attachment identity,
format, dimensions/scale, sample count, clear policy/value, producer phase,
projection, coordinate origin, and consumer phase. The current native
`MainWorldTarget` requests DEPTH24; Iris plans allocate their own declared
targets. Do not generalize that format or assume multisample resolve behavior
without inspecting the selected target descriptors and driver attachments.

| Logical depth | Observed source and capture boundary | Meaning and constraints |
| --- | --- | --- |
| Native world depth / `depthtex0` | Main scene depth; `IrisOpenGlRenderTargets.bindOutputs` selects targets by view/program. | Current depth at the consuming phase, not a permanently opaque-only image. Its contributors depend on graph phase and each draw's depth state. |
| `depthtex1` | `BEFORE_TRANSLUCENT`: native depth 0 copied to 1 after opaque hand in an Iris plan, before deferred. | Includes eligible earlier native/object/opaque-hand writes, excludes later world translucency. It must not silently become the pre-hand snapshot. |
| `depthtex2` | `BEFORE_HAND`: native depth 0 copied to 2 at the start of the opaque-hand phase. | Excludes opaque-hand writes. This is a foreground-specific world-depth boundary, not a distant-depth substitute. |
| `dhDepthTex0` (DHDEPTHTEX 0) | DH programs attach distant depth; separate clear at frame start according to descriptor policy. | Distant projection domain; later distant water behavior depends on its depth state. Raw samples cannot be compared with native projection depth. |
| `dhDepthTex1` (DHDEPTHTEX 1) | `DISTANT_BEFORE_TRANSLUCENT`: distant depth 0 copied to 1 immediately after distant solid. | Distant solid snapshot, before native opaque and distant water; it is not a combined near/far depth texture. |
| `shadowtex0/1` | Shadow view clear; 0 copied to 1 before shadow translucency. | Light-view projection and independent dimensions/caster directives. Never reconstruct these using the player camera projection. |
| Temporal inputs | Previous matrices in `IrisFrameState`; pack-defined retained color/history targets. | History must carry a matching frame, projection, origin, resolution and generation. Previous depth availability is pack-specific, not implied by current depth snapshots. |

Mappings above come directly from `depthSnapshotBuffers` and the graph.
`beginFrame` preserves ping-pong sides for non-cleared history;
`resize` allocates and initializes targets even with LOAD policies, then normal
frames honor their clear policies. `validatePassTextureAccess` rejects illegal
attachment/sampler overlap, with feedback snapshots where supported. These
source contracts need live attachment and buffer-content checks.

**Target for consumers:** reconstruct each depth in its own inverse projection,
bring both into one eye/world-relative metric and origin, reject clear/no-hit
samples explicitly, then select the nearest valid surface. Define the tie rule
at a near/far overlap and preserve an independent material/foreground identity
when water, fog, scattering, SSAO, SSR or temporal rejection needs it. This is a
consumer acceptance rule, not a claim that Minosoft currently publishes one
merged depth buffer or that every shader pack implements this rule correctly.

Sky with no depth writes must preserve the no-hit background. Cutout rejects
must leave both color and depth untouched. Dither reveal rejects must agree
with coverage handoff. Transparent surfaces need declared read/write/blend
behavior rather than an assumption that all transparency disables depth writes.
Hands may participate in depth-based pack effects at the declared snapshot
boundary, but world water/cloud/fog must not leak over foreground geometry.
Postprocessing and HUD must restore or explicitly own depth state.

The [depth acceptance gates](../acceptance/environmental-rendering.md#depth-gates)
require content readback, not just valid framebuffer objects or graph order.

## Evidence limits and next investigation

- The [August meshing/cardinal evidence](../evidence/2026-08-09-distant-terrain-meshing-view-baselines.md)
  retains independent meshing/packing oracles and real-GL directional checks.
  Its checked crop deliberately excludes the changing far-horizon silhouette
  and hides clouds, entities and particles. It cannot close environmental or
  cold-frontier acceptance.
- The [September reveal evidence](../evidence/2026-09-07-terrain-loading-smoothing.md)
  supports reveal and fallback contracts; the camera-conflicted arrival probe
  is excluded. The [chunk-load inspection](../evidence/2026-09-07-chunk-load-visual.md)
  still records cold-start fallback absence and changing silhouettes.
- The older [terrain architecture](../../design/terrain-runtime-architecture.md)
  describes a migration baseline, including claims that region storage is
  headless-only. Current `ChunkRenderer` and distant runtime use production
  region paths. Use current source and this map for those entry points; the
  older document is not current integration acceptance.
- `FogColorReferenceTest`, `FogShapeSelectionTest` and `SkyboxRendererTest`
  are bounded controls, not a complete atmosphere reference. Weather exposure
  and powder snow TODOs remain open behavior questions.
- No live trajectory was changed and no renderer tests were rerun for this
  documentation audit. Fresh capstone/driver evidence is required by the ledger.
