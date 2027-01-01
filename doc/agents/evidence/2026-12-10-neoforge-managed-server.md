<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: managed NeoForge server provisioning

The launcher now provisions the pinned Minecraft 1.20.4 / NeoForge 20.4.253
server alongside its Fabric and vanilla server paths. A fresh, isolated
two-module Mekanism server installed through `play.sh start both`, accepted a
normal Minosoft client, ran a native Solar-powered Smelter recipe, and retained
the result across a managed server/client stop and restart. Client adaptation
remains partial; this does not combine NeoForge and Fabric gameplay authority.

## Ownership and source boundary

`Play.startServer` selects `MINECRAFT_SERVER_FLAVOR=neoforge` explicitly.
`NeoForgeServerPreparation` reads the selected `MINOSOFT_SERVER_MODPACK` through
the existing `PackwizManifest`, requires its exact Minecraft and loader pins,
and resolves only `both`/`server` artifacts through the existing hash-checked
cache/download boundary. Client-only registry exports are unnecessary for server
provisioning. Normal client preparation still requires the matching catalog.

The official installer is pinned to SHA-256
`8f1413379067059acc0151444b17536cfad97756d99fc70e45587bf229c986fa`:

```text
https://maven.neoforged.net/releases/net/neoforged/neoforge/20.4.253/neoforge-20.4.253-installer.jar
```

It remains in the out-of-source artifact store. The installer runs on Java 25
with a ten-minute budget; interruption and launcher shutdown terminate its owned
process tree. Its own library checks/downloads and processors produce the server
installation. A local receipt records the installer identity, and the bounded
platform argument file must identify the expected bootstrap launcher, NeoForge
version, and Minecraft version. This is not a complete hash attestation of every
installed library on reuse. Launch uses the absolute Java `@argument-file`
argument, whose token identifies the owned server for status and shutdown.

`ManagedServerMods` stages and rechecks every candidate artifact against its
declared hash before replacing the previous owned set. Names, counts, individual
sizes and aggregate byte budgets are bounded. Unmanaged filename collisions and
unsafe previous ledgers reject. Publication failure restores the previous files
and ledger; restoration attempts continue after an individual failure and retain
recovery files if restoration fails. Existing world/configuration and unrelated
mods are not managed by this publication step. Mod contents still need to be
compatible with the pinned loader; this is not arbitrary NeoForge compatibility.

`ServerEula` retains the previous explicit-acceptance behavior. Provisioning does
not infer acceptance from a chosen loader. The acceptance instance reused an
already accepted EULA. A spawned server is owned before its readiness wait, so a
startup failure can trigger normal parent cleanup.

Owned Fabric readiness continues to require its exact-PID debug bridge. The
NeoForge lane has no such bridge: its `serverGameReady` is established by a
Minecraft status handshake, while `serverDebugReady` remains false. An already
reachable external server is left untouched, as before. No NeoForge classes are
added to native engine contracts or client execution by server provisioning.

## Reproduce

Prepare the exact original artifacts/catalog and standalone base content as
described in the [two-module pack](../../../modpacks/mekanism-generators-neoforge/README.md).
Use a separate server directory with intentionally configured world, address and
ports, and explicit existing EULA acceptance. The defaults remain Fabric and
`fabric-stack`; select both NeoForge options below.

```sh
MINECRAFT_SERVER_FLAVOR=neoforge \
MINOSOFT_SERVER_MODPACK=mekanism-generators-neoforge \
MINECRAFT_SERVER_DIR=/absolute/separate-neoforge-server \
MINECRAFT_SERVER_ADDRESS=127.0.0.1:25569 \
MINOSOFT_MODPACK_CACHE=/absolute/portable-cache \
./play.sh start both --modpack mekanism-generators-neoforge \
  --trajectory mekanism-managed-test --standalone-content \
  --content-source directory=/absolute/prepared-standalone-content
```

Use the same server directory, address and flavor for `status --json` and
`stop both`; select the same trajectory. One managed play parent is allowed per
checkout. A trajectory alone does not isolate a dedicated server. The core-only
pack can use this pinned provisioning implementation, but the live acceptance
below exercises the two-module pack.

