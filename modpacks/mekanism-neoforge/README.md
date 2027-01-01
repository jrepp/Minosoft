<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism NeoForge reference client

LOADOUT-7: partial adaptation of Mekanism 10.5.20.41 for Minecraft 1.20.4,
NeoForge 20.4.253. The client imports the original artifact through the
NeoForge edge and publishes shared content, recipes, inventory and machine
contracts. It does not execute arbitrary upstream mod bytecode.

The isolated matching NeoForge server supplies gameplay authority. This pack
does not add Mekanism to an existing Fabric server. The main crescent-island
Fabric game remains a separate session. The explicit NeoForge server lane can
now provision this pinned loader; see the [managed server checkpoint](../../doc/agents/evidence/2026-12-10-neoforge-managed-server.md)
for isolated `start both` configuration and the two-module live acceptance.

The pack also pins NeoForge 20.4.253's original universal artifact in
`loader-assets.pw.toml`. Preparation keeps it in a separate `loader/` directory;
the native adapter imports its NeoForge asset namespace and common translation
projection through the existing asset stack. It executes no framework Java code.
This supplies framework model parents and masks, including the bucket defaults;
the fluid-container renderer itself remains separate work.

## Prepare the pinned client

Use Java 25. Set a portable cache and seed the exact original Mekanism JAR and
the exact registry export described in the [discovery evidence](../../doc/agents/evidence/2026-12-10-neoforge-discovery.md).
The manifest's `minosoft-cache:` URLs have no network fallback.

```sh
export MINOSOFT_MODPACK_CACHE=/absolute/portable-cache
./play.sh modpack cache add /absolute/Mekanism-1.20.4-10.5.20.41.jar --hash-format sha256
./play.sh modpack cache add /absolute/registry-snapshot.json --hash-format sha256
./play.sh modpack prepare mekanism-neoforge --trajectory mekanism-test
./play.sh modpack inspect mekanism-neoforge --trajectory mekanism-test
```

JAR SHA-256: `f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
Registry SHA-256: `efbf7557b9068da5f2ec66d97e5ab4d771b22e751b8b1e7dab72749d092548c5`.
Inspection validates metadata without activating the pack and reports partial
support. Binaries, exported catalogs and trajectory state stay outside source.

## Join the matching reference server

Select an already prepared standalone base content directory appropriate to
your installation. It supplies base-game assets alongside the original Mekanism
resources. Use the actual isolated server address and a distinct trajectory:

```sh
export MINECRAFT_SERVER_ADDRESS=127.0.0.1:25567
export JAVA_OPTS=-Duser.name=NeoForgeManaged
./play.sh start client --modpack mekanism-neoforge \
  --trajectory mekanism-test --standalone-content \
  --content-source directory=/absolute/prepared-standalone-content
./play.sh status --json --trajectory mekanism-test
./play.sh debug request mods.inventory '{}' --role client --trajectory mekanism-test --json
./play.sh stop client --trajectory mekanism-test
```

The Energized Smelter, Crusher and Enrichment Chamber have verified native
input/output, energy/progress and processing against this server. The
[processor chain evidence](../../doc/agents/evidence/2026-12-10-neoforge-electric-processors.md)
records cobblestone → gravel → flint through actual screen clicks. Remaining
machine menus and specialized item models remain unavailable. Generator/sided transfer, placement/mining/drop fidelity and a
second electrical mod remain acceptance gaps. The [managed-pack evidence](../../doc/agents/evidence/2026-12-10-neoforge-managed-pack.md)
separates these limits from successful join and processing checks.
