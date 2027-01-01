<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: reference-suite repair and textured-model shader coverage

The nineteen failures found during the [activation ownership checkpoint](2026-12-10-mod-activation-ownership.md)
are resolved in the default unit suite. On Java 25, the complete default run
reports 3,254 cases: 2,450 passed, 804 skipped, no failures or errors. Optional
reference and OpenGL cases remain explicit skips when their inputs are absent;
this is not a claim that every opt-in comparison executed.

## Iris reference coverage

The earlier Mekanism energy-core work introduced the shared `TEXTURED_MODEL`
scene ABI with packed RGBA and `uOpacity`. The production native shader and
legacy Iris transformer supported it, but the project-owned Iris reference pack
did not. Its exhaustive planner test correctly found the missing ABI.

The reference entity program now declares that bridge and implements it beside
the existing flame branch. The model branch decodes RGBA and scales material
alpha with `uOpacity`; the flame branch retains its RGB behavior and has no
opacity uniform. The model fragment uses material-alpha fog, avoiding a second
ordinary fog application that would overwrite translucent alpha. The complete
scene-ABI assertion is retained.

The owned fixture's intentional fingerprint update is:

| Fixture | SHA-256 planner fingerprint |
| --- | --- |
| Prior `iris-reference` | `d668d7a8fe1442e454eb343a5b9260011fe1c01ea8a3a5a1e3935264d8879d91` |
| RGBA model route | `d26ea12a9e5bf565b9902f9ed6c6076e7cde7c2ee5765e60b6f39c37377b5097` |

This is an authored GPL-3.0-or-later repository fixture, not a third-party shader
archive. The edited inputs are `shaders/gbuffers_entities.vsh` and
`shaders/gbuffers_entities.fsh` under the reference pack. The canonical planner
computes the fingerprint, and `IrisShaderPackPlannerTest` pins it. Future fixture
edits must retain the exhaustive ABI/program contract, update the intentional
pin, and repeat the material acceptance below.

`OpenGlIrisTexturedModelTest` plans the actual reference pack, compiles and links
its entity vertex/fragment variants with the real host includes, and draws into
an owned RGBA8 framebuffer. The fixture ran on macOS aarch64 / Java 25 with a
requested OpenGL 4.1 core context. It uses one white texture-array layer and
independent packed material channels; blending and depth testing are disabled
to inspect the shader's own output. Within one eight-bit channel of tolerance:

- Material RGBA `(64,192,128,128)` preserves RGB and produces alpha 128 at full
  opacity, alpha 64 at half opacity, and a discarded sample at zero opacity.
- Fully colored fog produces RGB `(64,128,191)` while retaining material alpha
  64. Alpha-only fog at zero visibility produces zero alpha.
- The flame control preserves packed RGB `(192,128,128)`, outputs alpha 255,
  and has no linked `uOpacity` uniform.
- Both programs finish without an OpenGL error and retire their owned objects.

This qualifies the owned reference entity material route. It does not establish
arbitrary shader-pack appearance, lighting/PBR parity, source procedural motion,
shadow parity, multi-array atlas coverage, or performance. The underlying native
energy-core evidence remains in the [world-core checkpoint](2026-12-10-neoforge-energy-cube-core.md).

## Optional Gecko reference inputs

Seventeen baked-geometry negative controls had input assumptions inside
`assertFailsWith`. An absent reference was therefore caught and reported as the
wrong exception instead of aborting that optional test. Reference-input
resolution and pin verification now run before those exception assertions.
The comparison still validates its inputs, and all original geometry/exception
assertions remain. Missing inputs skip; supplied invalid artifacts still fail.

The Naturalist alligator glow reference similarly now checks for its complete
opt-in configuration before reading the candidate or writing temporary assets.
Its dedicated task continues to require the properties, and the pixel/hash
assertions are unchanged. The configured alligator glow comparison was not run
for this checkpoint.

To distinguish proper optional gating from simply skipping a failing comparison,
the cached inputs for `:geckoBakedGeometryReferenceTest` were located and matched
against all nine existing pins: GeckoLib 4.4.4, intermediary Minecraft 1.20.4,
DataFixerUpper, Commons Lang, Authlib, JOML, Guava, Fastutil and Mojang Logging.
That configured task passes **353 cases with no skips**, including all seventeen
formerly failing negative controls. It uses the existing committed Blockbench
geometry and face-ladder fixtures; no asset was regenerated or graded here.

## Reproduce and evidence

```sh
JAVA_HOME=/path/to/jdk25 ./gradlew :test

MINOSOFT_OPENGL_IRIS_TARGETS_TEST=true JAVA_HOME=/path/to/jdk25 \
  ./gradlew :test --tests '*OpenGlIrisTexturedModelTest' \
  --tests '*IrisTexturedModelInputsTest' --tests '*IrisShaderPackPlannerTest'

# Supply all nine existing pinned artifact properties; the task rejects omissions.
JAVA_HOME=/path/to/jdk25 ./gradlew :geckoBakedGeometryReferenceTest \
  -PgeckoReferenceJar=/absolute/geckolib.jar \
  -PgeckoMinecraftJar=/absolute/intermediary-minecraft.jar \
  -PgeckoDfuJar=/absolute/datafixerupper.jar \
  -PgeckoCommonsJar=/absolute/commons-lang3.jar \
  -PgeckoAuthlibJar=/absolute/authlib.jar \
  -PgeckoJomlJar=/absolute/joml.jar \
  -PgeckoGuavaJar=/absolute/guava.jar \
  -PgeckoFastutilJar=/absolute/fastutil.jar \
  -PgeckoLoggingJar=/absolute/logging.jar
```

The configured task's existing SHA-512/SHA-256 constants remain authoritative.
All artifacts and logs stay outside source. The local inspection root retains
`neoforge-reference-full-unit.log`, `-full-unit-counts.json`, `-shader-gpu.log`,
`-gecko-properties.json`, `-gecko-configured.log`, and `-gecko-results.json` with
the artifact locations, exact executed counts, and the seventeen controls'
individual results. Structural checks pass without changing debt limits.

These changes affect test harnesses and an opt-in reference shader fixture.
They require no game restart or world/inventory mutation. The original Solar
session and main Fabric island remain separate; Mekanism support remains
partial and atomic contribution publication remains open.