## Live acceptance

Platform: macOS aarch64, Homebrew Java 25, normal OpenGL client, 1928×1118
framebuffer, system scale 2, native GUI. The separate server instance was
`~/Library/Caches/Minosoft/modpacks/server-instances/mekanism-managed-neoforge-20261210`,
game `127.0.0.1:25569`, RCON `127.0.0.1:25579`, world
`mekanism-managed-reference`, seed 728104. Private RCON configuration is not
included in reports. The client actor was `NeoForgeManaged`, trajectory
`mekanism-managed-20261210`.

1. With no preinstalled loader in that new instance, normal `start both`
   downloaded and verified the installer, completed its installation, and
   published exactly the two pinned Mekanism/Generators server artifacts.
   Parent 62474 owned server 62844 and client 63066. Readiness reported server
   game-ready, client joined and render-ready, with server debug readiness false.
2. Native adaptation negotiated 24 registries, 29,360 block states and 10
   synchronized configs. Common `mods.inventory` returned two partial entries
   with fingerprint `149c59301512a2d15b75fdb5be83b9ad557ada2455740043b72ade95ae8e46a1`.
3. In this owned fixture world, RCON placed a Smelter at `(0,100,0)` with a Solar
   Generator immediately above, froze clear noon, and granted one raw iron.
   The source Solar menu synchronized 44.395 J/tick production and 88.79 J/tick
   maximum output. Both menus used the normal native machine screen.
4. Two native mouse moves primed GUI focus. `inventory.inspect` confirmed input
   slot 2 before `KEY_1` moved raw iron from the hotbar. A running snapshot showed
   progress 4/200. The finished native menu showed one iron ingot in output 3,
   no input, and 20,000 J. Native `KEY_1` collected that ingot into hotbar 0 after
   checking focus on output 3. RCON confirmed the resulting inventory.
5. After `save-all flush`, managed `stop both` retired all three owned processes,
   closed port 25569 and removed the scoped client endpoint. A subsequent debug
   request rejected with no live endpoint for that trajectory.
6. A second normal `start both` reused the installer receipt and republished the
   same verified mod set. Parent 66580 owned server 66672 and client 66879. The
   inventory receipt was byte-identical to the pre-restart ingot receipt.
   Reopening the native Smelter showed 20,000 J, progress 0, and all slots empty.
   The temporary server and client were then stopped and the prior Solar client
   restored against its untouched original reference server.

Raw evidence remains under the out-of-source inspection root with prefix
`neoforge-managed-server-`: launch/restart logs; initial/stopped/restarted status;
endpoint identities and retirement rejection; common inventory and adapter
snapshots; checked slot focus; recipe progress/final/restarted framebuffer
captures; and authoritative pre/post-restart inventory/block receipts. The original Solar inventory, pose, dimension, clear noon and presentation
state were verified restored; the Fabric island retained its original live
processes and readiness. The
normal content stack remained `f3fcbbf508fe`, 11,710 files / 24,890,255 bytes.

## Verification and limits

Java 25 `:play-util:test` passes (115 tests, no failures or skips), including the existing Fabric launcher,
pack/cache/inspection and trajectory tests. New tests cover source-side filtering,
pin rejection before resolution, corrupt installer rejection, bounded argument
validation, artifact changes, explicit EULA handling, unmanaged preservation,
publication rollback, retained recovery data, and installer interruption/parent
shutdown. Structural guardrails pass without changing accepted-debt limits.

This qualifies provisioning, join, one native interaction and persistence for
the exact two-module pack. It does not qualify all Mekanism machines, arbitrary
NeoForge versions, Windows/Linux runtime execution, original GUI fidelity,
performance, a NeoForge debug bridge, combined Fabric/NeoForge gameplay, neutral
full contribution-generation transactions, or additional energy-system interop.
The [adapter backlog](../backlog/loader-neutral-mod-adaptation.md) remains active.
