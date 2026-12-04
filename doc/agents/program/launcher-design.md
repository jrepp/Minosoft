<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Modpack-aware launcher design (COURIER-12)

Status: proposed 2026-12-03, not yet agreed. Design only; no code, build file
or script changes accompany it. It serves capstone decisions 2, 6, 9 and 11
and exit gate item 6 in [the capstone definition](capstone.md).

Goal: someone who has just cloned the repository reaches the capstone world
in-game with one command and one explicit EULA answer, while the developer and
agent workflows (hot reload, trajectories, debug channel) keep working
unchanged.

## 1. Current state

Each claim is **Observed** (read in the cited file on 2026-12-03; nothing was
run) or **Unknown**. `Play.java` means `util/play/Play.java`.

### Entry point and build

| Status | Claim | Source |
| --- | --- | --- |
| Observed | `play.sh` finds a Java 25 runtime (`MINOSOFT_JAVA_HOME`, a Homebrew path, macOS `java_home`, then `PATH`), rejects other feature releases, rebuilds `:play-util:installDist` when sources are newer, and runs the default-package class `Play`. | `play.sh:18-55` |
| Observed | `play-util` is one Gradle application whose source set is `util/play` itself with an explicit per-file `include` list; its only dependency is `:debug-core`. | `util/play/build.gradle.kts:22-57` |
| Observed | With no action the command is `dev` for both roles: the utility stays the parent, starts or reuses the server, launches the client child and hot-reloads successful builds. `start`, `stop` and `status [--json]` take `server`, `client` or both. | `Play.java:304,343-358`, usage text `Play.java:5591-5720` |
| Observed | The upstream `ReadMe.md` documents only `./gradlew run` and the Eros GUI; it does not mention `play.sh`, packs or a server. | `ReadMe.md` "Building" |

### Pack resolution, store and cache

| Status | Claim | Source |
| --- | --- | --- |
| Observed | Packs are Packwiz 1.1 directories under `modpacks/` (`pack.toml`, `index.toml`, `mods/`, `resourcepacks/`, `shaderpacks/` `*.pw.toml`); the utility implements a subset, verifies every indexed manifest and every download. | `modpacks/README.md` "Pack contract" |
| Observed | Commands: `modpack list`, `modpack prepare`, `modpack inspect` (prepare plus Fabric preflight), `modpack cache add`, `setup list [--json]`. There is no `import`, `export`, `verify-pair`, `update` or `launch`. | `Play.java:5596-5604,3212-3326` |
| Observed | The store is out of source: `artifacts/<hash-format>/<hash>/<file>`, `packs/<pack>/<manifest-fingerprint>/`, `shared/assets/`, `trajectories/<name>/<pack>/`. Default location is per platform (macOS `~/Library/Caches/Minosoft/modpacks`, `LOCALAPPDATA`, `XDG_CACHE_HOME`), overridden by `MINOSOFT_MODPACK_STORE`. | `doc/agents/areas/08-modding.md:265-276`, `Play.java:5515-5522` |
| Observed | `MINOSOFT_MODPACK_CACHE` is an optional portable cache with the same hash layout. A `minosoft-cache:` URL has no network fallback and fails with seeding instructions. | `Play.java:5200-5215`, `modpacks/README.md:30-44` |
| Observed | Cache-only pins exist today in `character-lab` (the character-test mod and the wizard pack), produced by `modpacks/character-lab/prepare.py` from sibling `content-forge` and `VoxeLibre` checkouts. | `modpacks/character-lab/mods/character-test.pw.toml`, `resourcepacks/wizard.pw.toml`, `README.md` |
| Observed | Artifacts carry `side`; across packs today: 12 `both`, 23 `client`, 5 `server` (the Courier section of `workstreams.md` says 14 client; the count has moved). | `modpacks/*/{mods,resourcepacks,shaderpacks}/*.pw.toml` |
| Observed | The `fabric-stack` Naturalist pin is an `https://github.com/jrepp/Naturalist/releases/...` URL, not a cache pin. | `modpacks/fabric-stack/mods/naturalist.pw.toml` |
| Unknown | Whether that release URL, and every other pinned URL, resolves for an anonymous user. Decision 9 lists the Naturalist port as cache-only, which disagrees with the manifest; needs a clean-store check (COURIER-11). | — |
| Observed | The `standalone` content stack composes a hash-addressed resource pack into the store from local sources, including a sibling VoxeLibre checkout (default `../VoxeLibre`) and a git-ignored `standalone.local.json` overlay pointing at a producer output directory. | `content-stacks/README.md`, `Play.java:200` |
| Observed | No `capstone` pack exists yet. | `modpacks/` listing; LOADOUT-1 |

