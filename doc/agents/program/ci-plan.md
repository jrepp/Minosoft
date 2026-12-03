<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# CI and checks plan (GUARD-7)

This is the plan for milestone M1 in the [program](README.md). It states what
runs where today, what is planned, and what each planned item needs. Statements
about "today" were checked against the workflow files and the Gradle build on
2026-12-03. Status: proposed, awaiting the repository owner's agreement.

## What exists today

- **Commit hooks** (`.githooks/`, enabled per clone by `dev/install-hooks.sh`):
  `pre-commit` runs `dev/guardrails.sh` over the working tree, then compiles
  each Java module that has staged `.java` changes (`compileJava` and
  `compileTestJava`, which is Error Prone with `-Werror`). `commit-msg` checks
  the Conventional Commits subject. Hooks can be skipped, so they are advisory.
- **GitHub Actions, `build.yml` ("Gradle CI")**: one job, `gradle`, on a matrix
  of ubuntu, windows and macos with Java 25 (zulu). It runs on pushes and pull
  requests to `main` and `master`, except changes that touch only `**.md`,
  `schemas/**`, `.editorconfig` or `.gitignore`. Steps: `:debug-core:test`,
  `assemble`, `test` on parallel workers, the isolated performance gate, the Mesa/xvfb Iris OpenGL gate (ubuntu
  only), `integrationTest`, two `fatJar` packages, artifact uploads. It does
  not run `check`, `:guardrails:verifyGuardrails` or `dev/guardrails.sh`.
- **GitHub Actions, `guardrails.yml` ("Guardrails")**: added by GUARD-8, see
  below.
- **GitLab, `.gitlab-ci.yml`**: upstream's pipeline. Its rules select `master`
  and merge requests, so it does not select the fork's `main`. It runs
  `assemble`, `test`, `integrationTest`, then packaging and release scripts. It
  has no guardrails step. It is left unchanged; this plan covers GitHub only.
- **Gradle**: `:guardrails:check` depends on `verifyGuardrails` and the
  module's tests. Error Prone is applied to `debug-core`, `play-util`,
  `debug-server-fabric`, `character-test-fabric` and `guardrails`; all Java
  compiles use `-Xlint:all -Werror` and Kotlin uses warnings as errors.
  `build.gradle.kts` does not wire `integrationTest` or `benchmark` into
  `check`.
- **Branch protection**: `main` is not protected and has no required status
  checks (GitHub API, 2026-12-03).
- **Not yet**: a nightly (`schedule`) trigger, any pack or compliance-matrix
  job, a clean-clone job, and any scenario job.

## Checks by tier

"Yes" means it runs today. "GUARD-n" means planned under that deliverable and
not running yet.

| Check | Commit hook | Pull request to `main` | Push to `main` | Nightly |
| --- | --- | --- | --- | --- |
| Structural guardrails (`dev/guardrails.sh`) | Yes | Yes (`guardrails.yml`) | Yes (`guardrails.yml`) | — |
| Conventional Commits subject | Yes | Not yet (no owner; see open questions) | — | — |
| Error Prone and `-Werror` on the Java modules | Staged modules only | Yes, all five modules (`guardrails.yml`) | Yes | — |
| `:guardrails:check` (rules plus `GuardrailsTest`) | Only when `guardrails/` Java is staged | Yes (`guardrails.yml`) | Yes | — |
| Module tests: `debug-core`, `play-util`, `render-contracts`, `debug-server-fabric`, `character-test-fabric` | No | Yes (`guardrails.yml`; again inside the matrix `test` step) | Yes | — |
| `assemble`, root `test`, `integrationTest` on ubuntu, windows, macos | No | Yes (`build.yml`), skipped for docs-only changes | Yes, same filter | — |
| Iris OpenGL 4.3 gate (Mesa llvmpipe, xvfb) | No | Yes (`build.yml`, ubuntu leg) | Yes | — |
| `fatJar` packages and artifacts | No | Yes (`build.yml`) | Yes | — |
| Pack prepare, pair verify, compliance matrices | No | GUARD-10, when `modpacks/` changes | GUARD-10 | — |
| Clean-clone build and capstone pack prepare | No | No | No | GUARD-11 |
| Headless scenario smoke | No | GUARD-12 | GUARD-12 | — |
| Live-server Harvest and Lantern scenarios | No | No | No | GUARD-12 |

## Time budgets

| Tier | Budget | Basis today |
| --- | --- | --- |
| Commit hook | 5 s without staged Java; 60 s with | `dev/guardrails.sh` took 1.7 s locally. Module compile time with a warm daemon was not measured separately. |
| Pull request, fast job | 5 min target, 15 min job timeout | The job's Gradle command took 28 s locally with every task rerun on warm dependency caches. Cold-runner time is not yet measured; the two Fabric modules resolve Minecraft 1.20.4 through Loom on a cold cache. |
| Pull request and `main`, matrix | 15 min target, 30 min job timeout (existing) | The two successful runs on 2026-09-10 finished in about 9 and 10.5 minutes of wall-clock time. |
| Nightly | 60 min | Not yet; no job exists to measure. |

Set the fast-job budget from the first five runs on `main` and lower the
timeout to about twice the observed median.

## Runner requirements

