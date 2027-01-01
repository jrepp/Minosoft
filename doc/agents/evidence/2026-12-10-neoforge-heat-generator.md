<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: native Heat Generator fluid, thermal and power support

The pinned Heat Generator menu previously rejected opening. It now uses a native
four-slot container (two hidden upgrade slots, fuel 2, energy item 3), replicated
fluid and electrical state, a thermal panel and the shared redstone controls.
This extends the [Solar screen](2026-12-10-neoforge-solar-screen.md),
[redstone controls](2026-12-10-neoforge-redstone-control.md) and
[energy ports](2026-12-10-neoforge-energy-ports.md).

## Source translation and host contracts

`MachineThermalState` represents Kelvin temperature and signed Kelvin-per-tick
transfer/environment rates. Values must be finite; absolute temperature cannot
be negative. These readings are distinct from electrical storage and fluid
quantities. `MachineEnvironmentPanel` consumes this host state and the existing
`MachineTankState`, without source classes or channel IDs. Compact thermal labels
and locale-independent four-significant-digit formatting keep tiny rates within
the panel. Native capture caught and corrected an earlier label overflow.

`MekanismHeatProperties` translates eleven exact trackers from pinned source
b66db9e2592b7f848b1379521926c3e17a965223:

| Index | Source meaning |
| --- | --- |
| 0–2 | Security record/mode and redstone mode |
| 3 | Fluid stack, or an incremental fluid amount |
| 4–5 | Stored heat and heat capacity |
| 6–7 | Last energy received and stored electrical energy |
| 8 | Produced electrical energy per tick |
| 9–10 | Adjacent and environmental temperature transfer rates |

The source edge converts heat/capacity into Kelvin. The source heat-capacitor
capacity must be at least one. Floating point fields reject non-finite values;
complete updates validate before replacing accepted state. Electrical quantities
retain exact ten-thousandths of a Joule. Fluids retain their remote registry ID
mapping and integer millibucket quantity. NeoForge 20.4.253's source
`IFriendlyByteBufExtension.readFluidStack` supplies a strict presence byte before
the raw FluidStack payload; incremental amounts require a previously known type.
The existing recipe raw-stack decoder is reused after that source envelope.

`MekanismHeatConfigurations` owns session configuration from both synchronized
storage and generator files. Missing settings block opening; no client default
substitutes. Tank capacity, energy capacity and the source's doubled maximum
output derive from those files. Exact source FloatingLong saturation is applied
to the output calculation. Defaults on this reference server are 24,000 mB,
160,000 J and 1,020 J/t maximum output, respectively. Duplicate, malformed,
negative, oversized and unrepresentable values reject before publication.

The existing Solar constructor/callback form is preserved. The normal pack loader
provides typed generator limits for both Solar and Heat, and its user-visible
support notes now include the qualified Heat surface, redstone and cube ports.
Inventory/held cube cores still remain explicitly unavailable.
Placement, mining and interaction declarations recognize Heat. Fluid logging
uses the declared property schema, covering Heat as well as cubes; source liquids
log and flowing liquids do not. This adds one supported block to the previous ten.

## Verification

Java 25 default unit suite: 3,280 cases, 2,476 passed, 804 explicit optional skips,
no failures. Ten configured integration cases pass with no skips: Heat tracker
and config tests, placement, three processors, Solar, Infuser, cube menu and
ports. Tests cover finite thermal values and signed rates, full/amount/empty
fluid updates, missing type/config, malformed presence/IDs/counts, capacity bounds,
atomic rollback, source saturation, duplicate configuration, all supported machine
facings and Heat/cube fluid logging. Guardrails cover 4,537 source files with the
same 361 accepted debts and four matrices / 40 rows / 43 pins.

## Native original-server acceptance

The updated client joined the original pinned Core/Generators server at 25568
with trajectory `mekanism-solar-20261210`, actor NeoForgeSolar. Negotiation remains
24 registries, 29,360 states and ten configs, without failure. Native interaction
opened the Heat screen with synchronized limits and temperature near 299.2 K.

Two explicit temporary source blocks occupied verified air: west-facing Heat at
(-2,100,0) and an empty Smelter at (-3,100,0). Sixteen coal were granted in empty
inventory slot 16. Normal inventory clicks inserted them into the Heat fuel slot;
no fluid, electrical energy, progress or heat was injected. The server converted
them to lava and consumed it. An early replicated sample showed 12 coal remaining,
280 mB lava, 373.3389559496876 K and 4.5629 J/t production. A later framebuffer
shows 630 mB lava, 446.8 K and 20.8187 J/t production; its ordinary coal tooltip
covers part of the heading, while the fluid/thermal panel remains visible. Server
NBT independently records the fuel conversion, heat capacitor and power delivered
to the front-side Smelter. All sixteen coal and all tank fuel were consumed.

After thermal generation settled, native HIGH mode stopped Heat export. The
Smelter held 13,020.5769 J. One explicitly granted raw iron was inserted by native
clicks, producing one iron ingot and leaving 3,020.5769 J: exactly 10,000 J consumed.
The ingot was collected into test slot 16. Rejoining retained that inventory,
Heat mode and the receiver's exact remaining energy. This is client-rejoin
retention on the original server, not a new disk/server-restart qualification.

Targeted cleanup removed the generated test ingot and both temporary blocks.
Original inventory, cube and existing machine NBT, fixture-air checks, pose,
clear frozen noon and shader presentation were restored. The native test client
stopped without errors in its recorded shutdown interval. The updated final
launch is joined/render ready, and the separate Fabric crescent island retains
its existing processes. Raw evidence is outside source under the inspection
root, prefix `neoforge-heat-`, including native samples, framebuffers, recipe
accounting, rejoin snapshots, tests and the final acceptance JSON.

## Remaining scope

Support stays PARTIAL. This qualifies native Heat menus, coal fueling and front
power to one source processor on the reference server. Bucket fueling, passive
lava/Nether generation, thermal neighbor networks, exact upstream screen parity,
Heat placement/mining in native survival and server-restart persistence remain
unqualified. Other generator/machine menus, crafting acquisition, security and
upgrades, further port kinds, native authority/transactions and second-mod power
interoperation remain open in the [loader-neutral backlog](../backlog/loader-neutral-mod-adaptation.md).
