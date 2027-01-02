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

On 1.21.1 the client stayed connected with a smelter, energy cube, cable and digital miner placed next to it,
and with an ingot, energy cube, Meka-Tool and fluid tank in its inventory. All joins were headless: nothing was
looked at on screen, and no machine was used.

## How it is divided

- `NeoForgeHandshake` holds the order of the handshake, which both versions share.
- `NeoForgeWire` holds what differs, with one object per version. 21.1 groups channels by protocol phase, puts
  the name of a configuration file before its contents, compares extended enums and feature flags, and has no
  tier sorting. Mekanism 10.7 sends security settings and player names as two maps.
- `NeoForgeRelease` lists the supported versions and the exact mods that were checked with each.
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

- **Recipes are not read.** Mekanism's recipe types are unknown, and the packet has no lengths, so the whole list
  is dropped, including the vanilla recipes (`Unknown recipe serializer`).
- Five Mekanism data maps are marked as mandatory: coolants, fuel, radioactivity and the solid form of chemicals.
  The client answers that it does not know them, which the server accepts. They are named in `NEOFORGE_DATA_MAPS_UNUSED`.
- The machine screens, models and chemical views are written for 1.20.4 and are not active.
- Items were only tested with their default data. Mekanism's own item data, such as stored energy, was not.

## Repeat

1. Install NeoForge 21.1.200, add `Mekanism-1.21.1-10.7.20.86.jar`
   (SHA-256 `b0d02064d44af822a25df3c95a9bef976ce31594f1cbc030e8e923dbaf544af0`), set `online-mode=false`.
2. Build the exporter with `build.sh`, put it into `mods/`, start the server once, then remove it.
3. Create a pack: both JSON files and `external-modpack.json` in `metadata/`, and the Mekanism jar in `mods/`.
   The manifest is `{"schema":1,"format":"neoforge","id":"…","registrySha256":"…","channelsSha256":"…"}`.
4. Start the client with `--connect --protocol-version=1.21.1 --external-pack <pack>`.
   The log must show `NEOFORGE_REGISTRIES_MAPPED`, and the server `joined the game`.
