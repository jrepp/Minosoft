<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Pack format contract between content-forge and Minosoft (FORGE-6)

> **Status: DRAFT, not approved.** This is a proposal for the owner to review.
> Nothing here is implemented, and no section is binding on either repository
> until the owner approves it and the same text is committed in content-forge.
> Statements about what exists today are marked *Observed* with a path;
> everything else is *Proposed*.

Drafted 2026-12-03 against Minosoft `2e3e86a6a` and content-forge `b137cde`
(working tree with uncommitted changes, read only). The factual basis is the
[asset provenance map](../guides/asset-provenance.md); paths prefixed `cf:` are
in content-forge.

## External knowledge used and not verified

Two formats are referenced that no file in either repository specifies in
full. Details taken from memory of their public documentation are marked
**[external, unverified]** where they appear, and must be checked against the
published specifications before this contract is approved:

- **Packwiz.** *Observed* locally: the subset that Minosoft's launcher
  implements (`modpacks/README.md`, "Pack contract"; `util/play/Play.java`,
  `resolveArtifact` and `packFingerprint`) and the files under `modpacks/`.
  Anything about Packwiz beyond that subset, including how the reference
  `packwiz` tool treats unknown folders or keys, is external and unverified.
- **Modrinth `.mrpack`.** Neither repository contains an `.mrpack` or code
  that reads one (`.gitignore` only excludes `modpacks/**/*.mrpack`). Every
  statement about its layout is external and unverified.
- **Minecraft pack formats and data-pack directory names for 1.20.4.**
  *Observed*: content-forge writes resource-pack `pack_format: 22`
  (`cf:scripts/survival-pack.mjs`, `cf:scripts/workspace/minosoft.mjs`), and
  Minosoft's checked-in data pack uses `data/<namespace>/functions/`
  (`acceptance/datapacks/content-preview/`). The data-pack `pack_format` for
  1.20.4 and the directory names for loot tables, recipes, tags and world
  generation are external and unverified.

## What exists today (Observed)

Minosoft's pack format, from `modpacks/README.md` and `modpacks/fabric-stack/`:

- `pack.toml`: `name`, `version`, `pack-format = "packwiz:1.1.0"`, an
  `[index]` table (`file`, `hash-format`, `hash`) and a `[versions]` table
  (`fabric`, `minecraft`).
- `index.toml`: `hash-format = "sha256"` and one `[[files]]` entry per file
  (`file`, `hash`, and `metafile = true` for `.pw.toml`). Ordinary files such
  as `fabric.mod.json`, `ladder.tsv` and `fixtures.tsv` are indexed too.
- `mods/*.pw.toml`, `resourcepacks/*.pw.toml`, `shaderpacks/*.pw.toml`:
  `name`, `filename`, `side`, and a `[download]` table (`hash-format`, `hash`,
  `url`). Third-party entries use SHA-512 and may carry `[update.modrinth]`.
- `side` must be `client`, `both` or `server`; any other value is rejected
  (`util/play/Play.java`, `resolveArtifact`).
- The launcher reads only those three artifact folders, and its pack
  fingerprint also requires `fabric.mod.json` and `ladder.tsv`
  (`util/play/Play.java`, `packFingerprint`). There is no `datapacks/` folder.
- A `minosoft-cache:` URL resolves only from `MINOSOFT_MODPACK_CACHE`.
- Data packs reach a client only through `fixtures.tsv` content fixtures and
  the preview fixture, written into the client profile. No path installs a
  data pack on the managed server.

content-forge's outputs, from `cf:contract/handoff.md`, `cf:scripts/release.mjs`
and `cf:scripts/workspace/workflow.mjs`:

- `out/` is a loose resource-pack tree with `provenance.json` (`schema`,
  `producer`, `generatedAt`, `queueFingerprint`, and per target: `target`,
  `producer`, `recipe`, `sha256`). It has no `pack.mcmeta`.
