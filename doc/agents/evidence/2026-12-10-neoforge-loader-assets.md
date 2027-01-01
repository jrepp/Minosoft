<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: pinned framework asset dependency for native model loading

## Missing dependency and implementation

The pinned Core/Generators artifacts declare 22 `neoforge:fluid_container` bucket
models. They inherit `neoforge:item/bucket`, whose parent, mask and display defaults
belong to the original framework artifact rather than either mod. The consumer
previously mounted only mod artifacts. Existing client logs include unresolved
lookups for that parent. This checkpoint supplies that dependency; it does not
implement the fluid-container model renderer or establish visible bucket fidelity.

All three NeoForge pack definitions now index `loader-assets.pw.toml` and declare
`loaderAssetsSha256` in their external descriptors. The exact official artifact is
NeoForge 20.4.253's `neoforge-20.4.253-universal.jar` (2,613,550 bytes), SHA-256
`fb939de1e6aa86bba29255a8734380a993e66986bd76aa38a723c0275cb1b975`.
The download pin uses the official NeoForge Maven release URL. Original artifacts
remain in the external portable cache and prepared views, never in the checkout.

`ExternalPackPreparation` requires an indexed, matching client/both pin and
version-specific filename. It bounds the artifact at 32 MiB, verifies before
staging and after copying, includes it in staging byte accounting, and publishes
it in `loader/` separately from `mods/`. Descriptor/pin presence must agree.
Definition fingerprinting includes the pin itself. Existing cleanup, index
verification, mid-preparation identity checks and immutable view reuse remain in
force. Legacy definitions without the optional dependency retain their identity.

`NeoForgeLoaderAssets` validates the one exact original hash, regular-file path,
namespace dependency and bounded loader directory. Undeclared, extra, symlinked,
changed or unsupported loader inputs reject before activation. `NeoForgePackPreflight`
retains the verified path separately from mod sources. Normal owned activation
adds its asset provider alongside the mod providers through the existing
`external-assets` family. Content/mod identities and the twelve publication
families are unchanged. The three-mod IE gate remains closed.

The existing `ExternalModAssetsManager` now accepts an optional entry filter.
Framework loading accepts only `assets/neoforge/` entries before normal shared
locale projection. The original framework's Minecraft asset entries and all class,
service and loader-code entries are excluded. NeoForge locale entries still join
the common Minecraft translation-key space through the existing merger. Higher
priority consumer assets retain ordinary resource-stack precedence. No original
framework Java code is loaded or executed by this production path.

## Validation and prepared views

Pinned-artifact integration tests load 64 projected resources, including the
bucket parent and item defaults, and decode the original bucket-fluid mask with
the native texture reader: 16 by 16 pixels, 24 nontransparent pixels. Tests check
namespace filtering, higher-priority resource overrides, exact hash verification,
undeclared/extra/corrupt inputs, staged provider invisibility and joint retirement.
A private copied fixture is made writable solely for its corruption test; prepared
artifact files are not modified. Ordinary activation publishes three providers
(two mods plus framework) and retains the original two mod identities.

Launcher tests cover staging/reuse and source tampering while preserving the
previous valid view. Java 25 root suite: 3,340 cases, 2,536 passing, 804 configured
skips, zero failures/errors. Launcher suite: 116 passing. Broadened integration
selection against the newly prepared two-module view: 86 passing, no skips or
failures. Guardrails retain 361 accepted debts with 4,653 source files/13 rules;
four compliance matrices cover 41 rows and 46 mod pins. Framework provenance is
the explicit additional pin above. Logs use external inspection prefix
`neoforge-loader-assets-`.

Actual normal CLI preparation succeeded for all three definitions using isolated
trajectory `mekanism-fluid-assets-20261210`, without starting another game:

| Pack | New immutable view fingerprint |
| --- | --- |
| `mekanism-neoforge` | `d39fce06cda013d8bfe5128a720aff530a2e0f321913fffa7a95e4bba338de4a` |
| `mekanism-generators-neoforge` | `99ff9ff01dbde92de9309f27dec07632c214287edb19409320a3005b5772d350` |
| `mekanism-immersive-neoforge` | `9303cd673b98860bdbb9ba3828b19af2551b670dccda4b05073d58bfc64c32e9` |

Each contains the same original loader artifact in `loader/`, outside its original
one/two/three mod JARs. Registry catalogs are unchanged. Preparation of the IE view
is not native IE activation. Earlier immutable views remain available and are
still accepted when they do not declare or contain the optional dependency.

## Next work and continuity

The next required model frontend is `neoforge:fluid_container`. Its original
`DynamicFluidContainerModel` uses a base sprite, fluid-alpha mask, optional cover,
source fluid tint, optional gas flip and light-emission behavior. Merely loading
the new parent does not draw fluid contents. Engine-facing data should describe
native masked layers; source fluid identity/color/light interpretation belongs at
the adapter edge.

Source groundwork: existing `MekanismFluidTankLiquids` records most pinned Core
colors. The exact `FluidDeferredRegister`, `MekanismFluids`, `ChemicalConstants`,
`GeneratorsFluids` and `GeneratorsChemicalConstants` establish all 22 target fluid
materials. Steam uses `mekanism:liquid/steam`; heavy water uses vanilla water with
`0xFF0D1455`; remaining Core chemical liquids use the common liquid texture and
pinned tints. Generator bioethanol emits level 15 and uses `0xFFCEEB3D`; fusion
fuel/tritium use `0xFF7E007D`/`0xFF64FF70`. These buckets do not request gas flipping.
The framework's `UnbakedGeometryHelper` defines mask/extrusion and depth offsets.
Native texture data survives upload and existing sampled-material/alpha item
renderers provide common tint, alpha and full-bright primitives. This is source
inspection for implementation, not completed rendering evidence.

No running client or original authority was mutated/restarted for this checkpoint.
Native client 45360 retains the earlier composite implementation and exact runtime
JAR digest recorded by the composite checkpoint. Its inventory matches that checkpoint. The pose changed outside this
read-only checkpoint and was left as observed; the earlier camera baseline must
not be restored over that state. The separate primary Fabric/Naturalist island client 27900 remains
joined/render-ready. These statuses establish continuity, not adoption of the
new dependency, masked-layer rendering, catalog grading or human approval.
