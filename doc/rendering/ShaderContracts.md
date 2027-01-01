<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Shader and material contract map

This is a source index and design entry point, not an exhaustive machine-readable
material contract. Relevant program work includes FORGE-4, FORGE-11 and FORGE-12
in [the workstreams](../agents/program/workstreams.md). Consult the source and
current tests when changing these boundaries; the index does not replace them.

## Current sources of truth

| Boundary | Authoritative source or evidence |
| --- | --- |
| Scene program family, vertex ABI and retained state ABI | [SceneShaderContract.kt](../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/SceneShaderContract.kt); each scene shader declares its own contract. |
| Program selection and fail-closed unclassified scene shaders | [ShaderPipelineRegistry.kt](../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/ShaderPipelineRegistry.kt) and [IrisProgramFallbacks.kt](../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisProgramFallbacks.kt). |
| Native shader behavior | [Built-in shader resources](../../src/main/resources/assets/minosoft/rendering/shader/) and the corresponding shader and render-state implementation. Scene ABI declarations alone do not define material channel semantics. |
| Companion naming, neutral values, scaling and animation | [LabPbrCompanionTextures.kt](../../src/main/java/de/bixilon/minosoft/gui/rendering/system/base/texture/material/LabPbrCompanionTextures.kt), with [focused tests](../../src/test/java/de/bixilon/minosoft/gui/rendering/system/base/texture/material/LabPbrCompanionTexturesTest.kt). |
| Physical pages and transformed shader sampling | [IrisTextureArrayLayout.kt](../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisTextureArrayLayout.kt) and [IrisLegacyShaderTransformer.kt](../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisLegacyShaderTransformer.kt). |
| Pack capabilities, program negotiation and validation | [IrisShaderPackPlanner.kt](../../src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisShaderPackPlanner.kt), [planner tests](../../src/test/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisShaderPackPlannerTest.kt), and the selected shader pack's own sources and options. |
| Complementary profile and compatibility | [ComplementaryUnbound.md](ComplementaryUnbound.md); `RP_MODE` and other options affect interpretation. |
| Real material behavior and remaining boundaries | [Graphics evidence map](../agents/areas/05-graphics.md) and [Iris pipeline evidence](../agents/evidence/2026-07-26-iris-render-pipeline-support.md). These report tested paths and limitations, not universal shader-pack parity. |
| Shader-specific scattering example | [Small-survival material investigation](../agents/evidence/2026-09-07-small-survival-content-fix.md#scattering-diagnosis-and-shader-profile): Bliss settings can select block-ID or authored scattering behavior. |

## Gap and intended contract

The scene ABI and companion-loading implementations are code-defined, but this
index does not establish a complete, enumerable authoring contract for every
core program, material property or third-party shader profile. A missing map can
fall back to neutral values; successful loading does not establish that its
contents were reviewed or used by a particular shader.

For agent-assisted content review, define an authoritative, versioned and
machine-readable registry in code or a runtime-consumed asset. Inventory native
programs and explicitly supported pinned pack profiles. For each applicable
program/profile record resource inputs, channel meanings and ranges, defaults
and missing behavior, animation, source or derivation, option dependencies,
render path and verification references. Unsupported or unknown combinations
must remain explicit. External shader interpretations need pinned source and
profile references; do not infer them from the generic page transport.

Derive review tooling's property catalog from the same registry. Require tests
that detect unregistered core programs, profiles and properties, exercise
encoded values and fallback/animation behavior, and validate representative
rendered results. Bind captures and decisions to the contract, shader pack and
options, asset dependencies and consumer revision. Until this exists and its
coverage is verified, no interface should claim every material property has been
assessed. See content-forge's `docs/agent-review-journeys.md` for the proposed
CLI and web journeys.

Skeletal vertex input location 6 carries the full-precision local normal. Location 2 retains the packed normal in bits 0–11 for legacy and player paths, the transform ID in bits 12–18, and GeckoLib flat-cube normal-correction axes in bits 27–29. Bits 19–26 are reserved for player skin-part metadata. The native skeletal vertex shader applies the flat-axis absolute-value correction after the model transform; the OpenGL acceptance test covers this path. The generated Iris entity, block and shadow input bridges call the same correction; the shadow bridge has an OpenGL transform-feedback test. Full shader-pack scene parity remains unverified.

The shared skeletal normal transform uses the inverse-transpose of the model matrix, with a forward-transform fallback for singular matrices, and normalizes after scaling by the largest component to avoid overflow or underflow. Reference comparisons cover selected nonuniform and reflected scales; zero-scale rendering and full game-framebuffer parity remain unverified.

Native skeletal fragment shaders use `uAlphaCutoff` on the sampled texture alpha before tint. The default is zero (with zero alpha still discarded); GeckoLib base instances default to 0.1, matching the pinned Minecraft 1.20.4 default entity cutout. Adapted instances may override this. A registered GeckoLib render layer may declare its own cutoff, defaulting to zero; retained entity, armor, item, block-entity and held-item paths pass that value to native draws. The current shader-pack path can select its own alpha test and does not guarantee this uniform's behavior. Render-type discovery and full material parity remain open.

Native skeletal draws set `uSkeletalEyesFog` for registered GeckoLib eyes
layers and reset it for other draws. When fog is enabled, this mode multiplies
RGBA by a smoothstep fade in vertex-interpolated spherical distance using the
host's squared fog boundaries. Controlled GPU checks compare seven distances
along three axes and five pixels of a larger plane with the pinned Minecraft
fog function and eyes fragment, with an ordinary fog negative control.
The retained fog state can select spherical or cylindrical shape and defaults
to spherical. Native skeletal eyes use the selected shape, and the Iris frame
uniform receives it. A controlled GPU comparison checks five cylindrical
samples against the pinned fog function, with spherical shape as a negative
control. Automatic selection from world conditions, perspective interpolation,
live world settings and complete shader-pack behavior remain unverified.

A controlled eyes-shader comparison also checks one multicolor, partially
transparent texel with nonwhite reference vertex and modulator colors against
their product as native tint, including alpha and a white-tint negative
control. This establishes the sampled native shader arithmetic, not that a
live GeckoLib layer supplies those colors or that other materials share it.

Legacy terrain/textured fallback skeletal variants share the production skeletal
vertex include's camera uniform and provide its local tint result explicitly.
`OpenGlIrisLegacySkeletalTest` compiles both skeletal states for three legacy
fallback families and rejects reintroduced duplicate camera declarations. This
is a shader-compilation control; complete linked-program pixel/material parity
remains a separate scene gate. The cross-sectional workload is documented in
`doc/agents/acceptance/whole-scene.md`.
