# Shared external-pack inventory — 2026-12-10

LOADOUT-7 extends the [loader-neutral design](../backlog/loader-neutral-mod-adaptation.md)
with owned activation metadata shared by the in-game UI and debug tooling. The
previous pause/menu path consulted only Fabric activation, so a running
NeoForge/Mekanism adapter did not appear there.

## Contract and source ownership

`modding.api.ModPackInventory` publishes one immutable snapshot for the active
external pack. Source edges translate their metadata to common identities,
versions, provenance labels, fingerprints, availability and bounded notes. The
engine does not import a NeoForge class or dispatch behavior by a loader name.

Registration validates all bounds before publication, copies both collection
levels into unmodifiable lists, rejects duplicate mod identities and refuses a
second active inventory. Closing a registration removes only its own identity;
repeated or stale close cannot remove a subsequent pack. The activation scope
owns publication and removes it during rollback/unload. There are at most 4,096
entries, eight notes per entry and 512 characters per note.

The Fabric publisher includes top-level and nested identities while preserving
the existing configuration/diagnostics controls. The NeoForge publisher reports
Mekanism release 10.5.20.41 as **partial**, identifying the supported Energized
Smelter surface and the unsupported additional menus/specialized item models.
The native-owner tests exercise the common registration contract; they do not
establish integration with every native plugin loader.

Fingerprints are opaque source-provided correlation values: the existing Fabric
sorted identity/version digest and the NeoForge authoritative registry digest.
Do not assume these hashes describe equivalent artifacts or capabilities. An
active inventory proves pack activation metadata publication, not a negotiated
server session or complete gameplay support. The separate
[machine evidence](2026-12-10-neoforge-machine-interaction.md) remains the authority
for the actual processing and persistence claim.

## UI and tooling

The pause heading reads the common snapshot. The existing Mods screen retains
its Fabric settings path and presents a common inventory when no Fabric
activation owns that path. It shows version, availability and support notes,
with bounded search results and a viewport sized to keep title/navigation on
screen. A matching set larger than 128 rows is explicitly counted and remains
searchable. The empty search field now requests a real preferred size;
`TextInputElement` honors explicit preferred dimensions through editing and
clearing, while its default automatic sizing remains available.

`mods.inventory` reads the same immutable snapshot. It exposes optional integer
`offset` (0–4,096) and `limit` (1–128; default 64), returns total/returned counts
and `hasMore`, and reports an inactive pack explicitly. Unknown fields, strings,
fractional numbers and out-of-range pagination reject without coercion. Its
`core.capabilities` descriptor declares a client read-only operation over an
immutable snapshot, with no attachment or restoration action. Registration is
owned by the client endpoint lifecycle.

## Verification

Focused checks cover caller collection mutation, duplicate/oversized metadata,
repeat/stale cleanup, Fabric publication/unload, paginated common diagnostics,
invalid requests and descriptor metadata. The exact NeoForge pack integration
fixture forces a late publication failure against an existing inventory, then
verifies rollback and two subsequent activate/close cycles using the same
source registrations. This exercises the real pinned artifact/catalog path.

Local receipts in the inspection directory:

- `neoforge-inventory-checks.log` and `neoforge-inventory-final-build.log`.
- `neoforge-shared-inventory-debug-checks.log`.
- `neoforge-common-inventory-live.json` and
  `neoforge-common-inventory-capabilities.json`.
- `neoforge-inventory-menu-final.png/json` and its local OCR cross-check show the
  Mekanism version, partial support, visible title and Back button.

The final live navigation pass uses normal injected input: open Mod settings,
click the empty search field, enter `zzzz`, observe zero matches, clear the four
characters, observe the restored Mekanism entry, click Back and close the pause
menu. The final captures and local OCR receipts are
`neoforge-inventory-search-ready-*`, `neoforge-inventory-search-empty-*`,
`neoforge-inventory-search-cleared-*` and `neoforge-inventory-back.*`. The empty
field retains a hit area after clearing; focused sizing tests also cover parent
limits, background extent and default automatic text sizing.

`neoforge-shared-inventory-final-checks.log` records the final successful shared
inventory/Fabric unit checks, 24 GUI integration cases, exact-pack rollback/
unload fixture, saved capture pixel gate and structural guardrails. The baseline
was tightened to 361 accepted entries; no exception was added or raised.
Ordinary framebuffer capture was checked to omit optional geometry readback
fields. The live capability receipt advertises `mods.inventory` with its
read-only descriptor.

Both the original Fabric game and isolated NeoForge probe are joined and
render-ready at handoff. No presentation time/weather override is active. The
probe's observed pose `(1.1476067251749464,100,-2.4168063982451584)`, yaw
`7.399998`, pitch `20.19999` was preserved during the final UI checks; it was not
teleported back to the earlier fixture pose. The reference server and probe
remain running intentionally. The main Fabric world was not repacked, moved or
restarted.

These changes do not implement additional machine menus, special item models,
managed NeoForge server provisioning or a combined Fabric/NeoForge dedicated
server. They make the actual current activation visible through common data.
