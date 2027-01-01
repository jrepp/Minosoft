<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: normal three-module NeoForge activation

## Result and scope

The normal external-pack loader now activates the pinned Mekanism Core,
Generators and Immersive Engineering view together. This is a partial reference
lane using a matching original NeoForge authority, not arbitrary NeoForge bytecode
execution or a merged Fabric/NeoForge server. The existing Core+Generators user
client (PID 34037, generation 5) and authority (6148) were left running unchanged.
The combined acceptance client and authority were isolated and retired afterward.

`NeoForgePackPreflight` checks each artifact's own version, exact digest, module
set and dependencies. `NeoForgePackInventory` publishes separate versions and
honest partial capability notes. IE registers its configuration, ingredients,
recipes and structures with a distinct owner beside the existing Mekanism
frontend. Fluid recipe restoration requires matching synchronized declarations;
missing authority metadata is an explicit failure. Shared engine contracts do
not inspect source loader identities.

IE's signed JAR has a 1,322,312-byte manifest but only 25 bytes of main attributes.
`JarManifestMetadata` reads the bounded main section instead of rejecting the
whole signature-entry section. Nested manifests still drain through the existing
aggregate expansion budget. Folded headers, oversized main attributes and root/
nested signed manifests have regressions. Full artifact hashes remain unchanged;
this does not assert signature authentication.

## Native failures found and resolved

The first client stopped on `immersiveengineering:phenolic_resin`. The adapter now
maps all ten pinned ordinary IE bucket fluids from the source fluid constructors
to their original still textures and default white/non-emissive material. Dynamic
potion-fluid behavior remains outside this claim. Original-JAR integration checks
bake all ten buckets (740 fluid faces), including after static source data disposal.

The second client joined, but terrain was black and OpenGL reported invalid values
and an unusable sampler. Camera block sampling proved grass beneath the player
and air around the eye; reference preparation and substrate inspection ruled out
transient GUI and shader-pack ownership. The combined pack required 2,384 layers
in its first static texture bucket on hardware limited to 2,048.

`StaticTextureArrayPaging` plans bounded pages before GPU allocation. The OpenGL
backend retains the original resolution buckets and appends overflow pages within
the existing 16-sampler shader representation, accounting for already reserved
units. It preserves all texture layers, UV ratios, material companion pages and
animation ownership. Runtime generation updates select an allocated page of the
same resolution with capacity; exhaustion fails before publication and retains
the accepted state. It does not silently reduce texture quality or promise
unbounded runtime growth. Pure planner tests cover exact coverage, small/normal
limits, overflow and invalid allocation requests.

Candidate 3 logged `layerLimit=2048 pages=9`, with source layer counts
`[2384,603,87,500,45,1,0,0]` and physical page counts
`[2048,603,87,500,45,1,0,0,336]`. Native captures show textured terrain and the
Mekanism cube beside the IE LV capacitor. Its log contains none of the prior
OpenGL 1281/1282 errors or unusable-array warnings.

## Common structure inspection and native behavior

`world.structures.inspect` is a typed read-only CLIENT_RENDER operation over the
shared structure catalog, with bounded paging and detached dimensions/part counts.
It has no IE branch. The actual joined client reported 22 templates, 1,364 parts
and 52 parts carrying NBT. `core.capabilities` advertised the descriptor; after
client retirement the trajectory had no live endpoint. Unit coverage exercises
paging, malformed input and registration retirement.

The cube's native menu showed 10,000 J before source ejection was enabled and
zero afterward. The original authority reported 4,000 FE in the neighboring IE
capacitor. This qualifies remote source-authoritative cross-mod transfer and
Mekanism's native menu update, not local IE energy simulation. All ten granted IE
fluid buckets were visible in native inventory. The creative catalog also shows
unsupported specialized IE items as missing; these are not qualified by the bucket
capture. Dynamic split callbacks, IE menus, wires, formed multiblocks and formation
gameplay remain open.

## Validation, immutable candidate and restoration

- Java 25 regression: root 3,349 cases (804 skipped), launcher 116, selected
  integration 187 across 49 classes, zero failures/errors. Integration ran with
  original pinned artifact and source packet fixture environment enabled.
- `installDist`, `git diff --check` and structural guardrails passed: 4,692 source
  files, 361 accepted-debt entries; no debt baseline changes.
- Native candidate: `build/install/minosoft-hot-reload/immersive-paged-20261211`,
  main JAR SHA-256 `0241c9010d29c8ea321e9597b0faa4b433cc7f33c274208087e1f7d224830c64`,
  client 32237 generation 3, account CombinedProbe, authority 72681 on 25570.
- Four originally-air fixtures were compare-owned restored and verified air.
  Ten granted buckets were removed, actor inventory verified empty, advancements
  revoked, actor returned to the flat spawn, then disconnected. Authority stopped
  only after zero players; client/server processes exited and endpoint retired.
- Existing Core+Generators and Fabric island clients remain joined/render-ready.
  No tested combined-pack binary was silently substituted into the user's world.

Raw evidence is retained under the configured out-of-source modpack store:
`inspection/neoforge-ie-activation-acceptance.json`, launch records, regression
log, candidate 1/2 failure logs, candidate 3 captures/state/catalog/energy receipts
and cleanup records. These are native consumer and original authority evidence,
not Content Forge catalog grades or human approval.
