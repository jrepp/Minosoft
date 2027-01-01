<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Solar Neutron Activator native processing and fixed ports

LOADOUT-7 remains partial. The Solar Neutron Activator now uses the shared
native machine screen, chemical storage, security, redstone and port controls.
Original NeoForge behavior remains on the remote authority; this checkpoint
adds no local machine simulation and makes no full Mekanism compatibility claim.

The pinned original is Mekanism 10.5.20.41, source commit
`b66db9e2592b7f848b1379521926c3e17a965223`, artifact SHA-256
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
The reference helper observes original menus/serializers through the existing
opt-in fixture export; seeded observations are distinct from native evidence.

## Source normalization and shared boundaries

`MekanismSolarActivationProperties` decodes eight original trackers: access,
security, redstone, two gas stores and three errors. Each gas store holds at
most 10,000 units. The source has no electrical container, upgrade component
or recipe-progress tracker; all remain absent in common state. Replicated root
block activity supplies the existing independent operating field. The source's
visible active flag can remain true after processing stops because its block
deactivation delay is preserved. It is not an instantaneous production meter.

`MekanismMachineProperties.refresh` generalizes the existing Bio Generator
activity refresh; the observer covers both devices without a screen-side loader
branch. The two real source inventory slots keep IDs 0/1 and ordinary native
inventory actions, alongside 36 player slots. Source-owned upper bounding-block
interaction opens the root menu, and native placement creates both blocks.

The common immutable `MachinePortConfiguration.configurableSides` mask defaults
to all six sides. Source adaptation disables the Activator's top side for both
item and gas domains, rejects contradictory enabled fixed-side state, blocks
commands before transmission and disables all three native top-row controls.
Gas input permits both insertion and extraction, matching the original source;
item input retains its own permissions. Original gas/item ejection order is
preserved. Debug port summaries expose the same configurable flag.

## Automated checks

Four integration tests replay the original eight trackers, 38 slots, independent
activity, bounded chemical rollback, rejected electrical state, eight route
states, 30 exact allowed side commands, six rejected top-side commands, two
original ejection commands, immutable masks, owned retirement and native GUI
hit routing. The session fixture parents its event master to GlobalEventMaster,
as production does, so root-block activity actually reaches the observer.

Java 25 checks pass: 284 integration tests in 84 classes without skips; 3,365
root tests in 383 classes with 804 optional skips; 116 launcher tests in 23
classes without skips. No failures/errors. `installDist`, reference-helper build
and guardrails pass. Guardrails cover 4,789 sources and unchanged 361 accepted
debt entries; four compliance matrices cover 41 rows and 46 pinned artifacts.

Initial seed failures remain as evidence: nonexistent gas IDs resolve to the
registry empty default, and deuterium is rejected by the original input tank.
The actual recipe is `mekanismgenerators:activating/tritium`: one lithium to one
tritium. The corrected helper checks registry membership before using valid
lithium and `mekanismgenerators:tritium`, with 111/222 seeded serializer units.
The selected fixture directory retains all 62 referenced packet files and the
unmodified complete source manifest. An inventory-note length failure was fixed
by splitting notes within the existing 512-character/eight-note bounds.

## Native source authority

The isolated Core+Generators+Immersive Engineering lane on 25570/25580 supplies
native evidence; its helper is observational. Client generation 63 places and
opens the Activator through its upper bounding block. Source clock queries
confirm each requested tick interval has completed. Daylight/weather cycles are
temporarily held, with actual source noon and clear weather in Plains.

A `/give` item carrying apparently correct attachment NBT is rejected by the
original gas slot. That fixture is discarded. A tank produced by Mekanism's own
loot function from a temporary source tank is accepted through ordinary native
inventory clicks and supplies 1,000 lithium. The temporary source tank is then
removed. This qualifies source-created attachments, not arbitrary `/give` NBT.

| Native boundary | Lithium | Tritium in machine | Result |
| --- | --- | --- | --- |
| Filled input, HIGH without signal | 1,000 | 0 | Held |
| Two clear noon ticks | 888 | 112 | 56 operations per tick |
| Twenty ticks beneath owned roof | 888 | 112 | No conversion |
| Twenty night ticks after roof removal | 888 | 112 | No conversion |
| Two further clear noon ticks | 776 | 224 | Conversion resumes |
| Twenty HIGH ticks | 776 | 224 | Conversion stops; active block flag still delayed |
| Forty-one further HIGH ticks | 776 | 224 | Delayed visible activity clears |

Native gas auto-output OFF holds 224 tritium despite a compatible front
receiver; ON transfers all 224 in one tick. One further enabled noon tick makes
56 tritium. Production and auto-output are held, an empty tank is inserted in
native output slot 1, and all 56 are recovered in that portable item. The
measured total is 720 lithium + 224 receiver tritium + 56 portable tritium = 1,000.

## Frozen-clock persistence finding and qualified restart

The first stopped Anvil check catches a redstone mismatch: live HIGH becomes
saved IGNORED while quantities and gas auto-output persist. Two previous/next
edits on the same frozen game tick allow a save between edits, after which the
original once-per-game-tick markForSave suppresses the final dirty mark. This
failed boundary is retained, rather than treated as successful persistence.

On the first restart, three source startup ticks convert another 168 lithium;
all chemical matter is still accounted. Source night and a fresh settled tick
then precede one final native HIGH edit. Stopped Anvil confirms HIGH before a
second restart. The qualified restart into generation 65 compares eight
relevant fields across root, upper and receiver blocks, eleven actor fields,
and common chemical/security/port/activity state exactly. Final quantities are
552 lithium + 168 root tritium + 224 receiver tritium + 56 portable tritium =
1,000. Fixed top-side masks remain disabled. A framebuffer verifier finds all
38 slot borders, each with 1,088 matching pixels; captures are also inspected.
This is native functional evidence, not renderer parity or performance evidence.

## Restoration, adoption and limits

The isolated fixture cells return to their four original air states. Cleanup
explicitly discards the final 1,000 owned chemical units above. Actor restoration
compares eleven source fields and stopped player NBT. The resource profile is
byte-identical. Source general configuration SHA-256 stays
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.
Original absolute day time, daylight/weather rules and visible rain/thunder
are restored; weather timer durations are not byte-exact. No client time or
weather override is used. All isolated clients/authorities and their endpoints
are retired after validation.

The tested immutable distribution is
`build/install/minosoft-hot-reload/solar-activation-final-20261211`, main JAR
SHA-256 `2a3bb058545e0d574bf0bdac2ef328dd7e2b09fad778290e6d367dc14bad202b`.
Main generation 34 adopts it with a fresh before/after comparison of sixteen
occupied inventory slots, eleven source account fields and native pose. Main
authority 22166, its existing helper and the original Fabric lane remain running.
Content checks retain 2,822 recipes, including forty food declarations, and zero
missing asset-file lookups. These counts do not establish complete behavior.

Evidence prefix `neoforge-solar-activation-` lives under
`~/Library/Caches/Minosoft/modpacks/inspection/`; the acceptance receipt indexes
checks, native boundaries, failed attempts and restoration.
`MINOSOFT_SOLAR_ACTIVATION_FIXTURES` selects the corrected original fixture set.
Rain-rate acceptance, other biome rates, fractional production, all drop/item
attachment paths, other machines, multiblocks/reactors, tools/modules, remaining
renderers, local simulation and combined Fabric/NeoForge authority remain open.
Full-goal completion and human approval remain false.
