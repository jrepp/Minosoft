<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: original Mekanism / Immersive Engineering electrical fixtures

The next interoperability target is Immersive Engineering 11.7.0-184. Its stable
Minecraft 1.20.4 release declares NeoForge >=20.4.234, compatible with the pinned
20.4.253, and no mandatory external mod dependency. This checkpoint stages the
original three-mod reference pack and verifies actual upstream FE/J transfers.
It does not activate IE in Minosoft or qualify the common local transfer API as
an implementation of remote authority.

## Pins and separate authority

- Core 10.5.20.41: existing SHA-256
  `f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
- Generators 10.5.20.41: existing SHA-256
  `5c6fd7349fde737544a3db6b1ed2ac1e9b768e5c849ac60b75655cf823cfbf30`.
- IE [11.7.0-184](https://modrinth.com/mod/immersiveengineering/version/lww1U3n6):
  `ImmersiveEngineering-1.20.4-11.7.0-184.jar`, 13,774,359 bytes, SHA-256
  `7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795`.
  Official artifact bytes also match Modrinth's SHA-512.
- Upstream annotated tag `11.7.0-184` resolves to source commit
  `5066ce9b4e47e1732a0a4b53b78f1e3119ffecff`. Downloaded source archive SHA-256
  `8a487a223c1e845d4d955b650fc82a85464e37d19ee509d2fb2d706af3292a8b`.
- Original registry export: 5,253,262 bytes, SHA-256
  `269e7b2b09191dce57d7f7721d44657530c2330eb1b7e99ce4ecf7b3d39f1f4d`.
  It includes 88 registries and 1,653 total blocks, including vanilla.
- Complete recipe packet: 3,890 top-level recipes, 490,501 bytes, SHA-256
  `c7b4aad87cce3e95680a14f1097fc69d948e660e324fed55a2aa8dcfd57e2310`.

The dedicated instance is external to the checkout at
`server-instances/mekanism-immersive-neoforge-20261210`, game 25570/RCON 25580,
world `mekanism-immersive-reference`, seed 728104, on Java 25. No prior world or
player state was copied. Loader libraries are shared read-only from the stopped
managed reference installation; configuration/world/mod directories are distinct.
An evidence-only reference-export helper is installed in addition to the three
original gameplay artifacts. It adds no energy capability or gameplay behavior.
Existing Mekanism port 25568 and Fabric port 25566 remain separate authorities.

## Export ordering defect and correction

The first boot failed because our helper serialized recipes during its
`ServerStarted` callback before IE's late-registered generated Arc Recycling
recipe callback. The resulting null dereference was an export ordering failure,
not evidence that the original mods cannot run together.

`ReferenceExportMod` now exports once at the END of the first completed server
tick, at LOWEST event priority, after started callbacks and ordinary tick
listeners. It resets on server stop for later server lifetimes in the same JVM.
The bounded registry/recipe writers still fail explicitly on unsupported or
oversized serialization. No recipe filter, skip or fabricated empty list was
introduced. The corrected original server booted and wrote both complete exports.

## Original electrical evidence

`GeneralConfig` and the generated server configuration explicitly agree on
`blacklistForge=false` and `feConversionRate="2.5000"`: 1 FE = 2.5 J. IE's
LV capacitor exposes the NeoForge block energy capability with side-specific
receive/extract policy. Its source ordinals are NONE=0, INPUT=1, OUTPUT=2.
The runtime fixtures use frozen/stepped ticks and one forceloaded chunk.

1. A Basic Cube starts with a deliberately seeded 10,000 J and output sides.
   The adjacent LV capacitor's receiving face is disabled. Twenty ticks leave
   cube energy unchanged and capacitor energy at zero.
2. Replacing the capacitor with its west face configured for input allows
   twenty ticks to move all 10,000 J into exactly 4,000 FE. Cube NBT omits its
   empty energy list; the fixture inspector decodes this source empty encoding
   as zero. The first inspector incorrectly expected an explicit zero and was
   corrected before acceptance; the actual transfer was already successful.
3. A separate receiving Cube is deliberately seeded at 3,999,750/4,000,000 J.
   The capacitor's east side is output. It sends only 100 FE (250 J): Cube is
   full and capacitor retains 3,900 FE. The checked two-endpoint sum is unchanged.
4. Replacing that owned full receiver with an empty Cube lets the remaining
   3,900 FE become exactly 9,750 J. Capacitor becomes empty. Fixture replacement
   discards its deliberately seeded full receiver; no conservation claim spans
   that reset. Each actual transfer is measured against its own before/after.

All quantities come from authoritative block NBT, not a native client replica
or a pair of local test stores. Operators seeded only initial controlled fixture
energy and configured sides; upstream ticking performed the transfers. This
establishes source interoperability and bounded-receiver conservation, not
simulation/commit atomicity, native port adaptation or cross-loader authority.

## Cold restart, registry drift and cleanup

A full save/stop/restart retained the receiver's 9,750 J, empty capacitor and
source side policies. A fresh complete registry/recipe export also succeeded.
However, the registry fingerprint changed: three IE shader-bag item IDs moved
between boots (masterwork 2226→2230, common 2229→2226, epic 2230→2229).
All logical registry key sets and complete block-state records were unchanged.
This is concrete evidence that source protocol IDs belong to a session generation,
not a permanent logical item identity. The pinned pack retains the initial
export; its fingerprint must not be passed off as the later server generation.
Native adaptation must resolve validated negotiated IDs per session before using
this candidate. The existing exact registry check must not simply be removed.

All three owned fixture cells returned to air, the forceload was removed, normal
ticking and default daylight/weather rules restored, and the candidate server
saved/stopped with no players. No prior world was modified: the new reference
world remains saved as an intentionally separate developer world. Existing
Mekanism and Fabric authorities/clients stayed running and render-ready.

Checks: Java 25 reference helper build passed; both corrected original server
boots exported all recipes. Packwiz preparation passed exact pins. Source-format
preflight returned the expected explicit rejection of an unadapted extra mod;
no activation allowlist was loosened. Twenty-eight focused pack/pair/server
preparation tests pass with no skips/failures/errors. Guardrails cover 4,583
source files, unchanged 361 accepted debts, four matrices, 41 rows and 46 pinned
artifacts. The first matrix run correctly found the two reused Mekanism pins
missing the new pack in their coverage lists; the lists and explicit three-mod
limitations were corrected before the final passing run.

External receipts use `neoforge-immersive-`, including `energy-assertions.json`,
`export-assertions.json`, `restart-assertions.json` and final `acceptance.json`.
Raw source/artifacts, registry exports and server logs remain outside the checkout.

## Remaining scope

The tracked `mekanism-immersive-neoforge` Packwiz pack pins the third artifact and
its distinct registry export. Its ladder and compliance row explicitly mark
native activation unsupported. Exact IE payload/channel offers, serializers,
custom ingredients/commands, models and capability adapters remain necessary.
The present NeoForge preflight correctly rejects the extra unadapted artifact.
Do not broaden its allowlist merely to make preparation look like working play.

Shared rational conversion, port rates/lifetimes, native authority and real
second-mod consumption through the shared Minosoft port contract remain open.
The separate native Mekanism lane continues to run. Overall goal remains active.
