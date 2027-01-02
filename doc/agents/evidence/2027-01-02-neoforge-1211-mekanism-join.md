# NeoForge 1.21.1 join with the original Mekanism

Date: 2027-01-02. Builds on the [1.20.4 recovery join](2027-01-02-neoforge-recovery-join.md).

## Result

An unmodified NeoForge 21.1.200 server with the unmodified Mekanism 10.7.20 accepts Minosoft.
Before this change it refused the client as one without NeoForge.

| Server | Channels (configuration / play) | Registries | Block states |
| --- | --- | --- | --- |
| 1.21.1, 21.1.200, Mekanism 10.7.20.86 | 11 / 61 | 33 | 29,164 |
| 1.20.4, 20.4.253, Mekanism 10.5.20.41 | 9 / 63 | 24 | 29,124 |
| 1.20.4, 20.4.253, `forge_smeltery` | 8 / 7 | 19 | 26,747 |

On 1.21.1, with the pack of this document:

- The whole recipe list is read: 2,868 recipes, including all 30 kinds of Mekanism.
- Item data of Mekanism is read and sent back unchanged. Energy, fluids, tool modes and Robit skins are used by the client.
- 55 machines and containers were placed by the player, opened and used: redstone mode, security, upgrades, sides and
  ejection, sorting, discarding, conversion direction, energy demand, QIO frequencies and filters. Every change came back from the server.
  Of the factories only the basic tier was used.
- The modes of the configurator, atomic disassembler, flamethrower and electric bow were changed the same way.
- A creative energy cube fed a crusher through two cables, and the screen showed its energy and progress.
- Machines, cubes with their core, tanks with their contents, cables, tubes, items and three machine screens were looked at on screen.

## How it is divided

- `NeoForgeHandshake` holds the order of the handshake, which both versions share.
- `NeoForgeWire` holds what differs, with one object per version. 21.1 groups channels by protocol phase, puts
  the name of a configuration file before its contents, compares extended enums and feature flags, and has no
  tier sorting. Mekanism 10.7 sends security settings and player names as two maps.
- `NeoForgeRelease` lists the supported versions and the exact mods that were checked with each.
- Mekanism 10.7 tracks and stores the same things as 10.5 with other names and numbers. `Mekanism21` brings them into the
  form of 10.5, so there is one implementation of every model and machine. `MekanismSupport` activates it for both versions.
- Gases, infusions, pigments and slurries are one registry of chemicals since 10.7. They have one tank and one port.
- Item components and recipes have no length in 1.21.1. A mod therefore registers decoders in `ExternalItemComponents`
  and `ExternalRecipeDecoders`; an unknown one is an error with its name.
- 21.1 servers expose their channels, so `NeoForgeChannelReader` reads them from the export. 20.4 servers do not;
  those contracts stay in the code.

A server that extends an enum or has a feature flag is refused with their names, because this client has no
values for them. `neoforge:split` is left out of the offer, as packet splitting is not implemented.

## Exporter

`tools/neoforge-registry-export` now builds for both versions with `build.sh <server> <jar>`:

- It writes property values by their name in the game. It used to write the name of the Java constant, which gave
  the piston type `default` instead of `normal`. Packs exported earlier still load, through the alias in `PistonTypes`.
- It leaves itself out of `mods`, and its output is the same on every run.
- On 21.1 it also writes `network-channels.json`.

## Open on 1.21.1

- Five Mekanism data maps are marked as mandatory: coolants, fuel, radioactivity and the solid form of chemicals.
  The client answers that it does not know them, which the server accepts. They are named in `NEOFORGE_DATA_MAPS_UNUSED`.
- Mekanism Generators was not in this pack. It [followed later](2027-01-02-neoforge-1211-generators.md), with the map of fuels.
- The QIO dashboard, digital miner, formulaic assemblicator, teleporter and other machines without a screen on 1.20.4
  have none here either.
- Blocks placed with `/setblock` have all sides off and no security record. Place them as a player to test them.

## Repeat

1. Install NeoForge 21.1.200, add `Mekanism-1.21.1-10.7.20.86.jar`
   (SHA-256 `b0d02064d44af822a25df3c95a9bef976ce31594f1cbc030e8e923dbaf544af0`), set `online-mode=false`.
2. Build the exporter with `build.sh`, put it into `mods/`, start the server once, then remove it.
3. Create a pack: both JSON files and `external-modpack.json` in `metadata/`, and the Mekanism jar in `mods/`.
   The manifest is `{"schema":1,"format":"neoforge","id":"…","registrySha256":"…","channelsSha256":"…","loaderAssetsSha256":"…"}`.
   The loader assets are `neoforge-21.1.200-universal.jar` from the server's `libraries/`, in `loader/`.
4. Start the client with `--connect --protocol-version=1.21.1 --external-pack <pack>`.
   The log must show `NEOFORGE_REGISTRIES_MAPPED`, and the server `joined the game`.
