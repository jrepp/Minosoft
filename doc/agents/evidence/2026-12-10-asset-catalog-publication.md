<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: atomic asset-provider and catalog publication

External asset providers and the normalized mod-pack catalog now publish through
one shared snapshot. Both source loaders acquire and withdraw these records
through their existing common activation owner. An observer cannot see a
candidate provider or catalog before preparation commits. This advances the
[activation ownership checkpoint](2026-12-10-mod-activation-ownership.md);
other contribution services remain outside this atomic boundary.

## Common contract

`modding.api.contribution.ContributionPublication` has no source-loader, engine,
graphics or network dependency. Its typed registries use opaque registry and
registration identities, runtime value classes, bounded maps, and a shared
atomic state reference. Preparation runs synchronously on its calling thread;
asynchronous adapter acquisition is not qualified by this contract.

`prepare` derives a candidate from published state. Registry writes during that
call affect only the candidate. Normal reads, including reads on the preparing
thread, still use published state. Nested preparations join the same candidate;
a nested failure makes the whole preparation rollback-only even if caught.
Successful preparation publishes all participating records with one checked
revision increment. An insertion candidate rejects if another writer published
in the meantime, preserving that writer and the previous records instead of
overwriting them or replaying arbitrary acquisition callbacks.

`withdraw` stages identity removals and publishes them together after attempting
the resource cleanup action. A cleanup failure is retained and rethrown after
completed metadata removals publish. Pure identity removals may rebase over a
concurrent publication, preserving unrelated records and replacement owners.
Compare-and-set retries, registry/entry counts and capacities are bounded.
Empty registry buckets are removed rather than retained indefinitely.

Published views retain a structural snapshot and revision. Consumers correlating
services capture one `view()` and pass it to both APIs. Independent reads without
a retained view can naturally straddle a commit. Values/keys must remain
immutable, and source-specific API facades still validate/copy their inputs.
Views are metadata snapshots, not execution/resource leases: retaining a view
does not qualify invoking a retired provider or collecting an old classloader.

`ExternalAssetProviders` and `ModPackInventory` retain their original no-argument
read methods and registration signatures, adding overloads accepting the shared
view. Inventory copying/validation and source provenance are preserved. Provider
ordering remains deterministic. An old asset handle now cannot remove a new
registration even when both registrations reuse the exact same factory object;
the former map compared factory values instead of registration identity.

`ModActivationSlot` wraps acquisition in shared preparation and retirement in
shared withdrawal. Nested Fabric/NeoForge/external ownership still commits one
participating snapshot. Failed acquisition rolls back its registration scope;
cleanup failures still poison the owning activation, with the original failure
and suppressed cleanup failures preserved. Other callbacks continue to run
outside the activation state lock.

## Verification

The full Java 25 root unit suite passes: 3,266 cases, with 2,462 passed and 804
explicit optional skips. New primitive and actual-service cases verify:

- Candidate invisibility on both the preparing and independent reader threads.
- One publication/withdrawal revision across two registries and retained views.
- Late failure preserving previous values and unrelated native catalog state.
- Caught nested failure preventing partial commit.
- A concurrent writer surviving rejection of a prepared insertion candidate.
- Identity-only withdrawal preserving a concurrent replacement owner.
- Cleanup failure withdrawing completed metadata while retaining its failure.
- Foreign-view rejection, collection immutability, bounds, duplicates, and stale
  asset handles with a reused factory.

Five configured original-artifact integration cases pass without skips. The
existing core/two-module activation, rollback and Fabric → NeoForge → Fabric
scenarios still pass. A new two-module scenario prepares actual Mekanism and
Generators through `ExternalPackLoader` inside an enclosing preparation. A
separate thread still sees the exact previous provider list, absent catalog and
unchanged revision. After commit, both original providers and the two-entry
catalog appear at one new revision, while the retained previous view remains
unchanged. Unload restores provider/catalog baselines.

Inputs are the same pinned prepared views as the
[activation ownership checkpoint](2026-12-10-mod-activation-ownership.md).

```sh
JAVA_HOME=/path/to/jdk25 ./gradlew :test

MINOSOFT_REFERENCE_FABRIC_PACK=/absolute/dh-bliss-view \
MINOSOFT_NEOFORGE_PACK=/absolute/mekanism-core-view \
MINOSOFT_NEOFORGE_GENERATORS_PACK=/absolute/mekanism-generators-view \
JAVA_HOME=/path/to/jdk25 ./gradlew :integrationTest \
  --tests '*NeoForgePackInventoryIntegrationTest' \
  --tests '*NeoForgeGeneratorsPackIntegrationTest' \
  --tests '*ExternalPackFormatLifecycleIntegrationTest'
```

Structural guardrails pass without changing accepted-debt limits.

## Native acceptance and restoration

The original Solar client endpoint and player/presentation state were recorded
before stopping it and replacing its installed distribution. Normal managed
startup with the updated code joined the untouched two-module reference server
at `127.0.0.1:25568`, trajectory `mekanism-solar-20261210`, actor `NeoForgeSolar`.
Endpoint `client-12582-1-4f5255bb` reported 24 negotiated registries, 29,360
mapped states, ten configurations, joined/render-ready status and the same
partial two-entry inventory. The native Solar menu opened with 96,000 J, source
maximum output 88.79 J/tick, and the existing item models/textures visible.
It was closed without moving any inventory contents.

That updated client then stopped without an error in the captured shutdown
interval. A second normal startup restores the original session. Inventory,
pose, dimension, clear frozen noon, presentation and built-in shader state are
compared with the recorded values; the main Fabric crescent island retains its
existing processes and readiness. No reference-server world/configuration or
fixture blocks were changed.

Local raw evidence stays under the out-of-source inspection root, prefix
`neoforge-publication-`: full/focused unit runs, configured integration run,
original/native/restored endpoint and state, authoritative inventories, native
Solar framebuffer/menu state, shutdown log interval and structural checks.

## Remaining migration

This checkpoint covers **asset-provider records and the pack catalog**. Packet
decoder registries, configuration/play handlers, placement/block-entity/model
registries, Fabric hooks, diagnostics and event subscriptions still need a
coordinated publication boundary. Some currently become visible during source
acquisition and retire independently. The host startup safe point remains
required; this is not complete generation replacement beside a live session.

Complete publication also needs callback/view retirement, session-owned registry
and palette migration, GPU retirement on its owning thread, and old-generation
collection evidence. Mekanism's unsupported gameplay/models, combined-loader
authority and second-mod energy interoperation remain open. The
[loader-neutral backlog](../backlog/loader-neutral-mod-adaptation.md) retains that
scope.

## Follow-up

The [model/world contribution checkpoint](2026-12-10-model-contribution-publication.md)
migrates four more services into the shared revision and adds deferred callback
and dependency-ordered resource retirement. The remaining-scope statements above
describe this earlier checkpoint; the follow-up records the narrower current gap.
