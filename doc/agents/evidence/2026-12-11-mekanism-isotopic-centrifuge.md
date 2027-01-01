<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Isotopic Centrifuge native power and chemical conversion

LOADOUT-7 remains partial. The Isotopic Centrifuge now opens the existing native
machine screen with chemical buffers, exact electrical storage and measured
consumption, security, redstone, sided ports and original upgrades. Behavior
still executes on the matching original NeoForge authority; this adds no local
machine simulation or combined Fabric/NeoForge authority.

The pinned original remains Mekanism 10.5.20.41, source commit
`b66db9e2592b7f848b1379521926c3e17a965223`, artifact SHA-256
`f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32`.
The optional reference helper observes detached original menus and serializers.
Its seeded snapshots are distinct from the native gameplay boundaries below.

## Shared contracts and original state

`MekanismCentrifugeProperties` decodes fifteen original trackers: access,
security, redstone, two gas stores, four electrical values, five errors and
measured energy used. The two chemical stores each hold 10,000 units. There is
no recipe-progress tracker; no fabricated progress is exposed. Actual measured
consumption populates the existing common energyConsumptionPerTick field, so
the shared screen displays 200 J/t, 400 J/t or zero from authoritative data.
Energy retains the existing exact four-decimal joule domain.

Real source slots 2/3/4 represent input container, output container and power
item; hidden upgrade slots remain 0/1. The source power slot's y=14 is moved to
native y=18 to respect the shared header boundary without altering its identity.
Native placement creates the root plus source-owned upper bounding block, and
interaction through the upper block opens the root menu.

The common immutable configurableSides mask now also reaches electrical port
normalization. The Centrifuge's energy, item and gas top sides are fixed off;
contradictory enabled state is rejected before publication and commands are
blocked before transmission. Existing devices retain all-six defaults unless
explicitly restricted. The adapter-owned NON_TOP_SIDES constant serves both
Centrifuge and Solar Neutron Activator; screens contain no source-name branch.

Gas input routing permits input and output in the source's SlotInfo policy.
Actual radioactive extraction remains conditionally enforced by the original
authority; a configured route is not a promise that every contained gas can be
extracted. Native acceptance here uses the original nonradioactive uranium
hexafluoride to fissile fuel recipe, one unit to one unit. Radioactive waste and
plutonium paths are not claimed by these native checks.

Original ejection subscription order is GAS, ITEM, ENERGY, with only gas/item
controllable. Speed and energy upgrades allow eight each, muffling one; gas and
filter upgrades are not exposed. Existing owned commands, subscriptions and
native inventory actions are reused.

## Automated validation

Three integration tests replay original tracker/slot layouts, exact stored and
measured energy, the valid 111/222 chemical seed, bounded chemical failures with
accepted-state preservation, source upgrade counts/types, nine item/gas route
states, thirty exact allowed side commands, six blocked item/gas top commands
and three blocked energy-top commands. They verify both controllable ejection
commands, rejected electrical ejection, contradictory fixed sides across all
three domains, persisted port masks, owned retirement and native slot routing.
Shared UI checks verify fixed-side buttons and powered state. Native checks
exercise ports-before-upgrades; fixture command replay exercises the opposite
subscription order. The selected original fixture set contains 77 referenced
packets plus its original complete source manifest.

An initial layout check failed because the imported y=14 power slot violated
the shared header bound; native placement changed to y=18, preserving source ID.
Original route fixtures also establish that gas INPUT's configured permission
includes output; the final adapter follows the original declaration rather than
assuming input-only from the recipe direction. These findings do not weaken the
common bounds or authorize local resource execution.

Java 25 checks pass: 287 integration tests in 85 classes without skips; 3,365
root tests in 383 classes with 804 optional skips; 116 launcher tests in 23
classes without skips. No failures/errors. `installDist`, reference-helper build
and guardrails pass. Guardrails cover 4,791 source files, unchanged 361 accepted
debt entries, four compliance matrices, 41 rows and 46 pinned artifacts.

## Native processing and conservation

The isolated Core+Generators+Immersive Engineering authority uses 25570/25580.
Client generation 66 places the Centrifuge natively and supplies its input
through a portable tank created by the original loot function. A temporary
source tank provides the 1,000-unit input boundary and is removed after copying
its contents into that item. No arbitrary `/give` attachment data is relied on.

