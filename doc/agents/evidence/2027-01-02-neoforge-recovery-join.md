# Recovery-pack NeoForge 20.4.253 join — evidence & repeat steps

Date: 2027-01-02 · Branch: `feat/neoforge-recovery-compat` · Companion PRs: content-forge #96 (requirements), #98 (dual-loader spike).

## What this change does

Generalizes the NeoForge 1.20.4 client path beyond the pinned Mekanism reference so
servers hosting Content Forge's own GPL recovery packs can join:

- `NeoForgePackPreflight`: accepts `format: "neoforge"` packs whose mods are
  `forge_*` namespaces (version-checked against the exported registry snapshot);
  the Mekanism reference path is unchanged and stays byte-pinned.
- `NeoForgeRecoveryNetworkContract` + `NeoForgeNetworkContract.offer`: offers the
  framework-only `neoforge:*` 20.4 channels (no upstream mod channels) for
  recovery environments; unknown upstream mods are still rejected.
- `NeoForgePackLoader.activateRecovery`: generic activation — loader assets, per-mod
  asset managers, element lighting, `SessionContentBridge`, handshake, command
  arguments, and a generalized `NeoForgeDiagnosticDebugProvider`. No upstream
  bytecode executes.
- `PistonTypes`: the first exporter wrote the name of the Java constant (`default`)
  instead of the property's name in the game (`normal`). The exporter is fixed; the
  client still accepts `default` for packs that were exported before 0.2.0.

Unit test: `NeoForgeRecoveryContractTest` (framework channels offered, no
mekanism channels, unknown upstream mods rejected).

## Registry exporter (server-side, dev tooling)

`tools/neoforge-registry-export/` — a small server mod for NeoForge 20.4 and 21.1 that
writes `registry-snapshot.json` on `ServerStartedEvent`:

- `mods`: `ModList` id → version (without the exporter itself).
- `registries`: exactly `RegistryManager.getRegistryNamesForSyncToClient()`
  (19 registries on a recovery server), raw IDs from the registries themselves
  (block raw IDs are registry IDs, **not** `Block.getId` state IDs).
- `blocks`: every block with `defaultState` + all states (`networkId` =
  `Block.getId(state)`, dense from 0, `properties` with their names in the game).

Build it with `JAVA_HOME=<JDK 21 or newer> build.sh <installed server> <output jar>`.
The output is the same on every run, so the hash of a pack only changes with its content.

## Steps to repeat the join

1. **Server** (NeoForge 20.4.253, installed per the managed-server doc):
   - Drop `forge_smeltery-neoforge-0.1.0.jar` + the exporter jar into `mods/`.
   - `server.properties`: `online-mode=false`, `level-type=minecraft:flat`,
     `spawn-protection-size=0`, `difficulty=peaceful`, `spawn-monsters=false`,
     `spawn-animals=false`, `spawn-npcs=false`.
   - Accept EULA, start `./run.sh nogui`. On start it writes
     `registry-snapshot.json` (observed: 1068 blocks incl. 10
     `forge_smeltery:*`, 26747 states, dense).
   - Stop the server, remove the exporter jar, restart for the join.
2. **Client pack dir** (e.g. `work/nf-join/client/`):
   - `metadata/registry-snapshot.json` — the export with `registry_export`
     removed from `mods`; compute its SHA-256.
   - `metadata/external-modpack.json`:
     `{"schema":1,"format":"neoforge","id":"recovery_smeltery","registrySha256":"<sha>","loaderAssetsSha256":"<sha of neoforge-20.4.253-universal.jar>"}`.
   - `mods/forge_smeltery-neoforge-0.1.0.jar`.
   - `loader/neoforge-20.4.253-universal.jar`.
3. **Client** (Java 25):
   - Assets: Minosoft's store needs the 1.20.4 client jar under its
     `client_jar_hash` (`fd19469fed4…`) and the jar-assets tar built by
     `JarAssetsManager`'s filter (sorted, `TarHeader.generalize()`), zstd-compressed.
   - Profile `resources/Default.json`: `assets.disable_index_assets = true`
     (assets come from the client-jar tar; sounds/languages come from the
     external providers).
   - Launch:
     ```sh
     MINOSOFT_DEBUG=1 java -Xmx2G -cp "build/install/minosoft/lib/*" \
       de.bixilon.minosoft.Minosoft --no-eros --connect \
       --address=127.0.0.1:25565 --protocol-version=1.20.4 \
       --external-pack <client-pack-dir> --mod-trajectory=nf-join-proof \
       --home <home> --profiles <profiles> --assets <assets-dir>
     ```

## Observed result

- `CONTENT_REGISTRY_SYNCED namespace=external … blocks=10 items=18 registry=18 states=103 owner=minosoft:recovery-neoforge-20.4.253`
- `NEOFORGE_NETWORK_NEGOTIATED configuration=8 play=7`
- `NEOFORGE_REGISTRIES_MAPPED registries=19 states=26747 fingerprint=f0a633b2…`
- Server: `jrepp joined the game` (entity id 24, overworld).
- Client: `Rendering is fully prepared in 661 ms`, window shown, render loop
  running; framebuffer capture via debug channel (`visual.capture`) succeeded
  (1928×1118 RGBA8, sha `bcfba25f…`).

## Handoff note for the 1.21.1 session

`NeoForgeHandshake` is **unchanged** by this PR — ready to be split into the
shared part + per-version adapters. The wire contract lives in
`NeoForgeRecoveryNetworkContract` (20.4 framework channels); the environment
check lives in `NeoForgePackPreflight` / `NeoForgeNetworkContract`.

## Reference tests

Most integration tests of this adapter need original packs and captures, which are not in Git. Without them they
are skipped, so a green build says little about them. `dev/neoforge-reference-tests.sh` runs them with the files in
the modpack cache: 253 tests, none skipped. The first run found four tests that had gone stale unnoticed:

- The disassembler and wind generator tests expected faces in drawing order. Since #45 the GUI draws from back to front.
- Two bucket tests had no access to the client's own debug texture.
