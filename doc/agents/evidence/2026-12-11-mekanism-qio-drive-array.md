<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# QIO Drive Array, named storage groups and authoritative cursors

LOADOUT-7 remains partial. This checkpoint adds the original QIO Drive Array
menu to native machine services: twelve drive slots, public/private/trusted
frequency lists, create/select requests, source capacities, owner color changes
and confirmed deletion. A native Base Drive survives a source restart and is
recovered before all three owned test frequencies are deleted. Dashboard item
search, importer/exporter transfer and the remainder of QIO gameplay are open.

The source remains Mekanism 10.5.20.41, commit
`b66db9e2592b7f848b1379521926c3e17a965223`, artifact SHA-256
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
Source assets remain external. No artwork is authored by this checkpoint.

## Source boundary and native contracts

The original menu has six trackers: security-frequency data, selected QIO
frequency, public/private/trusted caches, and block-local security mode. It has
48 slots: twelve original drive slots in a six-by-two grid and 36 player slots.
It has no electrical storage, recipe progress, hidden upgrade slots or redstone
mode controls. Interaction registration now consumes one native use. The source
upgrade adapter explicitly excludes this block; being interactive does not make
it an upgrade-capable processor.

Common `MachineFrequencyIdentity`, `MachineFrequency`, `MachineFrequencyState`
and `MachineFrequencyControl` carry immutable named storage-group identity,
visibility/owner, RGB, item/type gauges, advertised lists and request callbacks.
Lists are copied and bounded; entries validate mode, identity and quantities.
The native UI does not parse source tags, enums, registry IDs or packets.
Selection, list availability and storage capacity remain separately acknowledged
state. These are named item-storage group contracts, not a qualification of every
other frequency host or resource family.

`MekanismQIOFrequencyCodec` reads the original bounded byte-array tracker format.
It validates lengths before allocation, strict UTF-8, source string/enum limits,
nullable owner/selection, nonnegative capacities, list budgets, duplicate
identities and correct cache membership. Sparse updates validate a complete
candidate before publication; malformed partial caches cannot poison later state.
The pinned initial EnumColor RGB values become native colors. Custom palette
parity for menu swatches and same-session resource reload remain unqualified.

`MekanismFrequencyCommands` owns source identity serialization and exact requests.
Create-by-name uses the actor's identity, advertised selection checks the current
cache, and remove/color requests require ownership. Commands require the same
open container, loaded block, session and adapter generation. Closing the owner
quiesces requests and retires containers. Neither controls nor UI optimistically
change authoritative snapshots. The matching original authority enforces access.

`MachineFrequencyPanel` supplies bounded text input, paged list rows with full
identity hover details, color swatch/hex, compact capacities and two-click delete
confirmation. Source-local security remains in its separate existing panel.
No upstream screen, Frequency class or Java renderer enters the engine. Other
loaders can supply the same native state and controls.

## Inventory failure found by a real rejection

The initial adapted menu successfully inserts a Base Drive, but clicking stone
into another drive slot exposes a common protocol defect. The source rejects the
stone and keeps it carried. The native client predicts an empty cursor and
ignores the original global carried-stack correction because it reads special
window -1 as unsigned 255. Closing the menu returns the retained stone from the
source cursor to inventory. It was a visible cursor loss, not source item loss.

`ContainerItemS2CP` now reads the signed window byte. Global cursor corrections
replace or clear the active container's carried stack without overwriting its
revision; direct player-inventory window -2 maps source hotbar, armor and offhand
indices to native slots without changing a menu revision. Ordinary window updates
retain their path. `ContainerItemsS2CP` clears an explicitly empty modern carried
field while preserving legacy cursors when that field is absent. These fixes
contain no NeoForge or Mekanism branch.

The matched corrected native test keeps the rejected stone visible on the cursor,
then returns it to inventory while the original drive remains online. The cursor
crop changes 4,096 pixels between the failed and corrected clients. Source block
and actor data account for one drive and one stone throughout.

## Automated checks

The opt-in reference helper constructs the original menu around an unattached
tile and unjoined fixture player. It exports the real slot/tracker schema and
20 bounded packet receipts. Detached original QIOFrequency instances exercise
all three modes, capacities and colors; original packet constructors supply all
twelve select/remove/forward/reverse-color requests. No fixture frequency is
registered with a world manager by that exporter. Those codec observations are
separate from actual native creation and source tick behavior below.

Three Drive Array integration tests cover all six trackers, original slots,
wire receipts/hashes, twelve exact commands, owner denial, name validation,
atomic malformed-cache rejection, session/block/lifecycle guards, copied lists,
quantity bounds, pagination, text input and confirmed deletion without optimistic
publication. Four common protocol tests cover global cursor routing/clearing,
revision preservation, direct inventory indices, modern full snapshots and the
legacy 1.16.5 format without a carried field.

