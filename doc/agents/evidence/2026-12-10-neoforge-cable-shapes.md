<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: contextual cable collision and targeting

The [cable geometry checkpoint](2026-12-10-neoforge-cables.md) left cables with
full-cell collision and selection. Their imported content host inherited the
full-block shortcut, so neither physics nor ray targeting consulted replicated
connection geometry. This increment adds an opt-in shared shape contract and
translates the exact pinned small-transmitter shapes into it.

## Shared boundary

`ContextualBlockShape` declares a fallback pair of native collision/outline
shapes and resolves a block-entity snapshot. `BlockEntityShapeProvider` exposes
one published pair. No source identity, direction ordinal or loader object enters
these interfaces. `BlockShapeResolver` centralizes precedence for movement,
world intersections, camera rays and displayed outline/collision meshes. Placement
validation, wall-overlay shape lookup and break-particle shape lookup also use
the resolver; their other legacy behavior remains unchanged.

Only an explicit non-null profile bypasses the ordinary static/full-block path.
Both block and per-state flag construction prevent contextual shapes from being
promoted back to FULL_COLLISION/FULL_OUTLINE. Static content retains its existing
semantics. The existing three-argument content-block constructor and three-argument
entity-factory registration remain available; a new registration overload carries
the fallback in the same owned factory entry. It participates in the existing
contribution publication rather than adding another global registry.

The content block captures the fallback when constructed, before state flags are
built. Missing entity data uses the declared source center rather than a guessed
full cube or empty shape. Source entity updates validate a complete candidate,
then publish connections and shapes together. Unchanged effective modes reuse
the previous shape, with no per-tick shape allocation. Changed reduced tile tags
continue to invalidate terrain; the outline renderer also observes those data
updates when a target stays on the same block and state.

## Exact source geometry

Pinned `BlockSmallTransmitter` declares a center from (5,5,5) to (11,11,11) in
sixteenths. NORMAL adds a 6-by-5-by-6 arm. PUSH uses three stepped segments with
cross widths 6/4/2; PULL uses 6/4/8. The adapter maps those segments into all six
cardinal directions using the source's effective NORMAL/PUSH/PULL/NONE modes.
The native pair uses the same source union for collision and ordinary selection.
Configurator-specific partial selection remains outside this increment.

## Automated checks

Three new unit cases cover every direction/mode, exact connector widths, ray
entry distances, empty-corner intersections, vertical collision contact and bad
mode arrays. The original-artifact cable integration fixture now exercises both
normal world-intersection and movement-collision consumers as well as ray shape
resolution, state flags and failed candidate retention for all four tiers.

The root suite passed 2,507 cases, with 804 skips and no failures/errors (3,311
total). The final configured integration suite passed all 32 cases without skips,
including the existing glass/slab collision and camera target tests alongside
machine/pack/model checks. An initial filtered invocation omitted the collision
suite's required block group; the final invocation includes its Glass/Slab
fixtures. The initial new movement assertion used the collision collector's
intersection helper; it was replaced with an actual falling movement/contact
check and explicitly frees the temporary collector allocation.

Structural checks cover 4,574 source files and the existing 361-debt baseline;
four matrices/40 rows/43 pins pass. No baseline or completeness claim was raised.

## Native walking and outline updates

On the isolated source authority, a Basic cable at (-3,100,0) used a temporary
supported two-cell-wide test strip. Only air cells were filled; a coordinate
ledger records the 19 newly created floor cells separately from existing floor.
The center walk from (-2.5,100,-1.5) stopped at Z=0.012499988, matching the center's
north boundary 5/16 minus the player's 0.3 half-width. It retained Y=100. A corner
walk at X=-2.01 passed completely through the cell to Z=1.725290363 while staying
at Y=100. The first longer corner run passed but fell off the short strip; its
receipt is exploratory, and the accepted repeat uses the extended supported floor.
No movement key remained held after either run.

The native outline tightly surrounded the isolated center. A temporary Smelter
behind it caused a source South acceptor update while the camera and targeted
block/state stayed fixed; the outline expanded with the arm. Removing the
Smelter restored the captured region exactly. An ImageIO probe counts changed
red outline pixels and checks that restoration has zero differing pixels. The
outline draws the native constituent AABBs; exact source edge-merging appearance
is not established by this geometry/contact check.

## Native placement, rejoin and restoration

The final build rejoined the same authority with the isolated cable and original
inventory intact. A temporary Basic cable was then granted into the previously
empty offhand. A native right-click while standing at the cell center was
rejected and the cell remained air. From X=-2.01, where the player body clears
the source center, an offhand right-click on the floor successfully placed the
cable in that same cell. Source block NBT confirmed the new cable with no links.
This qualifies creative placement with an explicitly granted item, not survival
acquisition or consumption. The actor remained grounded at Y=100.

Cleanup removed the offhand item, cable, temporary processor and all 19 newly
created floor cells. Twenty-one air predicates passed. Original inventory and
all three pre-existing machine NBT records were byte-exact against the original
receipt. Player position/heading, health/mode, noon, weather, presentation and
shader invariants matched. No movement key or transient menu remained active.
The final source client is joined/render-ready (parent 75834, JVM 75995); the
unchanged creative island is also ready (parent 27771, JVM 27900). No main-island
rebuild, restart or world mutation occurred.

External receipts use `neoforge-cable-shapes-` in the modpack inspection store.
The acceptance JSON records scope, tests, movement coordinates, placement,
outline oracle and restoration. The outline oracle found minY 500 isolated versus
481 connected, 142 changed red pixels, and zero restored-region differences.
Save/client-rejoin is checked; a full source-server restart was not performed
for this increment.

## Remaining scope

Configurator use, all-tier native locomotion, waterlogging/fluid interaction,
energy glow, source shader parity, native network simulation and second-mod
interoperability remain unqualified. The original server remains authoritative.
Overall Mekanism/NeoForge support remains partial.
