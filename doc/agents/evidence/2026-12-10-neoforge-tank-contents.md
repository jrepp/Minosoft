<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Fluid tank item contents checkpoint

LOADOUT-7, extending the [original tank shells](2026-12-10-neoforge-tank-models.md).
Liquid contents now render through a shared contained-cuboid item primitive.
The exact two-module Mekanism adaptation remains partial.

## Source normalization and lifecycle

`MekanismFluidTankConfigurations` owns each session's validated five capacities
from synchronized `Mekanism/tiers.toml`, `tier.fluid_tanks.<tier>Storage`. Parsing
bounds bytes/depth/string/number sizes, rejects duplicate keys and requires
positive signed-int capacities. Config ownership clears on pack close. The
strict accessor rejects unavailable state; the render accessor yields unavailable
until the synchronized value arrives, with no local capacity default.

The live candidate exposed an ordering error: model preparation runs before
server configuration completes, so reading capacity there failed startup.
Textures now prepare early and the contained layer samples capacity at draw
time. A regression fixture prepares and bakes before config, observes the
shell alone, accepts config and then observes the filled geometry through the
same renderer. The rejected candidate is preserved in the original compile/
launch logs; it is not accepted live evidence.

`MekanismFluidTankContents` reads the exact NeoForge attachment
`neoforge:attachments / mekanism:fluid_tanks`, with a single `Tank:0` record and
`stored:{FluidName,Amount}`. It bounds identity/record counts, rejects malformed
integral fields and preserves positive mB volume. Zero/empty fluid means no
contents. Upstream permits unchecked saved over-capacity amounts, whose visual
stage clamps; the adapter preserves that rendering behavior.

The liquid volume retains upstream X/Z bounds 0.135–0.865 and bottom 0.12375.
The top is `0.124 + 0.75225 * stage/1400`, where
`stage=min(1399,int((amount/capacity as float)*1399))`. The bottom face is omitted.
`MekanismFluidTankLiquids` supplies pinned material mappings for water, lava and
17 Mekanism liquids, including flowing aliases. Chemical constants and default
liquid texture come from the pinned source; heavy water uses the original water
texture with its authored tint. Vanilla item-water tint is verified against
the cached NeoForge 20.4.253 source. All texture pixels remain in the original
upstream/selected base packs.

`ContainedCuboidItemRender` consumes validated bounds, texture, RGB tint and a
source-provided stack sampler. It contains no loader IDs, tier names or NBT keys.
GUI projection combines the contained volume with its shell in one projection;
the 3D stream emits the same five contained faces before the shell. Existing
explicit resource-pack replacements retain priority. The source contribution
remains classified as fallback because gaseous contents/custom color atlases
are incomplete. Unsupported or malformed attachments retain that partial shell.

## Tests and live acceptance

Java 25 unit checks cover exact half/full/overfilled height stages, malformed
indices/amounts/identities, empty contents, all required capacity fields, custom
capacity 7001, int limits, duplicate/missing/oversized TOML and wrong scalar types.
The exact original-JAR fixture covers all five tiers with water, lava and
sulfuric acid. Each filled model emits 27 faces versus 22 for its empty shell,
with the expected tint/height and no bottom contents face. The GUI also emits
27 quads. Late config, duplicate config and cleanup are tested; steam retains
22 shell faces. Item predicate/fallback, two-module and core-only activation/
rollback and Solar tracker regressions pass.

The normal managed client joined the isolated 25568 two-module server with
29,360 mapped states and ten synchronized config files. Two temporary tank
fixtures were conditionally placed into air at (-2,100,-1) and (2,100,-1):
basic/water 16,000 mB and advanced/lava 64,000 mB. Their upstream block NBT
confirmed the stored fluid. `/loot give ... mine ... minecraft:diamond_pickaxe`
then executed the original tank loot tables, including `mekanism:copy_containers`,
to produce canonical attached items. Both owned blocks were removed, with a
conditional upstream read confirming restored air. This is an original-server
loot serialization fixture; it is not native obtain/place/break/drop acceptance.

The actual native Solar screen shows the five empty shells plus half-water and
full-lava items in hotbar 7–8. Saved server inventory has exactly 16,000 mB water
and 64,000 mB lava attachments, retaining the existing ingot, 107,631.4900 J
tablet and empty shells. Save/stop/rejoin preserved both fluid volumes. Rejoined
endpoint `client-65727-1-14429036` again rendered both filled icons.
Direct PNG tests compare their colored contents against matching empty tiers
before/after rejoin and reject the earlier empty-inventory capture. Existing
machine-screen and stationary-terrain pixel checks still pass.

The initial first-person capture showed a cropped tank shell. The subsequent
[held-item checkpoint](2026-12-10-neoforge-hand-transform.md) fixes the shared
transform/projection and verifies visible water/lava, including the offhand.
It supersedes that presentation finding without claiming full visual parity
or human approval.

Local out-of-source `inspection/` receipts use `neoforge-tank-contents-*`:
unit/integration/install/final-check logs, canonical `loot-receipt.json`,
`screen.png`, `rejoined-screen.png`, stable hand capture, server inventories and
player samples. Structural guardrails pass with 361 accepted-debt entries,
40 compliance rows and 43 pinned artifacts. The main Fabric game remains
separate; its world and inventory were not changed.

The isolated client remains joined/render-ready at (0.5,100,-3.5), yaw 0,
pitch 4, with the Solar screen intentionally open to show the filled items.
Clear frozen noon is unchanged and no client time/weather override is active.
The main Fabric client also remains joined/render-ready.

## Remaining work

Steam is gaseous in the pinned tag/density rules and needs volume-dependent
opacity. The current RGB item mesh cannot express that alpha multiplier, so
steam contents remain unavailable rather than being drawn as opaque liquid.
Custom tier color-atlas overrides, other special item models, tank menus/fluid automation and broader gameplay/energy interoperability
remain open. The source material map covers 19 liquid identities; the live
framebuffer pass establishes water/lava, not every material's rendered parity.
