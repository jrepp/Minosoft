<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: NeoForge discovery and upstream machine reference

This checkpoint advances the [loader-independent adaptation plan](../backlog/loader-neutral-mod-adaptation.md).
It proves shared metadata/dependency structures, neutral configuration dispatch,
and upstream server execution. It does **not** prove a Minosoft client has joined
or rendered Mekanism, or that its machine UI, transfers or persistence work.

## Pinned inputs

| Input | Identity |
| --- | --- |
| Mekanism main artifact | Minecraft 1.20.4, release `10.5.20.41`, [Modrinth version CzRJjYwn](https://modrinth.com/mod/mekanism/version/CzRJjYwn), main JAR rather than API JAR, MIT |
| Download | `https://cdn.modrinth.com/data/Ce6I4WUE/versions/CzRJjYwn/Mekanism-1.20.4-10.5.20.41.jar` |
| Mekanism SHA-512 | `1b58dadc8649403dd9b99676da76d17ea9d35879043a0aa35c1545aa3835b3d03757904c289d821b7e9626564c878678e533d97cbe78da07431d6d1a4bb2c9c8` (checked against Modrinth metadata before use) |
| Mekanism SHA-256 | `f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32` |
| Source | Mekanism tag `v1.20.4-10.5.20.41`, commit `b66db9e2592b7f848b1379521926c3e17a965223` |
| NeoForge | `20.4.253`, official installer from `https://maven.neoforged.net/releases/net/neoforged/neoforge/20.4.253/neoforge-20.4.253-installer.jar` |
| Installer SHA-256 | `8f1413379067059acc0151444b17536cfad97756d99fc70e45587bf229c986fa` (checked against upstream `.sha256`) |
| NeoForge source JAR SHA-256 | `10f9635ac6d421c2c617f1504417ae2fe24555a044b217bb875f20892f0a14e1` |

The actual Mekanism `META-INF/mods.toml` declares embedded mod version `10.5.20`,
`javafml` range `[2,)`, Minecraft `[1.20.4]`, NeoForge `[20.4.223,)`, and optional
EMI `[1.1.4,)` ordered after EMI. Do not substitute the release build suffix for
the metadata/network version. Source `Version` and `BasePacketHandler` confirm
the network registration uses `10.5.20`.

## Implemented boundaries

- `ExternalModDiscovery` inspects native, Fabric and NeoForge metadata without
  loading upstream classes. It records per-artifact SHA-256, including nested
  libraries, and rejects ambiguous formats and duplicate identities.
- Size, entry count, decompression, depth and aggregate limits apply before
  expanding nested inputs. TOML/JSON nesting and string/number sizes are bounded.
  Classic Forge metadata is explicitly rejected rather than relabeled NeoForge.
- Both importers produce `ExternalModDescriptor`. `ExternalModDependencies`
  consumes loader-owned version predicates, preserves runtime side and dependency
  severity, and rejects duplicate platform/mod/alias providers.
- `ChannelS2CP` now dispatches configuration payloads through neutral owned
  `ConfigurationPayloadHandlers`. The Fabric registry handshake registers there;
  callback closure waits for in-flight work without invoking callbacks under
  registry locks. Existing skeletal callback quiescence moved into a shared
  utility, retaining a source alias.
- `NeoForgeNetworkCodec` implements the pinned query/setup field layouts with
  bounded counts, strict UTF-8, duplicate detection and complete-buffer checking.
  It is a codec, not a completed handshake service or activation adapter.
- Structural guardrails reject NeoForge adapter imports and machine branding in
  engine packages, alongside the existing Fabric boundary. The removed direct
  Fabric configuration import tightened the accepted-debt baseline by one entry.

Inspect an artifact without starting either game:

```sh
MINOSOFT_JAVA_HOME=/path/to/jdk25 \
  ./dev/inspect-external-mod.sh /path/to/Mekanism-1.20.4-10.5.20.41.jar \
  /absolute/output/mekanism-inspection.json
```

The report deliberately says `activation: not-attempted`. The actual checked
artifact report is retained locally under the configured inspection cache; it
is not a claim of client gameplay compatibility.

## Reference server and machine

The official installer completed on Homebrew OpenJDK `25.0.4.1`, macOS aarch64.
The installed runtime uses ASM 9.8 and successfully starts the original mod.
Server log milestones include `Version 10.5.20 initializing...`, `Mod loaded.`,
and the dedicated-server `Done` readiness message. RCON `list` succeeded.

The explicitly isolated instance is
`~/Library/Caches/Minosoft/modpacks/server-instances/mekanism-neoforge-20261210`:
game `127.0.0.1:25567`, RCON `127.0.0.1:25577`, owned world
`mekanism-reference`, seed `728104`, creative mode. The prior accepted EULA was
reused. RCON credentials remain in the private mode-0600 server configuration
and are excluded from reports.

The upstream `/neoforge dump registry` commands produced authoritative numeric
inventories: 1,258 blocks (200 Mekanism), 1,693 items (381 Mekanism), and 96 menu
types (71 Mekanism). These initial text inventories did not contain the full
ordered block-state palette. The later [client join checkpoint](2026-12-10-neoforge-client-join.md)
records the complete exporter and verified mapping.

An upstream fixture at overworld `(0,100,0)` on stone at `(0,99,0)` is force
loaded for subsequent client acceptance. It is an Energized Smelter initialized
with one raw iron in input slot 0 and 10,000 J. Initial server NBT showed
`progress: 1`, `activeState: 1b` and `stored: "9950"`. The later server NBT showed
one `minecraft:iron_ingot` in output slot 1, no raw iron, `progress: 0`, and
`activeState: 0b`. Empty energy storage is omitted from the saved container list
by upstream `BasicEnergyContainer.serializeNBT` and `ContainerType.saveTo`.

The first probe incorrectly expected an explicit `stored: "0"` and failed that
assertion after observing the correct output item. Source inspection established
the omitted-empty-container representation. This is an upstream-server fixture,
not a Minosoft processing/energy test. Initial/final RCON observations are retained
under that isolated instance's `minosoft-evidence/` directory.

The existing crescent island game was not moved, restarted, or repacked. Its
status remained joined/render-ready before the new isolated server launch.
The new reference server and its smelter fixture are intentionally retained.

## Verification and remaining work

Passed with Java 25:

```sh
./gradlew :test --tests '*NeoForgeNetworkCodecTest' \
  --tests '*ConfigurationPayloadRegistryTest' --tests '*ExternalModDiscoveryTest' \
  :guardrails:check
./gradlew :integrationTest --tests '*FabricRemoteRegistrySyncIntegrationTest'
```

The focused unit run passed 17 tests; the integration run passed all four,
including a real host-session Fabric configuration exchange through the new
neutral hook. A preceding focused run also passed Fabric pack preflight,
registry codec and Tech Reborn capability regressions. The expanded structural
guardrails and their tests passed. No full-suite or GPU acceptance is claimed.

This was the discovery/server checkpoint. The later [client join checkpoint](2026-12-10-neoforge-client-join.md)
records activation, configuration negotiation and authoritative block-state
mapping. Remaining gates include repeatable pack preparation, recipe/play
payload decoding, asset/model adaptation, native machine presentation, and
client-driven processing, energy, save/rejoin and cleanup acceptance. The active goal remains incomplete until
Mekanism is demonstrably running through the Minosoft adapter.