- `out-survival/` adds `pack.mcmeta` (`pack_format: 22`).
- `db/release-manifest.json` has `schema`, `generatedAt`, `count`,
  `excludedRejected`, `pending`, `rejected` and per asset `target`,
  `producer`, `recipe`, `target_sha256`. It carries no producer revision, no
  aggregate hash, no Minecraft or loader version and no pack version, and the
  committed copy is stale (2026-08-08).
- The workspace builds a deterministic resource-pack ZIP (sorted entries,
  fixed 1980-01-01 timestamps, fixed permissions, stored uncompressed)
  containing `pack.mcmeta`, `assets/`, `provenance.json`, `NOTICE.md`,
  `forge-sources/` and `forge-lock.json` (`schema`, `profile` with consumer,
  Minecraft version, pack format and managed modpack, `selected`,
  `builderSha256`, per-file SHA-256).
- Nothing in content-forge produces a data pack or a Packwiz file.

The contract below reuses these shapes where they exist rather than inventing
parallel ones.

## 1. Scope of the produced pack (Proposed)

content-forge produces a **content pack release**: its own client assets and
server data, described by Packwiz manifests. It does not carry third-party
mod pins. Minosoft's `modpacks/capstone` remains the place where the full
stack is composed, and it includes the content pack's metafiles unchanged,
the way `modpacks/character-lab/prepare.py` copies reviewed manifests from
`fabric-stack` today.

