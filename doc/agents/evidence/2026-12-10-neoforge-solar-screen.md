<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Solar Generator native screen checkpoint

LOADOUT-7, extending the [two-module reference lane](2026-12-10-neoforge-generators.md).
This is partial adaptation of the exact pinned Mekanism/Generators 10.5.20.41
artifacts on Minecraft 1.20.4 / NeoForge 20.4.253. It does not establish arbitrary
NeoForge execution or complete Mekanism compatibility.

## Boundary and source contract

`NeoForgeMachineAdapter` now opens the Solar Generator through the same native
`MachineContainer` and `MachineContainerScreen` as the three electric processors.
The source edge decodes the exact eight upstream trackers: security frequency,
security mode, redstone mode, last energy received, stored energy, sees-sun,
maximum output and production. Rates and storage retain four decimal places in
joules. Optional production/maximum-output fields belong to the shared screen
snapshot; the renderer has no NeoForge or Mekanism branch and shows no recipe
progress for the Solar screen.

`MekanismMachinePropertyState` shares bounded, schema-specific tracker decoding
with the three processors. A complete candidate validates before revision/state
publication. Invalid types, duplicate indices, fraction-before-whole, invalid
fractions, trailing bytes and out-of-capacity state reject without replacing the
last accepted complete snapshot. Initial partial tracker records do not publish
a synchronized screen until all required fields arrive.

Solar capacity is read from the session's synchronized
`Mekanism/generator-storage.toml`, not a local default. The exact quoted decimal
is bounded to four fractional digits and checked scaled-long range; zero,
negative, duplicate, missing and oversized input rejects. Config state is owned
by the pack generation and cleared on close. Missing config prevents opening
before the native container is published.

Upstream Solar has MUFFLING_ONLY upgrade support. Its two virtual upgrade slots
precede the energy slot: machine count 3, visible energy ID 2, player hotbar 0
at wire index 30. Hidden upgrade controls are not implemented. The shared native
container seeds its player section from the already synchronized player inventory
when opening; later authoritative menu packets still replace those values.
The independent 39-slot packet fixture verifies the offset and overwrite.

## Live acceptance

The separate `mekanism-solar-20261210` trajectory joined the matching isolated
world `mekanism-generators-reference` at 127.0.0.1:25568. It retained the
two-module catalog fingerprint
`149c59301512a2d15b75fdb5be83b9ad557ada2455740043b72ade95ae8e46a1`.
The main Fabric game and original core-only reference world were preserved.
At (0.5,100,-3.5), yaw 0, pitch 4, native right-click opened the Solar at
(0,101,0). Initial screen and upstream inventory both showed one ingot in
hotbar 0 and one empty energy tablet in hotbar 1. Stored capacity was 96,000 J.
A full idle buffer correctly reported production zero while sees-sun remained
true; production is actual production, not potential insolation.

Native mouse clicks inserted the tablet into energy slot 2. The screen reported
44.3950 J/t production and 88.7900 J/t maximum output; upstream NBT independently
showed the tablet accumulating energy and leaving the player inventory.
A temporary stone cover at (0,102,0), placed only after checking air, caused
sees-sun false and production zero. Removing that owned cover restored sees-sun
and 44.3950 J/t. Native clicks returned the tablet to hotbar 1. Upstream saved
inventory contained exactly the original ingot and one tablet with
107,631.4900 J. The energy slot was empty again. These snapshots were taken at
different live ticks and are not a new exact conservation assertion.

The refreshed ladder prepared immutable view
`042d2a4f3233eaa9c34a77820f13b4a54ac241611a2e981a5e481a3a21c5441f`.
Normal managed stop/rejoin retained both items and the tablet's exact stored
energy. The rejoined native Solar screen again displayed both player items,
the 96,000 J refilled generator and synchronized output rate. Both mod entries
remain explicitly partial in `mods.inventory`. The current two-module model
audit lists 19 unresolved special item renderers (18 core plus Wind Generator).

The cover was removed and the world saved/flushed. Server daylight/weather
cycles intentionally remain frozen at clear noon for this isolated acceptance
world; no client presentation override is active. The actor remains aimed at
the Solar screen, pitch 4. Earlier server restart/conservation evidence remains
in the two-module reference report; this screen pass does not repeat it.

## Verification and evidence limits

Java 25 tests cover strict config parsing, missing-config rollback, the exact
Solar tracker schema, partial/full publication, duplicate/over-capacity rollback,
fractional updates, native inventory seeding/authoritative replacement, stale
windows and owned cleanup. The three electric processor fixtures, two-module
activation and retained-screen geometry checks cover the shared decoder/UI path.
Direct PNG acceptance checks five Solar captures, all 185 visible slot borders,
title, inventory and both rate labels. The existing 37 processor captures retain
their separate 1,443 slot checks. Focused checks pass, as do the Fabric registry
bridge, core-only activation/rollback and original recipe packet regressions.
Structural guardrails pass with 361 accepted-debt entries and 40 compliance rows
covering 43 pinned artifacts; no baseline increase was made.

Local receipts remain outside source under the modpack store's `inspection/`:
`neoforge-solar-native-{initial,charging,covered,uncovered,returned}.png`,
matching tracker JSON/server text, `neoforge-solar-inventory-checks.log` and
`neoforge-solar-final-checks.log`. Early `screen-full` and `screen-layout` captures
were diagnostic candidates with incorrect slot count or incomplete initial
inventory; they are excluded from accepted inventory/PNG evidence.

Remaining work includes other generator menus, upgrade/configuration controls,
special item models, native atomic energy transactions and cross-mod energy
interoperability, obtain/place/break/drop fidelity, sided item automation and
managed NeoForge server provisioning. The charged tablet uses upstream server
authority; it does not prove a native energy implementation.
