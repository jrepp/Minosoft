<!-- Copyright (C) 2026 Jacob Repp -->

# Terrain loading reveal

## Decision and implementation

Newly published terrain now reveals over 24 rendered frames using a cubic
smoothstep quantized to 16 coverage levels. A stable 4×4 screen-space threshold
discards samples before the terrain fragment body. Surviving fragments retain
ordinary depth and shader-pack MRT writes; this does not introduce alpha
blending into opaque terrain. Duration follows rendered frames, not wall time.

Native columns share one appearance clock across their uploaded sections and
materials. This extends the existing outdoor surface-readiness gate: sections
first become eligible together, then reveal with the same pixel mask. Rebuilding
an established column preserves its clock. Real removal/eviction clears it.
Conventional draws bypass occlusion-query learning during the partial reveal.
Region batches split only at contiguous changes in coverage level, preserving
the existing translucent order.

Distant pages reveal when first selected for the main view. Resident replacement
pages inherit their prior clock; refinement can inherit a resident ancestor's
clock, and coarsening can inherit an immediate child's clock. Native ownership
keeps the distant fallback for the full 24-frame transition of every contributing
near cell. The former per-page randomized early retirement could remove fallback
before the new surface finished appearing and has been removed.

The shared `TerrainLoadingTransition` and coverage policy remain in headless
`render-contracts`. `TerrainLoadingDraw` owns application-side uniform updates
and ordered batch splitting. The bundled GLSL helper is used by native near/DH
shaders and the Iris terrain/DH fragment bridge. Shadow submissions remain fully
visible. The uniform defaults to zero hidden coverage and is reset after terrain
submission, including exceptional exits. It is allowed in inherited Iris scene
fallbacks without applying a terrain transition to hands or other scene draws.

## Verification

- Java 25: `compileKotlin`, focused `TerrainLoadingDrawTest` and
  `IrisLegacyShaderTransformerTest`, `:render-contracts:test`, and the focused
  `ChunkRendererTest` integration gate passed.
- The final root `:test`, `:render-contracts:test`, and `assemble` invocation
  passed with `MINOSOFT_BLISS_TEST_PACK` pointing at the pinned Bliss archive.
  The external Bliss executable-DH planner test ran and passed.
- Regressions cover monotonic/bounded reveal, the complete fallback-retention
  interval, ordered batch splitting, terrain/DH fragment wrapping with retained
  output writes, unchanged direct hand transforms, and one appearance clock per
  published column retained through replacement.
- Apple M5 Max OpenGL 4.1: both Bliss and native programs compiled and produced
  captured world frames. Reviewed Bliss frames 979 and 1335 and the native
  capture retain an intact foreground hand. These stills do not qualify temporal
  smoothness or every loading boundary.

## Live scope and restoration

The candidate ran on trajectory `small-survival`, client PID 60700 generation 1,
server PID 52010 generation 1. Framebuffer: 1800×1000; world scale: 0.75. Native
distance remained 32 chunks, with the previously authorized shared-server stress
configuration. The ordinary pack mounted no acceptance content fixtures.
Bliss archive fingerprint:
`470f848b4aef17276579e132370d27989171d3b4524fe3f91794e901c019da2e`.

The `smoothed-column-arrival` probe encountered camera input between sampling
and its guarded teleport. The teleport was rejected and the player stayed at
`(-120.55286852323039, 67.83984232910339, -489.3747461060489)`.
The probe's restoration summary consequently contains a pose conflict; all
presentation fields restored. Its 13 captures are **excluded from cold-arrival
acceptance**. They show the ordinary position while background terrain continues
arriving, with changing camera angles. No forced pose restore was attempted.

The subsequent `terrain-loading-native-compile` probe passed and restored every
checkpoint, including Iris enablement. Final substrate frame 3577 reported Bliss
shader generation 4 with empty rejected/fallback scene-bind maps. Final player
state reported natural world time/weather with no presentation override. The
client and server remained ready and the game was left running; user camera
input was preserved.

## Remaining qualification

The [earlier cold-load inspection](2026-09-07-chunk-load-visual.md) remains the
evidence for initial data gaps and long-running distant silhouette changes.
This change smooths publication after geometry becomes available; it cannot
fill a cold view before either near or distant data exists. A new isolated,
fixed-pose arrival sequence is still needed to qualify the transition visually.
Block entities and terrain text do not share the terrain fade. Cross-driver,
camera-motion, and detailed LOD-switch qualification remain open. No loading
throughput or frame-time improvement is claimed from these captures.
