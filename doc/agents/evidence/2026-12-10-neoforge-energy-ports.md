<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: shared energy-port configuration and native cube controls

Supported energy cube menus previously displayed energy but could not configure
ports. A native panel now presents six replicated relative sides and forward,
reverse and disable controls through a source-independent container interface.
This extends the [redstone checkpoint](2026-12-10-neoforge-redstone-control.md)
and [world cube checkpoint](2026-12-10-neoforge-energy-cube-world.md).

## Contracts and ownership

`MachinePortControl` exposes read-only `MachinePortConfiguration` and bounded
`MachinePortSide` / `MachinePortAction` requests. The snapshot copies exactly six
modes into an immutable list and retains an explicit resource domain. The first
consumer is energy with the Joule domain. Modes are DISABLED, INPUT, OUTPUT and
BIDIRECTIONAL. LEFT/RIGHT mean the sides seen when looking at the machine's front,
not camera-relative directions; a north-facing cube's RIGHT is world west.

The screen and panel import only common container concepts. The pinned source
edge explicitly translates Mekanism DataType 0/1/4/7, RelativeSide, MekClickType
and ENERGY transmission ordinals. `MekanismPortControl` encodes the canonical
1.20.4 block position plus the bounded action, side and transmission 0 on
`mekanism:side_data`. These fields come from pinned source commit
b66db9e2592b7f848b1379521926c3e17a965223.

The existing cube entity's immutable snapshot now also retains a typed port
configuration from a complete reduced `componentConfig.config0` array. Renderer
defaults are not treated as synchronized policy. Missing, partial or unsupported
port data leaves controls unavailable. Invalid tags preserve the previously
accepted snapshot; energy-only updates retain its known configuration. Request
submission never changes the snapshot. Authority sends updated reduced tile data,
which drives both the panel and existing world-port selection.

`MekanismMachineCommands` owns the common quiescent gate for redstone and port
requests. Calls require the same open, registered, synchronized container, a live
PLAYING session, matching loaded content and an adapter-owned entry. Ports also
require a cube entity with known policy. Owner retirement rejects new calls and
awaits in-flight submission before clearing state. Callbacks run outside state
locks. Other source adapters can implement the same host interface without
introducing loader checks into the screen.

## Verification

Java 25 checks:

- Default unit suite: 3,278 cases, 2,474 passed, 804 explicit optional skips;
  no failures or errors.
- Eight configured integration cases: three processors, five-tier cube menu,
  port controls, Solar, Infuser and world cube state/geometry; all passed,
  with no skips.
- Structural guardrails: 4,531 source files, the unchanged 361 accepted debts;
  four compliance matrices with 40 rows and 43 pinned artifacts.

Tests cover immutable/bounded configurations, all six source sides and three
exact packet actions, no optimistic update, missing/partial configuration,
malformed-tag rollback, disconnected and closed menus, absent blocks and retired
owners. Existing redstone behavior remains covered after sharing its command
owner. The original world cube fixture retains its tier/orientation/model checks.

## Native original-server flow

The updated client joined the original Core/Generators reference server at 25568,
trajectory `mekanism-solar-20261210`, actor NeoForgeSolar. Negotiation remained
24 registries, 29,360 states and ten configs, without failure. The Basic Energy
Cube at (-1,100,0) opened with six source-synchronized side labels. Native front
clicks traversed OUTPUT → BIDIRECTIONAL → DISABLED → INPUT → OUTPUT. Forward,
reverse and disable controls were all exercised through the normal input path.

Two explicitly temporary source blocks were placed into verified air for a flow
fixture: Solar at (-1,101,0), and an empty Smelter at (-2,100,0). Neither energy
nor port policy was injected by server commands. Native controls produced these
observations, corroborated by server block NBT:

| Step | Server evidence |
| --- | --- |
| Top DISABLED, ticks 678792–678938 | Cube remained empty while Solar accumulated 6,536.3550 J; the fixture Smelter remained empty. |
| Top INPUT | Solar charged the cube above 4,000 J. |
| Top DISABLED, ticks 679017–679083 | Cube held exactly 4,891.1500 J for 66 ticks; the input-only right side did not feed the Smelter. |
| Right OUTPUT, tick 679099 | Cube emptied; the west-side Smelter held exactly 4,891.1500 J, conserving the entire transfer. |

The transfer was executed by the upstream reference server. This is proof of
adapted native controls and source-authoritative sided flow, not a host-owned
multi-store transaction or cross-mod energy interoperation.

Both temporary blocks were returned to air. Native controls restored the cube's
original energy-side array; its item-side array and eject flags were unchanged.
The cube remained empty. The authoritative inventory, cube and original machine
NBT, energy stores and fixture-air checks matched the recorded original response
exactly. The existing Solar remained 96,000 J and Smelter 20,000 J. Original pose,
clear frozen noon and presentation were restored, with no GUI left open.

The native test client stopped without errors in its recorded shutdown interval;
a fresh updated launch is joined/render ready. The separate Fabric crescent
island retains its original processes. Local raw evidence remains outside source
under the inspection root with prefix `neoforge-ports-`: source configurations,
flow NBT, snapshots, framebuffers, test logs and the final acceptance JSON.

## Remaining scope

Support remains PARTIAL. This implements cube energy ports; item/fluid/chemical
ports, eject controls, processor-side configuration, upgrades and security controls
remain open. Native gameplay acceptance here covers the Basic tier and horizontal
north facing. Full orientation/tier flow parity, unsupported machines, crafting
acquisition, native authority/transactions, combined server authority and second
mod interoperability remain separate work. The [loader-neutral backlog](../backlog/loader-neutral-mod-adaptation.md)
retains the full scope.
