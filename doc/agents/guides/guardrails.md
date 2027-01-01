<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Structural guardrails and commit gates

These gates run automatically on every commit. They exist so that design
feedback arrives while the change is being written, not in review. When a gate
fails, change the design; do not weaken the gate.

## What runs, and when

| Gate | Runs | Cost | Covers |
| --- | --- | --- | --- |
| Structural guardrails | pre-commit, `./gradlew check`, `./dev/guardrails.sh` | about 1 s, no Gradle | All Kotlin and Java sources |
| Compliance matrices | with the structural guardrails (same command) | included | `modpacks/compliance/*.tsv` against the pack definitions; conventions in [`modpacks/README.md`](../../../modpacks/README.md#compliance-matrices) |
| Error Prone (`-Werror`) | pre-commit for staged Java modules, every Gradle Java compile | seconds with a warm daemon | `debug-core`, `play-util`, `debug-server-fabric`, `character-test-fabric`, `guardrails` |
| Compiler warnings as errors | every compile | — | All Kotlin and Java |
| Conventional Commits subject | commit-msg | instant | Commit messages |

Enable the hooks once per clone:

```sh
./dev/install-hooks.sh
```

This sets a repository-local `core.hooksPath=.githooks`, which also overrides a
global setting that disables hooks. The pre-commit hook checks the working
tree, not the index, so a partially staged file is judged by its on-disk
content.

Kotlin has no separate linter yet: the stable detekt line predates Kotlin 2.4.
Kotlin is covered by warnings-as-errors and by the structural rules below.
Adopting a Kotlin linter is tracked in the Guardrail workstream.

## Structural rules

The rules live in `guardrails/src/main/java/.../Guardrails.java`; each carries
its principle and remedy, which the tool prints on failure.

| Rule | Principle |
| --- | --- |
| `layer.simulation-below-presentation` | World, protocol, registry, physics and utility code must not import `gui`. The simulation runs headless and does not know how it is drawn. |
| `layer.mod-adapters-at-the-edge` | Only `modding` imports `modding.loader.fabric` or `modding.loader.neoforge`. The engine exposes neutral hooks; adapters register against them. |
| `backend.graphics-api-containment` | Only `gui.rendering.system.opengl` and `system.window.glfw` import OpenGL or GLFW. Renderers describe work; the backend executes it on the render thread. |
| `module.render-contracts-purity` | `render-contracts` never depends on the application, Minecraft, windowing, LWJGL or OpenGL. |
| `module.debug-core-purity` | `debug-core` owns wire and transport behaviour and stays host-independent. |
| `compat.neutral-engine-naming` | Mod and shader-pack brand names stay inside adapter packages. Engine code names capabilities. |
| `size.main-source-file`, `size.test-source-file` | 800 lines for production sources, 1500 for tests. Extract a cohesive type before adding behaviour. |
| `hygiene.console-output` | No `System.out`, `System.err`, `println` or `printStackTrace` outside the play CLI. |
| `hygiene.suppressed-diagnostics` | No new `@Suppress` or `@SuppressWarnings`. |
| `hygiene.jvm-assertions` | Use `require` and `check`, not `assert`. |
| `hygiene.internal-jdk-access` | No `Unsafe` or `jdk.internal` imports. |
| `license.header` | Every source file carries the project GPL notice. |

The older source-scanning tests in `src/test/java/de/bixilon/minosoft/architecture/`
remain authoritative for the terrain, OpenGL-instrumentation and entity
render-state boundaries.

## Accepted debt and the ratchet

`guardrails/baseline.tsv` records the violations that existed when the gate was
introduced on 2026-12-03 (370 entries). A baselined file may keep its recorded
measure but may not exceed it; every other file must meet the rule outright.

- When a change improves a baselined file, the tool says so. Run
  `./dev/guardrails.sh --tighten` and commit the smaller baseline.
- The baseline only shrinks. `--tighten` never adds or raises an entry.
- Do not hand-edit an entry to make a commit pass. A new exception needs the
  repository owner's explicit approval, and the commit body must say why the
  design could not be changed.
- Error Prone has the same arrangement in `build.gradle.kts`: `javaLintDebt`
  lists the checks existing code violated, per module. Fix the findings and
  delete names from that list; never add one.
- Do not bypass the hooks with `--no-verify`.

## Adding or changing a rule

Add the rule with its principle and remedy, add a focused case to
`GuardrailsTest`, run `./gradlew :guardrails:check`, and record any existing
violations with `./dev/guardrails.sh --report` only in the same commit that
introduces the rule. Prefer a rule that names a design boundary over one that
polices style.