### Trajectories

| Status | Claim | Source |
| --- | --- | --- |
| Observed | `--trajectory` isolates client home, profile, mod state and debug endpoint; the artifact and pack views are shared by hash. | `doc/agents/areas/07-development-workflow.md` "Parallel pack trajectories" |
| Observed | It does not isolate the dedicated server: process, port, `server/`, `server.properties`, managed mods, selected level and the `.run/` supervisor files are shared. | same; `AGENTS.md` live-runtime contract |
| Observed | `character-lab` gets an isolated server only through a Python wrapper that sets `MINECRAFT_SERVER_DIR`, `MINECRAFT_SERVER_ADDRESS=127.0.0.1:25566` and writes `server.properties` itself. | `modpacks/character-lab/prepare.py:84-107` |

### Server provisioning

| Status | Claim | Source |
| --- | --- | --- |
| Observed | Default flavor is `fabric` (`MINECRAFT_SERVER_FLAVOR`); `vanilla` requires the user to place `server/server.jar` by hand. | `Play.java:174-185,3885-3895` |
| Observed | The Fabric server launcher JAR is downloaded from `https://meta.fabricmc.net/v2/versions/loader/1.20.4/0.19.3/1.1.2/server/jar` into the server directory. It is checked for the presence of `net/fabricmc/installer/ServerLauncher.class`, not against a pinned hash. | `Play.java:94-95,3932-3951,3996-4013` |
| Unknown | Where the Minecraft server JAR and libraries come from. `Play.java` contains no Mojang download URL; the Fabric launcher presumably fetches them on first start (unverified knowledge, not read in this repository). | — |
| Observed | Preparation builds `:debug-server-fabric:remapJar` through Gradle, then installs the bridge plus the `server` and `both` artifacts of `MINOSOFT_SERVER_MODPACK` (default `fabric-stack`) into `server/mods`, tracked by `.minosoft-managed-mods`; Fabric API must be among them. | `Play.java:3954-3992` |
| Observed | Client pack (`--modpack`) and server pack are chosen independently; nothing compares them. | `Play.java:197-198`; `doc/agents/program/README.md` "Where we start" |
| Observed | EULA: if `server/eula.txt` lacks `eula=true`, the utility requires `MINECRAFT_EULA_ACCEPTED=true` or an interactive `y`/`yes` on a console, then writes the file. Without a console and without the variable it fails. | `Play.java:4015-4027` |
| Observed | `character-lab/prepare.py` copies an existing `server/eula.txt` into its isolated server directory. | `modpacks/character-lab/prepare.py:102-104` |
| Observed | Defaults: directory `server/`, address `127.0.0.1:25565`, memory `2G`, version `1.20.4`; the level is whatever `level-name` in `server.properties` says (default `world`). The utility reads `server.properties` but never writes it. | `Play.java:174-185,3444-3452` |
| Unknown | How seed, game mode, online mode and spawn are set for the default server. No code path writes them; presumably hand edits of `server/server.properties` (the program README notes `small-survival` is forced to creative). | — |
| Observed | Readiness is three-stage (port open, debug ready, game ready); a server already listening on the port that the utility does not own is left untouched and used. | `Play.java:3875-3884,3900-3931`; map 04 |

### Client launch

| Status | Claim | Source |
| --- | --- | --- |
| Observed | The client child is `build/install/minosoft/bin/minosoft --no-eros --connect --address=... --protocol-version=1.20.4` plus `--fabric-pack`, `--home`, `--profiles`, `--assets` from the prepared pack and trajectory; `--local --world-generator --world-seed` for the memory-backed local world. | `Play.java:4062-4088` |
| Observed | `MINOSOFT_ACCOUNT` is passed through when set; shader pack and options come from the pack unless `MINOSOFT_SHADER_PACK` / `MINOSOFT_SHADER_OPTIONS` override. | `Play.java:4075-4076,4097-4116` |
| Unknown | Which account is used when `MINOSOFT_ACCOUNT` is unset, and whether a freshly generated default server (online mode) accepts it. `character-lab` writes `online-mode=false` and mentions an OS-user offline account. | — |
| Unknown | How Minecraft client assets reach `shared/assets/` on an empty store (not read). | — |

