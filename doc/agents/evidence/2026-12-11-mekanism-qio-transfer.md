<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# QIO Importer and Exporter native transfer controls

LOADOUT-7 remains partial. The pinned Mekanism 10.5.20.41 Importer and
Exporter now use shared native frequency, item-rule and upgrade controls.
Main client 56290/generation 39 adopts the verified binary while authority
22166 and the original Fabric lane remain running.

## Boundary and implementation

`MachineItemRoutingState` and `MachineItemRoutingControl` expose immutable
item/NBT, tag-pattern and namespace-pattern predicates, enabled state, indexed
moves, unfiltered policy and optional round-robin policy. Source syntax,
serialization and packet IDs stay in the NeoForge frontend. Both original
menus have 38 slots: two hidden upgrade slots and 36 player slots. No ordinary
machine slot, energy gauge or recipe progress is fabricated.

`MekanismQIOFilterCodec`, `MekanismQIOTransferProperties` and
`MekanismItemRoutingCommands` translate the original nine/ten trackers and
three filter types. Decoding bounds the envelope to one MiB and 256 filters;
invalid flags, strings, types, duplicates and trailing data reject the candidate.
Requests require a valid, matching open menu and live generation. Indexed
commands verify the acknowledged row locally, but the original server protocol
has no compare-and-set against another player's simultaneous edits.

The native screen provides a two-row filter editor, ghost cursor references,
exact/fuzzy matching, pattern editing, enable/remove/order controls and paging.
Frequency/Transfer tabs keep redstone and routing policy separate from the
frequency editor. The Access/Upgrades header stays inside the visible viewport
on the taller menu. Ghost buttons explicitly accept carried-item drag events
without consuming the item; the first native candidate exposed that ordinary
button mouse handlers never receive these events.

A shared inventory defect also surfaced: decoding a named item normalized its
encoded text tag, breaking exact NBT predicates. `PreservedStackMetadata` now
retains bounded, immutable original metadata alongside the decoded baseline.
Count-only moves retain source tag kinds and text; changed properties, items
or versions use their current serialization. Original named-item bytes,
count-only moves, changed display properties and ghost metadata are covered by
the integration tests.

## Evidence

Artifacts live under the configured external modpack store's `inspection/`:

- `neoforge-qio-transfer-original-20261211/`: original helper observations,
  manifest and 66 hashed packet receipts. Both menu schemas and speed-only
  extensions match the original code; 43 native requests match original bytes.
- `neoforge-qio-transfer-routing-verification.json`: 192 physical input-chest
  items (64 named stone, 64 plain stone, 64 oak logs) pass through a real Base
  Drive and output chest. Strict item, fuzzy item, namespace wildcard, tag
  wildcard, enabled/order controls, redstone hold and filterless gates pass.
  The separate one-item named ghost remains intact. Output retains source NBT.
- `neoforge-qio-transfer-speed-import-verification.json`: both speed upgrades
  install natively. A second, separately counted 192-item fixture produces a
  first observed import of exactly 96 items across two types. All 192 items
  and three types are stored before restart.
- `neoforge-qio-transfer-stopped-persistence.json`: stopped Anvil, drive
  attachment UUID triples, frequency data and original QIO type cache resolve
  exactly 64 stone, 64 oak logs and 64 spruce logs. Both filters and upgrades
  persist. Live Anvil was not read.
- `neoforge-qio-transfer-persistence-verification.json`: after original-server
  restart, 19 durable fields verify and eleven account fields match exactly.
  Drive UUID triples are compared as a map because original hash-map iteration
  changes their serialization order. Native upgraded export first transfers
  96 items, then recovers all 192 saved items.
- `neoforge-qio-transfer-pixel-verification.json`: 18 native frames verify 666
  visible slot borders, 1,088 pixels each, and unclipped right sidebar headers.
  These are native layout checks, not upstream screen pixel-parity claims.
- `neoforge-qio-transfer-restoration.json`, `-stopped-restoration.json` and
  `-stopped-player-state.json`: both upgrades and the empty drive recover natively;
  the owned frequency is deleted. Five air cells and grass floors, empty
  inventory, pose, selected slot and recipe book are restored. The new Basic
  Drive advancement is revoked. Both separately counted cargo fixtures and
  the ghost are disposed only after accounting. Isolated clients and sources
  retire; resource profile and configuration hash are unchanged.

Frequency deletion removes the list entry before all selected tile references
retire. Acceptance advances the original source's ticks and observes completed
retirement rather than clearing client state optimistically.

Final regression: 325 integration tests in 93 classes, no skips/failures;
3,365 root tests with 804 optional skips and no failures; 116 launcher tests,
no skips/failures. Guardrails: 4,818 source files, 361 unchanged accepted-debt
entries; four matrices, 41 rows and 46 pinned artifacts. The final JAR SHA-256 is
`9b1d89853003010ec8d5b17cfb6904452db77591c0fa6cf60042f1daca649aeb`.

## Main adoption and limits

`neoforge-qio-transfer-main-client-launch.json` records client 56290/generation
39 using the tested `qio-transfer-drag-fix-20261211` distribution. Main adoption
preserves sixteen occupied inventory slots, all eleven source account fields
and the native pose. The catalog retains 2,822 recipes including forty generated
food recipes. Missing-file audit is zero; 62 existing literal `#missing`
warnings remain. Zero missing files does not establish full rendering coverage.
The primary authority/helper and original Fabric processes remain unchanged.

The isolated fixture devices were placed by source commands, without a
registered Security frequency; this checkpoint qualifies public transfer
controls, not Importer/Exporter native placement or owner-mode editing.
Round-robin's acknowledged flag is tested; transporter-network fairness is not.
Dashboard/search, portable storage, drive-status geometry, other machines and
multiblocks, tools/modules, remaining renderers, local execution and combined
Fabric/NeoForge authority remain open. Original packet fixtures, native
behavior and layout checks do not establish arbitrary NeoForge mod support.
