<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: shared protocol contribution publication

Configuration receivers, play payload receivers, command argument decoders,
recipe decoders and ingredient decoders now join the six services from the
[model/world checkpoint](2026-12-10-model-contribution-publication.md).
These eleven services publish a synchronous candidate in one shared revision.
Rejected candidates discard their introduced callbacks and preserve previously
published handlers. This advances the owner-requested loader-independent boundary;
it does not implement every mod feature or complete live generation replacement.

## Typed execution ownership

`PublishedCallbacks<K,F>` stores immutable identity/key metadata in
`ContributionPublication` and retains typed quiescent callbacks in a private
per-instance store. It never casts an erased decoder result or context to F/T.
Keys use the declared Class token. Distinct function signatures and identical
logical keys remain isolated by registry identity. A snapshot handle resolves
only its own live callback; metadata is not an execution or resource lease.

Publication owns retirement. Failed preparation and rejected registration retire
only introduced callbacks. Successful withdrawal first commits metadata absence,
then quiesces callbacks and removes their typed storage. Existing reverse scope
order and dependency retirement apply. Stale closes cannot retire replacement
callbacks; self-removal avoids deadlock, and other closing threads wait for
in-flight calls. Cleanup attempts independent actions and preserves failures.
Callback registries retain IllegalArgumentException for duplicate/capacity errors;
other publication registries retain their existing capacity failure contract.

The configuration and packet decoder facades preserve old entry points and add
correlated view/owner inspection. Configuration consumption order, payload copies,
protocol error propagation, decoder fallback and buffer ownership contracts stay
unchanged. Decoder services remain typed to their native parser/recipe/ingredient
results. Capacity stays 32 per configuration/decoder registry.

Play receivers retain a channel index cached by publication revision. Dispatch
reads one published view and indexes the requested channel, rather than scanning
all 4,096 possible registrations per packet. Foreign views reject even with a warm
index. Retirement evicts cached metadata; retained handles cannot execute a
retired callback. The common registration inventory now describes actual
receivers instead of Fabric's former single bridge record per channel. The total
4,096-receiver budget and 256-character owner bound include adapted receivers.

## Fabric compatibility edge

The old Fabric multiplexer had a private callback map. Adding to an already live
channel could bypass staged publication, and an opaque bridge close could remove
its shared record after the enclosing withdrawal revision. Fabric receivers now
register directly in the common play service through an opaque ReceiverGroup.
No loader name or source type selects behavior inside packet dispatch.

Grouped order preserves the prior Fabric bridge behavior: all receivers in its
group run at the first group's position relative to other receivers. The group
observer runs once under the first eligible receiver's lifetime gate. Fabric's
provider diagnostics, per-channel owner installation/invocation counters and
independent callback error isolation stay in its source wrapper. Native protocol
errors continue to propagate to their protocol owner. Direct Fabric dispatch
selects only its group, and its oversized-payload false result is preserved.
The remaining private Fabric map counts diagnostic ownership, not executable
receivers. Diagnostic and other capability-hook publication remain separate work.

## Verification

Java 25 default unit suite: 3,285 cases, 2,481 passed, 804 explicit optional skips,
no failures. Seventeen configured integration cases pass without skips:
controlled protocol publication, original two-module pack preparation/lifecycle,
Fabric → NeoForge → Fabric activation, neutral Fabric/native payload dispatch,
Heat configs/trackers, Solar, Infuser and three processors. Guardrails cover
4,540 source files with the unchanged 361 accepted debts, four compliance matrices,
40 rows and 43 pinned artifacts.

Tests exercise one-revision execution visibility, distinct function signatures,
capacity/duplicate rejection, failed replacement, discard failure, quiescence,
reentrant/stale close, payload copies, warm indexing and foreign-view rejection.
Fabric tests cover adding a candidate to an existing live channel, retaining old
receivers after rejection, independent failure isolation, grouped observer counts
and one-revision withdrawal. Expected warning logs come from deliberately throwing
Fabric callbacks; later receivers still run.

The paused original two-module candidate now compares all five protocol services
alongside assets/catalog and four model/world registries, from both the preparing
thread and an independent reader. All eleven are absent until one commit; retained
old views preserve metadata, and unload restores the recorded inventories.

An updated native client joined the original Core/Generators server at 25568 on
trajectory `mekanism-solar-20261210`, actor NeoForgeSolar. Negotiation completed
with 24 registries, 29,360 states and ten configs, without failure. The native Solar
menu opened through the migrated play service and displayed 96,000 J. The menu
was closed and the test client stopped without errors in the recorded interval.
A fresh updated launch is joined/render ready. Original pose, authoritative
inventory and block NBT, clear frozen noon and built-in shader state are preserved.
The separate Fabric crescent island remains on its existing processes. No server
configuration, fixture blocks or player inventory were changed in this increment.

Local raw evidence stays outside source under the inspection root, prefix
`neoforge-protocol-publication-`: tests, endpoint/state, framebuffer, shutdown
interval, structural checks and final acceptance JSON.

## Remaining migration

Other Fabric event/input/render/UI hooks, diagnostics and session-level registry
or palette changes remain outside the eleven-service boundary. Complete live
replacement, GPU retirement on the owning thread, escaping object leases and
classloader/resource collection remain unproven. Source-specific Mekanism support
is still PARTIAL. Unsupported machines, combined server authority and second-mod
energy interoperation remain open in the [loader-neutral backlog](../backlog/loader-neutral-mod-adaptation.md).
