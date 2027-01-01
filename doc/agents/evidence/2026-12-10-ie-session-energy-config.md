<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: synchronized FE-to-joule definition and permission

IE process descriptions can now normalize energy costs using the joining
session's synchronized Mekanism configuration. Live configuration replay no
longer supplies a hard-coded 2.5000 J/FE fixture value. This closes a data-owner
gap before normal three-mod activation; it does not implement electrical storage
conversion, enable disabled interoperability or activate IE gameplay.

## Exact source contract

Pinned Mekanism's `GeneralConfig` defines `general.energy_conversion` in
`Mekanism/general.toml`. `feConversionRate` is the multiplier from FE to joules;
`blacklistForge` independently disables Forge Energy interoperability. The source
conversion validator accepts positive FloatingLong values through 10,000, with
four fractional digits. This adapter supports bounded nonnegative fixed-decimal
text, rejects unsupported notation/precision, and retains the source minimum
0.0001 and maximum 10,000 inclusive. Integer text normalizes to four fractional
digits without rounding. A conversion definition is distinct from permission to
move energy across a port; the disabled setting remains visible as such.

`MekanismEnergyConversionConfigurations` bounds TOML bytes, depth, strings and
numbers, rejects duplicate fields, validates the rate/boolean, and publishes an
immutable candidate per session only after full validation. Missing or duplicate
configuration rejects. Session maps use weak keys and clear with their owner.
There is no client-local or default configuration fallback.

The ordinary NeoForge pack loader owns this configuration alongside existing
capacity/rate owners and supplies it from the existing handshake callback. This
adds no contribution service family and changes no supported artifact set.
`ImmersiveEngineeringRecipeDecoders` adds a synchronized-owner constructor while
retaining previous static constructors. It obtains that session's rate before
reading an accepted recipe's unframed body; a missing/retired owner fails before
consuming bytes. Generated children use the same selected rate for the complete
record. Shared `ProcessEnergy` remains expressed in joules, with no source
configuration fields in engine data.

## Validation

The [original live configuration replay](2026-12-10-ie-live-declaration-sync.md)
now installs its captured `Mekanism/general.toml` through this owner and selects
it dynamically for IE recipes. The actual captured rate is 2.5000 J/FE with FE
interoperability enabled. Original cobblestone crushing costs 1,600 FE and
normalizes to 4,000.0000 J. All 3,890 records and 15 restored fluid recipes still
consume their full original packet bodies.

A separate integration case uses two independent native sessions with the same
original full recipe packet. At 0.1250 J/FE and disabled FE interoperability, the
crusher describes 200.0000 J and retains the disabled permission. A second session
at 7.3333 J/FE describes 11,733.2800 J and retains enabled interoperability.
Configuration cannot bleed between the sessions; duplicate replacement fails,
unrelated filenames do not initialize an owner, and closing it removes both
sessions' settings. Missing/closed settings cannot silently fall back to 2.5.

Unit cases cover inclusive source bounds, integer normalization, exact fractional
rates, permission independence, missing/wrong-type/duplicate fields, unsupported
notation/precision, nonpositive/out-of-range values and excessive payload bytes.
Java 25 root suite: 3,324 cases, 2,520 passing, 804 configured skips and zero
failures/errors. All 57 configured integration cases pass without skips,
Guardrails cover 4,612 source files and 13 rules with unchanged 361 accepted
debts; four compliance matrices cover 41 rows and 46 pins. Coverage includes
original packet, live configuration, scoped activation, machine,
physics, publication and Fabric registry cases. External raw receipts use
`neoforge-ie-energy-config-` in the modpack inspection store.

## Activation boundary and continuity

Normal three-mod activation remains closed. Live declarations still require
normal-loader adoption and recipe revision/reload handling. Source inspection
also confirms that IE sends `immersiveengineering:multiblock_sync` during player
login: its template IDs, sizes and block palettes need a shared native structure
description before a rendered join can claim that startup data is handled.
IE presentation, menus and electrical port execution remain additional work.

Neither running game client nor any original authority was restarted or mutated
for this checkpoint. Both native Mekanism and the separate Fabric island remain
joined/render-ready. Their running binaries predate this new owner, so continuity
status is not evidence of runtime adoption of the new implementation.
