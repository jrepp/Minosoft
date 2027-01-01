<!-- Copyright (C) 2026 Jacob Repp -->

# External mod compatibility packs

This directory contains source-controlled pack definitions and compatibility
ladders. Third-party JARs, expanded metadata, profiles, logs, and runtime state do
not belong here; `play.sh` resolves them into a content-addressed out-of-source
store.

The [Mekanism NeoForge reference pack](mekanism-neoforge/README.md) uses the same
client preparation/inspection interfaces with partial adaptation. The
[Generators pair](mekanism-generators-neoforge/README.md) adds the exact matching
second artifact on its own reference server. Its matching
NeoForge server is provisioned separately; it does not join the Fabric stack.

## Run a pack

```sh
./play.sh --modpack sodium --trajectory sodium-main
```

With no explicit action, the Java play utility remains the parent process and
hot-reloads successful client builds while keeping the server stable. Use
`./play.sh start client ...` when a parent-owned, non-watching launch is wanted.

`--trajectory` isolates mutable Minosoft home/profile state so separate branches
or experiments can use the same immutable artifact cache without sharing runtime
state. Override the defaults when needed:

```sh
MINOSOFT_MODPACK_STORE=/absolute/cache/path \
MINOSOFT_MODPACKS_DIR=/absolute/manifest/path \
./play.sh --modpack sodium --trajectory experiment-a
```

Locally built or not-yet-published artifacts can live in a portable,
content-addressed download cache. The launcher verifies them before copying them
into its platform-specific internal store:

```sh
export MINOSOFT_MODPACK_CACHE=/absolute/portable-cache
./play.sh modpack cache add /absolute/path/to/artifact.jar
./play.sh modpack prepare fabric-stack --trajectory experiment-a
```

The portable layout is `<cache>/<hash-format>/<hash>/<filename>`, so the cache
can be copied between machines without changing checked-in manifests. A
`minosoft-cache:` download URL deliberately has no network fallback; if its
exact hash is absent, preparation explains how to seed the cache. Do not commit
cached binaries to this repository.

List, prepare, or inspect packs without starting the client:

```sh
./play.sh setup list
./play.sh setup list --json
./play.sh modpack list
./play.sh modpack prepare sodium --trajectory experiment-a
./play.sh modpack inspect sodium --trajectory experiment-a
./play.sh modpack prepare content-fidelity --trajectory content-fidelity-main
./play.sh modpack inspect content-fidelity --trajectory content-fidelity-main
./play.sh modpack prepare distant-horizons-bliss --trajectory dh-bliss-main
./play.sh modpack inspect distant-horizons-bliss --trajectory dh-bliss-main
```

`setup list` reports the existing trajectory/modpack pairs in the configured
out-of-source store. Its JSON form includes the exact path, whether the pack
still has a source-controlled definition, and a ready-to-run launch command.
`modpack list` remains the inventory of source-controlled pack definitions,
including packs that have not been prepared into a trajectory yet.

## Client and server views

A pack is one manifest. Each `mods/*.pw.toml` carries a `side`, and the two
sides of a session are views of that manifest:

| View | Contains | Used by |
| --- | --- | --- |
| Server view | `server` and `both` mods | The managed Fabric server (`MINOSOFT_SERVER_MODPACK`, default `fabric-stack`) |
| Client view | `client` and `both` mods | The Minosoft client (`--modpack`) |

The client view must be a non-strict superset of the server view's `both`
mods: everything the server marks `both` is on the client as the same
artifact, and the client may add `client` mods freely. A `both` mod registers
content the server must also know, so a client `both` mod that the server
lacks is a registry disagreement, not a cosmetic extra.

The client pack and the server pack are still selected independently, and a
launch does not check them. Check a pair by hand, offline:

```sh
./play.sh modpack verify-pair fabric-stack fabric-stack
./play.sh modpack verify-pair distant-horizons-bliss fabric-stack --json
```

`verify-pair CLIENT_PACK SERVER_PACK` reads only the two definitions under the
manifests directory. It downloads nothing and touches neither the artifact
store nor a trajectory. It exits 0 when the pair is compatible and non-zero
otherwise, and reports:

| Finding | Meaning | Result |
| --- | --- | --- |
| `missing` | A server `both` mod is not in the client view | Fail |
| `mismatched` | The mod is in both views but is not the same artifact | Fail |
| `clientRegistryExtras` | A client `both` mod is not in the server view | Fail |
| `packProblems` | The packs target different Minecraft versions | Fail |
| `clientOnly` | A client `client` mod the server does not have | Allowed, listed |
| `serverOnly` | A server `server` mod the client does not have | Allowed, listed |
| `matched` | The same artifact is in both views | Allowed, listed |

Mods are paired by the file stem of their metadata file: `mods/fabric-api.pw.toml`
is `fabric-api` in every pack. The stem is used because it is the only identity
every mod has; locally built and cache-only mods have no `[update]` project id.
Keep the file name the same wherever a mod appears. When both packs do name an
upstream project, one project under two different stems is rejected. Paired
mods are compared by download hash format and hash; filenames are reported for
reading only. Only `mods/` is compared: resource packs and shader packs are
never part of the server view.

`--json` prints one object with `schema` (1), `compatible`, `identityKey`,
`scope`, a `client` and `server` pack summary (id, name, version, Minecraft and
Fabric versions, index hash), and one array per finding above.

## Compliance matrices

`compliance/` tracks how each artifact maps onto implemented engine support,
one matrix per family because each family is judged on different surfaces:

