<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: live configuration transport for recipe declarations

The original three-mod authority now sends authoritative recipe declarations
through an optional NeoForge configuration task. A real socket probe completed
this task; Minosoft's owned handshake/synchronization/recipe decoders then accepted
the captured configuration and original full recipe packet. This closes the
manual trusted-file handoff for initial configuration data. It does not yet
activate IE in the normal native pack loader or prove a rendered three-mod join.

## Source protocol and normalization

The reference helper registers optional version-1 configuration channels
`minosoft_reference:recipe_declarations` (clientbound) and
`minosoft_reference:recipe_declarations_ack` (serverbound). Clients without both
channels receive no task. The helper uses injected mod-bus ownership, captures
the live recipe manager and registry catalog on the server thread, and removes
its temporary files before sending. There is no asynchronous read of mutable
recipe-manager state or reuse of an old disk receipt.

Each chunk has schema 1, a transfer UUID, catalog/declaration byte sizes, byte
offset, aggregate SHA-256 and payload length, followed by up to 32 KiB of data.
Catalog bytes precede declaration bytes. Native decoding bounds each part and
their sum, requires full-size chunks except the last, and accepts only sequential
offsets, unchanged transfer metadata and one completed transfer per session.
The acknowledgement is exactly the UUID plus aggregate digest (48 bytes). The
server retains that expectation per connection and completes the configuration
task only for its matching acknowledgement.

`NeoForgeRecipeDeclarationSync` uses the existing owned configuration-payload
service. Registry mapping must already be complete. It validates the full digest,
parses the peer catalog through the canonical bounded catalog reader, checks
pinned environment/mods/block states and compares all peer registry IDs to the
session's negotiated mapping. The receipt's own catalog hash must match this
peer catalog. Only then can it acknowledge and publish a per-session immutable
provider. A failed send leaves no provider; malformed/repeated transfers poison
that session's synchronization state. Closing the lease quiesces callbacks and
clears its providers; incomplete byte buffers are released after failure or
completion. No new engine service family was introduced.

`ImmersiveEngineeringRecipeDecoders` now optionally selects declarations by
session. It still validates each individual recipe wire digest before normalized
shared ingredients reach consumers. Static pinned-JAR and trusted-receipt callers
retain their existing constructors. The native test requires synchronized data
before decoding any recipe; it does not silently fall back to a JAR provider.

`NeoForgeNetworkContract` composes the exact installed modules. The existing
Core/Generators loader now uses this canonical composer with identical channels.
The IE extension describes the 23 original unversioned play channels and their
source directions; helper transport is explicitly optional. Declaring that
inventory does not implement all IE play payloads or establish gameplay parity.

## Original live evidence

The isolated Core/Generators/IE authority ran with the updated helper. A bounded
TCP probe negotiated the original server, handled normal registry/configuration
tasks, received the declaration transfer, acknowledged it and reached the server's
configuration-finish packet. It deliberately disconnected before acknowledging
that final vanilla transition, so it never joined or spawned in the world.

- 207 original custom payloads, including 161 declaration chunks.
- Catalog 5,253,262 bytes, SHA-256
  `7cefae3b731646857fa589d0ca74d8c9ec67fbf166eddd2a9f7cb44b850cf726`.
- Declarations 4,120 bytes, SHA-256
  `b26815b56a2d9b669f21881480f068a8f3bb5bbe8ce6d3313b3e0356241f99b1`.
- Combined transfer SHA-256
  `eb3a86233e004ee20da7fb3b69ca1d540e5fc63e550b821b1f044cd8c4ff5185`.
- Captured payload envelope 5,578,848 bytes, SHA-256
  `5d6a427629bb593590fa6a2b427332853caccb695ae6a1507a1eb61b8a2b9e12`.
- Matching original recipe packet 490,501 bytes, SHA-256
  `be2e9709ae9f0d8760901260525354f55d79a3d36cb1a62189ed58f2cddaad43`.

The native integration test pins the original payload envelope and recipe packet.
It replays the source configuration through the existing handshake plus the new
owned receiver. Ordinary vanilla brand/register/unregister control outside the
loader's handlers is distinguished explicitly. The source handshake negotiates
11 configuration and 88 play channels and maps 24 registries/41,659 total states
against the original pinned content, including accepted item-ID permutations.
The receiver publishes only after the final chunk and emits the same 48-byte
acknowledgement. All 3,890 original recipe records consume every byte; 15 acquire
contained-fluid requirements and the capacitor retains its 1,000 mB requirement.

Reordered/duplicate chunks, a changed UUID, damaged transfer bytes, arrival before
registry mapping and failed acknowledgement sends reject without publishing.
Poisoned transfers cannot retry into acceptance, and lease retirement removes
providers and callbacks. Existing original server/datapack tests continue to prove
that source overrides survive normalization.

Java 25 root suite: 3,322 cases, 2,518 passing, 804 configured skips and no
failures/errors. All 56 configured integration cases pass without skips. The
opt-in helper builds with existing Java lint/Error Prone gates. Guardrails cover
4,609 source files and 13 rules with unchanged 361 accepted debts; four compliance
matrices cover 41 rows and 46 pinned artifacts. Raw logs, captures,
probe source and receipts use `neoforge-ie-sync-` outside the source checkout.

## Remaining activation boundary and restoration

The normal three-mod native activation gate remains closed. This checkpoint does
not install live synchronization in that activation path, implement IE gameplay
payloads/menus/models, synchronize its energy conversion configuration, or execute
container-fluid crafting. Initial configuration also does not solve in-world
recipe reloads or an override changing between the captured configuration and
later play recipes without changing their display projection. Activation must
handle source recipe revisions/reconfiguration before relying on this provider
through reloads; matching display-wire hashes alone cannot prove freshness.

The isolated reference authority had zero players, was saved and stopped, and
left no temporary transfer directories or probe player-data file. Existing
Core/Generators authorities and both native/Fabric clients were not restarted or
mutated. Both clients remain joined/render-ready; this is continuity evidence,
not proof that the running native client has adopted the new optional receiver.
