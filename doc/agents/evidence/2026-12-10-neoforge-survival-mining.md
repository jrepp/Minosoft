<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Native survival machine placement and harvesting

LOADOUT-7, extending [processor interaction](2026-12-10-neoforge-machine-interaction.md).
A real survival Minosoft client now places, opens, mines and collects an original
Mekanism Energized Smelter. A full bare-hand break supplies the no-drop control.
The initial machine/tool are explicit reference fixtures, not survival acquisition.

## Normalized mining properties

Adapted blocks previously all reported hardness 3 and exposed no explicit drop
requirement. `ContentMiningProperties` now carries finite bounded hardness
(including canonical -1 unbreakable and zero instant-break values) and whether
correct tools are required for drops. Only block definitions may declare it.
`ContentBlock` consumes these common properties. No source format/name branches
enter mining input, tools or the engine.

`ToolDropRequirement` is an optional extension of the existing `ToolRequirement`
ABI. Its common helper preserves hand-breakable native behavior when explicit
metadata is absent. PixLyzer supplies its existing requires-tool value through
this same extension, removing the PixLyzer-specific branch from `SurvivalDigger`.
Adapted tool suitability and mining speed use ordinary synchronized block/tool
and tier tags; explicit profiles do not fall through to a guessed tool policy.
Legacy content without a mining profile retains its prior hardness/permissive
behavior. Existing full and Kotlin default-argument `ContentDefinition`
constructors remain linkable, checked by reflection against their old signatures.

At the NeoForge edge, `MekanismBlockMining` supplies only the nine already adapted
interactive blocks. The three processors and Solar Generator use hardness 3.5;
the five energy cubes use 2. All require correct tools for drops. Grounding is
pinned source revision `b66db9e2592b7f848b1379521926c3e17a965223`:
`BlockTile`, `BlockEnergyCube`, their registration constructors and original
mineable/needs-tool tags. Exact-JAR tests verify all nine are pickaxe-mineable
without an additional vanilla tool-tier requirement. Unknown blocks, including
fluid tanks, receive no newly qualified mining profile. No registry catalog or
network palette identity changes.

Unit tests reject nonfinite, invalid negative and excessive hardness and item-only
mining metadata, and prove constructor compatibility. Shared integration tests
exercise synchronized pickaxe/axe speed, changing tier tags, insufficient-tier
rejection, native chest/stone requirements and legacy defaults. Existing pickaxe,
content interaction, Fabric registry synchronization, solar and cube-menu
regressions pass on Java 25.

## Original-server survival evidence

The existing original two-module server at 25568 stayed running. A separate
trajectory `mekanism-survival-20261210`, actor `NeoForgeSurvival`, started with an
empty inventory. The original `NeoForgeSolar` account and its sixteen items were
preserved. Exact source artifact/catalog identities remain those of the
[Generators checkpoint](2026-12-10-neoforge-generators.md).

The target (1,100,-2) was verified air over stone at (1,99,-2). Original-server
commands granted exactly one Energized Smelter and one unenchanted diamond
pickaxe, positioned the fixture actor at (0.5,100,-3.5), and selected survival.
All subsequent placement, opening, mining and pickup used native input:

- Right use placed the smelter, consuming its stack. Both server and client
  reported the original north-facing inactive state. The server assigned the
  actor as owner, and its native 20,000 J machine menu opened successfully.
- Selecting the diamond pickaxe and holding left use broke the machine. The
  server reported air, one dropped smelter and tool Damage 1. Native walking
  collected that one item into hotbar 0; no nearby item entity remained.
  The dropped/collected source attachments retained the same owner UUID and
  side configuration. No command destroyed the machine or created its drop.
- The collected machine was placed again. Mining it bare-handed left the
  block present in both client and server after six seconds. It ultimately
  broke with zero machine drops and unchanged pickaxe Damage 1, as required
  by upstream tool gating. Support stone remained intact.

Observed wall intervals were about 1.34 seconds with the diamond tool and
18.73 seconds by hand, including CLI/input/polling overhead. These are liveness
and qualitative speed controls, not precise tick measurements. The normalized
unenchanted grounded calculation predicts 14 and 350 ticks respectively.
The six-second client sample also rules out the prior fast hand-mining ghost
prediction for this fixture.

The probe ends with only its original diamond pickaxe, Damage 1: the single
machine was intentionally lost during the no-tool negative control. The target
is air over the original stone. `inspection/neoforge-survival-acceptance.json`
checks receipt consistency, owner preservation, counts and final block state;
`neoforge-survival-*` retains source receipts, player/world samples, native PNGs,
timing records, build/test/guardrail and launch logs. Placement/menu/pickup
captures were inspected. These are consumer fixture observations, not human
approval or an entire survival playthrough.

The probe client is stopped and its fixture actor remains saved separately.
The normal `mekanism-solar-20261210` client, endpoint
`client-88654-1-342e3d47`, is restored with its creative pose,
unchanged inventory and no presentation overrides. The main Fabric island is
preserved. Structural debt remains 361 entries, with three improved entries,
40 compliance rows and 43 pinned artifacts.

## Still open

The subsequent [placement checkpoint](2026-12-10-neoforge-placement.md) verifies
source-facing prediction and native east-smelter/up-down-cube placement, and
records the newer probe inventory and restored endpoint. Survival acquisition,
stateful energy/inventory recovery on harvest, automation and placement/mining/
drop checks for further machines remain separate gates. These constant
properties do not qualify all Mekanism blocks or simulate server loot locally.
Other menus/models, combined Fabric/NeoForge pack provisioning and cross-mod
energy interoperability remain unfinished parts of the larger goal.
