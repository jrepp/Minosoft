<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: model and world contribution publication

This extends the [asset/catalog checkpoint](2026-12-10-asset-catalog-publication.md).
Item models, block models, block-entity factories and placement rules now use the
same shared publication as asset providers and pack inventory. These six services
publish a successful synchronous candidate in one revision. Failed candidates
preserve the previously published records. Source-specific adapters still sit
beside each other and publish host contributions; this does not execute arbitrary
NeoForge entrypoints or establish complete Mekanism compatibility.

## Ownership and retirement

Each migrated service retains its existing fallback and duplicate-registration
behavior. Typed private entries own quiescent callbacks. Reader callbacks execute
outside publication and lifecycle locks. A retained publication view preserves
metadata, not an execution lease or a guarantee that retired callbacks can run.

Registration optionally owns an exactly-once retirement action. Rejected entries
and failed preparations discard introduced callbacks; removing an old record in
a rejected preparation leaves its callback live. Successful withdrawal publishes
absence before waiting for existing callback invocations. Concurrent closers wait
for cleanup; self-reentrant close avoids deadlock. Cleanup exceptions are retained,
independent cleanup is attempted, and incomplete cleanup poisons activation.

`ContributionPublication.Boundary` identifies scopes and handles whose close
traverses owned registrations or stages metadata removal. During withdrawal,
opaque resource cleanup is deferred. Nested retirement batches preserve reverse
acquisition order, including callback retirement before its underlying dependency
is closed. Nested activation owners remain RETIRING until their deferred cleanup
finishes; failures poison both affected owners. Fabric activation uses this same
boundary contract alongside NeoForge and the external owner.

Retirement runs on the closing caller, with quiescent callback accounting. This
is not GPU retirement on the render thread, collection evidence for classloaders,
or a lifetime solution for objects returned by a callback and retained elsewhere.

## Verification

Java 25 validation on this checkout:

- Default unit suite: 3,275 cases, 2,471 passed, 804 explicitly skipped, no failures.
- Configured integration suite: 12 cases across eight classes, all passed without
  skips. Original pinned Mekanism Core/Generators and Fabric artifacts were set.
- Guardrails: 4,522 source files, 361 accepted debts, four compliance matrices
  covering 40 rows and 43 pinned artifacts. No baseline changes in this increment.

Tests cover failed preparations, callback quiescence and concurrent close,
reentrant retirement, rejected-entry cleanup failures, dependency order, nested
owner completion and failure. Model integration uses real 1.20.4 content with
controlled callbacks; it establishes dispatch/publication, not GPU rendering.
The paused original two-module NeoForge preparation now checks all four migrated
services together with assets/catalog from an independent reader and one view.
The placement test now explicitly includes the previously added Metallurgic
Infuser: four processors, one Solar Generator and five energy cubes, ten total.

An updated native client joined the original NeoForge reference server, negotiated
24 registries / 29,360 states / ten configs, and opened the Solar Generator menu.
The framebuffer shows its 96,000 / 96,000 J store and rendered inventory models.
The menu was closed and the test client stopped with no error in the recorded
shutdown interval. The restored launch is parent 40985 / JVM 41047, endpoint
`client-41047-1-fc6e9185`, trajectory `mekanism-solar-20261210`, joined/render ready.
Its player pose and authoritative 16-item inventory match the recorded originals;
clear frozen noon and built-in shader presentation are preserved. The reference
server/world were not changed. The separate Fabric crescent island remains ready
on its original parent 27771 / JVM 27900.

Local raw evidence is outside source under
`~/Library/Caches/Minosoft/modpacks/inspection`, prefix
`neoforge-model-publication-`: test logs, original/native/restored state, menu
framebuffer, shutdown interval, structural checks and acceptance summary.

## Still open

Packet decoders, configuration/play handlers, event subscriptions, Fabric hooks
and diagnostics remain outside this six-service boundary. Live session registry
and palette migration, complete generation replacement, escaping resource leases,
GPU retirement and collection evidence remain separate work. Source-specific
Mekanism behavior is still reported PARTIAL. Unsupported machines, source parity,
combined Fabric/NeoForge server authority and second-mod energy interoperation
remain unverified. See the [loader-neutral backlog](../backlog/loader-neutral-mod-adaptation.md).

## Follow-up

The [protocol publication checkpoint](2026-12-10-protocol-contribution-publication.md)
migrates configuration/play receivers and the three decoder families, including
Fabric payload receivers, into the same shared revision. The remaining-scope
statements above describe this earlier checkpoint.
