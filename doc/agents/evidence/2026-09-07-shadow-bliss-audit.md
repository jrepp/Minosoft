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

# Shadow casting and Bliss interoperability audit

The subsequent [implementation and validation](2026-09-07-shadow-bliss-fixes.md)
addresses the defects recorded here. This document retains the audit baseline.

## Scope and evidence boundary

Audited the working tree over `856ec1b84` on 2026-09-07, including the existing
uncommitted depth/distance and debug changes. This audit changes documentation
only. `./play.sh status --json` returned no parent, client, server, external
client, or open server port. No live generation, pose, mounted-fixture list,
framebuffer, or draw-time texture binding was available. No runtime was started
or mutated. The findings below establish source and persisted-asset defects;
their individual contribution to the reported moving pixels needs live A/B
acceptance.

The persisted `small-survival/distant-horizons-bliss` profile selects Bliss
2.1.0 from immutable pack view
`63bc96772499560070c42c4b2a4408abfd7dd1bfc727d981261b1fe05c8e7cd5`,
with Iris enabled. The exact Bliss archive SHA-512 is
`45e6c8325695ea0f5ded77c3042ecd193608f9e687558b19a79fb4b53be050384076796d1ebc1638be94ba08510a5be9b41c3a2706a84d6a60124ddbeda5979a`.
Pinned Iris 1.7.2 behavior was inspected directly with Java 25 `javap -c -p`
against that view's `iris-1.7.2+mc1.20.4.jar`. Upstream mixins are comparison
evidence: Minosoft uses its source-native adapter rather than running those
Minecraft mixins.

## Findings

### 1. High: the selected shadow resource is an opaque patterned tile

The saved resource profile selects standalone content fingerprint
`80bc74ac87fe99099f3da84dbc271d653d73c898b30d343f34064b38d45b8db3`.
Its `assets/minecraft/textures/misc/shadow.png` is a 16×16 green-gray textured
tile. ImageIO inspection finds alpha 255 at **every** pixel; mean RGB is
142/152/131. The image was also visually inspected. Its SHA-256 is
`973c9314ed6c2862ea0d1b8d3cd89b8c2a1f866161ac2f8a1261f0b92ee1214d`.

The composed bytes exactly match
`/Users/jrepp/d/content-forge/out/assets/minecraft/textures/misc/shadow.png`.
The composed view's provenance lists this `loose-content` directory after
`generated-compatibility`. None of the later listed sources supplies this
resource. The lower-priority generated file is 64×32, has alpha 0–178, and
SHA-256 `31a207bb878bd3d2e2caabf409ff26b384e80c721103f2856bf975e2d79da9a3`.

[EntityRenderFeatures](../../../src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/register/EntityRenderFeatures.kt)
and [EntityShadowFeature](../../../src/main/java/de/bixilon/minosoft/gui/rendering/entities/effect/EntityShadowFeature.kt)
request this exact resource identity. The
[standalone manifest](../../../content-stacks/standalone.json) intentionally
allows later sources to replace earlier ones. This is a bad supplied asset at
the correct shadow key, not evidence that a shadow-map sampler accidentally
selected a wood block. The asset is a strong explanation for the reported
wood-like appearance; identifying its original artistic material is unnecessary.

Repair the producer/overlay and recompose a new immutable view. Do not hand-edit
the content-addressed cache or weaken all resource priority ordering. Acceptance
must check the winning resource's hash and alpha shape, not only its filename.

### 2. High: native blob shadows are coplanar with terrain

[EntityShadowProjector.project](../../../src/main/java/de/bixilon/minosoft/gui/rendering/entities/effect/EntityShadowProjector.kt)
emits `y = candidateY + bounds.min.y`. For a full cube below the candidate,
this is exactly the terrain top. No lift is added when
`EntityShadowFeature.update` converts the quad to render-relative vertices.
`EntityShadowFeature.RENDER_SETTINGS` enables depth writes and `LESS_OR_EQUAL`
but inherits `polygonOffset=false` and zero offset factors.

Thus the native shadow and receiving face compete at the same depth. The
current integration test even requires the exact unlifted heights 1.0 and 2.0,
without checking rasterization separation. This is a concrete z-fighting
hazard under camera movement, independent of the wrong texture. Opaque square
artwork makes that hazard especially conspicuous.

