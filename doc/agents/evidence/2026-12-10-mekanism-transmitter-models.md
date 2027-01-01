<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: transmitter model frontend and replicated presentation

## Missing format and shared representation

The original Core artifact has three `mekanism:transmitter` roots. Their derived
models describe 22 items: four tiers each of universal cable, mechanical pipe,
pressurized tube, logistical transporter and thermodynamic conductor, plus
restrictive and diversion transporters. The earlier source-owned cable path
covered only four cables. Uninterpreted inherited transmitter roots accounted for
blank creative catalog slots in the preceding fluid-sprite capture.

`MekanismTransmitterModels` now translates the roots into the existing native
`minosoft:parts` and explicit quads before inheritance and baking. It uses the
same bounded `NeoForgeObjGeometry` parser as other OBJ frontends, with a validated
part callback. Original small/large models each contain the 24 direction/type
parts (six sides times NORMAL/PUSH/PULL/NONE). Six alternatives per side also
cover straight-run texture selection and its 270-degree rotation about the
negative side normal. Model and material dependencies use the complete native
asset stack. Unknown source fields, geometry paths, material syntax and missing
part sets reject. No original mod Java executes in this production path.

The four tiered logistical transporters add six glass groups, each with an empty
alternative and the six connection/icon alternatives. Defaults omit glass for
items, matching the original model's item fallback. Restrictive and diversion
models inherit the nonglass root. Diversion state suppresses straight-run icons.
Original default `opaqueTransmitters=false` is the supported presentation policy;
source client-option switching and contents-in-transit rendering remain open.

Native `ModelQuad` now retains an indexed tint and RGB material color, with strict
bounded JSON channels/index. `BakedFace` modulates material color through both
ordinary and smooth-light paths, retaining its previous fast path for white.
Native split/mirror operations preserve these fields. This is required because
the original transmitter MTL declares a 0.8 diffuse multiplier. Shared
`ModelTintState` supplies detached replicated material colors to the native
variant renderer. Engine geometry does not branch on Mekanism or NeoForge IDs.

## State, updates, shapes and ownership

`MekanismTransmitterStates` registers 18 owned remote data hosts beside the four
existing cable hosts. Both implement common part selection. Candidate NBT is
validated before an atomic snapshot replacement: connection masks, source
connection modes and optional source EnumColor index. All 18 pinned colors are
retained, including dye-completeness entries; positive color indices wrap as in
the source and missing/negative color omits the glass. Material arrays and
selection arrays are detached. Invalid candidate color/connection data preserves
accepted state. This state represents remote visuals, not local resource routing.

Small hosts reuse the source small-transmitter shapes. Large hosts use the exact
4..12/16 center and source NORMAL/PUSH/PULL segment boxes, sharing the bounded
orientation/assembly routine. Replicated connections update collision and outline
shapes. The existing source `mekanism:update_tile` envelope dispatches to these
hosts and requests a section update when part selection or color changes.
The existing `block-models` and `block-entity-factories` publication families own
all registrations and retire them together; no publication family was added.

## Automated and rendered evidence

Pinned-artifact integration covers all 22 inherited item models with actual PNG
decoding, static-buffer disposal and native item/world baking: 132 default item
faces, 2,012 world selections and 864 colored glass faces. Every connection mask,
each side/mode and all 18 glass colors are exercised. Tests dispatch the original
tile envelope through `ClientPayloadChannels`, check source-color reset and bad
NBT rollback, and confirm factory cleanup. Each cable alternative's positions,
UVs and resolved texture is compared with the independent existing cable parser
for all four tiers, six directions and six visual modes. Material brightness
checks require the source diffuse multiplier. Unit/schema checks cover round-trip
material/tint preservation and malformed channels and indices.

Java 25 root suite: 3,343 cases, 2,539 passing, 804 configured skips, zero failures
or errors. Launcher: 116 passing. Broadened integration: 92 passing across 43
classes, no skips/failures. Guardrails: 4,668 sources, 13 rules, unchanged 361
accepted debts; four compliance matrices cover 41 rows and 46 mod pins. Logs use
external inspection prefix `neoforge-transmitters-`.

The isolated original authority used ports 25572/25582 and fresh flat world
`mekanism-transmitters-reference`, outside the earlier source authority and Fabric
island. Immutable installed dependency artifacts were hard-linked; mutable
configuration was copied independently. The new RCON secret stayed in its local
restricted configuration. An isolated candidate distribution
`build/install/minosoft-hot-reload/transmitters-20261210` joined under account
`TransmitterProbe`, trajectory `mekanism-transmitters-20261210`, with the ordinary
new framework-enabled Core/Generators prepared view. Native built-in rendering
and the existing generated consumer content stack were used.

The inspected native captures show all 22 inventory items and connected source
transmitter rows in the world (`neoforge-transmitters-inventory.png` and
`neoforge-transmitters-world.png`). A matched-pose source block update changed
one transporter from red to white; the corresponding captures change 15,042 of
39,324 pixels in the glass-panel/frame region (783,696; 226x174). Red-minus-green
increases 17.005544 in the red capture over the complete region. The capture
metadata agrees on camera/environment; this proves visible live material updates,
not original-client pixel parity or a performance claim. The pixel reader source
and numeric receipt are retained with the external evidence.

All 22 fixture positions were compare-owned restored and verified air. The probe
inventory was cleared, the probe disconnected, and the isolated authority stopped
with no players. The older native Mekanism user client was stopped at the initial observation.
The original authority on 25568 remained running as PID 6148 and was left intact.
A default-port status observation did not describe that dedicated port; the
port/authority check rejected a duplicate startup before launching any process.
The verified candidate then joined that existing authority as `NeoForgeSolar`,
trajectory `mekanism-solar-20261210`, generation 2, client PID 57951. It remains
playing/render-ready with the same position, yaw/pitch, health and game mode as
the preceding checkpoint and identical inventory contents. GUI/input coordinates
and container revision naturally changed across reconnect. No pose, block or
inventory mutation was issued to the user session. Its inspected adoption capture
is `neoforge-transmitters-user-adopted.png`. Its live classpath now uses the isolated
candidate distribution above; preserve that directory while this client lives.
The old default distribution was not overwritten.
The primary Fabric/Naturalist island client 27900 was observed only and remains
joined/render-ready. Exact candidate hashes,
input pins, test counts, capture hashes and cleanup observations are in external
`neoforge-transmitters-acceptance.json`.

This advances presentation of the requested actual mod; arbitrary NeoForge Java
execution, complete machinery/menus, native cross-mod energy transfer, IE
activation and full formed-multiblock behavior remain unqualified or incomplete.
Other missing catalog slots remain, including custom tool/Robit formats and
intentional empty internal block items. The broader LOADOUT-7 goal remains open.
