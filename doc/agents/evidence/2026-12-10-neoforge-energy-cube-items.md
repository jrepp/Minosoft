<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Energy cube item geometry checkpoint

LOADOUT-7. Five previously unresolved energy cube item models now render their
original frame, ports and LEDs. This is a partial source-format adaptation;
charged cores are not established by this checkpoint. The subsequent
[world checkpoint](2026-12-10-neoforge-energy-cube-world.md) establishes
frame/port/LED world rendering and live side updates.

## Architecture and source fidelity

`MekanismEnergyCubeModels` owns five contributions through the same native
`ItemModelContributions` boundary as the fluid tanks. The NeoForge adapter
loads the original tier block textures and bounded custom base JSON from the
selected asset stack. It decodes `frame`, six `*LEDs` groups and six `*Port`
groups into normal `ModelElement` geometry. The bridge bounds the raw base at
512 KiB and each required nonempty group at 128 elements. It reuses native
texture preparation/baking and the authored item displays. Explicit item
resource-pack models retain priority. No upstream geometry or texture is
redrawn, and the engine does not import Mekanism classes.

`VariantPartsItemRender` is a shared source-neutral primitive: fixed geometry,
up to 64 independently selected groups with at most 16 alternatives per group,
and one stack-supplied selector. It snapshots the supplied group lists,
validates every selection before emitting any geometry, and projects the
whole assembly through one GUI projection. It has no loader, side, attachment,
energy or tier identifiers.

`MekanismEnergyCubeSides` remains at the source edge. It reads the exact
`neoforge:attachments / mekanism:side_config / config0` six-int array in
RelativeSide order (front, left, right, back, top, bottom). The source
DataType modular ordinal behavior is retained, including negative ordinals.
NONE omits ports; output-capable types select lit variants; other nonzero
types select unlit ports. Absent config defaults to front output and five
inputs, or six outputs for creative. Malformed attachments are rejected by
the decoder and render as inactive variants. Active LED UVs shift left by
0.125 as in `EnergyCubeBakedModel`; geometry and textures come from the
pinned Mekanism 10.5.20.41 JAR. Prepared variants bake after texture preparation.

## Checks and runtime evidence

Java 25 checks pass for side defaults, every output class, modular/negative
ordinals, malformed types/lengths, repeated ownership and duplicate registration.
The exact original-JAR integration fixture verifies all five tiers: 96 frame
faces plus 60 LED faces plus 66 port faces = 222, or 156 without ports. Both
GUI and 3D paths retain the complete assembly. It checks the physical LED UV
shift across 240 vertices, invalid selectors emitting zero geometry and
repeated teardown. Fluid tank and core-only/two-module activation/rollback
regressions pass.

Normal client endpoint `client-93515-1-91106693` joined the isolated two-module
25568 reference server and rendered the seven fixture items through the native
Solar inventory screen: five tiers, plus basic/all-NONE and basic/all-OUTPUT.
The original server accepted the exact side-config attachments and inventory
receipts retain them. Native slot actions temporarily moved the basic cube
into the hand. The final valid hand still shows original textured frame/ports;
no in-world placement or custom block rendering claim follows from that still.
A too-early hand capture still contained the GUI and is excluded. Another
capture moved the camera with a cursor command outside the GUI; it is excluded
and the recorded pose was restored through the isolated server before recheck.

After save and client stop/rejoin, endpoint `client-96578-1-961fb396` renders the
same cube in hand and all seven icons. The restored inventory receipt matches
the original 16-item grant receipt byte for byte: original nine items plus seven
owned cube fixtures, with the ingot restored to hotbar 0 and basic cube to slot 9.
Water/lava volumes and tablet energy remain unchanged. Direct PNG checks compare
all seven icons against prior empty slots, require green LED pixels, and require
port/LED differences between default, NONE and OUTPUT variants before/after
rejoin. Existing processor, Solar, filled-tank and terrain capture gates pass.
This does not claim upstream matched-pixel parity, motion fidelity or human
approval.

The live audit changes from 14 unresolved special item models to nine unresolved
and ten fallback contributions (five tanks and five cubes). Partial accounting
is intentional: the charged rotating/bobbing energy core, alpha and emissive
parity, custom world model data, broader menus and cross-mod energy behavior
remain open. The generic parts primitive is ready to carry further source
variants without putting loader details in rendering code.

Receipts are out of source under the configured store's `inspection/` with
prefix `neoforge-energy-cube-`: unit/integration/install/launch/rejoin logs,
server inventory and save receipts, screen/hand PNGs and pixel/guardrail logs.
At handoff the Solar screen is open to show all seven cube fixtures; player
pose is (0.5,100,-3.5), yaw 0, pitch 4, clear authoritative noon, built-in
shaders, no reference overrides. The main Fabric island remains separately
joined/render-ready and unchanged.

The subsequent [opaque gear checkpoint](2026-12-10-neoforge-opaque-gear.md)
reduces the same special-item audit to five unresolved identities and fourteen
partial contributions. It records a newer restored endpoint; this document's
counts and endpoint describe its earlier cube-item checkpoint.

## Later item-core qualification

The [charged item core checkpoint](2026-12-10-neoforge-item-energy-cores.md)
qualifies all five tiers in native inventory and first-person held views. This
advances the earlier item-core gap; broader model/material parity remains partial.
