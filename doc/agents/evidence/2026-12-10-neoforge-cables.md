<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: Universal Cable connection geometry

Universal Cable recipe/resources were imported but its custom OBJ model and
replicated connection updates were not adapted. Four tiers now register shared
item models, block models and data hosts. The source edge parses the pinned
`transmitter_small.obj.mek` and maps its 24 named groups into ordinary native quad
geometry and six-side variant selection. No source loader objects or cable names
enter the native renderer.

## Normalized geometry and ownership

`QuadBlockStateApply` accepts bounded positions, independent per-corner UVs,
cardinal lighting direction and texture identity. It prepares textures before
baking ordinary `BakedFace`/`BakedModel` values. These flow through existing
terrain/item lighting, material, culling and GUI paths. Source group names and
OBJ directives end in the source parser. The native renderer supports no OBJ
syntax and imports no loader classes.

The parser bounds bytes (65,536), lines, line length, vertices, UVs, normals and
faces before expansion. It accepts only the exact subset used by the original
small transmitter. Materials and library identity are fixed to that source;
unknown commands/materials, non-finite coordinates, invalid indices and missing
groups reject. Original per-corner UVs are retained, including the non-rectangular
UV arrangements on push/pull connectors. OBJ counterclockwise winding converts
to native clockwise fronts. Signed zero in original axis normals compares
numerically rather than through vector identity/equality.

The model retains all original faces: each side has one NONE cap, four NORMAL
arm quads, twenty PUSH and twenty PULL quads (270 total across 24 groups).
Unconnected caps use center textures unless the source straight-through icon
policy selects a side texture and optional 270-degree rotation about the negative
normal. Item models use six original NONE caps. Explicit element replacements
retain priority. Registration, texture preparation and retirement use existing
contribution ownership; no per-frame parsing or new GPU resource owner is added.

## Replicated connection contract

The source's `connections` and `acceptors` six-bit masks identify actual
neighbors. `connection` holds six configured NORMAL/PUSH/PULL/NONE ordinals in
DOWN/UP/NORTH/SOUTH/WEST/EAST order. Transmitter links force NORMAL; disconnected
sides select NONE; actual acceptors use configured policy. Partial arrays retain
unmentioned values and source enum modulo semantics are preserved.

`MekanismCableBlockEntity` publishes one immutable connection snapshot after
complete validation. Initial chunk data and the existing bounded
`mekanism:update_tile` envelope both reach it. The envelope now dispatches to the
explicitly adapted Cube or Cable host; changed cable geometry invalidates its
section, while unchanged data avoids a redundant rebuild. Network energy and
transfer remain owned by the original server. No remote quantity is moved by the
new local atomic storage API.

## Verification boundaries

CPU tests cover mask/raw precedence, partial updates, failed-candidate retention,
input/output array isolation and straight-through icon variants. A configured
original-artifact integration fixture parses all four tiers, prepares their
native item/world models, checks isolated/normal/push/pull face counts and
consumes the real reduced-update envelope. Repeated registration conflicts roll
back and cleanup withdraws the factories. Intermediate compilation failures used
the wrong unit-test framework and integration visibility; both were corrected.
The first original-model parse exposed signed-zero vector equality, also fixed.

A startup attempt then caught the common inventory's eight-note limit: adding a
ninth note rejected activation. Cable limitations were consolidated into an
existing bounded note instead of weakening that shared validation.

## Native rendering and source power

The unchanged original Core/Generators authority on port 25568, seed 728104,
received a temporary fixture only after all four positions were checked as air:
Basic Cube (-5,100,0), Basic Cable (-4,100,0), missing cable (-3,100,0), and Smelter
(-2,100,0). The cube was explicitly seeded with 10,000 J as fixture input. With
the gap open the Smelter retained zero energy; closing it moved all 10,000 J into
the Smelter and emptied the cube. Authoritative cable masks identified each
neighbor: the left cable had west acceptor/east transmitter; the right cable had
west transmitter/east acceptor. Both client data hosts were identified through
the generic block-entity inspector. The masks were not guessed from adjacency.

Native clicks inserted one explicitly granted raw iron into the powered Smelter.
The menu reported 9,750 J at progress 5/200 with 50 J/tick cost. It completed with
one iron ingot and zero energy, and a native click collected the result. The
fixture used no redstone/tablet fuel or fabricated machine output. This is an
original-server transfer and recipe, not native cable simulation or second-mod
interop.

All four original tier item icons rendered in a native inventory. A Java ImageIO
probe verified distinct populated images. At matched player pose
(.5,100,-3.5), yaw 40/pitch 14, removing the right cable changed 3,931 pixels in
the retained left cable's region. Reconnecting restored that region byte-exactly
(zero changed pixels). The disconnected cap and connected arms were also
visually inspected. This establishes live reduced-tag section rebuilding as well
as initial model loading.

The earliest exploratory connected screenshot was invalid because a floating
creative actor fell from an unsupported camera position. It remains an
intermediate diagnostic artifact. The accepted connected/disconnected/reconnected
captures use the same supported platform pose and matching player receipts; no
renderer change was made in response to that camera fixture error.

The root suite passed 2,504 cases, with 804 skips and no failures/errors (3,308
total). All 16 configured packet/pack/model integration cases passed without
skips. Structural checks cover 4,570 source files, 361 existing debts and all
four matrices/40 rows/43 pins. No baseline or compliance status was advanced.

## Save/rejoin and restoration

After save/flush and normal client restart, all four fixture block NBT records
and the original-plus-test inventory were byte-exact against the pre-rejoin
receipt. The connected world geometry loaded from initial chunk tags and was
captured and inspected again. This is client-rejoin acceptance, not a complete
server restart or new native simulation.

Cleanup removed the four tier items and collected test ingot from their five
previously empty slots, returned all four fixture block positions to air, and
restored the original player pose, health and mode. Original inventory and the
three original machine NBT records were byte-exact against the original receipt.
Noon, weather, presentation and shader invariants also matched. The updated
source client remains joined/render-ready (parent 16139, JVM 16343); the separate
creative island remains joined/render-ready (parent 27771, JVM 27900), without a
rebuild, restart or world mutation.

External receipts use prefix `neoforge-cable-` in the modpack inspection store.
`neoforge-cable-acceptance.json` records the exact scope and assertions, including
unverified native network simulation and second-mod interoperability. The final
suite log is `neoforge-cable-suite-immutable-final.log`; earlier failures and
exploratory captures remain clearly distinct from the accepted results.

Energy glow/network animation, opaque-transmitter settings, exact source shader
parity, native network simulation, source-shaped collision/selection, cable
configuration controls and actual second-mod interoperability remain unqualified.
Overall NeoForge/Mekanism availability remains partial.
