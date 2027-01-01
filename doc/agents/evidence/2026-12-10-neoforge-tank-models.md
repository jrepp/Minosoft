<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism tank item model checkpoint

LOADOUT-7, following the [Solar screen](2026-12-10-neoforge-solar-screen.md).
The subsequent [liquid contents checkpoint](2026-12-10-neoforge-tank-contents.md)
adds synchronized capacities and liquid layers; this report retains the original
shell-only acceptance scope.
The current exact two-module pack remains partial. This change supplies the
five fluid tank item shells; it does not implement their fluid contents,
menus, custom color-atlas overrides or the energy cube custom renderer.

## Shared model preparation and source edge

The original item JSON uses `builtin/entity` and only supplies display
transforms. `RenderFluidTankItem` renders the block's default-state shell after
any contained fluid. The source shell itself is ordinary cuboid JSON:
`block/fluid_tank` inherits `block/fluid_tank_base`, with six elements and 22
faces. The source `BaseTier` and item color handler apply tier tint at index 1.

`ItemModelContributions` now admits source-owned model preparation by exact
item identity, with bounded/duplicate-checked registration and identity-based
cleanup. The callback runs outside the registry lock, on normal registry-model
loading before texture upload. `ItemModelPrototype.decorated` applies a prepared
renderer transformation only when ordinary geometry bakes after upload.
`TintedItemRender` supplies copied fixed authored colors to both GUI and 3D
routes. Engine model loading contains no Mekanism or NeoForge dispatch.

`MekanismFluidTankModels` registers the five exact item IDs within the existing
NeoForge activation scope. It loads the original shell through the common block
model loader, retains the original item's display transforms and supplies the
pinned default tier colors. Explicit resource-pack element models and ordinary
non-builtin replacements retain priority. Contributions declare incomplete
fidelity, so the existing special-item audit classifies them as fallback, not
precise. Pack inventory notes expose the same limitations. Models and textures
remain in the pinned upstream JAR; no third-party asset bytes were copied into
source or regenerated.

## Checks and live evidence

The fixture reads the actual core JAR selected by exact two-module preflight.
For all five tiers it bakes and records 22 original faces, checks independently
specified shaded tier colors and original GUI transforms, and confirms 3D
rendering. It also checks duplicate ownership, rollback/repeated activation,
non-builtin replacement priority and cleanup. The item fallback suite and
two-module activation/rollback pass. Existing item-predicate and item-display
feature regressions pass. Structural guardrails pass with 361 accepted-debt
entries, 40 compliance rows and 43 pinned artifacts.

After stopping the owned previous client before installing, the normal managed
Solar trajectory rejoined the isolated two-module server. Endpoint
`client-35776-1-1dc3812a` loaded all 29,360 states with no handshake failure.
The special-item audit reports precise 0, fallback 5, unresolved 14, compared
with 19 unresolved before this change. All five distinct tier icons appear in
the actual hotbar framebuffer. Native selection also renders the basic tank in
hand; this is an observed rendered shell, not upstream matched-pixel parity.
The actor received exactly one empty tank of each tier into hotbar 2–6, retaining
its ingot and 107,631.4900 J tablet in hotbar 0–1. These are named acceptance
fixtures in the isolated world, not the main game inventory.

Local receipts under the out-of-source modpack `inspection/` include
`neoforge-tank-model-{compile,checks,install,guardrails}.log`,
`neoforge-tank-item-regressions.log`, `neoforge-tank-model-inventory.txt`,
`neoforge-tank-model-hotbar.png`, `neoforge-tank-model-hand-stable.png` and
`neoforge-tank-model-mods.json`. No screenshot constitutes human approval.

## Terrain finding and remaining scope

The subsequent [stationary wakeup fix](2026-12-10-neoforge-terrain-wakeup.md)
traces and resolves the deferred-work scheduling stall described below. The
following observations remain the original failure evidence.

During the live pass, the machines' chunk columns initially rendered and later
stopped drawing. The client loaded-block sample and upstream block NBT still
contain the fixture, with unchanged pose and clear noon. Switching back to the
ingot preserves the missing columns, so tank selection alone does not explain
the observation. `render.substrate` records two `upload_pending` near-coverage
cells at (-1,0) and (0,0), with no queued/outstanding builds or pending uploads.
This is an unresolved terrain publication/lifecycle finding, not evidence of
missing registry mappings or a completed terrain fix. Saved control framebuffer,
loaded-block sample and substrate snapshots use the same receipt prefix.
The normal F3+A cache invalidation was exercised as a recovery probe; its capture
is separate from acceptance and did not recover stable terrain: the later
snapshot had ten upload-pending cells with idle queues. Transient debug overlays
were cleared afterward. The final player sample records the current pose; no
client time/weather override is active. The main Fabric game remained ready.

Next work remains dynamic contained-fluid rendering using synchronized tier
capacity and source attachments, resource-defined tier colors, the remaining
14 special item models and the broader gameplay gaps listed in the Solar report.
The terrain lifecycle finding must also be resolved before broad visual
completeness can be claimed.
