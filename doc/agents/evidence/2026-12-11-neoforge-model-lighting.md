# NeoForge element lighting and chemical-shell audit

LOADOUT-7 remains partial. This checkpoint fixes authored face lighting through
an owned source normalizer and the shared item/world model pipeline. It does not
qualify arbitrary NeoForge execution or complete Mekanism compatibility.

## Source and architecture

The pinned Mekanism 10.5.20.41 chemical-tank base model contains 47 faces. Its
`port_led` element has two faces with `neoforge_data` block and sky light 15.
All five tiers inherit this geometry and select their own authored valve texture.
They have no tint index, transparent contents model, or chemical-tank contents
renderer. The earlier storage checkpoint incorrectly listed chemical contents
rendering and synthetic tier-shell colors as missing. These are not source
features; fluid-tank contents/tint remain a separate lane.

`NeoForgeElementLighting` translates bounded element/face ExtraFaceData into
native `ModelLighting` before model parsing. Face declarations replace the whole
inherited value, matching the pinned source contract. The owned document
normalizer shares existing contribution publication, deterministic ordering,
retirement and quiescent callbacks. Ordinary models do not force a session version.
The energy-cube custom geometry also converts its directly parsed elements.
No source-brand branches were added to the engine renderer.

Native faces independently preserve minimum block/sky channels and per-face AO
through flat and smooth vertex emission. Brighter incoming channels survive;
input vertex arrays are not mutated. Dark-cave group culling retains lit faces.
These minima do not add block light to the world simulation.

The supported edge is element/face block/sky light and AO for the pinned 1.20.4
source. Explicit color and item-layer ExtraFaceData are not supported. The
portable QIO dashboard's root item-layer declaration therefore remains open;
this checkpoint does not claim complete ExtraFaceData support.

## Original and consumer evidence

The isolated original NeoForge 20.4.253 helper invokes the original ExtraFaceData
codec for all 512 combinations of 16 block levels, 16 sky levels and two AO
values. Their original outputs pass native conversion checks. Unit tests exhaust
all 65,536 incoming/floor packed-light pairs and reject malformed values.

Pinned JAR item/world loaders retain 47 faces and exactly two full-light faces for
all five chemical tiers. Twenty world tier/orientation bakes and five item bakes
preserve the authored geometry and lighting. This is headless model evidence.

Native baseline generation 20 and candidate generation 21 use the same isolated
NeoForge authority, five empty source tanks, pose, nighttime 18000, framebuffer
1928x1118 and no shader pack. Saved frames differ at exactly 1,326 pixels inside
the five LED regions, all with positive summed RGB gain; zero pixels change
outside those regions. The native player pose matches exactly. This qualifies
the lighting change in this view, not visual parity for every model or camera.

All six compare-owned fixture cells are restored to air, probe inventory is empty,
advancements are revoked and spawn pose is restored. The original absolute time
87708 and daylight-cycle setting true are restored before guarded zero-player
shutdown. Probe clients and authority are retired, with no remaining debug endpoint.

## Validation and adoption

The regression passes 218 integration tests in 64 classes, with no skips or
failures; 3,361 root tests in 381 classes, with 804 optional skips; and 116 launcher
tests in 23 classes, with no skips or failures. Guardrails pass 4,736 sources and
four compliance matrices at the unchanged 361-entry baseline.

User client 8040/generation 16 runs the immutable `model-light-floor-20261211`
build, main JAR SHA-256
`1abcf972c21f7ddc7c3b37103950a4c92a534b40bcaeb33fc9ee3a171e25c2b9`.
Source authority 6148 is not restarted. All 16 occupied native slots, native pose
and eleven complete source account fields match before/after. Fabric island
client 27900 remains render-ready and is not mutated.

Raw evidence is under `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-model-light-`; the acceptance JSON hashes the source and evidence.
The original codec corpus is `neoforge-model-light-original-20261211`.

Security and further machine/tool/module behavior, fluid world tier tint,
item-layer ExtraFaceData, IE formation/wires and local simulation, arbitrary source
mod execution and combined Fabric/NeoForge authority remain incomplete. Neither
fixture output nor this consumer evidence is human approval.
