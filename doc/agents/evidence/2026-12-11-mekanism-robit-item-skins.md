<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Robit item visibility and synchronized skin declarations

LOADOUT-7 remains partial. This checkpoint fixes an observed loading failure:
thirteen occupied Robit slots render as empty on the previous client, despite
zero missing asset-file lookups. The new client displays all thirteen original
skin variants, including Allay's distinct geometry, through native item models.
Robit entity rendering, behavior and specialized menus remain separate work.

The pinned original remains Mekanism 10.5.20.41, source commit
`b66db9e2592b7f848b1379521926c3e17a965223`, artifact SHA-256
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
Original resources remain in the pinned external artifact; no replacement artwork
is authored or copied into the tracked tree.

## Cause and source semantics

Original `mekanism:robit` element models deliberately omit their #robit texture
binding. The custom source loader replaces missing material with the selected
skin. Its item override reads the Robit skin attachment, looks up the synchronized
registry, optionally selects a custom model and uses the skin's first texture.
Items do not cycle through the entity's movement texture sequence.

The old native loader parses geometry but does not bind that missing material.
It also ignores the actual `mekanism:robit_skin` configuration registry. The
combined effect produces invisible icons rather than a missing-file error.
This is why file-existence audit counts alone cannot establish visible coverage.

The original captured configuration packet is 46,155 bytes and contains seven
registries, including thirteen Robit skins. Base and pride variants use the
original fifteen-element geometry; Allay selects the thirteen-element
`mekanism:item/robit_allay`. All original declarations are retained with the
unmodified packet and full exporter manifest.

## Native contracts and ownership

The common `SyncedRegistryDataHandlers` registry lets an owned consumer claim
one synchronized registry document before ordinary native registry loading.
Unclaimed vanilla documents retain their existing path. Consumers validate and
publish their own immutable state; callbacks run outside registry locks and
owned retirement closes the callback. The packet has no loader-name branch.

`MekanismRobitSkins` prepares the thirteen first-texture/model pairs from bounded
pinned-JAR declarations. It validates the actual server document before replacing
its per-session mapping: bounded entry/texture counts, namespaced resource IDs,
unique names and numeric IDs, a required default skin and prepared asset pairs.
Prepared aliases are accepted. Unknown item skin keys fall back to the server's
default, matching the source lookup. Malformed item attachments use a bounded
visual fallback. A server declaration requiring an unprepared texture/model pair
is explicitly rejected; arbitrary new skin assets are not silently substituted.
Unlock conditions remain authority-owned and are not inferred from the network
presentation codec.

`MekanismRobitModels` normalizes the custom loader into ordinary native elements,
texture bindings and a named `minosoft:contribution` preparation key. The shared
ItemModel/ItemLoader path resolves that optional owned contribution; it does not
interpret Mekanism metadata. Plain replacement models retain their ordinary
path, and explicit material bindings win over the source missing-material
replacement behavior. Parent display transforms and source lighting are retained.

The common `SelectedItemRender` owns a bounded immutable set of prepared
alternatives and delegates GUI/world drawing, display transforms, flatness and
sprite hints to the selected alternative. Its callback knows stack encoding;
the renderer does not. There are no asset reads during frame selection and no
upstream Java renderer or Robit class is linked into the client.

## Automated checks

Five integration tests replay the original full registry packet with receipt
size/hash checks. They verify all thirteen mappings, ordinary dimension loading,
owned/duplicate registration and retirement, atomic failed updates, session
isolation, prepared aliases, unknown-key fallback, invalid attachments, duplicate
IDs/names, excessive counts and rejected unprepared assets.

All thirteen material bindings render against the original first textures.
Face counts match both original geometry documents, and full-bright face counts
are derived from the source declarations, including the base back light in
addition to the eyes. Allay's lower light levels retain the existing common
extra-face-data path. Tests also cover parent display inheritance, explicit
replacement priority, preparation-key validation and a copied selector's GUI,
world, display and flat/sprite behavior with invalid indices rejected before draw.