### What a new user must do by hand today

1. Install Java 25 and possibly set `MINOSOFT_JAVA_HOME` (Observed, `play.sh`).
2. Discover `play.sh`; the top-level ReadMe does not mention it (Observed).
3. Choose a client pack and, separately, a server pack through an environment
   variable, with no compatibility check (Observed).
4. Answer the EULA prompt or export `MINECRAFT_EULA_ACCEPTED` (Observed).
5. Edit `server/server.properties` for seed, survival mode and, probably,
   online mode (Unknown, see above).
6. For generated content: check out VoxeLibre and content-forge as siblings,
   write `content-stacks/standalone.local.json`, run `content compose`
   (Observed, `content-stacks/README.md`).
7. For the wizard: run `modpacks/character-lab/prepare.py`, which starts a
   second server on another port (Observed).
8. Know that `stop`, `status` and world state are shared across trajectories
   (Observed).

## 2. User journeys

"Exists" means the step works today per section 1; "missing" names the
deliverable that supplies it.

### J1. Clean clone to in-game on the capstone

1. Clone; install Java 25. *Exists; the Java check message is the only guide.*
2. Run one command, for example `./play.sh launch capstone`. *Missing: the
   command and the profile (COURIER-14, -15); the pack (LOADOUT-1).*
3. Preflight reports Java, disk, free port, writable store and every artifact
   that cannot resolve. *Missing (COURIER-14).*
4. Resolve client and server views from public URLs and hashes, including the
   published content pack. *Resolution exists; public sources missing
   (COURIER-11, FORGE-8, FORGE-9).*
5. Verify the pair. *Missing (COURIER-4, -5).*
6. Build the client distribution and server bridge. *Exists (Gradle).*
7. Provision an isolated server instance with seed, survival mode and the
   server view, including content server data. *Missing (COURIER-6, -7,
   FORGE-10).*
8. Show the EULA link and wait for an explicit answer. *Exists for the shared
   `server/`; per instance missing (COURIER-15).*
9. Start, wait for `both.ready`, join. *Exists.*
10. Print how to stop, resume and where the world lives. *Missing.*

### J2. Switching packs

1. `launch OTHER-PROFILE`. *Today: `--modpack X --trajectory Y`, plus
   `MINOSOFT_SERVER_MODPACK` by hand.*
2. Client state switches with the trajectory. *Exists.*
3. Server mods, world and port switch with the instance. *Missing
   (COURIER-6): today the shared server is re-modded in place and keeps the
   same level, which is how an existing world was once rejected (LOADOUT-2).*
4. The previous instance's world is left intact and resumable. *Missing.*

### J3. Importing an `.mrpack`

1. `./play.sh modpack import FILE.mrpack [--name N]`. *Missing (COURIER-2).*
2. Map `env` to `side` and overrides to views. *Missing (COURIER-3).*
3. Run Fabric preflight and report which mods have adapters, which are staged
   but blocked. *Preflight exists (`modpack inspect`).*
4. Offer `launch N`, generating a default profile. *Missing (COURIER-16).*

An imported pack runs only as far as Minosoft's source-native adapters go;
the launcher must say so rather than imply general Fabric compatibility.

### J4. Joining someone else's server

1. `launch PROFILE --join HOST:PORT`. *Today: `start client` with
   `MINECRAFT_SERVER_ADDRESS`; an already-listening server is used untouched.*
2. No server is provisioned and no EULA prompt appears. *Exists implicitly.*
3. If the server runs the bridge, compare pack id and index hash before play;
   otherwise warn that compatibility is unverified. *Missing (COURIER-8).*
4. Account selection for an online-mode server. *Unknown; open question 4.*

### J5. Updating a pack

1. `git pull` changes manifests, or `modpack update` re-pins. *Pull exists;
   update missing (COURIER-16).*
2. Launch detects the fingerprint change, shows the artifact difference and
   re-verifies the pair. *Detection exists for hot reload (manifest watch);
   difference and pair check missing (COURIER-5, -9).*
3. Server view is reinstalled; the user is warned when registry-affecting
   artifacts change under an existing world, and offered a snapshot.
   *Reinstall exists; warning missing; `worldgen snapshot` exists.*

### J6. Developer hot-reload session

1. `./play.sh dev --modpack X --trajectory T` (or `launch PROFILE --dev`).
   *Exists.*
