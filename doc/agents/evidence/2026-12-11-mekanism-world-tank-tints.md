<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism placed tank tier colors and opaque black

LOADOUT-7 remains partial. Placed fluid-tank shells now receive their selected
tier colors. A shared rendering correction also preserves opaque black instead
of treating RGB zero as an absent tint. The tested build is running in the main
Core+Generators client, generation 31.

The pinned Mekanism source `ClientRegistration.registerBlockColorHandlers`
(commit `b66db9e2592b7f848b1379521926c3e17a965223`, lines 493–503) colors
only tint index 1 on all five fluid tanks. `MekanismFluidTankWorldModels` now
normalizes this into an immutable indexed RGB palette during model preparation.
The common `TintedBlockModel` and `TintedBlockRender` retain the selected model's
state choices, geometry, particles, display and culling data. They supply fixed
colors through terrain and direct rendering without a loader-specific engine
branch. Terrain biome tint caches cannot replace the fixed palette. Explicit
resource-pack geometry remains selected; material index 1 receives the tier color.

`BakedFace` now uses white for missing/out-of-range tint indices and preserves
explicit RGB zero through ordinary and smooth shading. Source material color,
light floors and untinted face shading remain composed as before. Prepared model
palettes copy their inputs and retain their source-owned contribution lifetime.

Three integration checks cover all five original tanks and all their states,
including active and inactive source models, original 22-face geometry, normal
and synthetic palettes, opaque black, explicit replacement geometry, immutable
palette input, biome-cache bypass and retirement. A further baked-face check
covers black versus absent tint under all four shades and smooth lighting.

Java 25 validation passes: 274 integration tests in 81 classes without skips;
3,365 root tests in 383 classes with 804 optional skips; 116 launcher tests in
23 classes without skips. No failures/errors. `installDist` and guardrails pass:
4,782 source files, unchanged 361 accepted-debt entries, four compliance matrices,
41 rows and 46 pinned artifacts. No guardrails baseline edits were made for this
checkpoint.

## Native comparison

Isolated authority 82347 runs original Core, Generators and Immersive Engineering
with its existing helper and configuration. Five temporary gallery tanks are
created through authority commands after verifying the cells were air; this
does not establish native placement. Client 84400/generation 54 captures normal
colors. Client 85978/generation 55 uses a named synthetic palette: red Basic,
alpha-one green Advanced, partial-alpha blue Elite, opaque black Ultimate and
transparent Creative (default gray). This is acceptance data, not production art.

The candidate displays all five placed tanks and native creative inventory
items. A Basic tank filled by an authority command visibly contains water;
opening it through the native interaction reports 16,000 mB out of 32,000 mB.
The test removes that water by recreating only the owned Basic fixture.

Client 88654/generation 56 runs the previous tier-palette build with the same
temporary resource profile and matched camera/presentation state. Native
framebuffer checks confirm the previous build lacks world tier coloring:

| Bounded view | Candidate pixels | Previous build pixels |
| --- | --- | --- |
| Basic world red | 1,804 | 0 |
| Advanced world green | 1,470 | 0 |
| Elite world blue | 1,224 | 0 |

There are 1,468 Ultimate world pixels and 178 Ultimate item pixels that were gray
in the previous build and are now exactly black. Existing red/green/blue item
markers retain 178 pixels each in both builds. The Creative item's 64 by 64 crop
is identical, retaining transparent-marker fallback. World/item captures were
also inspected visually. These checks establish the bounded tank tint behavior,
not exact upstream shader parity or performance.

All three isolated clients and their endpoints are retired; authority 82347 is
gracefully stopped. Five owned gallery blocks are removed and five cells are
verified air. Eleven actor fields match the initial source snapshot; stopped
player NBT confirms empty inventory, selected slot zero and original pose.
The isolated resource profile is restored byte-for-byte after comparing it to
the expected fixture profile. Client time/weather/arm overrides are restored
before retirement. Source config SHA-256 remains
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

## Main adoption and remaining scope

Client 89960/generation 31 runs the tested immutable distribution
`build/install/minosoft-hot-reload/world-tank-tints-20261211`, main JAR SHA-256
`403fc358d6439acf879a5adeab8baa73fae6fb7d9a84f7f361cf8ebf5079b0f9`.
It is joined/render-ready with zero missing asset-file lookups, 2,822 recipes
including forty generated food recipes, sixteen preserved occupied inventory
slots and eleven unchanged source account fields. Primary authority 22166 stays
running. Fabric client 27900 and authority 27807 remain running and untouched.
The main profile has no acceptance palette.

Raw captures, command results, source snapshots, verifier scripts and checks are
retained in `~/Library/Caches/Minosoft/modpacks/inspection/`, prefix
`neoforge-world-tank-tints-`; `neoforge-world-tank-tints-acceptance.json` indexes
the evidence. This closes the previous placed tank shell tint gap. Same-session
palette reload retention, other palettes/renderers, additional machine menus,
reactors/multiblocks, tools/modules/equipped gear, local simulation and combined
Fabric/NeoForge execution remain open. Full-goal completion and human approval
remain false.