| File | Family | Judged on |
| --- | --- | --- |
| `compliance/client-mods.tsv` | Client engine and interface mods | Adapter, render hooks, interface, networking, parity with upstream behaviour, reload |
| `compliance/content.tsv` | Content and gameplay mods, resource packs, generated content | Registry, blocks and items, entities, models and textures, sounds, recipes and loot, world generation, gameplay, reload |
| `compliance/shader-packs.tsv` | Shader packs under the Iris adapter | Ingest, compile, terrain lighting, shadows, water, sky, entities and hand, distant terrain, temporal stability, performance, options baseline |
| `compliance/server.tsv` | The managed Fabric server and what runs on it | Install, load, world generation, registry sync, payloads, simulation, persistence, instance isolation |

A mod that spans families (for example Naturalist) has a row in each.

Cell values: `ready` (works as upstream intends, with evidence), `adapted`
(works through a source-native adapter, with evidence), `partial` (some of the
surface works; `next_gap` names what does not), `blocked` (a known missing
engine capability prevents it), `none` (no evidence either way), `n/a` (the
surface does not apply). The `capstone` column is `required`, `optional`,
`candidate`, `deferred` (wanted, but not part of the capstone; revisit
afterwards) or `out`.

A cell is a claim. Change one only together with the ladder row or evidence
file cited in its `evidence` column, and never raise a cell on the strength of
code alone. The matrices summarise; `ladder.tsv` and the evidence files remain
the detailed record.

### Row conventions and validation

The matrices are validated on every commit by the structural guardrails
(`ComplianceMatrices` in the `guardrails` module). Run the check directly, or
through Gradle together with its tests:

```sh
./dev/guardrails.sh
./gradlew :guardrails:check
```

It reports every violation as `file:line` and fails. A row must follow these
conventions:

- Columns are tab-separated and match the family header exactly: `name`,
  `version`, `packs`, `capstone`, the family's status columns, `next_gap`,
  `evidence`. No field is empty or padded; use `None recorded` for an empty
  `next_gap`. Blank lines and lines starting with `#` are ignored.
- `name` is the artifact id, unique within a file. For a pinned artifact it is
  exactly the stem of its `*.pw.toml` file (`entityculling`, `reborncore`), so
  the row and the pin can be matched without an alias table.
- `packs` is a semicolon-separated list. Each entry is a pack directory name
  under `modpacks/` (a directory with a `pack.toml`), a repository-relative
  path that exists (for example `debug-server-fabric` or
  `content-stacks/standalone.json`) for something no pack pins, or a free-text
  note in parentheses such as `(none)`. List packs explicitly; there is no
  "all" or "all but" shorthand.
- `evidence` is a semicolon-separated list of paths that exist, resolved under
  `modpacks/` first (`fabric-stack/ladder.tsv`) and otherwise from the
  repository root (`doc/...`, `acceptance/...`). A ladder may be followed by
  `:` and the rungs relied on, as a comma-separated list of rung ids or
  `first-last` ranges (`fabric-stack/ladder.tsv:57,91`,
  `sodium/ladder.tsv:50-70`); every rung id named must exist in that ladder.
- Coverage: every artifact pinned under a pack's `mods/`, `resourcepacks/` or
  `shaderpacks/` needs a row with its name in a matrix that judges it (`mods/`:
  client mods, content or server; `resourcepacks/`: content; `shaderpacks/`:
  shader packs), and at least one of those rows must list the pinning pack.
  When pinning a new artifact before assessing it, add the row with `none`
  cells, capstone `optional` and next_gap `Not yet assessed`.

## Pack contract

Each pack directory contains:

- `pack.toml` and `index.toml` — Packwiz 1.1 metadata and integrity index.
- `mods/*.pw.toml` — immutable third-party artifact URLs and hashes.
- `resourcepacks/*.pw.toml` — immutable client resource-pack ZIPs, mounted in
  filename order with later entries taking higher asset priority.
- `shaderpacks/*.pw.toml` — at most one immutable client shader-pack ZIP,
  selected through the Iris adapter unless `MINOSOFT_SHADER_PACK` explicitly
  overrides it. An optional top-level `shader-options = "NAME=value;..."` sets
  the verified compatibility baseline unless `MINOSOFT_SHADER_OPTIONS`
  explicitly overrides it.
- `fabric.mod.json` — Fabric metadata for the aggregate pack entry.
- `ladder.tsv` — ordered compatibility claims and acceptance evidence.

The launcher implements the small Packwiz subset above, verifies every indexed
manifest, and verifies every download before publishing it to the shared artifact
store. Resource packs are staged separately from executable mod JARs and written
into the trajectory's resources profile immediately before client launch; manual
profile packs are preserved after the managed stack. `packwiz refresh` can be
used when Packwiz is installed; checked-in hashes must remain consistent.
Shader packs are staged separately, validated for a `shaders/` tree, and passed
to the client from the out-of-source store; they are never mounted as resource
packs or expanded into the repository.

Pack selection currently performs Fabric metadata discovery and compatibility
preflight. A mod marked blocked is staged but not activated. This distinction is
intentional while the reloadable Fabric adapter is built.

`content-fidelity` is deliberately a partial preparation pack. Its existing
Fabric API adapter can activate independently, while pinned Entity Texture
Features, Entity Model Features, and GeckoLib remain blocked so their exact
metadata/dependency surfaces can drive adapter work. OptiFine is recorded only
as a CEM format reference because it is not a Fabric mod and conflicts with the
Fabric replacements. Animated Java is an authoring/export workflow, so it has
no JAR entry; its resource-pack/data-pack acceptance gates live in that pack's
ladder and in [`doc/Assets.md`](../doc/Assets.md).
