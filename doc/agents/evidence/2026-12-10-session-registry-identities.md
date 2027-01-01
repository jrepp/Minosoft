<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: session-owned remote registry IDs

The original three-mod cold restart changed three IE shader-bag item numbers
without changing their logical identities or any block state. A permanently
pinned item number would therefore resolve the wrong native item after restart.
This checkpoint separates source catalog provenance/content from session wire IDs.

## Shared contract and publication

`RemoteRegistryIds` is a loader-neutral immutable join-time snapshot. Preparation
accepts complete bijective permutations of pinned identity and raw-ID sets,
rejecting unknown registries, missing/added identities, duplicate/out-of-range
numbers and overflow of the 256-registry/250,000-total-entry budget. Both forward
and inverse maps are copied and made unmodifiable before use. Block numeric IDs
remain exact because the catalog also pins a flattened block-state palette;
changed block order needs a new authoritative palette and remains unsupported.

The NeoForge edge validates every received registry against those identity/ID
sets while retaining its exact alias, ordering, duplicate, count and failure
checks. It accumulates candidates during configuration. Only a complete accepted
sync builds `RemoteRegistryIds` and calls shared `RemoteRegistryMapping`.

The existing two-argument `prepare` entry point is retained. The new overload
accepts validated session IDs, checks catalog provenance/version and prepares
all native objects before mutation. Its one-shot commit applies item/block,
block-entity, sound, argument and state mappings, then publishes the immutable
ID snapshot on that session's `Registries`. Parent registries do not supply it;
there is no global last-session map. This is a join-owner publication boundary,
not active-world in-place migration, arbitrary registry behavior or hot unload.
Unnegotiated registry tables remain pinned to the original catalog.

Mekanism machine/menu and recipe consumers now read that accepted per-session
snapshot, including fluid/chemical IDs, rather than their precomputed catalog
IDs. They reject a snapshot from another catalog. The prior catalog fallback
remains for direct packet fixtures without a configuration handshake. No source
loader branch was added to native containers, recipes, items or rendering.

## Automated evidence

Two unit cases cover immutable snapshots, input mutation, forward/inverse
lookup, independent baseline preparation and malformed/permutation rejection.
The new original-export integration cases cover:

- Both real three-mod exports: one shared content contribution, two native
  sessions and two distinct item-ID maps. The shader-bag identity resolves to
  its correct native item in each session; applying one session's number to the
  other does not accidentally select that item.
- A configuration handshake with item/menu/gas permutations. Nothing publishes
  before sync completion. The acknowledged snapshot maps the native item ID,
  opens the correct Purification Chamber through its changed menu number,
  decodes oxygen in its chemical tank and normalizes oxygen recipe output using
  the changed gas number. Cleanup retires handlers/containers.
- The prior failed-handshake test still rejects an identity mismatch and cannot
  acknowledge or retry into a successful session.

Initial test compilation used the integration test framework in a unit file and
unnecessary nullable calls on non-null item lookups. These were corrected under
the existing warning-as-error gate before the focused run passed.

## Full checks and live consumer

The final Java 25 root suite has 3,316 cases: 2,512 passing, 804 configured skips
and no failures/errors. All 41 configured integration cases pass with no skips,
including the previous machine/pack/physics coverage, both new registry cases,
the failed handshake and complete original Core recipe packet decoding. The
first focused test run passed after the test compilation corrections above;
the broad final run uses actual original fixture paths, not skipped cases.

Guardrails cover 4,586 source files under 13 rules, with the existing 361-entry
debt baseline unchanged. Four compliance matrices cover 41 rows and 46 pins.

The normal updated native client joined the existing two-module reference
server on 25568, negotiated 24 registries/29,360 states and ten configurations,
and reopened the Solar Generator and Basic Energy Cube with accepted session
IDs. Solar retained 96,000/96,000 J; Cube retained zero and its original port
configuration. Both native screenshots were inspected/captured. No operator
energy injection or local transfer was used in this live regression check.

Menus were closed and original inventory plus Solar/Smelter/Cube authoritative
NBT matched the pre-restart receipt exactly. Player position/orientation/health/
mode, world/presentation noon/clear state and ten selected shader/substrate
fields matched. Both clients remain render-ready, with both reference ports open.
The separate Fabric island was only observed; the three-mod candidate server
remains stopped and IE native activation remains unsupported.

External `neoforge-session-ids-acceptance.json` records these assertions; raw
logs/fixtures/captures use the same prefix outside the source checkout.

## Remaining scope

This removes a demonstrated numeric-identity assumption; it does not activate
IE or implement its recipes, commands, custom ingredients, models and network
payloads. Changed block/state palettes and active-world registry replacement
remain explicit unsupported boundaries. Native IE capability consumption,
energy port lifetimes/rates and exact electrical conversion remain open.
