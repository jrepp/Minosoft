<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: native Wind Generator menu

Wind Generator now has an owned native machine container and screen through the
same NeoForge edge as the [Solar](2026-12-10-neoforge-solar-screen.md),
[Advanced Solar](2026-12-10-neoforge-advanced-solar.md) and
[Heat](2026-12-10-neoforge-heat-generator.md) generators. Its menu previously
rejected opening. Loader-specific tracker IDs, config keys and fixed-point wire
representation remain inside the exact source adapter.

## Source and host meaning

Pinned source b66db9e2592b7f848b1379521926c3e17a965223 appends a dimensionless
FloatingLong wind multiplier and dimension-blacklist flag to five base trackers:
access record, security mode, redstone mode, last received energy and stored
energy. The shared bounded decoder distinguishes FIXED_DECIMAL from ENERGY,
while both use the same source wire codec and full/fraction update rules.
Complete candidates validate before accepted tracker state changes.

MekanismWindConfigurations owns synchronized generator-storage.toml and
generators.toml data per session. Both are required before opening; neither
client defaults nor the item's dimension policy substitute for them. Storage,
windGenerationMin and generationMax retain exact unsigned quantities with four
fractional digits. Maximum output is twice generationMax with source saturation.
Potential power multiplies the base rate by the received multiplier, truncates
to four fractional digits and saturates at the unsigned FloatingLong maximum.
The adapter does not recompute the server's height, sky or climate rules.
Blacklisted dimensions report zero potential.

MachineScreenSnapshot now has an optional bounded energyPotentialPerTick field,
separate from actual production and received energy. The native screen labels
this rate Potential, rather than claiming it is measured production. A full
store or redstone-disabled generator can retain nonzero potential. The source
Wind GUI's main power reading has this same pre-activation meaning. Other
machines keep their existing production/input labels. Shared model validation
rejects negative or greater-than-128-bit potential rates. No source loader type
enters screen logic.

Wind has two hidden muffling upgrade slots and one visible energy slot, using
the existing Solar layout. Its base block joins owned placement/interaction
contributions, now thirteen supported interactive blocks. Facing prediction is
covered; complete bounding construction, survival placement and drops are not
established by those CPU checks.

## Verification

Java 25 unit suite: 3,288 cases, 2,484 passed, 804 explicit optional skips and no
failures. Ten configured integration cases pass without skips: two Wind cases,
original Solar, Advanced Solar, two Heat cases, three original two-module
preparation/ownership cases and placement. Wind coverage includes both required
configs, missing limits, rejected malformed/duplicate/oversized input, unsigned
maximum and source saturation, fractional truncation, seven tracker identities,
partial fractional updates, blacklist behavior, native slot layout, malformed
packet rollback and owned close. The broad unit suite preserves existing host
and renderer behavior. Guardrails cover 4,548 source files, unchanged 361 accepted
debts, four compliance matrices, 40 rows and 43 pinned artifacts.

## Native original-server acceptance

The updated normal client joins the original Core/Generators authority at 25568,
trajectory mekanism-solar-20261210, actor NeoForgeSolar. All 24 registries,
29,360 states and ten configs negotiate without failure. Explicit temporary base
blocks occupy verified air: Wind at (6,100,0), Smelter below at (6,99,0), plus a
standing block at (6,99,-4). These are command-created source fixtures, not a
native placement or bounding-block construction qualification. No energy or
progress was injected. Native interaction opens the Wind menu and shows
200,000 J capacity, 960 J/t maximum output and 153.3360 J/t potential. Original
server NBT independently records generated energy and a full 20,000 J receiver.

A temporary stone cover above the source sky check at (6,105,0) reduces potential
to zero and deactivates generation. Native clicks insert a newly granted empty
tablet; exactly 44,401.1200 J moves from generator storage into that tablet,
leaving generator storage zero. Removing the cover restores 153.3360 J/t
potential and tablet charging. Native HIGH mode stops generation/export while
potential stays nonzero, demonstrating the distinct field's meaning. The tablet
is returned to inventory with 115,702.3600 J. Native clicks insert one granted raw
iron into the receiver, produce one iron ingot, and collect it. Receiver storage
falls from 20,000 to 10,000 J: exactly 10,000 J recipe cost.

Framebuffers show the native Wind screen, rates, energy and temporary contents.
They establish consumer behavior, not upstream screen/shader pixel parity,
performance, human approval or complete world rotor rendering.

Client rejoin preserves complete authoritative fixture and player-inventory NBT
byte-for-byte: HIGH mode, the charged tablet, collected ingot and the receiver's
remaining 10,000 J. The newly synchronized client reopens Wind with the same
capacity, output and nonzero potential, and no invented actual production rate.
This is client rejoin, not a new server-restart/disk-persistence qualification.
The test client stopped without errors in its recorded shutdown interval.

Cleanup removes only the two granted test items, both source fixtures and the
standing block. All eight fixture/sky-check/cover positions are air. Original
full inventory and three original block NBT responses match exactly. Player
pose, health/mode, dimension, frozen clear noon, presentation overrides and shader
state match. No server configuration changed. The native menu is closed and the
updated final client is joined/render ready (parent 86942, JVM 89062). The separate
grounded Fabric crescent island remains ready on its original parent 27771 /
JVM 27900. New document links, changed-file whitespace and guardrails pass.

Raw local evidence uses the inspection-cache prefix neoforge-wind-. Support remains
PARTIAL; source world rotor rendering, full upstream screen/shader parity,
acquisition/crafting, security/upgrades, further machines and cross-mod electrical
interoperation remain open in the [backlog](../backlog/loader-neutral-mod-adaptation.md).

## Later world rendering

The [world checkpoint](2026-12-10-neoforge-wind-world.md) advances the earlier
world-rotor gap using original geometry and native skeletal lighting/transforms.
Broader upstream shader/material parity remains partial.