This reading of decision 11 is the first
[open question](#open-questions-for-the-owner). The alternative, in which
content-forge emits the whole capstone modpack including third-party pins, is
compatible with every other section; only the owner of `mods/*.pw.toml`
changes.

## 2. Layout (Proposed)

A release is a Packwiz pack directory plus two archives:

```text
pack.toml                               Packwiz 1.1.0 metadata
index.toml                              SHA-256 of every file below
forge-pack.json                         producer metadata (section 3), indexed as an ordinary file
resourcepacks/content-forge.pw.toml     side = "client"  -> client view archive
datapacks/content-forge.pw.toml         side = "server"  -> server view archive
```

`forge-pack.json` is indexed the same way Minosoft already indexes
`fabric.mod.json` and `ladder.tsv`, so it needs no extension to the index
format. `datapacks/` is a **new** artifact folder: Minosoft's launcher does
not read it today, and whether the reference Packwiz tool accepts it is
[external, unverified].

Client view archive, a resource pack (the shape the workspace ZIP already has):

```text
pack.mcmeta            resource pack_format for the declared Minecraft version
assets/<namespace>/blockstates|models|textures/...
provenance.json        per-file producer, recipe and SHA-256 (existing schema 1)
forge-lock.json        selected source, approval and toolchain identities
NOTICE.md              license and attribution
```

Server view archive, a data pack:

```text
pack.mcmeta            data pack_format for the declared Minecraft version
data/<namespace>/...   loot tables, recipes, tags, world generation
provenance.json        same schema as the client view
NOTICE.md
```

Both archives are built with the deterministic rule content-forge already
uses for workspace packs: entries sorted by path, timestamp 1980-01-01
00:00:00, mode 0644, stored uncompressed, no extra fields. The same inputs
must give the same bytes on any machine.

## 3. Required metadata: `forge-pack.json` (Proposed)

```jsonc
{
  "schema": 1,                          // contract version (section 7)
  "id": "content-forge",
  "version": "0.1.0",                   // pack version; equals pack.toml `version`
  "producer": {
    "repository": "https://github.com/jrepp/content-forge",
    "revision": "<40-hex git commit>",  // the commit the release was built from
    "dirty": false,                     // a release build must refuse a dirty tree
    "builder_sha256": "<hash of the build script set>"
  },
  "minecraft": "1.20.4",                // equals pack.toml [versions].minecraft
  "loader": { "fabric": "0.15.11" },    // equals pack.toml [versions].fabric
  "content_sha256": "<section 3.1>",
  "views": {
    "client": { "filename": "...zip", "sha256": "...", "sha512": "...", "bytes": 0,
                "files": 0, "pack_format": 22, "tree_sha256": "..." },
    "server": { "filename": "...zip", "sha256": "...", "sha512": "...", "bytes": 0,
                "files": 0, "pack_format": 0, "tree_sha256": "..." }
  },
  "inputs": {
    "consumer_stack": "standalone",
    "queue_fingerprint": "<from the Minosoft queue export>",
    "release_manifest_sha256": "<hash of db/release-manifest.json>",
    "toolchain": { "blockbench": "<build identity>", "node": "<version>" }
  },
  "counts": { "assets": 0, "approved": 0, "candidate": 0 }
}
```

The four fields FORGE-6 names are `producer.revision`, `content_sha256`,
`minecraft` with `loader`, and `version`. `inputs` and `counts` exist so that
FORGE-11 to FORGE-13 can cite a release; they may be trimmed if the owner
prefers a smaller contract. `views.server.pack_format` is left as `0` here
because its value for 1.20.4 is unverified.

### 3.1 Content hash

`tree_sha256` for a view is the SHA-256 of the concatenation, in path order,
of `"<sha256-of-file>  <relative/path>\n"` for every file in the archive.
`content_sha256` is the SHA-256 of `"client  <tree>\nserver  <tree>\n"`.

This is the construction Minosoft already uses for content fixtures
(*Observed*: `util/play/Play.java`, `contentFixtureManifest`) and for pack
identity (`packFingerprint`), so the consumer needs no new hashing scheme.
The tree hash identifies content independently of archive encoding; the
archive hashes in `views` and in the `.pw.toml` files identify exact bytes.

## 4. Client view, server view and `side` (Proposed)

| View | Contents | Packwiz `side` | Consumed by |
| --- | --- | --- | --- |
| Client | Resource pack: blockstates, models, textures, and later sounds or language files | `client` | Minosoft, as a managed resource pack and as a source in the `standalone` content stack |
| Server | Data pack: loot tables, recipes, tags, world generation | `server` | The managed Fabric server's world |

This follows COURIER-1 as written in `workstreams.md`: the client view is the
`client` and `both` artifacts, the server view is the `server` and `both`
artifacts. No content-forge artifact is `both` in this draft. Two cases might
change that and are left to the owner:

- Minosoft's local-world mode mounts data packs in the client profile
  (*Observed*: `util/play/Play.java`). If generated content must be obtainable
  in a local world, the data pack would need `side = "both"`.
- Character rigs need a server-side catalog (`server/<id>.json`) read by a
  server mod, which is neither a resource pack nor a data pack (*Observed*:
  `cf:docs/character-export.md`). This draft excludes characters; see the
  open questions.

For the `.mrpack` interchange (COURIER-3), `side` maps to the per-file `env`
object: `client` to client required and server unsupported, `server` to the
reverse, `both` to both required. [external, unverified]

**Identity rule.** A client view and a server view are compatible only when
they come from the same release, that is, the same `content_sha256`. This is
the check `modpack verify-pair` (COURIER-4) and the join handshake
(COURIER-8) would apply to generated content.

## 5. Publishing and pinning (Proposed)

- A release is published at immutable URLs. The recommended host is a GitHub
  release on `jrepp/content-forge` tagged `pack-v<version>`, carrying both
  archives and `forge-pack.json`. *Observed* precedent:
  `modpacks/fabric-stack/mods/naturalist.pw.toml` already pins a GitHub
  release asset. content-forge's `hosting.json` declares only a review-site
  artifact and its documentation says the backend does not yet deploy or
  retain versions (`cf:docs/hosting.md`), so it is not proposed as the pack
  host.
- Minosoft pins a release exactly as it pins any artifact: a `.pw.toml` with
  `url`, `hash-format` and `hash`, listed in the pack's `index.toml`. No
  `minosoft-cache:` URL, no `content-stacks/standalone.local.json`, no
  sibling path.
- Hash format: SHA-512 in the `.pw.toml`, matching the existing third-party
  pins. `.mrpack` is understood to require SHA-1 and SHA-512 per file and to
  restrict download hosts to a short allow-list that includes GitHub
  [external, unverified]; publishing SHA-512 and hosting on GitHub keeps
  export possible if that is correct.
- A published version is never replaced. A changed byte means a new version
  and a new URL.
- Third-party content is not embedded. The archives contain only content-forge
  authored or generated files plus their notices, consistent with the Courier
  format policy in `workstreams.md`.

## 6. Versioning and compatibility (Proposed)

| Thing | Rule |
| --- | --- |
| Contract version (`schema`) | Integer. A consumer rejects a `schema` it does not know. Adding an optional field does not bump it; removing or redefining a field does. |
| Pack version (`version`) | Semantic version. **Major**: a target is removed or renamed, or server data changes in a way an existing world cannot absorb. **Minor**: targets or data are added. **Patch**: bytes of existing targets change with the same paths. |
| Minecraft and loader | Exact match on `minecraft`. The loader version is a minimum. Mismatch is a hard failure, as it already is for content fixtures (*Observed*: `Play.java` compares the fixture's `minecraft` with the pack's). |
| Client and server views | Must share one `content_sha256` (section 4). |
| Pre-1.0 | While `version` is below 1.0.0, minor bumps may break; the pin in Minosoft is always exact, so nothing floats. |

Minosoft pins an exact version and hash. There are no ranges and no "latest".
Moving the pin is a reviewed change to `modpacks/`, and under LOADOUT-5 it
re-runs the M2 gate once the stack is frozen.

## 7. Shared fixture pack (Proposed; described only, not created)

A minimal pack that both repositories' tests read, so that each side proves
it against the same bytes without the other repository present.

- **Home:** authored in content-forge (proposed `contract/fixtures/minimal/`)
  and copied byte for byte into Minosoft's `play-util` test resources. Each
  copy carries the fixture's `content_sha256`; a test on each side recomputes
  it, so drift between the copies fails a test. The exact Minosoft path is
  left to COURIER-3, which adds the neighbouring `.mrpack` fixtures.
- **Stored expanded**, not as ZIPs (Minosoft's `.gitignore` excludes
  `modpacks/**/*.zip`, and expanded files are reviewable). Tests build the
  archives with the deterministic rule in section 2 and compare hashes.
- **Namespace:** a fixture-only namespace such as `forge_fixture`, so it can
  never shadow a `minecraft` asset if mounted by mistake.
- **Contents, one of each:**
  - `pack.toml`, `index.toml`, `forge-pack.json`, and the two `.pw.toml` files;
  - client: `pack.mcmeta`, one blockstate, one block model, one item model,
    one 16 by 16 PNG, `provenance.json`;
  - server: `pack.mcmeta`, one loot table, one recipe, one tag,
    `provenance.json`.
- **Negative variants**, each differing from the valid fixture in one way: a
  wrong archive hash, a `schema` from the future, a Minecraft version
  mismatch, client and server views from different releases, a path escaping
  the archive root, an invalid `side`.

The fixture is not created by this change. Creating it in content-forge is
part of FORGE-6's gate and needs the owner's approval of this draft first.

## 8. What each side must validate (Proposed)

content-forge, before publishing (FORGE-7, FORGE-8):

1. The working tree is clean and `producer.revision` is the built commit.
2. Every file in each view appears in that view's `provenance.json` with a
   matching SHA-256, and no unlisted file is present. (*Observed*: the
   existing gate already holds on unmanifested files, `cf:docs/quality-backlog.md`.)
3. Every JSON file parses; every model and blockstate reference resolves
   inside the view or is declared as an external dependency.
4. Paths are relative, normalized and inside the archive root.
5. `pack.mcmeta`, `pack.toml` and `forge-pack.json` agree on Minecraft
   version, loader and pack version.
6. A second build from the same commit produces identical archive hashes.
7. The release policy for unapproved assets is applied (open question 4) and
   `counts` reports the result.
8. The valid shared fixture passes and every negative variant fails.

Minosoft, before mounting (FORGE-9, FORGE-10):

1. `index.toml` matches `pack.toml`, and every indexed file matches its hash
   (*Observed*: already done for existing packs).
2. Each downloaded archive matches the `.pw.toml` hash before it enters the
   store (*Observed*: already done).
3. `forge-pack.json` has a known `schema`; its Minecraft and loader versions
   match the pack; its view hashes match the archives.
4. The recomputed `tree_sha256` of each unpacked view matches, and
   `content_sha256` is the same for the client and server views.
5. Archive entries are confined to the destination; the client view contains
   only `pack.mcmeta`, `assets/` and the listed metadata files, and the server
   view only `pack.mcmeta`, `data/` and metadata.
6. The composed content fingerprint and the pinned `content_sha256` are
   reported by `status --json` and recorded in the pack lock (COURIER-5,
   COURIER-9).
7. The server view is installed into the isolated server instance's world
   before first start, and the server reports the data pack as loaded.
8. The shared fixture and its negative variants behave as specified.

Neither side treats a passing validation as visual or artistic approval;
content-forge's documents are explicit on this (*Observed*:
`cf:contract/visual-feedback.md`, `cf:docs/quality-backlog.md`).

