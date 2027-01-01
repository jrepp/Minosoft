<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Energy cube menu checkpoint

LOADOUT-7, extending [cube world models](2026-12-10-neoforge-energy-cube-world.md).
All five cube tiers now normalize into the shared native machine container,
including both energy item slots and the armor/offhand sidebar. Compatibility
remains partial; this checkpoint does not qualify the rest of Mekanism.

## Boundaries

`MachineGaugeState`, `MachineScreenSnapshot` energy rates and `GaugeElement`
carry nonnegative, bounded 128-bit integers. Ratios use decimal division before
conversion to a display fraction. `MachineContainerScreen` displays compact
quantity labels and an exact decimal gauge tooltip. Common code has no Mekanism
tracker indices or tier configuration keys. Existing processor and solar energy
gauges use the same representation; unrelated numeric property metadata remains
signed 64-bit.

`MachineEquipmentSlot` extends the common layout with at most five explicitly
mapped equipment slots. Native slot actions, server inventory updates and the
player equipment inventory share those mappings. Ordinary 36-slot inventory
mapping remains unchanged. The screen derives a sidebar from the layout.

At the NeoForge edge, `MekanismEnergyCubeConfigurations` reads the synchronized
`Mekanism/tiers.toml` energy cube storage/output values. Parsing rejects duplicate
keys, wrong types, missing tiers, nonpositive values and quantities outside the
source unsigned maximum, with bounded bytes, nesting and strings. Missing config
prevents menu construction; it does not substitute guessed default capacities.

`MekanismEnergyCubeProperties` translates the exact five source trackers:
security owner, security mode, redstone mode, last input and stored energy.
Source cubes use a basic energy container, not the processors' upgrade-bearing
machine energy container. The shared `mekanism:energy_cube` menu derives its tier
from the actual host block. Its 43 slots are two machine, 36 player and five
equipment slots. Source interaction declarations cover all five cube blocks,
avoiding a duplicate offhand open.

Grounding uses Mekanism source revision
`b66db9e2592b7f848b1379521926c3e17a965223`: `TileEntityEnergyCube`,
`TileEntityMekanism.addContainerTrackers`, `MekanismContainerTypes`,
`ContainerTypeDeferredRegister` and `TierConfig`. Artifact/catalog identities
remain those of the [Generators checkpoint](2026-12-10-neoforge-generators.md).

## Verification

Unit tests exercise full-width gauge fractions, invalid bounds/rates and strict
tier parsing, including the minimum 0.0001 J and source unsigned maximum.
`NeoForgeEnergyCubeMenuIntegrationTest` exercises all five tiers, full-width wire
values, five trackers, all 43 slot mappings, equipment updates/removal, offhand
swap, malformed tracker rejection and context/config failures. Processor,
solar, GUI-cache and core/two-module activation regressions pass on Java 25.

The isolated original server on port 25568 supplied live authoritative behavior.
At (-1,100,0), the owned basic cube accepted an energy tablet through ordinary
native clicks in slot 0. The server moved exactly 107631.4900 J from tablet to
cube. A saved client stop/install/rejoin retained that cube energy and the empty
tablet. Moving the tablet into slot 1 returned all 107631.4900 J. The empty cube
has neither machine item slot occupied; all sixteen player inventory items
match the earlier canonical receipt byte for byte. No energy NBT was injected
for this conservation test.

A separate, temporary creative cube fixture at (-2,100,0) was conditionally
placed into air with explicit original-server NBT. Its native menu reported
stored energy, capacity and output exactly 18446744073709551615.9999 J. Its bar
was full without overflow. This was a configured fixture, not survival obtaining
or native placement evidence. No items were transferred through it. It was
conditionally removed and a native block sample confirmed air afterward.

`MekanismEnergyCubeMenuCaptureIntegrationTest` checks normal 1928x1118 framebuffer
captures: 43 slot borders, title/rate/quantity/inventory text, the input label
clear of the discharge slot, a small charged fill, empty returned fill and full
creative fill. Old captures before the label alignment correction are excluded.
Visual inspection confirms readable labels and the equipment sidebar. These
are bounded native-view checks, not upstream pixel parity or human approval.
A solar menu control still reports 96000 J storage and 88.79 J/t maximum output.

The installed client generation is `client-46726-1-fc256c89`, trajectory
`mekanism-solar-20261210`. Final pose is (0.5,100,-3.5), yaw 0, pitch 4, with
native menus closed and no time/weather override. The owned basic cube remains
empty with its default side configuration. The separate main Fabric island is
preserved. Out-of-source evidence is under `inspection/neoforge-energy-cube-menu-*`:
tracker/server receipts, inventory comparison, charged rejoin, captures, test,
install/launch and guardrail logs. Guardrail debt remains 361 entries.

## Still open

World core animation is covered by the subsequent [core checkpoint](2026-12-10-neoforge-energy-cube-core.md).
Cube configuration/security/redstone controls, item-core animation,
emissive/color-atlas parity and fluid-logged rendering remain incomplete.
Only the three processor menus, solar and cube main storage/charging menus are
adapted. Nine other specialized item models remain unresolved. Broad gameplay,
native survival placement/mining/drops, engine-owned cross-mod energy transfer
and consolidation with the main Fabric stack remain separate acceptance gates.