Final Java 25 regression: 304 integration tests in 89 classes without skips;
3,365 root tests in 383 classes with 804 optional skips; 116 launcher tests in
23 classes without skips. No failures/errors. Original helper build, installDist
and guardrails pass. Guardrails cover 4,810 source files with unchanged 361
accepted-debt entries, four matrices, 41 rows and 46 pinned artifacts. Baseline
debt was not changed for this checkpoint.

## Native workflow and qualified persistence

The isolated Core+Generators+Immersive Engineering authority initially uses
PID 56618 on 25570/25580. Previous client 56741, generation 73, logs an unsupported
`mekanism:qio_drive_array` menu and remains alive without native controls. The
same source fixture opens natively on intermediate client 65710, generation 74.
Native creative placement then creates the correct block owner. Creative
placement retains its item by design; that owned retained item is explicitly
cleared. An inference that it should consume the item was a verifier error,
not a gameplay defect.

The initial cursor rejection is retained as negative evidence. Corrected client
76071, generation 75, uses the final immutable distribution and preserves eleven
source account fields across that client change. It repeats the rejection,
retains the carried stone and returns it. The one Base Drive reports 16,000 item
capacity and 128 type capacity, with zero stored items/types. A wrong-slot stone
is never accepted by the source.

Native input creates `CF_QIO_PUBLIC`, `CF_QIO_PRIVATE` and `CF_QIO_TRUST` with
PUBLIC/PRIVATE/TRUSTED identities owned by the fixture actor. Switching the
physical array between them transfers its empty drive's capacity through original
source behavior. The advertised public row reselects the original group. Owner
color changes advance RGB `(85,158,255)` to `(117,255,137)` and return it; each
swatch contains exactly 3,136 matching pixels. Non-owner request denial is covered
headlessly; a native visitor/trust-membership workflow is not claimed here.

After an explicit save and graceful stop, bounded offline Anvil inspection
confirms the actual south-facing, active blockstate and original drive in slot
zero. Public, private and trusted records live in three different source saved-
data files, including owner-specific private/trusted filenames. An initial
verifier assumption that all three lived in the public file was corrected;
all three records and modes are independently verified in their actual files.

Authority 84461 restarts unchanged; client 85210, generation 76, rejoins with the
same final binary. The source reconstructs capacity from the drive after twenty
settling ticks; capacity is not claimed to be serialized into frequency metadata.
Ten durable block fields, eleven actor fields, three advertised groups and the
selected source frequency match. Native recovery returns the drive and reduces
item/type capacity to zero. Two-click native deletion removes each owned group,
clears selection and returns the array to its source offline state.

Nineteen menu frames retain all 48 slot borders: 912 checked slots, each with
1,088 border pixels. All nineteen Inventory labels share the same 1,816 white-
pixel mask; a world-only negative has zero matching white pixels in that region.
These are named menu/cursor/color checks, not full visual parity or human approval.

## Restoration and active adoption

The drive is recovered before frequency or block disposal. All three owned
frequencies are removed; stopped saved-data checks find none of their names.
The root returns to air, its original grass remains unchanged, and no block entity
is left at that position. The one recovered drive and stone are explicitly
cleared. The two newly awarded QIO advancements are revoked, fourteen newly
unlocked stone recipes are removed, and the complete recipe book matches its
original snapshot. Eleven source actor fields and stopped player pose/inventory
match. General-config hash and resource-profile bytes remain exact. Arm
suppression is cleared; no time, weather or cycle override is introduced. All
isolated clients/authorities are retired and the endpoint is absent.

Active client 94798, generation 38, replaces 31361, generation 37, without
restarting authority 22166. The final distribution is
`build/install/minosoft-hot-reload/qio-drive-final-20261211`; JAR SHA-256:
`f6c9ac21f66c4e0862fb66f998185a764ffe3add2d3c4fe241928025c677554c`.
Immediate verification preserves sixteen occupied inventory slots, eleven source
account fields and native pose. All 2,822 recipes and forty generated food recipes
remain present. The main helper is unchanged. Fabric client/authority 27900/27807
remain alive and unchanged.

The main missing-file audit remains zero while 62 mapped-texture warnings remain.
Every such warning names `#missing`. Raw investigation finds eighteen explicit
references in five composed vanilla model documents (wall torch, snowy stone and
three lily-pad variants); neither source Mekanism module contains that reference.
This is raw-document attribution, not proof of the exact repeated-bake count or
of broad mod visual coverage. Do not label that warning count as 62 proven
Mekanism material failures, or use a zero missing-file audit as rendering proof.

Retained receipt:
`~/Library/Caches/Minosoft/modpacks/inspection/neoforge-qio-drive-acceptance.json`.
It hashes original packets, source snapshots, runtime frames, restart/restoration
receipts and reproduction scripts. Exploratory verifiers and their corrected
assumptions are distinguished from final source/consumer evidence.

QIO Dashboard storage/search, importer/exporter transfer, drive-status world
geometry, visitor/trust workflows, custom swatch palettes, additional menus,
multiblocks/reactors, tools/modules, equipped/entity rendering, local simulation
and combined Fabric/NeoForge authority remain open. LOADOUT-7 is not complete.
