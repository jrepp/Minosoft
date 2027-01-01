<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Workstreams

Deliverables are listed in delivery order within each stream. Status is
`Not started` unless stated. See the [program index](README.md) for milestones
and tracking rules.

## Trunk: integration and branch hygiene (M0)

Status: TRUNK-1 to TRUNK-3 done 2026-12-03. The in-flight work landed as
eight grouped commits plus a merge of `origin/main`, pushed directly; the two
defects it carried (a Windows debug-server lifecycle bug and an input test
utility gap) were fixed in [#6](https://github.com/jrepp/Minosoft/pull/6).
Merged branches and the stale worktree are removed.

Outcome: one clean `main` that every stream builds on. This is the immediate
priority: land everything quickly, then pivot to M2. From here on, each
deliverable is developed in its own worktree.

| ID | Deliverable | Gate |
| --- | --- | --- |
| TRUNK-1 | Commit the in-flight work on `agent/content-pipeline-hardening` (162 changed files on 2026-12-03) as reviewable, independently buildable commits | `test` and affected module tests pass per commit group |
| TRUNK-2 | Bring the branch up to `origin/main` (12 commits behind) and merge by pull request | CI green on the pull request |
| TRUNK-3 | Retire merged branches and the stale worktree | `git branch -a` shows only live work |

## Guardrail: code health, guardrails and CI (M0, M1, then continuous)

Outcome: structure improves monotonically; agents get design feedback at
commit time. Rules are in [the guardrails guide](../guides/guardrails.md).

| ID | Deliverable | Gate | Status |
| --- | --- | --- | --- |
| GUARD-1 | Structural guardrails with a ratcheted baseline, Error Prone on Java modules, commit hooks | Hooks pass on the current tree | Done 2026-12-03 |
| GUARD-2 | Clear the Error Prone debt list for `play-util` and `debug-server-fabric` (about 70 findings); move `util/play` out of the default package | `javaLintDebt` is empty | |
| GUARD-3 | Split the three largest production files along existing seams: `Play.java` (5,947 lines), `ClientDebugChannel.kt` (5,330), `IrisLegacyShaderTransformer.kt` (5,032) | Each below 1,500 lines with unchanged tests | |
| GUARD-4 | Remove Fabric imports from `protocol`, `data` and `input` by introducing neutral session and world hooks | `layer.mod-adapters-at-the-edge` baseline has no entries outside `gui` | |
| GUARD-5 | Move the ten fork-added OpenGL users behind the render-system abstraction | `backend.graphics-api-containment` baseline is upstream's one file | |
| GUARD-6 | Kotlin lint once a linter supports the project's Kotlin version; evaluate type-aware dependency rules | Runs in `check` with a baseline | |

### M1: gates in CI

The local hooks can be skipped, so until these land the guardrails are
advisory. GUARD-7 is a planning deliverable; the rest deliver its plan. The
plan is [the CI and checks plan](ci-plan.md).

| ID | Deliverable | Gate | Status |
| --- | --- | --- | --- |
| GUARD-7 | CI and checks plan: which checks run where (hook, pull request, `main`, nightly), time budget per tier, runner needs for GL and live-server jobs, and what is a required check | Plan recorded here and agreed | In progress: plan landed in [#3](https://github.com/jrepp/Minosoft/pull/3); owner agreement on the tier table and required checks is open |
| GUARD-8 | `./gradlew check` on `main` and on pull requests, including guardrails, Error Prone and every subproject's tests | A deliberately violating pull request fails | In progress: the Guardrails workflow landed in [#3](https://github.com/jrepp/Minosoft/pull/3) and passes; it does not yet run every subproject through `check`, and the violating-pull-request gate has not been demonstrated |
| GUARD-9 | Required status checks and branch protection on `main` | A failing check blocks merge | |
| GUARD-10 | Pack checks in CI: every pack prepares from an empty store, pairs verify (COURIER-4), compliance matrices validate (LOADOUT-6) | Runs on pull requests that touch `modpacks/` | |
| GUARD-11 | Clean-clone job: a fresh checkout with an empty store builds and prepares the capstone pack with no local cache (decision 9) | Nightly on `main` | |
| GUARD-12 | Headless scenario smoke tier, then a nightly live tier for the Harvest and Lantern scenarios | Results published as artifacts | |

GUARD-3 to GUARD-5 are scheduled opportunistically: do the split when a
milestone deliverable next needs to grow the file, since the size rule will
block that growth anyway.

## Courier: content and pack delivery (M2, M7)

Outcome: one definition produces a verified client view and server view, a
provisioned server instance, and a join that is proven compatible.

Format policy: prefer formats with a public specification and open-source
tooling, and no platform account or API key to resolve artifacts. Packwiz
(text manifests, MIT-licensed tooling) and Modrinth `.mrpack` (published
specification, direct download URLs with hashes) meet that. CurseForge
`manifest.json` packs reference project and file IDs that need the CurseForge
API and honour per-mod distribution opt-outs, so they are import-only and
deferred until a pack we want exists nowhere else. Mounting a pack does not
grant redistribution rights; exported packs reference artifacts by URL and
hash and never embed third-party JARs.

Observed today: client pack (`--modpack`) and server pack
(`MINOSOFT_SERVER_MODPACK`, default `fabric-stack`) are chosen independently;
artifacts carry a `side` field (12 both, 23 client, 5 server across packs, counted from the manifests on 2026-12-03);
a trajectory isolates client state but not the dedicated server's directory,
port or level; the server is the official Minecraft 1.20.4 Fabric server and
requires its EULA.

| ID | Deliverable | Gate | Status |
| --- | --- | --- | --- |
| COURIER-1 | Delivery model written down: a pack is one manifest with per-artifact `side`; the server view is the `server` and `both` artifacts; the client view is the `client` and `both` artifacts plus client-only additions. The client view is a non-strict superset of the server view's `both` artifacts. | Recorded in map 08 and `modpacks/README.md` | Done 2026-12-03 ([#5](https://github.com/jrepp/Minosoft/pull/5)) |
| COURIER-2 | Standard formats, open first. Packwiz stays the source-of-truth authoring format (already used by every pack here). Add Modrinth `.mrpack` as the interchange format: `./play.sh modpack import FILE.mrpack` produces a Packwiz pack with hashes preserved, and `modpack export` writes an `.mrpack`. | Round trip of `fabric-stack` preserves every artifact URL, hash and side; an upstream `.mrpack` imports without hand edits | |
| COURIER-3 | Side mapping: `.mrpack` per-file `env` (client and server each `required`, `optional` or `unsupported`) maps to and from the Packwiz `side` field, including optional client extras; `overrides`, `client-overrides` and `server-overrides` map to the client and server views | Fixture packs for each combination in `play-util` tests | |
| COURIER-4 | `./play.sh modpack verify-pair CLIENT SERVER`: every `both` artifact on the server is present on the client at a compatible version; registry-affecting client extras are rejected; cosmetic client extras are allowed and listed | Passing and failing fixture pairs in `play-util` tests | Done 2026-12-03 ([#5](https://github.com/jrepp/Minosoft/pull/5)) |
| COURIER-5 | Launch refuses an unverified pair and prints the difference; `status --json` reports both pack identities and hashes | Scenario assertion | |
| COURIER-6 | Isolated server instance per trajectory: own directory, port, level, `server.properties` and mods (trajectory backlog P1) | Two trajectories run concurrently without sharing a world | |
| COURIER-7 | One command provisions a fresh world: seed, game mode, pack pair, EULA acknowledgement, safe spawn, start and readiness | Empty store to joined client with no manual step | |
| COURIER-8 | Join-time handshake: the server bridge advertises pack id and index hash; the client compares it with its prepared view before play | Mismatch is reported in the client and through the debug channel | |
| COURIER-9 | Shader pack options, resource-pack order and the composed generated-content hash are part of the pack lock | Options no longer live only in a cache directory | |
| COURIER-10 | Document the server dependency and its boundary (capstone decision 2) | Recorded in map 04 | |
| COURIER-11 | Reproducible from a clone (decision 9): every capstone artifact resolves from a public URL and hash or is built by the repository. Covers the wizard pack, the character-test mod, content-forge output and the VoxeLibre base, which today need a local cache or sibling checkout | GUARD-11 clean-clone job passes | |
| COURIER-12 | Modpack-aware launcher, design first: what a user-facing launcher must do (select or import a pack, prepare client and server views, provision and start the server, accept the EULA, launch, update), and whether it extends `play-util` or is a new front end | Design recorded and agreed before any build work; needed for M7 | In progress: design recorded in [launcher design](launcher-design.md), agreement pending |

## Loadout: unified capstone stack (M2, M4)

The [compliance matrices](../../../modpacks/compliance/) are this stream's
scoreboard: one per family (client mods, content, shader packs, server). A
deliverable is done when the cells it targets move, with evidence.

| ID | Deliverable | Gate | Status |
| --- | --- | --- | --- |
| LOADOUT-1 | `modpacks/capstone` composed from `fabric-stack`, the Distant Horizons resource packs and the `standalone` content stack; ladder created | `modpack prepare` and `verify-pair` pass; every client artifact reports an adapter | |
| LOADOUT-2 | Naturalist on a fresh world (a previous attempt on an existing world was rejected) | Registry sync and spawning verified on the capstone world | |
| LOADOUT-3 | Deferred (decision 5): Tech Reborn against the server. Tracked only through its `deferred` rows in the compliance matrices until after the capstone | None for the capstone | |
| LOADOUT-4 | Refresh `modpacks/catalog.tsv` dispositions | Catalog matches ladders | |
| LOADOUT-5 | Freeze the stack and lock for M7 | No pack change without re-running M2 | |
| LOADOUT-6 | Check the compliance matrices mechanically: every pinned artifact has a row in its families, every row names an existing pack and evidence path, values use the vocabulary | `./dev/guardrails.sh` and `./gradlew :guardrails:check` fail on a missing or stale row | Done 2026-12-03 ([#4](https://github.com/jrepp/Minosoft/pull/4)) |
| LOADOUT-7 | Loader-independent adaptation for Fabric, NeoForge and native mods; Mekanism is the first NeoForge target. Expansion of M2/M4, without changing the frozen capstone requirements. | Pinned isolated reference server and Minosoft adapter pass machine, energy, persistence and cross-mod acceptance through shared contracts | In progress: [design and delivery slices](../backlog/loader-neutral-mod-adaptation.md); shared energy/content/payload contracts, exact NeoForge join and client-driven smelter with restart persistence verified; [shared pack inventory](../evidence/2026-12-10-external-pack-inventory.md) and [managed NeoForge client pack](../evidence/2026-12-10-neoforge-managed-pack.md) added; [Crusher/Enrichment Chamber processing](../evidence/2026-12-10-neoforge-electric-processors.md) and [two-artifact Generators lane](../evidence/2026-12-10-neoforge-generators.md) verified; managed server provisioning, generator, sided transfer and broader pack acceptance remain open |

## Harvest: survival and harvest loop (M3, M4)

Each verb is a scenario under `acceptance/scenarios/` asserting server-side
state, run in survival mode on the capstone world.

| ID | Verb | Evidence today |
| --- | --- | --- |
| HARVEST-1 | Break blocks with correct speed per tool and block | Mining cadence and one stone break |
| HARVEST-2 | Item drop, pickup and stack merge | Drop render canary only |
| HARVEST-3 | Inventory and container moves in survival | Sort, transfer, right-drag |
| HARVEST-4 | Craft in the 2x2 and 3x3 grids and take the output | None |
| HARVEST-5 | Tool tiers and durability | None |
| HARVEST-6 | Furnace smelting with fuel | None |
| HARVEST-7 | Till, plant, grow and harvest crops | None |
| HARVEST-8 | Hunger, eating, health and regeneration | None |
| HARVEST-9 | Combat, damage and mob drops | None |
| HARVEST-10 | Sleep, day and night cycle, death and respawn | Death screen and respawn |
| HARVEST-11 | Modded verbs: Naturalist animal harvest, JEI lookup, Inventory Management on storage | None |

Note that `acceptance/probes/material-biome-isolation.json` asserts creative
mode; survival scenarios need their own reference setup.

## Lantern: shaders, lighting and water (M5)

| ID | Deliverable | Gate |
| --- | --- | --- |
| LANTERN-1 | Named capstone visual workload: fixed poses for open water, shoreline, underwater, cave, forest dusk, noon vista; names the reference machine, window size and view distance for the 60 FPS target | Repeatable per the performance-measurement guidance |
| LANTERN-2 | Qualify both candidate packs on LANTERN-1 and record capstone decision 1 | Median and p95 frame time, checked screenshots |
| LANTERN-3 | Water: complete the multi-pose real-OpenGL re-check opened by the August audit | Checked baselines |
| LANTERN-4 | 60 FPS for the chosen pack (decision 7) | 30-minute soak at or above 60 FPS on the LANTERN-1 reference setup |
| LANTERN-5 | Close the defects that affect a moving player: native-to-LOD band, cold-load gaps, terrain pop, camera-motion banding | Per-defect evidence |
| LANTERN-6 | Native (shader-off) fallback is playable, including sky | Capstone scenario passes with shaders off |

## Fauna: entities and creatures (M4)

| ID | Deliverable | Gate |
| --- | --- | --- |
| FAUNA-1 | Dedicated renderers for the vanilla mobs the capstone world spawns, replacing the pale humanoid fallback | No fallback render in the capstone biomes |
| FAUNA-2 | Naturalist render layers, textures and sound timing | Checked remote pixels |
| FAUNA-3 | EMF and ETF only as decision 3 requires | |
| FAUNA-4 | Wizard set piece placed in the capstone world with correct materials under the chosen shader | Client visual gate |

## Forge: generated content (M6)

content-forge (`github.com/jrepp/content-forge`) is the upstream producer
(decision 11): its build emits the pack, and Minosoft and the server consume
that pack. Deliverables marked (cf) land in the content-forge repository.

Findings from the 2026-12-03 content-forge validation and coverage surveys
(run from a scratch worktree and read-only respectively) put pipeline
reproducibility ahead of the contract. These come first:

| ID | Deliverable | Gate |
| --- | --- | --- |
| FORGE-14 | (cf) Break the demand-queue cycle: the first pipeline stage needs a queue only Minosoft's `./play.sh content queue` produces, and that queue treats the previous `out/` as a source, so a clean run emits no blockstates | The pipeline runs from a clean content-forge clone with no Minosoft checkout and no prior output |
| FORGE-15 | (cf) Fix the two producer defects found: `resolve-candidates.mjs` overwrites base block models with item stubs, and `synth.mjs` overwrites the producer map so a rerun loses provenance for 853 assets | Regression tests in content-forge; the determinism check also covers provenance |
| FORGE-16 | (cf) Decide and implement how Blockbench-authored assets (about 1,170) reach a headless build: commit base shapes and exports, or make the stage headless | Block models and blockstates build without a running Blockbench |
| FORGE-17 | (cf) content-forge CI runs the build, gate, determinism and exemplar checks; commit the character exporter that `modpacks/character-lab/prepare.py` invokes | A clean-checkout CI job produces the pack |
| FORGE-18 | (cf) Survival item models first: tools, ingots and nuggets, block items | Harvest scenarios show no missing item model |

Then the contract and delivery work:

| ID | Deliverable | Gate | Status |
| --- | --- | --- | --- |
| FORGE-5 | Asset provenance map in `doc/agents/`: per asset family (blocks, items, textures, characters, resource packs), the source repository and producer, the generate command, the output location, how it is mounted and how it is pinned | A reader can trace any capstone asset from authoring tool to runtime | In progress: [map](../guides/asset-provenance.md) |
| FORGE-6 | Pack format contract shared by both repositories: the manifest format (Packwiz source, `.mrpack` interchange), required metadata (producer revision, content hash, Minecraft and loader versions), the client view (resource pack) and the server view (data pack: loot, recipes, tags, worldgen), and versioning rules | Contract document committed in both repositories with a shared fixture pack that each side's tests read | In progress: [draft](pack-contract.md) awaiting owner approval |
| FORGE-7 | (cf) content-forge build emits the contract pack: one command produces the client and server views with hashes, replacing the loose `out/` directory handoff | Output validates against the contract fixture tests | |
| FORGE-8 | (cf) content-forge publishes versioned pack releases at stable URLs | A release resolves by URL and hash with no checkout | |
| FORGE-9 | Minosoft consumes the published pack through the modpack store like any other pinned artifact; `content-stacks/standalone.local.json` is no longer needed for the capstone | Clean-clone job (GUARD-11) composes the same pack hash | |
| FORGE-10 | The managed server installs the pack's server view | Generated content has drops and recipes on the capstone world (FORGE-2) | |
| FORGE-11 | (cf) Whole-content lens: one view in content-forge over every target asset (its quality backlog records 4,146 audited targets, 2,816 resolved and 1,330 open), driven by the durable records: the committed `db/*.json` files and the workspace database (`.forge-workspace/workspace.sqlite`). `db/asset-index.db` is a git-ignored, regenerable index and can serve the view but is not the record. The demand queue (4,146 targets) and the index (5,047 rows) describe different sets, so the view must state which it totals. Per asset: family, generation state, review state, Minosoft preview state and whether it ships in the current pack release. Category sheets remain the per-family drill-down from this view | The whole-content view totals match the database, and every asset links to its sheet and its Minosoft preview | |
| FORGE-12 | Minosoft preview results feed the content-forge database: the preview capture reports, per asset, loaded, rendered and baseline-accepted against the pack release it previewed | A preview run updates the whole-content view without manual entry | |
| FORGE-13 | Coverage rolls up into the program: the content compliance matrix row for generated content cites the whole-content totals for the pinned pack release instead of a hand-written gap | The matrix validator checks the cited release exists | |

Earlier deliverables, now sequenced after the contract:

| ID | Deliverable | Gate |
| --- | --- | --- |
| FORGE-1 | Replace placeholder textures and close open models on the survival path. The earlier "about 454 missing textures" figure is stale: every queued texture target is now generated, 267 of them as placeholders, and the open work is 1,306 item models and 23 block models (content-forge asset index, 2026-12-03) | No missing or placeholder render on the Harvest scenarios |
| FORGE-2 | Survival obtainability. Undefined until the owner decides what the server view is for: every generated asset today restyles a vanilla id, which already has drops and recipes on the server (see the pack contract questions) | Obtained and crafted in a Harvest scenario |
| FORGE-3 | Generated content delivered through the pack lock (COURIER-9) rather than a machine-local override file | Fresh checkout reproduces the composed pack hash |
| FORGE-4 | Preview baselines accepted for the block and item sets used in the capstone | Baselines checked in |

## Workbench: trajectory, acceptance and performance tooling (all)

Continues [the trajectory tooling backlog](../backlog/agent-trajectory-tooling.md)
and [the agent-native debugging plan](../backlog/agent-native-debugging-plan.md).
Program-critical items:

| ID | Deliverable | Needed by |
| --- | --- | --- |
| BENCH-1 | Survival-mode scenario support: inventory, health, hunger and block-entity assertions through the debug channel | M3 |
| BENCH-2 | Scripted input sufficient to drive the harvest verbs deterministically | M3 |
| BENCH-3 | GPU steady-state guard for soaks | M5, M7 |
| BENCH-4 | Capstone evidence bundle: one command collects pack lock, seed, scenario results and screenshots | M7 |
