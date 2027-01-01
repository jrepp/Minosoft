<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: typed atomic local energy transfers

The owner requested normalization of external mod formats before engine and tool
consumption. This increment extends the [first energy primitive](2026-12-10-loader-neutral-energy.md)
with shared transaction semantics and source-declared Mekanism unit metadata.
It does not establish actual second-mod interoperability.

## Shared contract

`EnergyUnit` separates an energy-domain ID from its reference-unit ID and reduced
positive rational quantum. Numerator and denominator are bounded to 128 bits.
`AtomicEnergyStorage` holds nonnegative quantities and capacities up to the
unsigned 128-bit maximum. Transfers require identical declared domain, reference
unit and reduced quantum. Unknown units and incompatible scales reject before
mutation; no floating-point conversion or inferred equivalence occurs.

Transfers lock both private store states in monotonic identity order, clamp to
available quantity and destination room, preflight both next quantity revisions,
and commit both amounts while retaining both locks. No external callback runs
under those locks. Coherent before/after receipts support inspection, and
simulation returns an estimate with zero committed amount and unchanged state.
Zero/self transfers make no quantity revision. Retirement rejects commands while
retaining the final quantity for inspection/recovery. Quantity revisions and
liveness are separate; runtime IDs are not persistence keys.

`BoundedEnergyStorage` and `FabricEnergyStorage` preserve their existing two-Long
constructors, getters and default methods, delegating to the shared store. Those
legacy constructors intentionally create undeclared-unit stores. New typed
constructors and the capability factory overload allow local exact-unit
transfers. The actual Team Reborn adapter has not been assigned a conversion.

## Source normalization and evidence boundaries

Solar, Advanced Solar, Wind, Heat, Infuser, the three electric processors and all
five cube tiers declare `minosoft:electrical_energy`, reference
`minosoft:joule`, and one raw quantum equal to 1/10000 joule. Cube port metadata
now identifies the electrical domain separately from the unit. Source wire
ordinals, replicated quantities and GUI layout remain unchanged. The existing
diagnostic snapshot exposes the normalized domain/reference/numerator/denominator.
A snapshot with only a display-unit label receives no inferred domain.

Solar packet tests replay a parsed quantity into a local authoritative store and
transfer exactly one joule to an explicitly typed Fabric facade. Cube packet
tests replay all five tiers, including Creative quantities exceeding Long range.
They assert that the remote replica remains unchanged. These are controlled CPU
and packet fixtures, not server transfers or execution of another mod's energy
API. The NeoForge server still owns real Mekanism quantities and transfers.

The pinned upstream GeneralConfig declares a default FE conversion of 2.5 J/FE.
This increment does not install or qualify that conversion. Configuration
ownership, integer conversion and retained remainder policy remain required;
Team Reborn units, FE and joules are not silently treated as equivalent.

## Verification

OpenJDK 25, source checkout `Minosoft-loadout-7-loader-neutral`:

- Root unit suite: 3,304 cases, 2,500 passed, 804 skipped, zero failures/errors.
- Configured packet/pack integration suite: 14 cases, all passed, zero skips.
  Exact Core/Generators pack directories and registry catalog were supplied.
- New cases cover reduced unit equality and bounds, simulation, partial/full
  receivers, unsigned 128-bit limits, incompatible/undeclared units, preserved
  constructors, retirement, opposing/chained concurrent transfers, and revision
  overflow leaving both stores unchanged.
- Structural checks: 4,562 source files, 361 existing debts, four matrices,
  40 rows and 43 pins; no baseline changes for this increment.

Raw evidence is under the external modpack inspection store with prefix
`neoforge-energy-atomic-`. The initial full invocation passed root tests but
failed integration compilation due to a missing test import; that import was
fixed. A first successful integration run skipped three processors because its
catalog environment variable was absent. The final configured run passed all
14 cases. These intermediate results are not the final acceptance result.

## Native consumer check and restoration

The updated source client joined the isolated Core/Generators authority on 25568.
Endpoint `client-83328-1-1d23b08b` reported synchronized Solar and Basic Cube menus
with electrical domain, joule reference and exact 1/10000 quantum. Solar retained
96,000/96,000 J; Cube retained 0/4,000,000 J and its original six port settings,
now labeled with the electrical domain. Both native framebuffers were captured
and inspected. This check consumed live packets; no local transfer was presented
as a server transfer.

The menus were closed and the original player position, heading, health and mode
restored. Authoritative inventory plus the original Solar, Smelter and Cube NBT
were byte-exact against the pre-restart receipt. Noon, weather, presentation and
shader invariants matched. The source client remains joined and render-ready
(parent 82186, JVM 83328). The separate main creative island remains joined and
render-ready (parent 27771, JVM 27900); it was not rebuilt or restarted. The
external `neoforge-energy-atomic-acceptance.json` records the assertions and
explicitly leaves actual second-mod transfers unverified.

## Remaining work

Port permissions and per-tick rates, networks, capability generation/session
binding, persistence and recovery, native machine authority and actual second-mod
interop remain open. Matching unit metadata alone does not authorize access to
replicated remote energy. Overall Mekanism and NeoForge support remains partial.
