# NeoForge 1.21.1 with Mekanism Generators

Date: 2027-01-02. Builds on the [join with Mekanism](2027-01-02-neoforge-1211-mekanism-join.md).

## Result

An unmodified NeoForge 21.1.200 server with the unmodified Mekanism and Mekanism Generators 10.7.20 accepts Minosoft.
All 2,903 recipes are read.

The six generators were placed by the player, opened and run. Energy, fuel, temperature and rates arrived from the
server; security, upgrades and redstone mode were changed and came back.

| Generator | Energy capacity | At noon on a flat world |
| --- | --- | --- |
| Solar | 96,000 J | 44 J/t |
| Advanced solar | 200,000 J | 264 J/t |
| Wind | 200,000 J | 60 J/t |
| Heat, with lava in its tank | 160,000 J | 107 J/t while warming up |
| Bio, with bioethanol | 160,000 J | 350 J/t |
| Gas-burning, with hydrogen | 200,000 J | filled up at once, 200 J for each mB |

Models, the turning rotor, item icons and the screens of the wind, heat and gas-burning generator were looked at on screen.

## What differs from 10.5

- Config files have no outer section and hold whole Joules. `MekanismConfigFile` reads both layouts.
- The energy of hydrogen, which sets the capacity of the gas-burning generator, moved from the config to the data map
  `mekanism:chemical_attribute_fuel`. The client asks for this map when Generators is installed, and `Mekanism21Fuels` reads it.
- The multiplier of the wind generator is a real number.
- Dimensions without wind are the tag `c:no_wind` of dimension types, not a list in the config. Mekanism puts none in it.
- The logic adapters have item data of their own.

## Numbers with 19 digits

Jackson TOML before 2.23 drops digits of whole numbers with exactly 19 digits: 9223372036854775807 became 6854775807.
That is the capacity of the creative energy cube in 10.7. The client uses 2.23.1, and `Mekanism21GeneratorsTest` checks it.

## Open

- Fission and fusion reactors and the industrial turbine have no screen, as on 1.20.4.
- Translucent blocks show the sky instead of the blocks behind them: reactor glass, but also white stained glass of vanilla.
- The tag `c:no_wind` was not tested with a dimension in it.

## Repeat

As for Mekanism, with `MekanismGenerators-1.21.1-10.7.20.86.jar`
(SHA-256 `c9c7700e1ef413bd51748ef418c049133ad8de832e3524e84ca4bb7e077f05d0`) on the server and in the pack.
