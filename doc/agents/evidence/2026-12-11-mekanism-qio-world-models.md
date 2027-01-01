<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# QIO data-based world models and frequency colors

LOADOUT-7 remains partial. This checkpoint fixes a reproduced missing-model
failure: a connected QIO Redstone Adapter is completely invisible on the previous
native client. The corrected client renders its original geometry, selects its
lit/unlit torch from replicated emission, and colors its LEDs from the frequency.
The other four QIO blocks gain the same source frequency-color data host; their
native framebuffer coverage is not claimed by this checkpoint.

The pinned source remains Mekanism 10.5.20.41, commit
`b66db9e2592b7f848b1379521926c3e17a965223`, artifact SHA-256
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
Original models/textures stay in the external artifact. No new artwork is authored.

## Cause and contracts

The active Adapter blockstate references a `mekanism:data_based` model with
`no_data` and `emitting` children, but no own elements. Ignoring this loader leaves
an empty native model. Its offline model and item model are ordinary models;
loading those does not prove active world geometry exists.

The source component sends optional integer `color`; omission resets frequency
color, and source enum indexing wraps across eighteen entries. The Adapter also
sends boolean-byte `emitting`. Its active blockstate, emission, frequency color
and stored item count are distinct. Inverse mode can emit with no selected item.
The authority derives this state; the client does not simulate QIO storage or
redstone output.

`MekanismQIOModels` owns exact-version document normalization and tracks bounded
source declarations per asset manager. The fallback becomes an ordinary parent
model. During model preparation the adapter replaces a matching declaration with
two native whole-model alternatives, retaining the original blockstate rotation
and UV policy. Offline and plain replacement models retain their own geometry.
A plain replacement document clears stale declaration metadata. All five QIO
block registrations, factories, callbacks and session palettes have owned cleanup.

Common `SelectedBlockStateApply` and `SelectedBlockRender` copy one to sixteen
prepared alternatives. Source callbacks choose a whole model and particle texture;
the common renderer does not inspect source names, NBT or loader objects.
Display/GUI/direct rendering delegates to the default selected child. Conservative
face properties avoid invalid culling assumptions between alternatives. Explicit
entity material colors bypass biome tint caching while preserving other render
properties. Asset reads happen during preparation, never frame selection.

`MekanismQIOBlockEntity` validates an immutable visual snapshot before publication.
Malformed emitting/color tags cannot partially update it. The adapter consumes
the original bounded tile packet and requests a section update only when visual
state changes. Omitted source values reset to false/no frequency color.

`MekanismPrimaryColors` reads the original eighteen enum markers from the primary
atlas, with sixteen columns and the final two markers in row one. Any nonzero
alpha uses RGB, including opaque black; zero alpha retains the source initial
color. Encoded bytes and decoded dimensions are bounded. Missing/broken resources
use the initial enum defaults. This does not qualify same-session resource reload.

## Automated source and model checks

The opt-in original-server exporter captures 118 reduced tile packets for all
five QIO blocks: initial/reset states, eighteen colors, and both emission states
for the Adapter. These detached codec fixtures reflect source visual fields and
invoke the original packet codec. They do not establish frequency gameplay.
The separate native scenario below uses the original frequency APIs and tick
logic to establish actual server-derived transitions.

Five integration tests verify packet byte lengths/hashes, all five native data
hosts, eighteen RGB values, omitted-value resets, enum wrapping, detached palettes,
atomic rejection, owned retirement and exact-version document validation. All
original QIO blockstates bake. Every Adapter facing and active/emitting combination
matches independently baked source-child geometry, material identity, lighting,
colors and particles. Additional checks cover atlas row boundaries, alpha/black
semantics, invalid dimensions, copied model alternatives, checked indices and
biome-cache isolation. Tests use a minimal vanilla parent for the offline cube;
full consumer evidence uses the actual mounted vanilla and source assets.

Java 25 regression: 297 integration tests in 87 classes, no skips; 3,365 root
tests in 383 classes with 804 optional skips; 116 launcher tests in 23 classes,
no skips. No failures/errors. installDist and the original helper build pass.
Guardrails cover 4,802 source files, unchanged 361 accepted-debt entries, four
compliance matrices, 41 rows and 46 pinned artifacts. Baseline debt was not edited.

## Native comparison and source transitions

The isolated Core+Generators+Immersive Engineering authority is PID 17409 on
25570/25580. Previous native client 23862, generation 71, uses the accepted Robit
binary. An owned Adapter at `(2,-60,4)` connects to a new public source frequency
`CF_QIO_VISUAL`, owned by the fixture account. Its active red state is invisible.

New client 28500, generation 72, joins the same frozen authority, block and
frequency. Source block NBT and eleven account fields match exactly across the
client transition. The corrected model contributes 61,405 changed pixels within
the bounded geometry crop. This is independent of the zero missing-file audit.

The operator-only, opt-in reference command invokes original createFrequency,
setFrequencyColor and invertSignal APIs; source ticks derive active/emitting
state. The native scenario never injects client visual state. An adjacent original
redstone lamp is verified off, on, then off by source blockstate checks. The
Adapter torch changes 9,223 pixels when emission enables and 9,240 on disable.
Frequency RED(4), DARK_BLUE(1), and BRIGHT_PINK(17) change 5,442/5,441 LED pixels;
the torch crop remains identical on a color-only transition. Removing the owned
frequency through its original component API verifies `isRemoved`, then source
ticks return the Adapter to active=false and clear its colored LED appearance
(5,441 changed LED pixels).

The fixture uses operator placement and source frequency controls. Native QIO
placement, specialized menus, count/filter configuration, storage networks,
Dashboard item lookup, drive handling and player frequency permissions are not
qualified. No arbitrary NeoForge screen or tile implementation enters the engine.

## Restoration and active adoption

The frequency is removed before fixture disposal. The Adapter and lamp cells
return to air; both original grass blocks remain unchanged. Eleven source actor
fields, pose, selected slot and empty inventory match the original snapshot.
Stopped player NBT independently confirms pose/inventory. Resource profile bytes
and general-config SHA-256 remain exact. No time, weather or cycle override is
introduced. Both isolated clients and authority are retired; the debug endpoint
is absent.

Active client 31361, generation 37, replaces 84854, generation 36, without
restarting authority 22166. The adopted immutable distribution is
`build/install/minosoft-hot-reload/qio-models-20261211`; JAR SHA-256 is
`7a4680b651869d4758835806f6a22747bf26295db0c803ce8888e43d6accd9a1`.
Immediate post-join checks preserve all sixteen occupied inventory slots, eleven
source account fields and native player pose. All 2,822 recipes and forty generated
food recipes remain available. Missing asset-file count is zero, but 62 symbolic
material-binding warnings remain. Original Fabric client/authority 27900/27807
remain alive and unchanged.

Retained acceptance receipt:
`~/Library/Caches/Minosoft/modpacks/inspection/neoforge-qio-models-acceptance.json`.
It hashes source packet fixtures, framebuffer captures, state receipts, tests,
restoration evidence and reproduction scripts/source snapshots. It is automated
consumer evidence, not human approval or full Mekanism support.

Other machine menus, multiblocks/reactors, tool/module gameplay, equipped gear,
entity renderers, remaining symbolic materials, local simulation and combined
Fabric/NeoForge authority remain open in the broader deliverable.
