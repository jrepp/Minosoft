<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Native placement state prediction

LOADOUT-7, extending the [survival mining checkpoint](2026-12-10-neoforge-survival-mining.md).
Adapted block items previously predicted only their default state. The common
`ContentPlacementRules` boundary now lets an owned adapter return a published
native state before inventory/world prediction. `ContentBlockItem` consumes it
without loader or source-mod branches in the engine.

## Ownership and source rules

The bounded registry rejects duplicate identities, invokes callbacks outside its
lock, validates block identity and state membership, and preserves legacy default
placement without a rule. Handles remove their exact entry and quiesce in-flight
callbacks; closing an old handle cannot remove a replacement. Failed activation
rolls back through the existing registration scope.

`MekanismPlacement` registers the nine already adapted interactive blocks. Pinned
source revision `b66db9e2592b7f848b1379521926c3e17a965223` supplies
`AttributeStateFacing` PLAYER_LOCATION, `BlockStateHelper`, and
`IStateFluidLoggable` rules. Processors and Solar Generator use horizontal
player-facing placement. Energy cubes additionally use source-rounded pitch:
65 or higher faces up, -65 or lower faces down. Java rounding makes the
64.5/-64.5 boundary asymmetric. The destination's source water/lava sets cube
`fluid_logged`; flowing/falling vanilla fluids normalize to empty. Fluid-logged
rendering and physics remain separate unqualified behavior.

## Verification

Java 25 focused tests pass:

- `MekanismPlacementTest`: cardinal/wrapped yaw, pitch thresholds and nonfinite rejection.
- `MekanismPlacementIntegrationTest`: real pinned pack, all nine identities,
  horizontal/vertical states, source/flowing fluids, no prediction mutation,
  and teardown restoring default behavior.
- `ContentPlacementRulesIntegrationTest`: replacement-position semantics,
  legacy/null fallback, duplicates, foreign/unpublished state rejection,
  concurrent close waiting for an active callback, and stale-handle ownership.

Core/Generators activation and cleanup, common interaction and Fabric registry
synchronization regressions pass. Install and structural checks pass: 4,466
source files, 361 accepted-debt entries, three improved entries, 40 compliance
rows and 43 pinned artifacts. No baseline increase.

## Original-server survival checks

The existing Mekanism 10.5.20.41 / NeoForge 20.4.253 reference server stayed at
25568. Isolated actor `NeoForgeSurvival` began this checkpoint with its prior
single diamond pickaxe (Damage 1). Server commands explicitly granted one
smelter and one basic cube, positioned the actor, and selected survival after
login. These are fixture ingredients, not native acquisition/crafting evidence.

Native right-use placed the smelter east at (1,100,-2). Native placement put
the cube up at that same position and down at (1,102,-2), the latter against
an explicitly installed temporary stone support at (1,103,-2). Each client
state agreed with an exact original-server facing guard. Native pickaxe mining
and pickup recovered each item; final inventory contains one smelter, one cube
and the original pickaxe at Damage 4. Source owner and side-configuration
attachments survived. Native captures were inspected; no human approval or
matched upstream pixel parity is claimed.

Afterward (1,100,-2), (1,102,-2) and the owned support at (1,103,-2) are air;
original stone at (1,99,-2) remains. The probe client is stopped. The restored
Solar client is joined/render-ready at endpoint `client-7195-1-1ba200e3`, original
creative pose (0.5,100,-3.5), yaw 0, pitch 4, authoritative clear noon and no
presentation overrides. Its sixteen-item inventory matches the canonical
receipt byte for byte, including tablet energy and both fluid amounts. The
separate main Fabric island remains joined/render-ready and unchanged.

Out-of-source receipts are in the configured modpack store's `inspection/`,
prefix `neoforge-placement-`: acceptance JSON, EAST/UP/DOWN client/server
samples and PNGs, final world/player receipts, restored inventory and focused
build/test/guardrail logs. The acceptance JSON qualifies only survival placement
from granted fixtures. Broader machine placement, wet gameplay, acquisition,
charged harvest, item cores, remaining menus/models and combined-pack operation
remain open.