Disabling the native back energy port blocks charging for twenty ticks despite
an adjacent 100,000 J power fixture. Enabling it transfers exactly 4,000 J in one
tick, leaving 96,000 J in the cube. Disabling it again isolates the process budget.
The temporary cube is source-created test power, not native placement evidence.

Generation 67 uses the final tested binary with the typed consumption display.
Native controls and verified source-clock intervals establish:

| Operation | Input / output change | Exact combined energy cost |
| --- | --- | --- |
| Five baseline ticks | 1,000 to 995 input; five output | 1,000 J, measured 200 J/t |
| Twenty HIGH ticks without signal | No chemical change | 0 J, measured zero |
| Gas auto-output OFF with front receiver | Five units stay in root | 0 J |
| Auto-output ON for one tick | All five transfer to receiver | 0 J |
| Install speed 1, energy 2, muffling 1 under HIGH | No conversion | 0 J |
| Five upgraded enabled ticks | 995 to 985 input; ten new output | 2,000 J, measured 400 J/t |

Two energy upgrades raise the original 80,000 J capacity to exactly 142,264 J.
The one-speed/two-energy combination performs two operations per tick at 200 J
per operation, rather than manufacturing progress for this immediate converter.
After both measured processing intervals, source storage totals 97,000 J:
1,000 J in the machine plus 96,000 J in the isolated cube.

## Restart, recovery and restoration

The frozen-clock persistence finding from the Activator checkpoint is handled
explicitly: source autosave is suspended across the final native previous/next
mode edits, the dirty chunk is flushed, and autosave is restored before stop.
This qualifies a controlled save boundary; it does not claim that arbitrary
same-tick edits survive an autosave racing between them.

Stopped Anvil confirms HIGH, both chemical stores, original 1/2/1 upgrade counts,
energy and all three top-side restrictions before restart. Client generation
68 rejoins the same final binary. Ten relevant fields compare exactly across
root, upper, cube and receiver blocks; eleven actor fields also match. Native
storage, capacity, measured consumption, upgrades, security, redstone and port
state compare exactly. A framebuffer verifier finds all 41 real machine,
upgrade and player slot borders with 1,088 matching pixels each; captures are
also inspected. This is functional evidence, not rendering parity/performance.

Native insertion of the recovered empty tank into output slot 3 retrieves all
ten stored fuel units. Native removal recovers speed 1, energy 2 and muffling 1.
The capacity returns to 80,000 J with no stored-energy clamp because the machine
holds only 1,000 J. Final chemical accounting is 985 uranium hexafluoride + five
receiver fuel + ten portable fuel = 1,000 units, with 97,000 J still stored.

All isolated clients, authorities and endpoints are retired. Five original air
cells are restored. Cleanup explicitly discards the remaining owned 1,000
chemical units and 97,000 J, separately from the 3,000 J measured consumption.
Eleven actor fields and stopped player NBT match the original pose, inventory
and selected slot. The resource profile is byte-identical. Source general
configuration SHA-256 remains
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.
No source time/weather/cycle configuration or client presentation-time override
is introduced by this checkpoint; source autosave is restored.

The final immutable distribution is
`build/install/minosoft-hot-reload/centrifuge-final-20261211`, main JAR SHA-256
`0346ce62d71a33da9080ee0a867af68006e26842525114d8a8872c2023a74b4c`.

Main client 37701/generation 35 adopts the final distribution while authority
22166 and the original Fabric client 27900/authority 27807 remain running. A
fresh before/after comparison preserves sixteen occupied inventory slots,
eleven source account fields and native pose exactly. Content checks report
zero missing asset-file lookups and 2,822 recipes, including forty generated
food declarations. The main reference helper remains unchanged; these counts
are not evidence of complete mod compatibility.

Evidence prefix `neoforge-centrifuge-` is retained under
`~/Library/Caches/Minosoft/modpacks/inspection/`; the acceptance receipt indexes
source fixtures, native boundaries, tests, restart and restoration.
`MINOSOFT_CENTRIFUGE_FIXTURES` selects the original snapshots for replay.
Radioactive extraction/processing, all upgrade combinations, sound parity,
other machines, reactors/multiblocks, tools/modules, remaining renderers, local
simulation and combined authority remain open. Full-goal completion and human
approval remain false.
