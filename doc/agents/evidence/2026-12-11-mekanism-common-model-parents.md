<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Mekanism common model parent loading

LOADOUT-7 remains partial. This checkpoint fixes missing shared model parents
found while investigating the user's report that Mekanism does not load fully.

The primary generation 27 negotiated the original mod without a session failure,
but `content.audit` recorded five missing model resources: `block/cube_bottom_top`,
`block/fence_post`, `item/generated`, `item/handheld`, and `builtin/generated`
in the Minecraft namespace. The selected composed base pack omitted the first
four. The last is an engine builtin, which the item loader incorrectly attempted
to read as an ordinary JSON file.

Minosoft now packages original, texture-parameterized cube and post templates,
and original generated/handheld display templates, in its default asset layer.
These are authored compatibility geometry, not downloaded vanilla assets.
Selected resource packs retain precedence. The sprite generator resolves inside
the common item loader without a file lookup; ordinary unresolved resources
still enter the audit. No NeoForge identity is added to the engine decision.

`StandaloneModelParentsIntegrationTest` passes three checks: builtin versus real
missing-resource behavior, pack override precedence, and inheritance by six
original block models and 184 original sprite item models from the pinned
Mekanism/Core+Generators artifacts. The six blocks include an unused alternate
thermal evaporation model which was not in the original live audit consumers.
This source-level coverage establishes parent resolution and retained geometry,
textures and displays; it does not visually approve every item.

Java 25 validation passes:

- 263 integration tests across 78 classes, without failures or skips;
- 3,365 root tests across 383 classes, without failures; 804 optional skips;
- 116 launcher tests across 23 classes, without failures or skips;
- `installDist` and unchanged-baseline guardrails: 4,772 sources, 361 existing
  debt entries, four compliance matrices, 41 rows and 46 pinned artifacts.

The exact two-module isolated authority 39551 and client 40183/generation 4
reached playing/render-ready. Its audit has zero missing blockstate/model/texture
file lookups, and all forty optional generated food recipes remain present.
Both processes retired and their debug endpoint disappeared after qualification.

The tested distribution is `build/install/minosoft-hot-reload/standalone-parents-20261211`;
main JAR SHA-256 is `610b6efadde124b9ad4475cff41120ef476d15a2028e207ae6d2be27f504e519`.
Primary client 40661/generation 28 adopts it. Authority 22166 stays running;
old client 23103 retires. Primary audit improves five missing models to zero,
with zero missing texture or blockstate files. Sixteen native inventory slots,
player pose/health/mode, and eleven complete authoritative account fields match
before and after. The native catalog still has 2,822 recipes, including forty
food declarations. Fabric client 27900 and authority 27807 remain running.
The retained framebuffer was inspected at the preserved pose.

Raw audit/state/capture/launch/test evidence and the acceptance receipt are in
`~/Library/Caches/Minosoft/modpacks/inspection/`, under
`neoforge-standalone-parents-*`. The acceptance receipt is
`neoforge-standalone-parents-acceptance.json`.

A complete file audit is not complete Mekanism adaptation. Existing unresolved
`#missing` model-variable warnings, broader geometry/rendering fidelity, other
machine menus (including Fuelwood/Resistive Heaters), reactors, equipped gear,
tools/modules, and combined Fabric/NeoForge execution remain unqualified.
Earlier detached heater fixture work is retained separately; no heater runtime
support is claimed or enabled by this checkpoint. Human approval remains false.
