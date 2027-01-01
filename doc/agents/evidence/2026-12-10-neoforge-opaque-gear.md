<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Opaque Mekanism gear model checkpoint

LOADOUT-7. Four previously unresolved Java-model items now render through native
item geometry. This extends [cube item adaptation](2026-12-10-neoforge-energy-cube-items.md)
and reduces the live special-item audit from nine unresolved models to five.
Mekanism remains partial; this is model loading evidence, not gear gameplay.

## Source boundary

`MekanismGearParts` retains exact opaque `ModelPartData` boxes from pinned
Mekanism revision `b66db9e2592b7f848b1379521926c3e17a965223`. Its header preserves
the upstream MIT notice and each input Java file's SHA-256. These are original
Mekanism geometry values; no original Java class is loaded or initialized.

| Identity | Source assembly | Boxes | Native faces |
| --- | --- | --- | --- |
| `mekanism:scuba_tank` | `ModelScubaTank` | 9 | 54 |
| `mekanism:free_runners` | `ModelFreeRunners` | 6 | 36 |
| `mekanism:free_runners_armored` | Base runners plus `ModelArmoredFreeRunners` | 22 | 132 |
| `mekanism:flamethrower` | `ModelFlamethrower` | 23 | 138 |

`MekanismJavaBox` normalizes the source six-face box net, mirroring, pivot and
Z/Y/X pose composition into finite native positions and UVs. Native clockwise
winding is maintained for mirrored and ordinary parts. The source item renderer
contributes its outer center/Z flip and the runners' additional vertical
translation. Inputs and texture nets are bounded and validated before baking.

`MekanismGearModels` prepares exact `mekanism:render/*.png` resources before
texture upload, then publishes ordinary `BakedFace`/`BakedModel` item assemblies.
The source adapter owns all geometry interpretation; the renderer and tools
receive existing native types. Original item display transforms and parent
inheritance are retained. The flamethrower's 128x128 PNG intentionally uses a
64x64 source layer net: normalized UVs preserve its 2x resolution. Explicit
resource-pack elements retain priority. Registration is scope-owned with
partial-failure rollback and repeated close/re-registration coverage.

All four contributions remain `complete=false`. Native item geometry currently
uses common unshaded item faces. Equipped armor models, source entity-lighting
parity and enchantment foil are not implemented by this checkpoint. No firearm,
oxygen, movement, acquisition or armor behavior is inferred from a visible icon.

## Verification

Java 25 checks pass:

- `MekanismJavaBoxTest`: asymmetric source net, ordinary/mirrored winding,
  three-axis/pivot/outer transforms, runner translation, source box counts,
  finite/bounded data and overflowing texture-net rejection.
- `MekanismGearModelsIntegrationTest`: original pinned JAR models through the
  production item-parent loader, all four native assemblies, exact resource
  availability and image dimensions, inherited displays, GUI face emission,
  explicit replacement priority, duplicate rejection, partial-registration
  rollback and repeated teardown/re-registration.
- Core and two-module pack activation/late-failure cleanup, cube item variants
  and Fabric registry synchronization regressions.
- `MekanismGearCaptureIntegrationTest`: actual saved OpenGL GUI pixels before
  and after rejoin, with a blank slot as the negative control.

The first capture check used an incorrect expected slot background; direct PNG
sampling established the actual native background `0x12161e`, now checked
against a completely empty slot. A subsequent run encountered a transient
missing-class error during test-worker startup; the same focused capture test
then passed with no production change. Final accepted evidence is the passing
`neoforge-gear-pixels.log` and its two named menu PNGs.

## Live acceptance and restoration

The separately provisioned original Mekanism/Generators server at 25568 stayed
running. Exact artifact/catalog identities remain those of the
[Generators lane](2026-12-10-neoforge-generators.md). New isolated actor
`NeoForgeGear`, trajectory `mekanism-gear-20261210`, started empty. Original-server
commands granted one of each of the four items and positioned the fixture at
(0.5,100,-3.5), yaw 0, pitch 4. This is a creative rendering fixture, not native
obtaining/crafting. No world blocks were changed.

The normal client audit reports zero precise, fourteen fallback and five
unresolved special items. The five remaining unresolved identities are
`mekanism:atomic_disassembler`, `mekanism:jetpack`, `mekanism:jetpack_armored`,
`mekanism:scuba_mask` and `mekanismgenerators:wind_generator`.

Native hotbar selection draws all four held meshes. PNGs were inspected; the
flamethrower visibly retains its barrel and orange detail. Tank and runner
hand captures are cropped by the viewport and do not qualify complete hand
framing. Opening the native Solar screen shows the four inventory icons.
The original-server inventory survives client stop/rejoin unchanged, and
both captures have identical accepted color counts: tank 900 yellow pixels;
plain/armored runners and flamethrower 935/744/181 orange pixels; plain/armored
runners zero/192 cyan battery pixels. Empty slot 4 has zero content pixels.
This proves visible native assemblies and variant differences, not upstream
matched pixels or human approval.

The fixture client is stopped; its four items remain saved to its separate
actor. The normal Solar session is restored, joined/render-ready at endpoint
`client-21490-1-2a29ffeb`. Its original sixteen-item inventory byte-matches the
canonical receipt; pose, creative mode, presentation time/weather and built-in
shader state match the pre-test state. The main Fabric crescent island remains
joined/render-ready and unchanged. No transient reference override is active.

Receipts live out of source under the configured store's `inspection/`, prefix
`neoforge-gear-`: native menu/hand PNGs and capture metadata, player/substrate
samples, source inventory receipts, model audit and build/test logs. The broader
adapter goal remains open: transparent/animated special models, equipped armor,
other machine menus, wet gameplay, broader survival, managed NeoForge server
provisioning, combined-pack operation and cross-mod energy interoperability.

The subsequent [glass gear checkpoint](2026-12-10-neoforge-glass-gear.md)
adds the mask and both jetpacks, the common RGBA path, updated final model counts
and a newer restored endpoint. This document retains its earlier four-item
fixture and counts as historical evidence.
