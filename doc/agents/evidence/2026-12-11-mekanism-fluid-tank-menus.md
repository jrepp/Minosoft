<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: Fluid tank menus and container transfer controls

The NeoForge frontend now adapts all five pinned Mekanism fluid tank tiers into
shared MachineContainer state. ContainerTransferMode and its UI controls are
source-neutral; upstream packet identifiers and ordinals stay in the adapter.
Tank screens expose fluid storage, two machine slots, five equipment slots, and
fill/empty direction controls. Passive tanks expose no energy gauge, redstone
controls, or upgrade panel. Capacity requires synchronized tier configuration;
requests require the current owned menu and matching block. State changes wait
for source acknowledgment. Placement does not invent a facing property.

The opt-in reference helper exports a separate five-record `fluidTanks` corpus
alongside the existing 51 upgrade cases. It invokes the original registered menu
factory, preserving its 43-slot topology, four trackers and next/previous mode
commands (33/34). The initial observer used the wrong API package and failed in
an isolated authority; the corrected helper uses mekanism.api.fluid and produced
the accepted corpus. No partial export from that failed launch is accepted.

Raw evidence is retained under
`~/Library/Caches/Minosoft/modpacks/inspection/` with prefix
`neoforge-fluid-tank-`; original packet fixtures are in
`neoforge-fluid-tank-original-20261211/`. The acceptance JSON hashes the retained
files and records adoption and cleanup separately from fixture coverage.

## Validation and native evidence

All 198 integration checks across 53 classes passed, including original-packet
replay for five tiers and common-screen control/hit-target checks. Root tests
reported 3,351 tests, zero failures/errors, and 804 skips. Guardrails passed for
4,707 source files with 361 accepted-debt entries; no baseline tightening or
suppression was used for this change. The immutable distribution built
successfully. `git diff --check` passed before this documentation checkpoint.

On the isolated mixed Mekanism/Generators/Immersive Engineering reference,
native Basic Fluid Tank interaction transferred one water bucket into storage
(1,000/32,000 mB), exercised BOTH -> FILL_CONTAINERS -> EMPTY_CONTAINERS ->
FILL_CONTAINERS, and transferred the water back into the empty bucket. Native
output retrieval recovered exactly one water bucket. A fresh second window
retained FILL_CONTAINERS and empty storage. Screenshots and source block/entity
queries accompany the native summaries; this roundtrip is not inferred from
synthetic packet tests.

The owned fixture at (4,-60,3) was restored to air and verified. The seeded item
was removed after recovery was recorded, the probe inventory was verified empty,
advancements were revoked, and the actor returned to spawn. The probe client and
isolated authority exited; the authority had zero players before graceful stop
and the retired debug endpoint is unavailable.

## Adoption and remaining scope

The user Core+Generators trajectory `mekanism-solar-20261210` now runs client
25352, generation 9, using immutable distribution `fluid-tank-20261211` (main JAR
SHA-256 `8074e6561cf7d0f0dff042435ce9efd5e793eb6291a0df1d5c56c0b150f38fe9`).
Source authority 6148 was not restarted. Readiness confirms joined/render-ready.
All 16 occupied native inventory slots and complete source inventory match.
Ender inventory, position, UUID, health, experience, selected slot, game mode and
dimension also match across adoption. Rotation differs in both client and source
samples; full pose preservation is not established and camera state was not
subsequently overwritten. The separate Fabric island client 27900 remains alive
and was not mutated.

This is partial compatibility, not goal completion or human approval. The other
four tank tiers have original-packet coverage, not native bucket roundtrips.
World fluid-volume rendering, full equipment/slot-filter behavior, sided
automation, remaining machine/tool/module interfaces, broader IE adaptation,
arbitrary NeoForge execution and combined Fabric/NeoForge authority remain
unqualified or unfinished.
