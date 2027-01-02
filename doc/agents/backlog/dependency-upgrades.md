<!--
  Minosoft
  Copyright (C) 2027 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Dependency upgrades

Status: **open**, 2027-01-02. The goal is to use no outdated Java package. PR #72 updated everything that could be
updated without other work. This file lists what stayed behind, why, and what would let it move. Versions are those of
2027-01-02; look them up again before starting.

## Open

| Package | Used | Latest | Blocked by | Done when |
| --- | --- | --- | --- | --- |
| kutil | 1.31 | 1.32 | A bug in 1.32, see below | `ChatColorsTest` and `ChatComponentTest` pass, and the notes below are handled |
| Kotlin | 2.4.21 | 2.5.0 | kutil, see below | `RenderTestLoader` passes and a window opens on a server |
| Jackson | 2.23.1 | 3.3.1 | Nothing; a migration in 226 files | All modules use `tools.jackson`, and `Mekanism21GeneratorsTest` still reads 19-digit numbers |
| NightConfig | 3.6.4 | 3.9.0 | Kept equal to the parser of NeoForge | `MekanismChemicalTankConfigurations` uses `MekanismConfigFile` and the package is gone, or it is updated |
| Guava, commons-lang3, Gson | 32.1.2, 3.12.0, 2.10.1 | 33.8.0, 3.22.0, 2.15.0 | Used only by tests that run the original Immersive Engineering and GeckoLib | Those tests pass with the new versions, or the match is confirmed as needed |

Order: kutil, then Kotlin. The others do not depend on these or on each other.

### kutil

kutil is Bixilon's own library (GPL-3.0, Maven Central `de.bixilon:kutil`). 1281 files here use it. Nothing is reported or
proposed upstream from this fork, so the choices are to wait for a release after 1.32, to keep a corrected copy, or to
replace the parts that block us. This is not decided.

- `MutableBiMap.put` in 1.32 no longer stores the way back from value to key, so `getKey` finds nothing. The compiler
  cannot see this, and maps beyond the chat colours depend on it.
- Most of the move is imports: functions left objects such as `CollectionUtil`, `HashUtil` and `TimeUtil` and are now
  top-level. `readUUID` and `writeUUID` are extensions. It compiled and, apart from the two tests above, passed.
- `Architectures.AARCH64` and `ARM` are now `ARM64` and `ARM32`. Package names and the update check must keep `aarch64`
  and `arm`, or the updater asks for packages that do not exist.
- `toLong` on a text that is not a number returns null instead of throwing.
- `RateLimiter` is deprecated without a replacement, which fails the build until it is suppressed.

### Kotlin

`ObserveUtil` of kutil, in 1.31 and 1.32, reads the private field `delegateSource` of a class inside kotlin-reflect.
With Kotlin 2.5 observed fields are not found: "Field is not observed: Window.size". Kotlin 2.5 also reports an unused
result of `Iterator.next()`; the one place was already changed.

## Not upgrades

These follow the Minecraft version and change only with it: Yarn, Fabric API, Fabric Loader (the lowest version the packs
support), NeoForge and `com.mojang:minecraft`.

## Checking an upgrade

Run `test`, `integrationTest`, `:render-contracts:performanceTest` and `dev/neoforge-reference-tests.sh`. Compare the
number of passed and skipped tests with the run before: a failed render setup shows mostly as skipped tests. Run
`dev/package-all.sh` when native files change. Then join a server with rendering on.