Establish a tested decal depth-bias policy at the draw boundary (and deliberate
depth-write behavior). Do not attempt to cure this geometry overlap solely by
tuning Bliss's shadow-map bias.

### 3. High: active Iris shadow maps do not suppress native blob shadows

Pinned `IrisRenderingPipeline.shouldDisableVanillaEntityShadows()` returns
whether `shadowRenderer` is non-null. The pinned
`net.irisshaders.iris.mixin.MixinEntityRenderDispatcher` cancels the vanilla
shadow draw on that result.

Minosoft's [FeatureManager](../../../src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/FeatureManager.kt)
and [EntityDrawer](../../../src/main/java/de/bixilon/minosoft/gui/rendering/entities/draw/EntityDrawer.kt)
still collect/draw `EntityShadowFeature` in the main translucent entity pass.
There is no equivalent active-pipeline suppression decision. The feature's
`castsShadow=false` only excludes it from the auxiliary caster pass; it does
not suppress its main-view decal. `minecraft:entity_shadow` draw identity is
also not a suppression rule.

Consequently Bliss gets both its real shadow map and our textured ground
decals, including findings 1 and 2. `IrisProgramFallbacks` routes this generic
textured draw through `gbuffers_entities_translucent` when separate entity draws
are enabled. The exact pack enables that option in its Iris environment.

Expose the active pipeline's blob-shadow policy through the existing neutral
shader pipeline contract and honor it in native feature submission. Preserve
native shadows for the built-in pipeline and shader configurations without a
shadow renderer. A global entity-shadow disable would lose that distinction.

### 4. High: generated entity casters do not use Bliss's shadow projection

[IrisLegacyShaderTransformer.modernShadowSceneVertexBody](../../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisLegacyShaderTransformer.kt)
replaces the pack's vertex body for skeletal, player, block, and flame shadow
routes. Its `minosoftFinishShadow` applies:

- XY division by `length(clip.xy) * shadowMapBias + (1 - shadowMapBias)`;
- Z multiplication by `0.2`.

The exact Bliss archive has no matching `const float shadowMapBias`, so this
generated branch uses the hardcoded default 0.8. Bliss's retained terrain
caster instead calls `BiasShadowProjection` from `lib/Shadow_Params.glsl`, using
`log(length(clip.xy) * b + a) * 1.8`, and divides clip Z by **6**. Its receivers
use the corresponding logarithmic distortion and depth conversion
`z * (0.5 / 6.0) + 0.5` in the composite/translucent paths.

For an illustrative `shadowDistance >= 64` and input XY radius 0.5, the generated
caster lands at radius 0.83333 while Bliss expects about 0.67476. The Z scale
also differs by 20%. This disagreement remains after the earlier camera-origin
matrix correction: matching input coordinate frames does not make two different
nonlinear projections agree. It can displace, reshape, or lose entity shadows;
it does not establish the cause of every terrain hillside band.

Preserve the authored shadow vertex calculation while adapting its host inputs,
or introduce an explicitly validated exact-pack bridge using the same authored
projection on every caster route. Do not use a generic fixed distortion for
arbitrary packs. Test projected XYZ equality for terrain and equivalent
entity/block geometry at several radii, depths, camera origins and option
values, then check visible shadows in motion.

### 5. Medium: the native shadow fallback has a color/opacity contract mismatch

[GeneratedContentPack.shadowMask](../../../util/play/GeneratedContentPack.java)
creates a white RGB mask, and `EntityShadowFeature.shadowColor` supplies white
RGB with opacity. The feature blends with `SRC_ALPHA, ONE_MINUS_SRC_ALPHA`.
Simply removing the opaque tile therefore exposes a white mask that brightens
the destination rather than a dark shadow.

There is a second native-path mismatch:
[SimpleTextureMeshBuilder](../../../src/main/java/de/bixilon/minosoft/gui/rendering/util/mesh/integrated/SimpleTextureMeshBuilder.kt)
packs `color.rgba`, but the built-in
[generic texture vertex shader](../../../src/main/resources/assets/minosoft/rendering/shader/generic/texture/texture.vsh)
masks the low 24 bits and calls `getRGBColor`, which forces alpha to one.
For white tint with byte opacity 127, `0xFFFFFF7F` becomes RGB 255/255/127 with
alpha 255. Projected opacity changes the blue component rather than opacity.
The Iris generated entity vertex branch decodes RGBA correctly, so this also
breaks native/Iris equivalence.