## Open questions for the owner

1. **Who owns the third-party pins?** Decision 11 says content-forge produces
   "the modpack Minosoft consumes". Does that mean the whole capstone pack,
   including Sodium, Iris, Naturalist and the rest, or only the generated
   content, with `modpacks/capstone` composing the stack? This draft assumes
   the second. Minosoft's packs also require `fabric.mod.json` and
   `ladder.tsv`, which are Minosoft-specific.
2. **What is the server view for?** Every asset content-forge emits today is
   in the `minecraft` namespace and restyles existing vanilla blocks and
   items, whose loot tables and recipes ship with the official server. Is
   FORGE-2 about (a) new blocks and items in a new namespace, which need a
   server mod to register them and not only a data pack; (b) changed drops
   and recipes for vanilla identifiers; or (c) already satisfied by vanilla
   data, leaving the server view empty for the capstone?
3. **Where are releases published?** GitHub releases on the content-forge
   repository (recommended here), or the Turbo Ogre artifact store once it
   retains versions? Is the content-forge repository public, as decision 9
   needs for a URL with no account?
4. **May a release contain unapproved assets?** The content-forge gate was
   recorded as held on 2026-09-08, with 18 historical approvals against about
   3,650 assets awaiting review (`cf:docs/quality-backlog.md`). Requiring approval blocks FORGE-7 on the art
   backlog; a `candidate` channel ships sooner but puts unreviewed art in the
   capstone. If candidates are allowed, should the pack version or
   `forge-pack.json` mark the channel?
