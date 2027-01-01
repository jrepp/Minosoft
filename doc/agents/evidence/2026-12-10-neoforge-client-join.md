<!-- Copyright (C) 2026 Jacob Repp -->
# NeoForge client join checkpoint — LOADOUT-7

The original Mekanism 1.20.4-10.5.20.41 artifact now activates through a separate
NeoForge adapter selected by `ExternalPackLoader`. It has joined the isolated
NeoForge 20.4.253 reference server using a real headless Minosoft client on Java 25.
This is partial compatibility. A later checkpoint verifies original recipe
decoding and a rendered smelter; machine interaction and broader fidelity remain
open. See [recipe and render evidence](2026-12-10-neoforge-recipes-render.md).

## Architectural boundary

Loader edges own metadata, artifact/version checks, wire codecs and activation.
They publish shared content through `modding.api.content`,
`SessionContentBridge`, `RemoteRegistryMapping`, owned packet handlers and
`ModRegistrationScope`. Fabric retains source-compatible facades over extracted
content and energy primitives. The engine boot consumes `ExternalPackLoader`;
packet dispatch has no NeoForge/Mekanism import or format branch.

The new reference exporter uses public upstream APIs to write every built-in
registry, the full ordered block-state palette and explicit default states.
The pinned catalog has SHA-256
`efbf7557b9068da5f2ec66d97e5ab4d771b22e751b8b1e7dab72749d092548c5`.
It contains 1,258 blocks, 1,693 items and 29,124 block states. Native materialization
adds 200 Mekanism blocks and 381 items. Palette preparation validates the complete
candidate before publishing IDs into an unpublished join session. Publication is
once only; this does not establish migration of an active world's registries.

The Energized Smelter's default is inactive/north, wire state 27769. Its first
wire state is active/north, 27765. The pinned artifact's blockstate JSON includes both active and facing variants;
it does not encode the global wire palette or declare the block's default state.
Asset variant order cannot replace an authoritative state export. Tests cover every exported state identity, item IDs,
argument-type IDs, explicit defaults and failed-candidate nonpublication.

## Live observation

Trajectory `mekanism-neoforge-20261210` uses its own home/profile and the owned
server at `127.0.0.1:25567`. It mounts the existing generated standalone base assets
and the exact original Mekanism asset ZIP. Official base index/JAR downloads are
disabled. Resource metadata now uses the canonical structured chat-component
parser, covering Mekanism's translated pack description as well as legacy text.

The latest join logged:

- `NEOFORGE_NETWORK_NEGOTIATED configuration=9 play=63`.
- `NEOFORGE_REGISTRIES_MAPPED registries=24 states=29124` with the pinned fingerprint.
- Debug player state: ready, playing, creative, 313 loaded chunks, overworld
  `(-6.5,68,10.5)`, yaw/pitch 0, health 20. Rendering is disabled for this probe.
- `mods.mekanism.summary`: negotiated, seven configuration files, no handshake
  failure. `core.capabilities` advertises the owned diagnostic operation.

The numeric command-argument registry is mapped from the authoritative catalog.
The NeoForge edge converts `modid` to a native word parser and the exact
`net.neoforged.fml.config.ModConfig$Type` enum to a native, case-sensitive finite
choice parser. Unknown classes are rejected without loading Java classes.
The latest join no longer reports the prior command packet decoder error.

At this join checkpoint, recipe decoding was incomplete. The first unsupported serializer was
`mekanism:pigment_mixing`. The packet now rejects at that serializer's header;
the old fallback left its unframed body unread and corrupted the next recipe
header. The later [recipe and render checkpoint](2026-12-10-neoforge-recipes-render.md)
records full original-packet decoding. The reference helper also
exports the original recipe payload, 284,774 bytes, SHA-256
`226afa6876251177a1e2d5c37efce6af30d983541c9d35fcde88e6c53f26cf39`,
for deterministic decoder acceptance without repeated live joins.

Local evidence lives under the owned server instance's `minosoft-evidence/`:
`adapter-summary.json`, `player-state.json`, `capabilities.json` and
`client-generation.json`. Exports and original binaries remain out of source.
The crescent Fabric game was not moved, restarted or repacked.

## Verification

Java 25 focused unit and integration runs passed for extracted energy/content,
metadata, ownership, structured pack descriptions, NeoForge network codecs,
failed handshakes, authoritative state mapping and existing Fabric registry sync.
The latest focused integration run additionally covers command packet alignment,
case-sensitive choices, unknown class rejection, duplicate registration, repeated
close and stale-handle cleanup. `installDist` and structural checks passed.
The baseline was tightened from 365 to 363 entries across this deliverable;
no accepted-debt allowance was added or raised.

## Remaining acceptance

Recipe/ingredient decoding against the exported original packet now passes in
the later checkpoint. Remaining work includes play payloads and registry consumers.
Repeatable tracked pack provisioning and the ordinary mod inventory must include
the NeoForge lane. Normal rendering, machine menus/state updates, client-driven
energy/processing, save/rejoin and final cleanup still require live acceptance.
Negotiated channel presence alone does not prove their behavioral implementation.
