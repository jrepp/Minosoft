<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism / Immersive Engineering reference pack

LOADOUT-7 stages exact original Mekanism and Generators 10.5.20.41 plus Immersive
Engineering 11.7.0-184, on Minecraft 1.20.4 / NeoForge 20.4.253. It is a separate
reference lane, not an addition to the running Fabric island or the existing
two-module Mekanism server. The original three-mod server exports its own
registry and recipe fixtures. Source energy acceptance is recorded in the
[interoperability checkpoint](../../doc/agents/evidence/2026-12-10-neoforge-immersive-energy.md).

Native activation is **unsupported** until IE payload/command contracts,
source-declaration restoration, synchronized conversion configuration and native
visual contributions are integrated. Recipe packet and declaration codecs are
fixture-validated; they are not published by the ordinary client pack. Current
preflight rejects this extra artifact. A successful Packwiz preparation verifies its pins;
it does not establish native gameplay or render parity. The existing two-module
pack remains the runnable Minosoft Mekanism lane.

```sh
export MINOSOFT_MODPACK_CACHE=/absolute/portable-cache
./play.sh modpack cache add /absolute/Mekanism-1.20.4-10.5.20.41.jar --hash-format sha256
./play.sh modpack cache add /absolute/three-module/registry-snapshot.json --hash-format sha256
./play.sh modpack prepare mekanism-immersive-neoforge --trajectory mekanism-immersive-test
```

The IE artifact is pinned to its official Modrinth download. Core remains an
explicit cache input; the registry export is specific to this three-mod server.
The reference exporter runs at the end of the first completed server tick so
original generated recipes initialize before serialization. Source revision and
hashes are recorded in the checkpoint. Do not mount the two-module registry
snapshot here, mix server ports, or treat a catalog import as a working adapter.

The first cold restart changed three IE shader-bag numeric item IDs while keeping
logical IDs and block states intact. The tracked export is the first generation;
it is not valid evidence for every later boot. Per-session validated registry
mapping is a required native adaptation step, not an optional relaxation of
fingerprint checks.

The [session registry checkpoint](../../doc/agents/evidence/2026-12-10-session-registry-identities.md)
now validates these numeric permutations and resolves both original exports in
separate native sessions. This supplies the registry foundation; the IE protocol,
recipe and presentation adapters remain unimplemented, so native activation is
still unsupported.

The [ingredient declaration checkpoint](../../doc/agents/evidence/2026-12-10-ie-ingredient-declarations.md)
retains all seven original fluid demands in shared data. IE's normal recipe wire
contains expanded examples instead; declaration fixtures are separate evidence.
Full serializer/declaration integration and capability handling are still needed.

The [original packet checkpoint](../../doc/agents/evidence/2026-12-10-ie-recipe-packet.md)
now decodes the complete three-mod recipe packet into shared descriptions.
Source-declaration restoration, synchronized conversion configuration, network/
command contracts and native models/gameplay still gate activation.

The pack also pins NeoForge 20.4.253's original universal artifact in
`loader-assets.pw.toml`. Preparation keeps it in a separate `loader/` directory;
the native adapter imports its NeoForge asset namespace and common translation
projection through the existing asset stack. It executes no framework Java code.
This supplies framework model parents and masks, including the bucket defaults;
the fluid-container renderer itself remains separate work.