2. Edit source; a successful candidate replaces the client, the server stays.
   *Exists.*
3. `status --json`, `debug`, `agent`, `probe`, `scenario` resolve endpoints by
   trajectory. *Exists.*
4. The same session on a launcher-created isolated instance, with both pack
   identities in `status --json`. *Missing (COURIER-5, -6, -18).*

## 3. Requirements

**Must**

- M-1 One documented command from a clean clone and an empty store to joined
  on the capstone; no sibling checkout, local cache or hand-edited file.
- M-2 Client and server views derive from one definition; the pair is
  verified before launch and the difference printed on refusal.
- M-3 The server is a provisioned, isolated instance (directory, port, level,
  properties, mods) named by the profile; the default `server/` is not
  silently reused or re-modded.
- M-4 EULA acceptance is an explicit, per-user action, recorded with the
  instance; never defaulted, bundled into `--yes`, or copied silently.
- M-5 Every artifact is referenced by URL and hash and verified; nothing
  third-party is redistributed; failures name the artifact and the remedy.
- M-6 Idempotent and resumable: a second run downloads and rebuilds nothing;
  an interrupted run continues.
- M-7 A side-effect-free plan (`--plan --json`) usable by CI and agents.
- M-8 Existing commands, environment variables, `status --json` fields and
  debug endpoint discovery keep working; `launch` composes them.
- M-9 New behaviour lives in new units; `Play.java` does not grow.
- M-10 Consume and produce Packwiz and `.mrpack` (through COURIER-2 and -3).

**Should**

- S-1 Join an external server without provisioning, with a handshake when
  available.
- S-2 Pack update with a lock difference and a world-compatibility warning.
- S-3 Profiles are small checked-in files; user-local profiles live in the
  store.
- S-4 Honest compatibility reporting for imported packs (adapter coverage).
- S-5 Linux, macOS and Windows parity for the guided flow (`play.sh` is bash;
  see open question 6).

**Later**

- L-1 A graphical front end, or integration into the Eros GUI.
- L-2 A packaged distribution that needs no Gradle build on the user machine.
- L-3 CurseForge import (decision 6 defers it).
- L-4 Instance export for third-party launchers.

## 4. Architecture options

### Structural constraint

`util/play/Play.java` is 5,951 lines and baselined at exactly that size
(`guardrails/baseline.tsv`, rule `size.main-source-file`); it may shrink but
never grow, and every new production file is capped at 800 lines
(`doc/agents/guides/guardrails.md`). Consequences:

- Launcher behaviour cannot be added as methods on `Play`. Each concern is a
  new type in a new file.
- `Play` is in the default package and the build lists files one by one. Code
  in a named package cannot reference a default-package class, so a library
  can only be depended on *by* `Play`, never the reverse. Any extraction is
  therefore one-directional: move pack parsing, artifact resolution and server
  preparation out behind an interface, and leave `Play` a caller.
- Pack and server logic currently lives as private instance methods sharing
  `Play`'s fields (`prepareModpack`, `resolveArtifact`, `prepareFabricServer`,
  `acceptEula`). Reuse requires moving it, not wrapping it. That overlaps
  GUARD-2 (leave the default package) and GUARD-3 (split `Play.java`), which
  are scheduled "when a milestone deliverable next needs to grow the file".
  The launcher is that deliverable.

### A. Extend the play-util CLI with a guided `launch`

A new `launch` action dispatches to new classes inside `play-util`.

- For: one entry point and one process model; hot reload, trajectories and
  the debug channel are inherited for free; smallest step to M-1.
- Against: without extraction the new classes must reach `Play`'s private
  state, which is impossible from new files, so this option needs the same
  extraction as B for everything it touches. Still requires Gradle and a JDK
  on the user machine. A CLI is not what many players expect from a launcher.

### B. A separate front end over a library extracted from play-util

A host-independent library (pack formats, store, views, pair verification,
lock, instance provisioning) with front ends on top.

- For: testable without processes; content-forge contract fixtures (FORGE-6)
  and CI can use it; a GUI later costs no rework; satisfies the size
  constraint by construction.
- Against: a second front end now means two launch paths and two readiness
  implementations to keep honest, exactly when the supervisor is the proven
  part. More upfront work; a new module needs guardrail and lint wiring.

### C. Export to an existing launcher ecosystem

