<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism tier palettes at model preparation

LOADOUT-7 remains partial. Initial resource-pack tier palette overrides now reach
native world energy cores, cube item cores and fluid-tank item shells. Their
existing geometry, energy opacity, animation and inventory behavior are retained.

`MekanismTierColors` reads the selected session asset stack's
`mekanism:textures/colormap/tiers.png` during model/renderer preparation. The first
five first-row markers follow the pinned original `BaseTier` order. Source
`ColorAtlas.load` and `MekanismRenderer.parseColorAtlas` establish the initial
semantics: an alpha-zero marker retains the initial tier default; every nonzero
marker supplies RGB, while energy percentage supplies core opacity independently.
The pinned source and original PNG are inspected; the original client-side
`ColorAtlas` class is not executed by this acceptance.

The adapter bounds encoded input at 1 MiB and PNG dimensions at 256 by 256 before
pixel allocation. Missing or malformed initial palettes retain the immutable
five-tier defaults; malformed present files produce a warning. A prepared model
owns its RGB snapshot. Per-frame item samplers do not read assets. The engine
receives ordinary native RGB/RGBA values; no palette path or source tier lookup
is added to engine/tooling decisions. Explicit model replacements and existing
source-owned contribution lifetimes retain precedence and retirement behavior.

Three new integration checks cover original PNG marker order, selected-pack
precedence, initial fallback, partial-alpha RGB, transparent fallback, malformed
and bounded decoding, asset isolation, and all five original cube/tank item
models. Core alpha remains 127 at half charge even for alpha-one markers. Baked
models keep their RGB when a different palette is later prepared. The existing
unknown-tier `IllegalArgumentException` contract is preserved after the broader
suite caught a temporary exception-type regression.

Java 25 checks pass: 270 integration checks in 80 classes without skips;
3,365 root tests in 383 classes with 804 optional skips; 116 launcher tests in
23 classes without skips. No failures/errors. `installDist` and guardrails pass:
4,779 source files, unchanged 361 accepted-debt entries, four compliance matrices,
41 rows and 46 pinned artifacts. No baseline tightening/increase was applied.

## Native verification

The isolated three-module authority 66302 uses unchanged original mods/helper
and configuration. Client 67930/generation 52 mounts a named acceptance palette:
red Basic, alpha-one green Advanced, partially opaque blue Elite, gold Ultimate
and transparent Creative. The world Basic cube contains 4,000,000 J. Native
creative inventory captures show all five cube items and all five tank items;
source NBT records the full-tier charged item attachments. These deliberately
colored PNG markers are synthetic acceptance data, not production art or approval.

After retiring that client, its exact original resource profile is restored.
Client 70854/generation 53 runs the same binary with normal assets and recaptures
the world and inventory views. A bounded framebuffer verifier reports:

| View | Deliberate marker pixels | Normal-stack marker pixels |
| --- | --- | --- |
| Basic world core | 2,191 | 0 |
| Four cube icons | 245 / 245 / 244 / 155 | 0 / 0 / 0 / 0 |
| Four tank icons | 178 / 178 / 178 / 178 | 0 / 0 / 0 / 0 |

The Creative tank icon's 64 by 64 crop is pixel-identical across both stacks,
confirming native transparent-marker fallback. These native pixel checks cover
four overridden hues plus tank fallback; the all-five core fallback/half-charge
matrix is headless evidence. Captures are also inspected visually. The initial
HUD-hidden world captures do not establish five-icon coverage; the later native
creative-inventory captures provide that evidence.

The fixture palette is unmounted, its resource profile is restored byte-for-byte,
one owned world cube is removed, seven bounded cells are air, and eleven source
actor fields return to their initial values. Stopped player NBT confirms empty
inventory, original position/rotation and selected slot. Both isolated clients,
their endpoints and authority are retired. Original config SHA-256 remains
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

## Main adoption and limits

Main client 73048/generation 30 adopts the tested distribution
`build/install/minosoft-hot-reload/tier-colors-20261211`; main JAR SHA-256 is
`a842b0566b904e00ba69b899a78b821132dee7a5d2ae9076d5a36afc150f0993`.
It is joined/render-ready with zero missing asset-file lookups. Sixteen inventory
slots, pose/health/mode and eleven source account fields are preserved. The
2,822-recipe catalog still includes forty generated food declarations. Authority
22166 and the original Fabric client 27900/authority 27807 remain running.
The main profile contains no acceptance palette.

Raw evidence is in `~/Library/Caches/Minosoft/modpacks/inspection/`, prefix
`neoforge-tier-colors-`; `neoforge-tier-colors-acceptance.json` indexes sources,
checks, restored profiles and native verification. Immutable render snapshots
are verified across separate client asset generations. In-place palette edits,
same-session reload retention after malformed/transparent replacement, world
tank shell tint, primary/GUI palettes, exact upstream shader/lighting parity and
other source renderers remain unqualified. Other machines/reactors, tools/modules,
equipped gear, local simulation and combined Fabric/NeoForge execution remain
open. Full-goal completion and human approval remain false.