5. **One pack or two?** `out/` (broad, low priority, mounted below the
   bundled resource packs) and `out-survival/` (authored, mounted above them)
   sit at different places in the content stack. A single client archive
   cannot be mounted at two priorities. Should the release carry two client
   artifacts, or should the broad catalogue be dropped from the capstone?
6. **Do characters belong in this contract?** The wizard needs a client
   resource pack, a server mod and a server catalog. Its exporter is
   uncommitted and its source has no declared license. Include a third
   `characters` view now, or keep the wizard out until decision 4 is
   confirmed?
7. **Should `side = "both"` be used for the data pack** so that Minosoft's
   local-world mode gets the same data as the dedicated server?
8. **Is a `datapacks/` folder acceptable** as a Minosoft extension of its
   Packwiz subset, or should the server data pack travel another way (for
   example inside a small server mod JAR under `mods/`, which the launcher
   already installs)?
9. **Which copy of the contract is authoritative** once it is committed in
   both repositories, and how is a change proposed: content-forge's
   `contract/` first, then mirrored here?
10. **Does Minosoft's generated fallback layer stay?** `GeneratedContentPack`
    synthesizes textures from live-session audit stages under `.run/`. With a
    pinned content pack, should that layer be removed from the capstone stack
    so the composed hash depends only on pinned inputs (FORGE-9's gate)?
11. **Hash format.** SHA-512 to match existing third-party pins and the
    understood `.mrpack` requirement, or SHA-256 to match content-forge's
    provenance and Minosoft's index?
