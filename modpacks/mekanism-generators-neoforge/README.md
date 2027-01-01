<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism Generators reference client

LOADOUT-7 two-module reference pack: original Mekanism and Mekanism Generators
10.5.20.41, Minecraft 1.20.4, NeoForge 20.4.253. The native client adaptation
remains partial. Three processor menus and the Solar Generator screen are supported; other
generator menus remain unavailable. Solar generation, bottom-side transfer, a wrong-side control and
a client-driven processor recipe are verified against the original server. The
Solar screen also verifies tablet charging and covered/uncovered production.
Capacity comes from the synchronized server configuration.
Five tier-colored fluid tank item shells and liquid contents are available as
partial models; gaseous steam, custom tier colors and other special item
renderers remain open. The [liquid contents checkpoint](../../doc/agents/evidence/2026-12-10-neoforge-tank-contents.md)
records water/lava pixel and save/rejoin acceptance. The
[tank model checkpoint](../../doc/agents/evidence/2026-12-10-neoforge-tank-models.md)
records the terrain issue seen in the isolated lane; the subsequent
[stationary wakeup fix](../../doc/agents/evidence/2026-12-10-neoforge-terrain-wakeup.md)
addresses its deferred-work scheduling cause.
Use a matching isolated two-module server. The [managed server checkpoint](../../doc/agents/evidence/2026-12-10-neoforge-managed-server.md)
provides the explicit NeoForge `start both` configuration and verified native
recipe/save/restart evidence. Core-only and Fabric servers remain separate lanes.

Follow the [core reference pack instructions](../mekanism-neoforge/README.md)
with pack `mekanism-generators-neoforge`, a distinct trajectory and the matching
server address. The Generators artifact has a hash-pinned official download URL;
the core artifact and authoritative registry export are cache-only inputs.

```sh
export MINOSOFT_MODPACK_CACHE=/absolute/portable-cache
./play.sh modpack cache add /absolute/Mekanism-1.20.4-10.5.20.41.jar --hash-format sha256
./play.sh modpack cache add /absolute/two-module/registry-snapshot.json --hash-format sha256
./play.sh modpack prepare mekanism-generators-neoforge --trajectory mekanism-solar-test
./play.sh modpack inspect mekanism-generators-neoforge --trajectory mekanism-solar-test
MINECRAFT_SERVER_ADDRESS=127.0.0.1:25568 \
./play.sh start client --modpack mekanism-generators-neoforge \
  --trajectory mekanism-solar-test --standalone-content \
  --content-source directory=/absolute/prepared-standalone-content
```

The [Generators evidence](../../doc/agents/evidence/2026-12-10-neoforge-generators.md)
records exact hashes, isolated world/ports, checks and acceptance limits. JARs,
registry exports, base assets, logs and player state stay outside source.

The pack also pins NeoForge 20.4.253's original universal artifact in
`loader-assets.pw.toml`. Preparation keeps it in a separate `loader/` directory;
the native adapter imports its NeoForge asset namespace and common translation
projection through the existing asset stack. It executes no framework Java code.
This supplies framework model parents and masks, including the bucket defaults;
the fluid-container renderer itself remains separate work.