Early material preparation exposed the distinction between raw model texture
strings and already-resolved native texture identities; the final preparation
uses resolved ResourceLocations. An initial lighting expectation assumed only
two emissive eyes; the original base model also has an emissive back light.
The final verifier derives the count from original data rather than weakening
the lighting check. These findings are separate from native framebuffer proof.

Java 25 checks pass: 292 integration tests in 86 classes without skips; 3,365
root tests in 383 classes with 804 optional skips; 116 launcher tests in 23
classes without skips. No failures/errors. Reference-helper build, installDist
and guardrails pass. Guardrails cover 4,796 source files, unchanged 361 accepted
debt entries, four compliance matrices, 41 rows and 46 pinned artifacts.

## Native negative control, corrected frame and transfer

The isolated original Core+Generators+Immersive Engineering authority uses
25570/25580. The helper creates source stacks through original setData/getData
and save APIs, checking the attachment round trip. A temporary ordinary chest
loads the thirteen serialized source stacks. Handwritten `/give` attachment tags
are not used as evidence of original attachment behavior.

Client 74651/generation 69 uses the previous verified Centrifuge distribution.
Its native container reports thirteen occupied slots, while the inspected frame
shows every icon invisible. Client 76167/generation 70 then joins the same
running authority with the new binary. Source chest Items, all thirteen native
slot identities/counts and eleven account fields match exactly across clients.
No source restart, resource override or item mutation separates the frames.

The corrected frame shows all thirteen skins, including Allay's shape. A bounded
pixel verifier checks each of thirteen corresponding 72-by-72 cells: 1,718 to
2,052 pixels change per occupied slot, all thirteen corrected crops are distinct,
and all fourteen empty chest slots remain pixel-identical. Captures are also
inspected visually. This proves the observed icon failure is corrected; it is
not general renderer parity, animation, performance or human-approval evidence.

Native clicks take Allay into the hotbar, capture its actual first-person model,
and return it to the original slot. The final thirteen source stacks compare
exactly to the initial chest contents and player inventory is empty. The ignored
Robit-registry warning disappears. Total symbolic-texture warnings fall from
128 to 62 in these matched client starts; other binding gaps remain. File audit
counts must not be used to erase that remaining evidence.

## Restoration and retained evidence

Both isolated clients and both source authorities are retired. The chest's
thirteen owned stacks are explicitly cleared before removing its block. One
original air cell is restored, original grass below is unchanged, eleven actor
fields match and stopped player NBT confirms original pose, empty inventory and
selected slot. The resource profile is byte-identical. Source general
configuration SHA-256 remains
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.
No client time/weather override or source time/weather/cycle configuration is
introduced. The fixture helper is observational and is not required for the
standard skin registry packet sent by Mekanism.

The immutable tested distribution is
`build/install/minosoft-hot-reload/robit-skins-20261211`, main JAR SHA-256
`3ee4fd544d9386344476bd6424dc49cc7b5a40696f62871229878c38c2a1e87f`.
Main client 84854/generation 36 adopts this distribution. A fresh before/after
comparison preserves sixteen occupied inventory slots, eleven source account
fields and native pose exactly. Main authority 22166 and Fabric client
27900/authority 27807 remain running. The main helper is unchanged. The main
client consumes its standard Robit registry without an ignored-registry warning;
it still reports 62 symbolic-texture warnings, distinct from zero missing
asset-file lookups. The catalog retains 2,822 recipes, including forty generated
food declarations. These counts do not imply full Mekanism compatibility.

Evidence prefix `neoforge-robit-skins-` lives under
`~/Library/Caches/Minosoft/modpacks/inspection/`; the acceptance receipt indexes
source packets/stacks, checks, both frames, pixel counts, transfer and restoration.
`MINOSOFT_ROBIT_SKIN_FIXTURES` selects the original packet for integration replay.

Arbitrary unprepared server skins/custom models, same-session visual registry
reload, entity rendering/animation/behavior, Robit specialized menus, remaining
symbolic bindings and other renderers, unadapted machines, reactors/multiblocks,
tools/modules, local simulation and combined authority remain open. Full-goal
completion and human approval remain false.
