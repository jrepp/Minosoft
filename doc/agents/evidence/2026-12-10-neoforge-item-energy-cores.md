<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: charged energy cube item cores

All five energy cube tiers now draw animated charged cores in native inventory
and first-person held views. This extends the [world core checkpoint](2026-12-10-neoforge-energy-cube-core.md)
and [item shell checkpoint](2026-12-10-neoforge-energy-cube-items.md).
Mekanism support and its nineteen special-model contributions remain partial.

## Source boundary and shared rendering

The exact Mekanism 10.5.20.41 / NeoForge 20.4.253 adapter supplies the original
energy_core texture, six ModelEnergyCore faces, existing source pose and default
tier colors. No replacement art was generated. Bounded source attachment decoding
reads neoforge:attachments / mekanism:energy_containers, Container zero and canonical
stored decimal joules. At most one record, 64 attachment keys, 16 record keys,
20 whole digits and four fractional digits are accepted. Exact BigInteger units
are ten-thousandths of a joule; the maximum is 184467440737095516159999 units.
Malformed shapes, indices, precision, signs and exponent notation reject.
Missing/empty contents mean zero. Positive synchronized capacity is required;
render opacity clamps stored energy to capacity. Missing config and invalid NBT
retain the existing shell and omit the core.

Shared SampledMaterialItemRender samples per-stack RGBA and full-bright light
without loader dispatch. AnimatedPartsItemRender supplies the retained transform;
its optional animation predicate keeps empty/invalid cubes out of GUI animation
watching. Charged icons invalidate at quarter-tick revisions. Existing held mesh
replacement handles same-item NBT changes. The adapter owns config before model
callbacks so reverse retirement removes dependents before capacity storage.
Custom color-atlas overrides, exact upstream lighting/shader/foil parity, pause
semantics, and native dropped/third-person/item-display views remain unqualified.

## Verification and evidence boundaries

Java 25 unit suite: 3,287 cases, 2,483 passed, 804 explicit optional skips, no
failures. Eight configured integration cases pass without skips. New decoder
checks cover unsigned maximum, fractions, overflow clamping and malformed input.
Configured model checks cover all tiers, absent capacity, 222 shell quads versus
228 charged quads, six GUI core quads, exact half/full alpha 127/255, full-bright
light, finite transformed geometry and empty-stack animation suppression. These
are CPU fixtures, separate from the native framebuffer evidence below.
Guardrails: 4,544 source files, unchanged 361 accepted debts, four matrices,
40 rows and 43 pinned artifacts.

The updated client joined the original Core/Generators authority at 25568,
trajectory mekanism-solar-20261210, actor NeoForgeSolar. All 24 registries,
29,360 states and ten configs negotiated without failure. Ten temporary half/full
items occupied previously empty slots 16–25. Native inventory capture displays
charged cores for Basic, Advanced, Elite, Ultimate and Creative. Fifteen held
captures compare each tier empty/half/full, including same-type authoritative NBT
updates. Pixel checks in a fixed held region excluding HUD and world machines
find positive charge-dependent changes in every tier; full-charge absolute RGB
error exceeds half-charge error for every tier. Animation captures 0.5 seconds
apart change 195–341 pixels per charged inventory cell. CPU tests establish exact
opacity; these moving native captures do not establish fixed-phase upstream
pixel parity or performance. Human visual approval remains separate.

The original hotbar iron was restored and only temporary slots were cleared.
Combined authoritative inventory and three original block NBT responses match
before/after exactly. Player pose, health, creative mode, dimension, clear frozen
noon, presentation overrides and shader state also match. The native test client
stopped without errors in its recorded shutdown interval; a fresh updated client
is joined and render ready (parent 16984, JVM 17278). The separate grounded Fabric
crescent island remains ready on its original parent 27771 / JVM 27900. No server
config, block fixture, clock or weather mutation was required.

Raw local consumer evidence is outside source under the inspection cache, prefix
neoforge-item-core-: inventory and fifteen held PNGs, two animation PNGs, pixel
measurements, exact authoritative restoration receipts, tests and acceptance JSON.
ValidateItemCorePixels.java uses ImageIO to measure the recorded crops. These are
consumer captures of original mod assets, not generated catalog assets or human
approval. Full Mekanism gameplay, second-mod energy interoperation and the
remaining shared-publication migration are still open; see the
[adapter backlog](../backlog/loader-neutral-mod-adaptation.md).
