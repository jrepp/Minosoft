<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Asset provenance map (FORGE-5)

Where each asset family is authored, generated, stored and consumed, across
Minosoft and the sibling producer repository content-forge
(`github.com/jrepp/content-forge`). This is a map of what exists, not a design.
The proposed target is in the [pack contract draft](../program/pack-contract.md).

Surveyed 2026-12-03. Minosoft at `2e3e86a6a`. content-forge at `b137cde` on
`main`, **with uncommitted changes in its working tree** (see
[Contradictions](#contradictions-with-the-program-documents), item 3). It was
read only; nothing was built or run in either repository.

## Reading conventions

- **Observed** means the statement was read in the cited file. Paths prefixed
  `cf:` are in content-forge; all others are in this repository.
- **Unknown** means no file read in this survey answers it. Nothing here is
  inferred from expectations about how such tools usually work.
- Counts of generated output (`cf:out/`, `cf:out-survival/`, the asset
  database) describe one machine's git-ignored state on the survey date. They
  are not reproducible facts about either repository.
- "Reproducible from a clone" is judged against capstone decision 9: no
  machine-local cache, sibling checkout or unpublished artifact.

## The pipeline in one view

Observed in `cf:README.md`, `cf:contract/queue.md`, `cf:contract/handoff.md`,
`cf:contract/visual-feedback.md` and `content-stacks/README.md`:

```text
Minosoft  ./play.sh content audit / content queue
            -> .run/content-queues/<stack>.json + .csv        (demand, fingerprinted)
content-forge  pull-queue -> work/queue.csv
               producers (model, raster, blockbench) -> out/  + out/provenance.json
               survival-pack -> out-survival/                 + provenance.json
               db index -> db/asset-index.db   gate / release -> db/release-manifest.json
Minosoft  content-stacks/standalone.local.json  loose-content -> <abs>/content-forge/out
          content-stacks/standalone.json        survival-authored -> ../content-forge/out-survival
          ./play.sh content compose -> <store>/content-stacks/standalone/<fingerprint>/
          ./play.sh content preview -> .run/previews/*.png + *.capture-set.json
content-forge  feedback ingest <Minosoft capture> -> db/visual-feedback.json
```

Every hop between the repositories is a filesystem path on one machine. No hop
is a URL, a published artifact or a pinned revision.

## 1. Asset families

### 1.1 Block models and blockstates

| Aspect | Finding | Status |
| --- | --- | --- |
| Authoring source and tool | Deterministic JSON templates in `cf:producers/model/` (`synth.mjs`, `blockstates.mjs`, `instantiate.mjs`, `resolve-candidates.mjs`, `shapes/`). Bespoke geometry is authored in Blockbench: 19 `.bbmodel` files in `cf:producers/blockbench/sources/`, converted through `cf:producers/blockbench/convert.mjs`, with lineage in `cf:db/conversions.json` (44 entries). A separate authored survival set comes from `cf:scripts/survival-pack.mjs` and `cf:producers/model/survival.mjs`. | Observed: `cf:Makefile`, `cf:contract/queue.md`, `cf:docs/small-survival.md`, directory listings |
| Producer command | `make produce` (model synth, texture synth, candidate resolve, blockstates, reference closure); `make author` for the Blockbench set, which needs a running automation-enabled Blockbench; `make publish` writes provenance; `node scripts/survival-pack.mjs` for the survival overlay. | Observed: `cf:Makefile`, `cf:docs/small-survival.md` |
| Output location | `cf:out/assets/minecraft/{blockstates,models}/` and `cf:out-survival/assets/minecraft/{blockstates,models}/`. On the survey machine: 966 blockstates and 1,307 models in `out/`; 24 blockstates and 26 models in `out-survival/`. Only the `minecraft` namespace is present in either tree. | Observed: directory listing; `cf:.gitignore` ignores `out/**` and `out-survival/` |
| How Minosoft mounts it | `out/` through the `loose-content` directory source, whose path comes from the git-ignored `content-stacks/standalone.local.json` or `MINOSOFT_CONTENT_DIRECTORIES`. `out-survival/` through the `survival-authored` directory source, whose tracked default is the sibling path `../content-forge/out-survival`. `./play.sh content compose` copies both into the composed resource pack. | Observed: `content-stacks/standalone.json`, `content-stacks/README.md`, `util/play/Play.java` (`contentSourcePaths`), `cf:contract/handoff.md` |
| Pinned or hashed today | Per-file SHA-256 in `cf:out/provenance.json` and `cf:out-survival/provenance.json`, both git-ignored. Minosoft computes a SHA-256 fingerprint of the composed pack (`util/play/ContentPackComposer.java`, `fingerprint`) and uses it as the store directory name. No tracked file in Minosoft records a content-forge revision, an expected `out/` hash or an expected composed fingerprint. | Observed: files cited; absence checked by reading `content-stacks/` and `modpacks/` |
| Reproducible from a clone | **No.** Output is git-ignored and regenerated; regeneration needs a pulled Minosoft queue (`cf:work/queue.csv`, git-ignored), and the Blockbench lane needs a sibling Blockbench checkout. Minosoft needs a sibling checkout plus a hand-written overlay. Whether `make produce` alone reproduces today's `out/` byte for byte from a clean clone is **Unknown**; `cf:docs/trajectory.md` records a passing `make verify`, but its completion claims are marked superseded in the same file. | Observed and Unknown as stated |

### 1.2 Block and item textures

| Aspect | Finding | Status |
| --- | --- | --- |
| Authoring source and tool | Procedural generator: `cf:producers/raster/synth-textures.mjs` using the texture core selected by `cf:producers/lib/texture-core.mjs`, which defaults to the retained copy under `cf:producers/vendor/blockbench/` and can be redirected with `FORGE_TEXTURE_CORE`. Golden tiles live in `cf:producers/raster/exemplars/`. `cf:recipes/` exists and is empty. | Observed: `cf:README.md`, `cf:Makefile`, directory listings |
| Producer command | `node producers/raster/synth-textures.mjs --all`, then `node producers/raster/reference-closure.mjs` (both inside `make produce`). Survival diffuse and PBR companions come from `node scripts/survival-pack.mjs`. | Observed: `cf:Makefile`, `cf:docs/small-survival.md` |
| Output location | `cf:out/assets/minecraft/textures/` (1,395 files on the survey machine) and `cf:out-survival/assets/minecraft/textures/` (93 files). | Observed: directory listing |
| How Minosoft mounts it | Same two directory sources as 1.1. Separately, Minosoft generates its own fallback textures for unresolved audit targets (`util/play/GeneratedContentPack.java`, `util/play/GeneratedTextureLibrary.java`) into `<store>/content-providers/generated-compatibility/<fingerprint>/`, from audit stages under `.run/content-audits/`. That layer is the lowest-priority source in the stack. | Observed: `content-stacks/standalone.json`, `util/play/GeneratedContentPack.java` |
| Pinned or hashed today | As 1.1. The Minosoft-generated layer is content-addressed by its own fingerprint, derived from audit input under `.run/`, which is never committed. | Observed: `content-stacks/README.md` |
| Reproducible from a clone | **No**, for the same reasons as 1.1. The Minosoft-generated fallback layer additionally depends on audit stages recorded during live sessions (`.run/content-audits/terrain-local-dojo-stages` is the tracked default path, and the directory is runtime state). | Observed: `content-stacks/standalone.json`, `.gitignore` |

### 1.3 Item models

| Aspect | Finding | Status |
| --- | --- | --- |
| Authoring source and tool | Template item models from `cf:producers/model/synth.mjs`. Authored families use a retained Blockbench source: `cf:producers/blockbench/items/ingots/` (`family.json`, `source.bbmodel`, `source-provenance.json`), the only family present. The hosted workspace (`npm run workspace`) edits these through a pinned Blockbench web build. | Observed: `cf:docs/item-family-review.md`, `cf:docs/local-workspace.md`, directory listing |
| Producer command | `npm run items:export -- producers/blockbench/items/ingots/family.json --port PORT` against an automation-enabled Blockbench; or **Build review candidate** in the workspace. | Observed: `cf:docs/item-family-review.md`, `cf:docs/local-workspace.md` |
| Output location | Immutable candidate packs under `cf:work/item-families/<family>/exports/<fingerprint>/` (git-ignored). Candidate packs "do not automatically enter `out/`, the running client, or the approved release manifest". Approved selections are built into a deterministic resource-pack ZIP stored in `cf:.forge-workspace/workspace.sqlite` and offered as a download. | Observed: `cf:docs/item-family-review.md`, `cf:docs/local-workspace.md`, `cf:scripts/workspace/workflow.mjs` |
| How Minosoft mounts it | Only transiently: the workspace's **Validate in Minosoft** job materializes the candidate as the last content layer and runs `content preview`. No tracked Minosoft file mounts an approved workspace ZIP. | Observed: `cf:docs/local-workspace.md`, `doc/agents/evidence/2026-09-09-workspace-item-preview.md` |
| Pinned or hashed today | The ZIP carries `forge-lock.json` (profile, selected source, candidate, approval, evidence and toolchain identities, per-file SHA-256) and is rebuilt byte-identically for the same selection. It is not referenced from Minosoft. | Observed: `cf:scripts/workspace/workflow.mjs`, `cf:docs/workspace-acceptance.md` |
| Reproducible from a clone | **No.** Revisions, approvals, evidence and builds live in `.forge-workspace/`, which the documentation calls durable local state that is "not regenerable". Demand is large: 1,306 of 1,330 actionable queue targets were item models on 2026-09-08. | Observed: `cf:docs/local-workspace.md`, `cf:docs/quality-backlog.md` |

### 1.4 Character rigs and animations (the wizard)

| Aspect | Finding | Status |
| --- | --- | --- |
| Authoring source and tool | `cf:producers/blockbench/entities/wizard/source.bbmodel`, Blockbench `free` format: 40 elements, 13 embedded textures, five looping animations, SHA-256 `bcaba4df…997da`. It is a copy of a local `blockbench-exports/wizard_gray.bbmodel`; the project declares no author or license, so those fields are unset. | Observed: `cf:producers/blockbench/entities/wizard/README.md` |
| Producer command | `python3 modpacks/character-lab/prepare.py --store STORE`, which runs `node cf:producers/blockbench/character-export.mjs SOURCE OUTDIR`, then `./gradlew :character-test-fabric:test :character-test-fabric:remapJar`, zips `resources/`, seeds a portable cache and rewrites the pack's manifests. | Observed: `modpacks/character-lab/prepare.py`, `cf:docs/character-export.md` |
| Output location | `STORE/exports/<identity>/` (`resources/`, `server/wizard.json`, `source.bbmodel`, `export-report.json`); `STORE/artifacts/wizard-<identity16>.zip`; `STORE/cache/sha256/<hash>/<file>`. The documented store is `~/Library/Caches/Minosoft/character-lab`. | Observed: `modpacks/character-lab/prepare.py`, `modpacks/character-lab/README.md` |
| How Minosoft mounts it | Client: `modpacks/character-lab/resourcepacks/wizard.pw.toml` (`side = "client"`), plus two `--content-source directory=` arguments (the export's `resources/` and content-forge's `out/`). Server: `mods/character-test.pw.toml` (`side = "server"`), with the catalog directory passed through `MINOSOFT_CHARACTER_CATALOG`. | Observed: `modpacks/character-lab/prepare.py`, `modpacks/character-lab/resourcepacks/wizard.pw.toml` |
| Pinned or hashed today | SHA-256 in both `.pw.toml` files, but with `url = "minosoft-cache:<filename>"`, which has no network fallback (`util/play/Play.java`, `resolveArtifact`). The export identity is a SHA-256 over the source and three exporter files. | Observed: files cited |
| Reproducible from a clone | **No.** The artifacts resolve only from a seeded local cache. `prepare.py` defaults to sibling `../content-forge` and `../VoxeLibre`. The exporter files `character-export.mjs` and `character-expression.mjs` were **untracked** in the content-forge working tree on the survey date, so a clone of content-forge does not contain them. | Observed: `modpacks/character-lab/prepare.py`; content-forge `git status` at survey time |

### 1.5 Third-party resource packs

| Aspect | Finding | Status |
| --- | --- | --- |
| Authoring source and tool | Upstream authors; not produced here. | Observed: `content-stacks/README.md` |
| Producer command | None. `./play.sh modpack prepare PACK` downloads and verifies. | Observed: `modpacks/README.md` |
| Output location | `<store>/artifacts/<hash-format>/<hash>/<filename>`. | Observed: `util/play/Play.java` (`resolveArtifact`) |
| How Minosoft mounts it | Packwiz `resourcepacks/*.pw.toml`, mounted in filename order. `distant-horizons-bliss` pins Faithful 32x, GUI Revision, Open Assets Lib and Vanilla Evolved; `fabric-stack` pins Enhanced Audio. The `standalone` content stack pulls the four `distant-horizons-bliss` archives in as `managed_resource_pack` sources by artifact filename. | Observed: `modpacks/distant-horizons-bliss/resourcepacks/`, `modpacks/fabric-stack/resourcepacks/enhanced-audio.pw.toml`, `content-stacks/standalone.json` |
| Pinned or hashed today | URL plus SHA-512 per artifact; each manifest's SHA-256 is in `index.toml`; `index.toml`'s SHA-256 is in `pack.toml`. | Observed: `modpacks/fabric-stack/` |
| Reproducible from a clone | **Yes, by manifest**: public URL and hash, no local input. Whether every URL still resolves was not tested in this survey (no network or launcher run). Optional user-supplied archives (`MINOSOFT_RESOURCE_PACKS`, `MINOSOFT_FAITHFUL_PACKS`) are machine-local and unpinned by design. | Observed: manifests; reachability Unknown |

### 1.6 Shader packs

| Aspect | Finding | Status |
| --- | --- | --- |
| Authoring source and tool | Upstream authors; not produced here. | Observed: `modpacks/README.md` |
| Producer command | None. | Observed |
| Output location | `<store>/artifacts/…`, staged separately from resource packs and never mounted as one. | Observed: `modpacks/README.md` |
| How Minosoft mounts it | `shaderpacks/*.pw.toml`, at most one per pack, selected through the Iris adapter unless `MINOSOFT_SHADER_PACK` overrides it. | Observed: `modpacks/README.md`, `util/play/Play.java` |
| Pinned or hashed today | The archive: URL plus SHA-512 (`modpacks/fabric-stack/shaderpacks/bliss.pw.toml`). The options: the pack contract allows a top-level `shader-options` key in `pack.toml`, but no `pack.toml` under `modpacks/` contains one. | Observed: `modpacks/README.md`; search of `modpacks/*/pack.toml` |
| Reproducible from a clone | **Archive yes, options no.** The program index states the tuned Bliss options exist only in a local cache directory; nothing tracked contradicts that. Where that cache file is was not located in this survey: **Unknown**. | Observed: `doc/agents/program/README.md`; Unknown as stated |

### 1.7 VoxeLibre base

| Aspect | Finding | Status |
| --- | --- | --- |
| Authoring source and tool | The upstream VoxeLibre project. Minosoft reads its `textures/`, `tools/Conversion_Table.csv` and `LEGAL.md`. | Observed: `util/play/ContentPackAdapter.java` (`prepareVoxeLibre`) |
| Producer command | Implicit in `./play.sh content compose` and in a launch with `MINOSOFT_CONTENT_PROVIDER=voxelibre`. | Observed: `content-stacks/standalone.json`, `util/play/Play.java` |
| Output location | `<store>/content-providers/voxelibre/<fingerprint>/` with a `provenance.json`. | Observed: `util/play/ContentPackAdapter.java` |
| How Minosoft mounts it | The `voxelibre-base` source in `content-stacks/standalone.json`, second-lowest priority. | Observed: `content-stacks/standalone.json` |
| Pinned or hashed today | The adapted output is fingerprinted. The input checkout is not pinned: the source is `MINOSOFT_VOXELIBRE_ROOT`, default `../VoxeLibre`, with no revision or hash in any tracked file. | Observed: `util/play/Play.java`, `content-stacks/standalone.json` |
| Reproducible from a clone | **No.** It requires a sibling checkout at an unrecorded revision. The upstream URL and the revision in use are **Unknown** from the files read. | Observed and Unknown as stated |

### 1.8 Server-side data (loot, recipes, tags, world generation)

| Aspect | Finding | Status |
| --- | --- | --- |
| Authoring source and tool | **None for generated content.** No script or producer in content-forge writes a data pack; a search of `cf:scripts/` and `cf:producers/` for loot tables, recipes or `data/minecraft` matched only the preview-function hashing in `cf:scripts/workspace/minosoft.mjs` and a README. The only content-forge output aimed at a server is the wizard's animation catalog `server/wizard.json`, which is a mod input, not a data pack. | Observed: search of content-forge; `cf:docs/character-export.md` |
| Producer command | None. | Observed |
| Output location | None for generated content. Minosoft has two checked-in data packs of its own: `acceptance/datapacks/content-preview/` and the fixtures listed in `modpacks/<pack>/fixtures.tsv` (for example `naturalist-controller-render`). | Observed: `modpacks/fabric-stack/fixtures.tsv`, `util/play/Play.java` |
| How Minosoft mounts it | Fixture and preview data packs are written into the **client** resources profile (`data_packs`) for the trajectory. No code path was found that installs a data pack into the dedicated server's world. World-generation and gameplay data reach the server only inside mod JARs with `side = "server"` or `"both"` (Terralith, Tectonic, Naturalist). | Observed: `util/play/Play.java` (profile `data_packs` writer), `modpacks/fabric-stack/mods/`; server install path not found by search |
| Pinned or hashed today | Fixtures: a SHA-256 manifest over `resources/` and `datapacks/` recorded in `fixtures.tsv`, and `fixtures.tsv` is in the pack index. Mod JARs: URL plus SHA-512. | Observed: `util/play/Play.java` (`contentFixtureManifest`), `modpacks/fabric-stack/index.toml` |
| Reproducible from a clone | **Not applicable for generated content: nothing is produced.** Every asset content-forge emits is in the `minecraft` namespace, so it restyles existing vanilla identifiers. What server data FORGE-2 therefore requires is an owner question (see the [pack contract](../program/pack-contract.md#open-questions-for-the-owner)). | Observed: `cf:out/` listing |

## 2. Environment variables and machine-local paths

### Read by Minosoft

| Variable | Default | Read in | Purpose |
| --- | --- | --- | --- |
| `MINOSOFT_MODPACK_STORE` | macOS `~/Library/Caches/Minosoft/modpacks`; Windows `%LOCALAPPDATA%\Minosoft\modpacks`; otherwise `$XDG_CACHE_HOME/minosoft/modpacks` | `util/play/Play.java` (constructor, `defaultModpackStore`) | Content-addressed store: `artifacts/`, `packs/`, `content-providers/`, `content-stacks/`, `trajectories/` |
| `MINOSOFT_MODPACK_CACHE` | unset | `util/play/Play.java` (constructor, `portableCacheArtifact`); set by `modpacks/character-lab/prepare.py` | Portable `<cache>/<hash-format>/<hash>/<filename>` source for `minosoft-cache:` URLs |
| `MINOSOFT_MODPACKS_DIR` | `modpacks` | `util/play/Play.java` | Pack definition directory |
| `MINOSOFT_MODPACK`, `MINOSOFT_SERVER_MODPACK` | empty, `fabric-stack` | `util/play/Play.java` | Client and server pack selection, chosen independently |
| `MINOSOFT_TRAJECTORY` | `default` | `util/play/Play.java` | Isolates client home and profile state |
| `MINOSOFT_CONTENT_STACK`, `MINOSOFT_CONTENT_STAGE` | empty | `util/play/Play.java` | Content stack manifest and stop-after source label |
| `MINOSOFT_CONTENT_PROVIDER`, `MINOSOFT_STANDALONE_CONTENT` | empty, `false` | `util/play/Play.java` | Select the VoxeLibre or composed standalone content |
| `MINOSOFT_VOXELIBRE_ROOT` | `../VoxeLibre` | `util/play/Play.java`; named by `content-stacks/standalone.json` (`voxelibre-base`); set by `prepare.py` | VoxeLibre checkout |
| `MINOSOFT_CONTENT_AUDIT_STAGES` | `.run/content-audits/terrain-local-dojo-stages` | named by `content-stacks/standalone.json`; resolved in `Play.contentSourcePaths` | Audit input for the generated fallback layer |
| `MINOSOFT_CONTENT_DIRECTORIES` | unset (overlay supplies the path) | same | `loose-content`: the content-forge `out/` handoff; path-separator list |
| `MINOSOFT_SURVIVAL_CONTENT` | `../content-forge/out-survival` | same | `survival-authored` overlay |
| `MINOSOFT_CONTENT_MODS`, `MINOSOFT_RESOURCE_PACKS`, `MINOSOFT_FAITHFUL_PACKS` | unset | same; `MINOSOFT_FAITHFUL_PACKS` also in the `Play` constructor | Optional local mod assets and archives |
| `MINOSOFT_SHADER_PACK`, `MINOSOFT_SHADER_OPTIONS` | unset | `util/play/Play.java` (client child environment) | Override the pack's shader pack and options |
| `MINOSOFT_CONTENT_FORGE_ROOT` | unset | `src/integration-test/kotlin/de/bixilon/minosoft/assets/OfflineTestAssets.kt` | Enables `ContentForgeAssetsIT` and mounts a content-forge output directory in integration tests; the tests skip without it |
| `MINOSOFT_CHARACTER_CATALOG`, `MINOSOFT_CHARACTER_PREVIEW` | unset | `character-test-fabric/src/main/java/de/bixilon/minosoft/characters/CharacterTestMod.java`, `character-test-fabric/build.gradle.kts`; set by `prepare.py` | Server character catalog directory and join preview |
| `MINOSOFT_JAVA_HOME` | `/opt/homebrew/opt/openjdk@25` | `modpacks/character-lab/prepare.py` | Java 25 for the wizard build |
| `MINECRAFT_SERVER_DIR`, `MINECRAFT_SERVER_ADDRESS`, `MINECRAFT_SERVER_FLAVOR` | launcher defaults | `util/play/Play.java`; set by `prepare.py` | Isolated character-lab server |

`MINOSOFT_CONTENT_FORGE_ROOT` is read only by integration tests. The play
utility does not read it and contains no reference to content-forge; the
launcher learns the producer's location only through the overlay file, the
`survival-authored` default and `prepare.py`'s `--forge-root`.

### Read by content-forge

| Variable | Default | Read in | Purpose |
| --- | --- | --- | --- |
| `FORGE_CONFIG` | `forge.config.json` in the repository root | `cf:scripts/config.mjs` | Machine-local config file |
| `MINOSOFT_ROOT` | `../Minosoft` | `cf:scripts/config.mjs` | Consumer checkout: queue pull, capture runner |
| `FORGE_STACK` | `standalone` | `cf:scripts/config.mjs` | Consumer content stack |
| `BLOCKBENCH_ROOT`, `BLOCKBENCH_CDP_PORT` | `../blockbench`, `9223` | `cf:scripts/config.mjs` | Blockbench checkout and automation port |
| `FORGE_TEXTURE_CORE` | retained core under `cf:producers/vendor/blockbench/` | `cf:producers/lib/texture-core.mjs` | Development texture generator |
| `FORGE_CDP_TIMEOUT_MS` | Unknown (not read in this survey) | `cf:producers/blockbench/cdp.mjs`, `convert.mjs` | Automation timeout |
| `FORGE_CONSUMER_CHECK` | unset | `cf:scripts/workspace/editor-check.mjs` | Adds real Minosoft previews to the editor check |
| `CHROME_BIN`, `REVIEW_CDP_PORT`, `REVIEW_BASE_URL` | Unknown | `cf:scripts/workspace/chrome.mjs`, `cf:scripts/review/browser-check.mjs` | Browser checks |
| `USER` | OS user | `cf:scripts/db.mjs`, `cf:scripts/visual-feedback.mjs` | Default reviewer name |
| `TURBO_OGRE_URL`, `TURBO_OGRE_AUDIENCE`, `TURBO_OGRE_TOKEN` | none | named in `cf:docs/hosting.md`; where the SDK reads them was not inspected | Review-site artifact hosting |

`cf:Makefile` declares `MINOSOFT ?= ../Minosoft`; no recipe in that file uses it.

### Machine-local paths

| Path | Tracked | Holds | Source |
| --- | --- | --- | --- |
| `content-stacks/standalone.local.json` | No (`.gitignore`) | Overlay retargeting `loose-content` at an absolute content-forge `out/` path. Present on the survey machine, overriding only `loose-content`. | `content-stacks/README.md`, `cf:contract/handoff.md` |
| `../content-forge/out-survival` | The default is tracked in `content-stacks/standalone.json` | Survival overlay | `content-stacks/standalone.json` |
| `../content-forge`, `../VoxeLibre` | Defaults in `modpacks/character-lab/prepare.py` and `Play.java` | Sibling checkouts | files cited |
| `.run/content-audits/`, `.run/content-queues/`, `.run/previews/` | No | Audit stages, demand queue, preview captures | `content-stacks/README.md`, `util/play/Play.java` |
| `<store>/content-stacks/<stack>/<fingerprint>/` | Out of source | Composed resource pack | `util/play/ContentPackComposer.java` |
| `<store>/content-providers/{generated-compatibility,voxelibre}/<fingerprint>/` | Out of source | Provider outputs | `util/play/GeneratedContentPack.java`, `ContentPackAdapter.java` |
| `~/Library/Caches/Minosoft/character-lab` | Out of source | Wizard exports, artifacts, cache, isolated server, evidence receipts | `modpacks/character-lab/README.md` |
| `cf:forge.config.json` | No | Producer and consumer roots | `cf:README.md` |
| `cf:out/`, `cf:out-survival/` | No | Handoff resource-pack trees | `cf:.gitignore` |
| `cf:work/` | No (`work/*.csv`, `work/*.json`, review and export directories) | Pulled queue, audits, review sheets, item-family exports | `cf:.gitignore` |
| `cf:db/asset-index.db` | No (`db/*.db`) | Derived asset index | `cf:.gitignore`, `cf:scripts/db.mjs` |
| `cf:.forge-workspace/` | No | Durable workspace database, pinned editor build, validation bundles | `cf:docs/local-workspace.md` |
| `../blockbench` | Sibling checkout | Automation-enabled Blockbench fork; its revision is not recorded in the files read | `cf:forge.config.example.json` |

## 3. Where progress and review state is recorded

### In content-forge

| Record | Location | Tracked | What it holds | Source |
| --- | --- | --- | --- | --- |
| Asset index | `cf:db/asset-index.db` (SQLite) | **No** | Tables `assets` (target, namespace, kind, category, name, family, strategy, disposition, status, producer, recipe, format, source and target SHA-256, reviewer, note, queue fingerprint), `conversions`, `status_history`, `visual_feedback`. Status vocabulary: `missing`, `synthesized`, `published`, `reviewed`, `approved`, `rejected`, plus `converted` and `resolved`. Rebuilt by `node scripts/db.mjs index` from the pulled queue, `out/provenance.json` and the committed JSON below. | `cf:scripts/db.mjs` (header comment and schema); schema read with `sqlite3` in immutable mode |
| Review decisions | `cf:db/reviews.json` | Yes | Per-target status, reviewer, time, note | `cf:scripts/db.mjs`, file read |
| Conversion lineage | `cf:db/conversions.json` | Yes | `.bbmodel` source to exported target, both hashes (44 entries) | file read |
| Visual feedback | `cf:db/visual-feedback.json` | Yes | Entries with state (`open`, `candidate`, `verified`, `dismissed`), severity, Minosoft capture path and image SHA-256, targets | `cf:contract/visual-feedback.md`, file read |
| Approval policy | `cf:db/policies.json` | Yes | `autoApprove.generated = false` | file read |
| Release manifest | `cf:db/release-manifest.json` | Yes | `schema`, `generatedAt` (2026-08-08), `count` (3,868), per-asset `target`, `producer`, `recipe`, `target_sha256`. Written only when the gate is open; a held release keeps the previous file. | `cf:scripts/release.mjs`, file read |
| Workspace database | `cf:.forge-workspace/workspace.sqlite` | No | Source revisions, accounts, editor sessions, jobs, candidates, reviews, animation reviews, consumer evidence, pack builds. Described as durable and not regenerable. | `cf:docs/local-workspace.md` |
| Category and cohort sheets | `cf:work/reviews/*.html`, cohort definitions in `cf:review/cohorts/`, site selection in `cf:review/site.json` | Sheets no; cohort definitions yes | Portable HTML sheets with embedded snapshots and exportable notes. Notes "are not written into approval records automatically". | `cf:docs/item-family-review.md`, `cf:docs/hosting.md` |
| Quality backlog | `cf:docs/quality-backlog.md` | Yes | Hand-written totals for 2026-09-08: 4,146 audited targets, 2,816 resolved, 1,330 actionable | file read |

Snapshot of the index on the survey machine (git-ignored, last modified
2026-09-08): 5,047 asset rows; by status 3,649 `published`, 1,329 `missing`,
50 `resolved`, 18 `approved`, 1 `reviewed`; 12 visual-feedback rows, all
`candidate`; one queue fingerprint, `a28e91c3…`, which matches
`cf:docs/quality-backlog.md`. `cf:out/provenance.json` records a different
queue fingerprint, `5a328727…`.

### What Minosoft writes back today

**Nothing is written into content-forge by Minosoft.** Observed: the play
utility has no reference to content-forge, and every documented return path is
a content-forge command that *reads* Minosoft runtime output:

- `npm run pull-queue` copies `.run/content-queues/<stack>.{json,csv}` into
  `cf:work/` (`cf:contract/queue.md`).
- `npm run feedback -- ingest <Minosoft capture>` reads a preview manifest, a
  `*.capture-set.json`, a diagnostic directory or a scene-review bundle and
  records it in `cf:db/visual-feedback.json` (`cf:contract/visual-feedback.md`).
- The workspace **Validate in Minosoft** job launches `content preview` itself
  and stores the evidence bundle under `cf:.forge-workspace/validation/`
  (`cf:docs/local-workspace.md`, `doc/agents/evidence/2026-09-09-workspace-item-preview.md`).

Minosoft's own durable record of content state is limited to evidence files
under `doc/agents/evidence/`, the `generated-content` row of
`modpacks/compliance/content.tsv` (a hand-written gap: "About 454 missing
textures; no drops, recipes or server data"), and checked baselines under
`acceptance/baselines/`. The `content-place-blocks` baselines are recorded as
contaminated in `doc/agents/evidence/2026-08-08-asset-preview-continuation.md`.
No per-asset loaded, rendered or baseline-accepted record exists in either
repository: Observed absence in the schemas above.

## Contradictions with the program documents

1. **The asset database is not a durable progress record.** `workstreams.md`
   (FORGE-11) describes `db/asset-index.db` as the database "that records
   generation progress". It is git-ignored and documented in `cf:scripts/db.mjs`
   as "a derived, regenerable index"; a clean clone has no such file. Durable
   state is the four committed JSON files, and a second, separate, non-regenerable
   database (`.forge-workspace/workspace.sqlite`) holds revisions, approvals
   and pack builds. Neither is mentioned in the program documents.
2. **Database totals do not equal the backlog totals.** FORGE-11's gate is
   that "the whole-content view totals match the database". The backlog's
   4,146 targets are audit-derived demand; the index holds 5,047 rows because
   it is the union of the queue and published provenance. The two universes
   need to be reconciled or the gate reworded.
3. **Part of the wizard pipeline is not committed anywhere.** Capstone
   decision 9 lists the wizard pack as cache-only, which is correct, but the
   gap is larger: the exporter that `prepare.py` invokes
   (`cf:producers/blockbench/character-export.mjs`, `character-expression.mjs`,
   with `cf:docs/character-export.md` and its test) was untracked in
   content-forge on the survey date.
4. **Naturalist is already pinned to a public URL.** Capstone decision 9 and
   COURIER-11 say the Naturalist port resolves only from a local cache.
   `modpacks/fabric-stack/mods/naturalist.pw.toml` pins a GitHub release URL
   with SHA-512 (commit `6171424fb`). Only `modpacks/character-lab/` uses
   `minosoft-cache:`. Whether that release URL is publicly reachable was not
   tested: Unknown.
5. **The sibling dependency is not only the git-ignored overlay.** Decision 11
   describes the link as "a git-ignored local path to `content-forge/out`".
   A sibling path is also tracked: `survival-authored` defaults to
   `../content-forge/out-survival` in `content-stacks/standalone.json`, and
   `prepare.py` defaults to `../content-forge` and `../VoxeLibre`.
6. **A reproducible pack build already exists in content-forge.** The
   workspace builds a deterministic resource-pack ZIP with `forge-lock.json`
   (`cf:scripts/workspace/workflow.mjs`). FORGE-7 does not start from nothing,
   but that build covers only approved workspace families (today, two ingots
   under a labeled test approval), not `out/`.
7. **The committed release manifest is stale.** `cf:db/release-manifest.json`
   dates from 2026-08-08 and lists 3,868 assets approved under an
   auto-approval policy that `cf:db/policies.json` has since disabled. The
   gate has been held since (`cf:docs/quality-backlog.md`: 18 historical
   approvals, 3,650 assets needing approval). It is not a description of a
   shippable pack.

Smaller documentation drift, for whoever next touches these files:
`content-stacks/standalone.local.json.example` lists the available labels
without `survival-authored` and shows an example path ending
`out/resourcepack`, where content-forge's handoff root is `out`;
`cf:producers/blockbench/README.md` and `cf:producers/raster/README.md` still
say "Not implemented yet (scaffold)"; there is no `cf:producers/README.md`.

## 4. Gaps, by deliverable

| Gap | Deliverable |
| --- | --- |
| No tracked file pins a content-forge revision, output hash or composed fingerprint; the handoff is two local directories | FORGE-6, FORGE-7, FORGE-9, FORGE-3, COURIER-9 |
| content-forge output is not published anywhere; `hosting.json` declares only a review-site artifact | FORGE-8 |
| `out/` and `out-survival/` carry provenance but no producer revision, Minecraft or loader version, or pack version; `out/` has no `pack.mcmeta` | FORGE-6, FORGE-7 |
| No data pack is produced, and no launcher path installs one on the managed server | FORGE-2, FORGE-7, FORGE-10 |
| Every emitted asset is in the `minecraft` namespace; what "drops and recipes for generated content" means is undefined | FORGE-2 (owner question) |
| Wizard pack and character-test mod are `minosoft-cache:` artifacts; the exporter is uncommitted; the wizard source has no declared license | COURIER-11, FAUNA-4 |
| VoxeLibre input is an unpinned sibling checkout | COURIER-11 |
| Shader options are not in any pack definition | COURIER-9 |
| The generated fallback layer depends on `.run/` audit stages from live sessions | FORGE-1, FORGE-3, GUARD-11 |
| The asset index is derived and untracked; durable review state is split between committed JSON and a local workspace database | FORGE-11 |
| Minosoft writes no preview result back; content-forge pulls captures by path from `.run/` | FORGE-12 |
| The compliance row for generated content is hand-written and cites no release | FORGE-13 |
| No accepted preview baselines for the capstone block and item sets; the existing `content-place-blocks` baselines are recorded as contaminated | FORGE-4 |
| `ContentForgeAssetsIT` runs only when `MINOSOFT_CONTENT_FORGE_ROOT` points at a local directory, so no hermetic test reads producer output | FORGE-6 (shared fixture) |

## Unknown after this survey

- Whether `make produce` reproduces the current `out/` byte for byte from a
  clean content-forge clone, and which Blockbench revision the outputs depend
  on.
- The upstream URL and revision of the VoxeLibre checkout in use.
- The location and content of the tuned Bliss options file.
- Whether the pinned third-party and Naturalist URLs currently resolve.
- Whether content-forge's untracked exporter files are intended to be committed
  as they stand.
- The origin, author and license of the wizard model beyond what its README
  states.
- The schema of `cf:.forge-workspace/workspace.sqlite` (not opened; it is
  live, durable state).
