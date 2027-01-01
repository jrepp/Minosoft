<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: Gas-Burning Generator native machine path

## Implementation and source boundary

The pinned Gas-Burning Generator previously had no native menu adapter. The
source edge now opens it through the existing MachineContainer, energy/chemical
snapshots, redstone control and upgrade panel. No new engine screen, loader
branch or source renderer was added. Its four source machine slots are the two
upgrade slots followed by fuel-container input and energy-item charging.

MekanismGasGeneratorConfigurations requires both synchronized general.toml and
generators.toml. Energy capacity is HydrogenEnergyDensity * 1000, with exact
four-place quanta and original unsigned saturation; it is not read from
generator-storage.toml. Fuel capacity comes from generators.gas_generator.
tankCapacity. Missing configuration prevents opening instead of substituting
client defaults. Duplicate, malformed, nonpositive and oversized values reject
before publication; supported fuel capacity is explicitly bounded to 1..1e9.
Configuration ownership remains per session and retires with activation.

MekanismGasGeneratorProperties decodes ten original trackers: access, security,
redstone, gas stack, last received energy, stored energy, generation rate,
maximum output, rounded gas usage and maximum burn ticks. It publishes ordinary
native energy and chemical state. Reported production follows the original GUI:
first multiply generation by rounded usage with fixed-point truncation, then
multiply by burn ticks with saturation. This is the source UI's reported rate,
not an independent exact fuel simulation. Negative/nonfinite/out-of-range rate,
unknown/excessive fuel and invalid records preserve accepted state.

The source-defined muffling-only extension appends progress/count at indices
10/11. Existing generation-owned commands and native slot controls handle it.
The original reference fixture exporter now observes the fifth generator;
its complete corpus has 36 factories and 14 single machines (50 upgrade cases).
Private reflection remains confined to the explicitly opted-in fixture JVM.

## Fixtures and tests

The isolated original three-module server ran on 25570 (PID 32712), with the
new helper and exportFactoryMenus flag. Published original payloads/configs
were copied to inspection/neoforge-gas-original-20261211. The gas initial payload
is 59 bytes, SHA-256 a8ead78aa70f2e5e9b8df92f8eb83f42cc3e253f01440d3228e96c0ec48e696b.
The manifest records ten base trackers and original initial/seeded/combined
upgrade payloads. Fixture installation counts are synthetic; gameplay evidence
below is independent of those seeded original objects.

Config unit tests cover exact fractions, unsigned saturation, missing keys,
wrong numeric types, invalid bounds and input size. Original-packet integration
uses the public menu/payload adapter, requires both config halves, verifies the
native layout/state, and rejects bad rates without publishing. Added deltas
verify fixed-point multiplication order, ethene identity/amount and capacity
rejection. The shared upgrade integration now exercises all 50 original cases.

Java 25 broad regression passes 3,351 root cases (804 skipped), 116 launcher
cases and 190 integration cases across 51 classes, zero failures/errors. The
expanded gas case was rerun after adding positive rate/fuel assertions and passed.
Helper build, installDist, git diff --check and guardrails pass: 4,699 source
files, 361 accepted-debt entries; no baseline changes in this checkpoint.

## Native gameplay

Immutable candidate build/install/minosoft-hot-reload/gas-generator-20261211 has
main JAR SHA-256 96dab999ab3d763770a03402a56a3ae80eb869064250e826965c1cf524250358.
Probe client 68469/generation 6 joined as CombinedProbe. Two originally-air
cells held an east-facing gas generator at (4,-60,3) and a basic energy cube at
(5,-60,3), with the generator's actual front energy output facing cube input.
The generator began in high-redstone mode, unpowered, holding 18,000 hydrogen;
both energy stores began empty. The native screen showed fuel 18000/18000,
storage 0/200000 J, production zero and maximum output 400 J/t.

Clicking the native redstone control changed high to low and started original
source generation. The capture shows falling fuel, 43,800 J stored and reported
43,800 J/t production with 87,600 J/t maximum output. These instantaneous values
vary with source fuel fill. Final source NBT confirms no remaining fuel/energy
in the generator and exactly 3,600,000 J in the cube: 18,000 * 200 J, conserving
all seeded fuel energy without a native local simulation claim.

The native upgrade button synchronized muffling 0/1. One granted upgrade was
moved through native slots, installed and shown as 1/1; remove-all returned it
and native retrieval recovered exactly one item in actor inventory. Closing and
reopening produced window 2 with clean base state and no stale upgrade snapshot.
No charging-item, looping-audio or exact block-render parity claim is made here.

Reference UI was closed, both fixtures compare-owned restored and verified air,
the recovered item cleared, actor inventory verified empty, advancements revoked
and actor returned to flat spawn. Probe exited and its endpoint retired. The
isolated authority stopped only after zero players; both processes are terminal.

## Live user adoption

The same accepted binary now runs as user client 78815/generation 7, replacing
13401/generation 6 on mekanism-solar-20261210. Authority 6148 on 25568, pack root,
account NeoForgeSolar, home/profiles and world were unchanged. Complete immediate
before/after source NBT matches Inventory, EnderItems, Pos, Rotation, UUID, Health,
XP fields, selected slot, game type and dimension. Native slot/pose snapshots
match all 16 occupied slots and health 20. Unlike the preceding adoption,
these full RCON responses used the corrected multi-response reader.
The user client is joined/render-ready; Fabric island 27900 remains unchanged.

Receipts, original fixtures, source NBT, summaries and native PNGs are retained
under inspection/neoforge-gas-*, with neoforge-gas-acceptance.json as the index.
These qualify this remote source-authoritative generator path, not arbitrary
NeoForge execution, the full remaining machine/tool catalog, or local IE
simulation/formation. The broader goal and LOADOUT-7 remain active.