Everything about third-party launchers here is **unverified knowledge**, not
read in this repository: `.mrpack` is believed to be importable by the
Modrinth app and Prism Launcher, and server-side `.mrpack` installers and
`packwiz-installer` are believed to exist.

- What it cannot do: those launchers start the official Minecraft client.
  Minosoft is a different client that adapts mods source-natively and does not
  run their bytecode, so no existing launcher can launch the capstone client.
  This option cannot satisfy M-1 on its own.
- What it can do: an exported server-view `.mrpack` could let someone stand up
  the same server with standard tooling, and an exported client view could let
  an official client join the same world as a compatibility cross-check. Both
  follow from COURIER-2 at little extra cost.
- Against: support burden for tools we do not control; adds nothing to the
  developer workflows; EULA and account handling move outside our flow.

## 5. Recommendation and delivery plan

**Recommend B's library with A's front end.** Extract a pack-and-instance
library out of `Play.java` into new units, and expose it first as a guided
`./play.sh launch PROFILE` inside the existing supervisor. Treat C as an
export by-product of COURIER-2, and defer any GUI until after M7.

Reasons:

1. The size ratchet forces extraction for any option, so the library is not
   extra scope; doing it deliberately also pays down GUARD-2 and GUARD-3.
2. Keeping one supervisor preserves the verified lifecycle (three-stage
   readiness, parent-owned shutdown, hot reload, endpoint discovery) instead
   of reimplementing it.
3. The Courier rows already planned (COURIER-2 to -9) are library features;
   they need a home that is not `Play.java`.
4. M7 needs a README command, not a GUI. A second front end stays possible.
5. C cannot launch Minosoft, so it cannot be the primary route.

A **profile** is the new concept: a small checked-in file naming one pack
definition, the content pack release, world seed and game mode, and server
instance policy. `launch` is a pure function of profile plus store.

Proposed rows, in order. None is started; all are subject to agreement.

| ID | Deliverable | Gate | Depends on |
| --- | --- | --- | --- |
| COURIER-13 | Pack library extraction: move Packwiz parsing, artifact resolution, store and cache, and side views out of `Play.java` into a named-package unit that `Play` calls. No behaviour change. COURIER-2, -3, -4 and -9 are then built in this unit. | Every checked-in pack prepares to the same view fingerprint as before; `PlayUtilityTest` unchanged and passing; `Play.java` baseline tightened; no new lint debt | COURIER-1; coordinate with GUARD-2, GUARD-3 |
| COURIER-14 | Launch profile and plan: profile format, `capstone` profile, and `launch PROFILE --plan [--json]` listing every download, build, instance and prompt, plus preflight (Java, port, store, unresolvable artifacts). No mutation. | Plan for a fixture profile on an empty store is complete and side-effect free in tests; unresolvable artifacts are named with a remedy | COURIER-13; LOADOUT-1 for the real profile |
| COURIER-15 | Guided `launch PROFILE`: plan, prepare both views, verify pair, provision the isolated instance, per-instance EULA prompt, start, wait, join; idempotent and resumable. Server instance preparation and EULA move out of `Play.java` into the library. | From an empty store, one command and one EULA answer reach `both.ready` on the profile's world; a second run performs no download or build; `--yes` alone does not accept the EULA | COURIER-4, -5, -6, -7, -14 |
| COURIER-16 | Pack lifecycle through the launcher: `launch --import FILE.mrpack` (import, preflight, default profile), `modpack update`, lock difference on launch, world-compatibility warning with snapshot offer, switching profiles without touching another instance's world. | Fixture `.mrpack` to joined client with no hand edit; an update that changes a registry-affecting artifact warns before start | COURIER-2, -3, -9, -15 |
| COURIER-17 | Join an external server: `launch PROFILE --join HOST:PORT` provisions nothing, runs the handshake when the bridge is present and states clearly when compatibility is unverified. | Scenario against a second instance acting as the remote: matching pair joins, mismatched pair is refused with the difference | COURIER-8, -15 |
| COURIER-18 | Developer parity: `launch PROFILE --dev` is the existing supervised hot reload on the profile's instance; `status --json` reports profile, instance, and both pack identities; `debug`, `agent`, `probe` and `scenario` resolve by instance. | Hot-reload acceptance protocol passes on a launcher-created instance; two profiles run concurrently with separate worlds | COURIER-5, -6, -15 |
| COURIER-19 | Clean-clone quick start: a short ReadMe section (prerequisites, the one command, EULA note, stop and resume), and the GUARD-11 job driving `launch capstone --plan` and prepare. | A person following only the ReadMe on a clean machine and empty store joins the capstone world; exit gate item 6 | COURIER-11, -15; FORGE-9, FORGE-10; GUARD-11 |
| COURIER-20 | After M7: decide on a graphical front end and on third-party launcher export (server-view `.mrpack` and instructions), with third-party behaviour verified first. | Decision recorded with evidence | COURIER-2, -19 |

