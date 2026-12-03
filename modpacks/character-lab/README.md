<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Character laboratory

This development pack tests content-forge characters on a real Fabric 1.20.4
server. `character-test-fabric` creates temporary vanilla item-display rigs;
Minosoft renders the exported models and animations. The initial character is
the gray wizard: 40 parts, 13 textures, and five looping clips.

The default shader setup reuses `fabric-stack`'s exact pins: Bliss 2.1.0,
Iris 1.7.2, Sodium 0.5.8, and Distant Horizons 2.4.4-b for Minecraft 1.20.4. Preparation copies their
reviewed manifests and rehashes the pack index. Bliss is staged as a shader pack
and selected by the launcher; explicit shader environment overrides still win.
These client adapters do not add shader mods to the isolated Fabric server.

From Minosoft, with sibling `content-forge` and `VoxeLibre` checkouts:

```sh
python3 modpacks/character-lab/prepare.py \
  --store "$HOME/Library/Caches/Minosoft/character-lab" --start
```

Set `MINOSOFT_JAVA_HOME` to Java 25 on hosts without the Homebrew default.
Omit `--start` to export, test, build, and pin without launching. Source and
exporter hashes identify immutable output directories. The script updates
cache-only artifact hashes and the pack index; commit reviewed definitions,
never the generated ZIP/JAR or out-of-source runtime store.

The launch uses a separate loopback server on **25566**, a flat Creative world,
and the `character-lab` trajectory. It does not reuse the normal server world.
New isolated servers copy existing local EULA acceptance; otherwise the normal
launcher acceptance workflow applies. The OS-user offline account receives
level-2 operator access here. Existing `ops.json` is preserved; another account
needs the server's normal operator setup.

The wizard auto-spawns four blocks ahead shortly after an operator joins.
Press T and enter:

```text
/character list
/character play wizard walk
/character play wizard look_at
/character play wizard fidget
/character play wizard work_table
/character play wizard idle
/character remove wizard
/character spawn wizard
```

Manual spawn uses the command's position and yaw. `/execute positioned … rotated
… run character spawn wizard` selects an exact pose. There is one rig per
character and a four-rig maximum. Parts are discarded on removal, chunk unload,
or server stop, and are never saved. These visual test rigs have no creature
AI, collision, or persistent gameplay state.

Use the wrapper so every command has the exact server identity:

```sh
python3 modpacks/character-lab/run.py --store "$HOME/Library/Caches/Minosoft/character-lab" status --json
python3 modpacks/character-lab/run.py --store "$HOME/Library/Caches/Minosoft/character-lab" debug state client.entities --json
python3 modpacks/character-lab/run.py --store "$HOME/Library/Caches/Minosoft/character-lab" stop
```

An unqualified `play.sh status` uses the default server path to recognize PIDs;
do not use it against this isolated server. Do not start another play parent
while this one owns the shared supervisor files.

## Export contract

content-forge's `producers/blockbench/character-export.mjs` writes `resources/`
for the client and `server/ID.json` for the server. `source.bbmodel` retains the
exact source; `export-report.json` records output hashes and fidelity limits.
Original authorship/license fields remain unchanged.

`MINOSOFT_CHARACTER_CATALOG` selects the server catalog directory; the mod is
inert without it. `MINOSOFT_CHARACTER_PREVIEW` optionally selects a join preview.
Malformed catalogs and overlapping model-data ranges fail startup. Multiple
characters need distinct ranges and a composed paper override table; overlaying
independent resource packs does not merge their JSON.

Transforms use Blockbench free-format ZYX hierarchy, pivots, inflation, and a
bounded degree-based Molang subset sampled at 20 Hz. Unsupported features fail
export. Emissive parts use display brightness; additive parts additionally use
Minosoft's display-item NBT extension `minosoft:character_material=additive`,
without depth writes or shadows. Flipbooks are resampled at 20 Hz with
interpolation metadata. Item transforms target Minosoft's centering convention;
this is not a claim of vanilla-client pixel parity or arbitrary Blockbench support.

## Validation

```sh
# In content-forge
node --test tests/character-export.test.mjs
npm test
# In Minosoft, using Java 25
./gradlew :character-test-fabric:test :character-test-fabric:remapJar compileKotlin
./gradlew integrationTest --tests de.bixilon.minosoft.gui.rendering.entities.feature.item.ItemFeaturePredicateTest
# After preparing an isolated server once; no client window is opened
python3 modpacks/character-lab/server-smoke.py --store "$HOME/Library/Caches/Minosoft/character-lab"
```

Live acceptance separately checks 40 visible display parts, all five clips,
textures/materials, and no retained display parts after removal. Source and
headless tests alone do not establish rendered fidelity. The server smoke test
starts only on a free loopback port, verifies real spawn/clip/remove/respawn
commands, stops and saves in `finally`, and writes a hashed receipt under the
store's `evidence/` directory.