Repair and test the shadow mask/tint/blend combination together. Audit other
generic-texture producers before changing the shared vertex encoding. A resource
replacement alone cannot close the native fallback defects.

### 6. Medium: Iris specialization drops the shadow's clamp/fixed-LOD policy

[ShaderManager](../../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/ShaderManager.kt)
sets `CLAMP_TEXTURE_UV` and `DISABLE_MIPMAPS` only on the native shadow shader.
[IrisWorldShaderPipeline.compileScenes](../../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisWorldShaderPipeline.kt)
shares scene variants by program/vertex ABI/state ABI; these native defines
are not part of that identity or a retained draw-state contract.

The Iris scene texture helper explicitly uses `fract(coordinate.y)` for static
textures and ordinary texture sampling. Projected shadow UVs intentionally
extend outside [0,1] (the existing test includes -1.75). The replacement route
therefore does not preserve the clamped, level-zero sampler behavior asserted
by the native-only integration test. A proper soft mask can repeat across
surfaces if this route remains in use.

Finding 3 should remove this route when Iris has a shadow renderer. Any retained
blob-shadow fallback still needs an explicit sampling contract and validation
of the selected shader, rather than assertions against the unused native
shader's defines.

## Other inspected boundaries and limits

`RendererPipeline` places the shadow depth snapshot after opaque caster passes
and before translucent terrain; `IrisOpenGlRenderTargets` copies `shadowtex0`
to the distinct `shadowtex1` buffer. Sampler plans reserve host texture-array
units and distinguish depth comparison mode. No additional shadowcolor/depth
alias defect was established in this inspection. That is not live GL validation.

The current frame-state and DH bridges have focused coverage for camera-relative
receiver versus rebased caster matrices. The recent distance, winding and water
ordering changes remain intact. The generated entity distortion issue is outside
those matrix tests. The report does not close earlier terrain coverage, hillside
lighting, motion or second-driver acceptance items.

## Validation and repair order

Java 25.0.4 ran the root focused unit gate with `MINOSOFT_BLISS_TEST_PACK` set to
the exact persisted archive:

```sh
./gradlew :test --tests '*IrisShadowCullingTest' \
  --tests '*IrisFrameStateTest' --tests '*IrisProgramFallbacksTest' \
  --tests '*IrisLegacyShaderTransformerTest' --tests '*IrisShaderPackPlannerTest'
```

Result: 177 passed, zero failures/errors, one skipped unrelated optional external
shader-pack test. The exact Bliss planner test ran and passed. The first command
used unqualified `test`, which also applied the root filters to `debug-core`
and failed with no matching tests; the corrected `:test` invocation succeeded.
The existing caster bridge test checks route markers/function presence, not
equality with authored projection, so this passing gate does not refute finding 4.

`./gradlew :integrationTest --tests '*EntityRenderEffectFeatureTest'` also
passed all ten tests. These cover projection, resource identity, native sampler
defines and mesh updates using the test renderer; they do not rasterize the
selected composed asset through Bliss. Documentation link checks and
`git diff --check` passed. Final `status --json` still reported every runtime
role stopped.

Suggested implementation sequence:

1. Correct the winning authored shadow resource and validate a newly composed
   view, including alpha/RGB behavior with the actual blend policy.
2. Add Iris-compatible blob suppression and repair the retained native decal's
   depth, color, opacity and sampling contracts with focused regressions.
3. Repair generated entity caster projection, adding independent numeric
   parity checks against the exact Bliss source rather than string-presence
   assertions alone.
4. Run the live-runtime diagnosis protocol at a recorded unobstructed pose,
   with zero acceptance fixtures and matched presentation/world state. Separate
   native blob-shadow and Bliss geometric-caster A/B checks. Include a mob on
   a flat block, stepped terrain, a low viewing angle, and camera movement.
   Record actual selected texture/program state and restore all overrides.

No renderer, producer asset, profile, shader option, or cache was changed by
this audit. Full integration, real-OpenGL and live acceptance are separate from
the focused checks recorded here.