COURIER-13 can start immediately and unblocks COURIER-2 to -4. COURIER-14 can
proceed against fixtures before LOADOUT-1. COURIER-15 is the M2 integration
point; COURIER-19 is needed for M7. COURIER-16 to -18 are M7-desirable but
only -18 protects an existing workflow and should not slip.

## 6. Risks, legal and licensing

- **EULA.** Starting the official server requires the user's own acceptance
  of the Minecraft EULA. It stays an interactive prompt or an explicit
  `MINECRAFT_EULA_ACCEPTED=true`, per instance. The launcher must not accept
  on the user's behalf, pre-fill it in a profile, or commit it. The existing
  copy from `server/eula.txt` in `character-lab/prepare.py` should become a
  displayed, attributable reuse of the same user's prior answer or be removed
  (open question 3). CI needs an owner decision on whose acceptance it uses.
- **No redistribution.** Profiles, locks and exported `.mrpack` files carry
  URLs and hashes only. `.gitignore` already excludes JARs, ZIPs and
  `.mrpack` under `modpacks/`. Importing a pack grants no redistribution
  rights (Courier format policy). The Minecraft server and client assets are
  fetched from their publishers at run time, never mirrored.
- **Unpinned launcher JAR.** The Fabric server launcher is checked by class
  presence, not hash, and the Minecraft server JAR's origin and verification
  are Unknown. The pack lock (COURIER-9) should record both.
- **Licences of our own artifacts.** The Naturalist port, character-test mod
  and content-forge output must each be published under terms that allow a
  public URL (COURIER-11, FORGE-8); VoxeLibre-derived content carries its own
  licence and notices (`content-stacks/notices/`).
- **Affiliation.** The launcher is not affiliated with Mojang or Microsoft
  and should say so where it prompts for the EULA.
- **Extraction regressions.** Moving pack and server code out of a 5,951-line
  file risks changing behaviour that agents depend on. COURIER-13 is gated on
  identical fingerprints and unchanged tests for that reason.
- **Shared-state hazards.** Until COURIER-6 lands, a guided launch would
  re-mod the shared `server/` and reuse its level. COURIER-15 must not ship
  before it.
- **Compatibility expectations.** `.mrpack` import invites arbitrary packs;
  most mods have no adapter. Preflight output must be prominent.
- **Network and build cost.** First run downloads artifacts and runs Gradle
  builds of the client and bridge; the plan should state sizes and steps so a
  slow first run is not mistaken for a hang.
- **Accounts.** Online-mode servers need a Microsoft account; the offline
  path is Unknown (section 1). Wrong defaults here block J1 or J4.

## 7. Open questions for the owner

1. Agree the recommendation (library plus `launch` in the existing CLI, GUI
   deferred)? This closes the COURIER-12 gate.
2. Is a checked-in profile file acceptable as the new concept, and where
   should it live: beside the pack (`modpacks/capstone/`), or a new top-level
   directory?
3. EULA scope: is one acceptance per user and store sufficient for all
   instances, or must each instance prompt? Whose acceptance does CI use?
4. Capstone server authentication: offline-mode loopback only, or must a
   Microsoft account work for J1? What about J4 on a public server?
5. Should the extracted library be a new Gradle module (reusable by a future
   GUI and by contract tests) or a named package inside `play-util`?
6. Is Windows in scope for the M7 clean-clone reproduction? `play.sh` is bash
   and there is no Windows shim.
7. Is requiring a JDK and a Gradle build on the user's machine acceptable for
   M7, or is a prebuilt distribution (L-2) needed sooner?
8. Should the default, profile-less `./play.sh` keep using the shared
   `server/` after COURIER-6, or move to an isolated default instance?
9. Is third-party launcher export (option C) wanted at all, given it can only
   run the server or an official client, never Minosoft?
10. Decision 2 (official Fabric server as the authority) is still
    "recommended, not yet confirmed"; this design assumes it. Confirm?
