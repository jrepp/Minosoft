<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: Precision Sawmill native menu and dual outputs

Mekanism recipe import already decoded `sawing`, but the source menu adapter
rejected `mekanism:precision_sawmill`. The shared machine container now receives
an explicit six-slot layout and the pinned source's fourteen-property schema.
The original NeoForge server remains the gameplay authority; no loader types or
source tracker ordinals enter the native screen.

## Exact source boundary

Pinned source revision `b66db9e2592b7f848b1379521926c3e17a965223`, release
10.5.20.41 on NeoForge 20.4.253 / Minecraft 1.20.4:

- `TileEntityPrecisionSawmill` extends `TileEntityProgressMachine`, with five
  tracked recipe errors. The secondary-output-space error precedes the final
  input-does-not-produce-output error. Progress and duration therefore occupy
  trackers 12/13, rather than 11/12 used by the three electric processors.
- Upgrade slots occupy source slots 0/1. Input, main output, secondary output
  and energy are slots 2/3/4/5. Both outputs use the shared remove-only policy.
- Security, redstone, four energy values and the shared exact joule quantum
  retain existing source semantics. Only the source adapter selects the extra
  error flag and shifted progress indices.
- The native presentation uses the existing machine screen, normal slot click
  pipeline and redstone controls. Output slots are spaced clear of the shared
  progress gauge. No Sawmill-specific renderer was added to the engine.

The common pack inventory now names the Precision Sawmill while retaining
partial availability. Its identity joins the existing exact interaction,
placement and mining registrations; this does not independently qualify
Sawmill survival acquisition or harvesting.

## Native recipe acceptance

The isolated original Core/Generators server on 25568 and seed 728104 was
retained. The main Fabric crescent island was untouched. Fixture position
`(-2,100,0)` was checked as air before a north-facing Sawmill was placed there.
One bookshelf and one redstone were granted into previously empty inventory
slots 16/17. No machine quantity or recipe output was injected.

Native clicks placed the bookshelf into input, then the redstone into the energy
slot. The synchronized menu showed 9,500 J at progress 10/200 and cost 50 J/tick.
Completion consumed exactly 10,000 J and produced six oak planks and three books
in separate slots, with input, energy slot and progress empty/zero. This matches
the pinned `SawingRecipeProvider` bookshelf recipe with secondary chance 1.0.
Native clicks collected each output separately into inventory slots 16/17;
source NBT confirmed both results and the empty machine. This is real server
processing and client interaction, distinct from a packet fixture.

The first native capture exposed a small primary-output/progress overlap.
The final layout moves both outputs right to leave a clear gap. Initial behavior
receipts are retained; the final-build framebuffer is the visual acceptance.

## Rejoin and restoration

After save/flush and normal client restart onto the final layout, source inventory
and empty Sawmill NBT were byte-exact against the collected-output receipt. The
native menu reopened synchronized. Its final framebuffer was inspected, and a
Java ImageIO probe passed all 40 slot-border checks plus the clear gap between
progress and primary output. Python image probing was unavailable because Pillow
was absent; no dependency was installed. This is client-rejoin acceptance, not
a full server restart.

Afterward the menu was closed, the six test planks and three books were removed
from their previously empty slots, and the temporary Sawmill position returned
to air. Original inventory and all three pre-existing machine NBT records were
byte-exact against the original receipt. Player pose, health, mode, noon, weather,
presentation and shader invariants matched. The updated source client remains
joined/render-ready (parent 26720, JVM 27694); the unchanged creative island is
also ready (parent 27771, JVM 27900). External
`neoforge-sawmill-acceptance.json` records the assertions.

## Automated verification

The existing three-processor integration test now also runs for the Sawmill.
It checks the six-slot layout, both remove-only outputs, exact fourteen trackers,
secondary error updates without changing progress, partial preload, wrong context,
invalid progress rollback, fractional energy, security, redstone requests,
missing/disconnected context, stale windows and repeated registration cleanup.
The first compile used incorrect layout property names in the new assertion;
those were corrected, and all four configured cases then passed. The final
configured machine/pack run passed all 15 cases with no skips or failures. The
root suite passed 2,500 cases, with 804 skips and no failures/errors (3,304 total).
Structural guardrails retain the existing 361-debt baseline; four matrices,
40 rows and 43 pins pass. No compliance status was upgraded to complete.

Raw evidence is in the external modpack inspection store under
`neoforge-sawmill-`. Fixture screenshots and packet tests do not establish other
machines, cable networks or second-mod interoperability. Upgrade, item-side,
eject/security controls and exact upstream Sawmill model/animation parity remain
unqualified. Overall NeoForge/Mekanism support remains partial.
