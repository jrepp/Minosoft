<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Native Fuelwood and Resistive Heaters

LOADOUT-7 remains partial. Two more original Mekanism menus now normalize through
the existing adapter into common machine state, inventory, thermal readings,
security, redstone and upgrade controls. This checkpoint does not add a second
engine path or execute arbitrary NeoForge client classes.

## Shared behavior

`MachineScreenSnapshot.fuel` represents remaining fuel ticks independently of
recipe progress. `MachineEnergyDemandState` represents acknowledged adjustable
demand in the snapshot's declared energy quantum per tick. The native editor
validates bounded plain decimal input and sends a typed request through the
current container owner. Thermal-only updates preserve the draft. An accepted
source value replaces the acknowledged label; sending never changes local state.

Known-zero storage capacity is represented as zero rather than unknown or a
fabricated capacity of one. Common storage gauges render its fraction as zero;
recipe/process and upgrade progress still require positive durations. The native
fuel row and demand editor have no loader or Mekanism branches.

The adapter owns the original tracker schemas, exact unsigned fixed-point demand
encoding and source storage rule (400 ticks of demand, saturating at the original
maximum). Requests require a current, synchronized, owned menu, matching loaded
block, live session and quiescent command owner. Fuelwood has one fuel slot,
security, no electrical storage, no redstone and no upgrades. Resistive has one
visible charging slot after two hidden upgrade slots, redstone and muffling-only
upgrades. Neither gets fictitious configurable ports; the original Resistive
LEFT/RIGHT electrical inputs stay fixed.

## Original and regression evidence

The opt-in reference helper observes detached original heaters without placing
source fixtures in the play world. Original Fuelwood/Resistive schemas have
8/12 trackers and 37/39 total inventory slots. Controlled seed values validate
signed heat losses, thermal division and independent fuel state. Synthetic
100/1600 remaining/maximum fuel values are codec fixtures, not gameplay yields.
Five original demand packets and commands cover zero, 0.0001, 1.2345, 125.5001
and 18446744073709551615.9999 J/t. The last is preserved beyond signed 64-bit
storage, and original maximum-capacity saturation is checked. Upgrade extension
ordering, malformed scalar/capacity rollback, invalid input, disconnected and
retired requests, zero-gauge geometry, native slot hit targets and draft retention
are covered by four new integration checks.

Java 25 validation passes: 267 integration checks across 79 classes without skips;
3,365 root tests across 383 classes with 804 optional skips; 116 launcher tests
across 23 classes without skips. No failures/errors. `installDist` and guardrails
pass: 4,777 source files, unchanged 361 debt entries, four compliance matrices,
41 rows and 46 pinned artifacts. No baseline tightening or increase was applied.

## Native gameplay

On the isolated three-module reference authority, native creative placement,
opening and inventory clicks work for both heaters. Normal placement was retried
with the world running after a prematurely frozen setup failed; only measurement
uses controlled ticks. No adapter change was inferred from that harness failure.

The native demand editor rejects an exponent draft, accepts 125.5001 J/t, and
receives original 50,200.04 J capacity. A 100,000 J cube grant remains conserved
while redstone is HIGH. Across twenty controlled source ticks:

- combined electrical storage falls from 100,000 to 97,489.998 J: exactly
  2,510.002 J at the requested 125.5001 J/t;
- Fuelwood remaining burn ticks fall 758 to 738;
- Fuelwood temperature rises 465.953081 to 543.522219 K;
- Resistive temperature rises 300.000000 to 314.974594 K;
- native readings match source capacitor values and measured consumption.

The original fuel slot halves ordinary burn duration: the native coal produces
800 heater burn ticks, consistent with `FuelInventorySlot.burn()`. After burnout,
the next empty burn resets both remaining and maximum ticks to zero; native
zero/zero fuel state agrees with source NBT. It does not retain the codec seed's
maximum duration.

Native zero demand receives exact 0/0 J storage and renders an empty gauge.
The original capacity reduction intentionally discards the heater's 50,200.04 J;
the ledger records that separately from heating consumption. The cube retains
47,289.958 J. Restoring demand refills the heater with that same remaining energy
without heating while HIGH. One muffling upgrade installs, removes and returns
to the player's inventory; speed/energy entries are absent.

The source saves and restarts. A fresh client menu retains demand 125.5001 J/t,
capacity 50,200.04 J, stored energy 47,289.958 J and HIGH redstone. Empty Fuelwood
state and eleven complete source account fields also agree. The initial restart
assertion incorrectly expected maximum fuel duration 800 after burnout; retained
pre-restart source NBT and fresh native state both show zero, as original source
requires. Retained verification records the correct comparison without claiming
a second gameplay run. Three owned fixture blocks are removed, seven bounded
cells are air, and the actor returns to empty inventory, original pose and slot.
Stopped player NBT confirms restoration. Probe clients 49107/generation 50 and
55286/generation 51, and authorities 45399/55109, are retired. Original config
SHA-256 remains `70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

## Main adoption and limits

Primary client 57071/generation 29 adopts the identical tested distribution
`build/install/minosoft-hot-reload/heaters-20261211`, main JAR SHA-256
`babe0dc2817d23b34c419ed40ff9f0a9280af95ee6e734dea01329e985c4a43a`.
It is joined and rendering, with zero missing asset-file lookups, 2,822 named
recipes including forty food declarations, sixteen native inventory slots and
eleven source account fields preserved. Authority 22166 remains running with
its existing helper; Fabric client 27900 and authority 27807 are untouched.

Raw source fixtures, state, ledgers, captures, launch/retirement records and
scripts are under `~/Library/Caches/Minosoft/modpacks/inspection/`, prefix
`neoforge-heaters-`. `neoforge-heaters-acceptance.json` indexes the checkpoint.
Inspected framebuffers establish ordinary fuel, fractional/zero demand and
upgrade presentation, not every thermal network, maximum-demand visual layout,
sound or rendering feature. Local heat simulation/conductor parity, other
machine menus, multiblock reactors, tools/modules and equipped gear, broader
rendering, IE formation/wires and combined Fabric/NeoForge execution remain open.
Full-goal completion and human approval remain false.