| Job | Runner | Needs |
| --- | --- | --- |
| Guardrails and Java lint | `ubuntu-latest` | Java 25 (zulu). No display, GPU or network service beyond dependency downloads. |
| Matrix build | `ubuntu-latest`, `windows-latest`, `macos-latest` | Java 25 (zulu); the `./it` assets cache. |
| Iris OpenGL gate | ubuntu leg of the matrix | Mesa software rendering (`libgl1-mesa-dri`, `libglx-mesa0`, `mesa-utils`), `xvfb`, `xauth`, and a hash-checked shader pack download from the Modrinth CDN. No GPU. |
| Pack checks (GUARD-10) | `ubuntu-latest` | Network access to artifact hosts; an empty modpack store. |
| Clean clone (GUARD-11) | `ubuntu-latest`, no restored caches | Every capstone artifact resolvable from a public URL and hash. |
| Headless scenario smoke (GUARD-12) | `ubuntu-latest` | To be determined; `play.sh scenario run` is documented as a runner for a live client and server, and no headless mode exists yet. |
| Live scenarios (GUARD-12) | Not decided | A Minecraft 1.20.4 Fabric server (EULA acceptance, server JAR download), a client with a GL context, and for Lantern frame-rate gates a real GPU. Hosted runners provide only software GL. **Not added now.** |

The repository is public, so the hosted runners above carry no per-minute
charge under GitHub's current terms for public repositories.

## Required status checks

Proposed for GUARD-9. Nothing is required today.

| Check name | Require | Reason |
| --- | --- | --- |
| `Guardrails and Java lint` | Yes, once it has passed on `main` | Fast, has no path filter, so it always reports. |
| `gradle (ubuntu)`, `gradle (windows)`, `gradle (macos)` | Yes, after the path filter is resolved | `build.yml` uses `paths-ignore`. A required check that a path filter skips stays pending and blocks the merge, so docs-only pull requests would be blocked. Options: drop the workflow-level filter and skip the heavy steps inside the job, or add one always-running summary job and require only that. |
| Pack checks, scenario smoke | When GUARD-10 and GUARD-12 land | Same always-reports constraint applies to a job limited to `modpacks/` changes. |
| Nightly jobs | No | They do not run on pull requests; report failures by issue or notification instead. |

## Delivery

### GUARD-8: gates on `main` and pull requests (in progress)

`.github/workflows/guardrails.yml` runs one ubuntu job, `Guardrails and Java
lint`, on pushes to `main`, pull requests to `main` and manual dispatch:

```sh
./dev/guardrails.sh
./gradlew :guardrails:check :debug-core:test :play-util:test \
  :render-contracts:test :debug-server-fabric:test :character-test-fabric:test
```

- Unit tests run on parallel workers, on purpose: serializing them would hide
  thread-safety and shared-state defects. The one wall-clock gate,
  `TerrainPerformanceTelemetryTest`'s p95 A/B check, is tagged `performance`,
  excluded from `test`, and runs alone through
  `./gradlew :render-contracts:performanceTest` as its own step. It is a
  single-threaded timing measurement that needs an idle machine; it is not a
  concurrency test.
- It has no path filter, so documentation-only changes also run it. That is
  the price of being usable as a required check.
- `build.yml` is unchanged. Together the two workflows run every task that
  `./gradlew check` would run (each project's `test`, plus `verifyGuardrails`);
  the root project's `test` runs only in the matrix.
- Remaining to close the gate: a green run on `main`, and a pull request that
  deliberately violates a rule and fails.

### GUARD-9: required checks and branch protection

Needs: repository admin rights; GUARD-8 green on `main`; a decision on the
`build.yml` path filter (see above); a decision on whether administrators are
bound by the rule. Gate evidence: a failing check blocks a merge.

### GUARD-10: pack checks

Needs: COURIER-4 (`modpack verify-pair`, not yet implemented) and LOADOUT-6
(the compliance-matrix test, not yet implemented). `./play.sh modpack prepare`
exists today and can be exercised first. Also needs: a store location on the
runner, a decision on caching downloaded artifacts between runs, and a way to
keep the job reporting when `modpacks/` is untouched if it is to be required.

### GUARD-11: clean-clone job

Needs: COURIER-11, since the Naturalist port, wizard pack, character-test mod,
content-forge output and VoxeLibre base resolve only from local caches or
sibling checkouts today; LOADOUT-1 (`modpacks/capstone` does not exist yet); a
`schedule` trigger, which runs only from the default branch; caches disabled
for the job; a failure-notification route.

### GUARD-12: scenario tiers

Needs, smoke tier: a scenario subset that runs without a Minecraft server, and
a headless way to run it (neither exists yet). Needs, nightly live tier: a
runner decision (self-hosted with a GPU, or hosted with software GL and no
frame-rate gates); COURIER-6 and COURIER-7 so the job provisions its own
isolated server and world; EULA handling for an unattended job; BENCH-1 and
BENCH-2 for the Harvest verbs; artifact upload of the evidence bundle. No
live-server job is added before those exist.

## Open questions

1. Is the tier table and the required-check proposal agreed?
2. Which option resolves the `build.yml` path filter for required checks?
3. Should pull requests check Conventional Commits subjects, given the
   `commit-msg` hook can be skipped?
4. Should `guardrails.yml` also run on `master`, or is `master` only the
   upstream reference?
5. Is a self-hosted GPU runner acceptable for the nightly live tier?
