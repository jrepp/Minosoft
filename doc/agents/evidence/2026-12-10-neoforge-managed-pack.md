<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Managed NeoForge client pack checkpoint

Owner: LOADOUT-7. The tracked `modpacks/mekanism-neoforge` definition now uses
the normal `play.sh modpack prepare`, `modpack inspect` and `start client`
interfaces. This accepts client preparation and launch against the separately
provisioned pinned reference server, not automatic NeoForge server provisioning
or complete Mekanism support.

## Ownership and validation

`ExternalPackPreparation` sits beside the existing Fabric preparation path.
It uses the common Packwiz parser and resolver, checks the Minecraft/NeoForge
pins, bounds metadata/catalog/staging, and validates index hashes before
resolving. It stages an owned candidate, rechecks the source definition after
resolution, then atomically publishes the immutable view. Existing views are
compared by their full bounded file inventory; contamination rejects reuse.
Failed candidates are removed without deleting accepted views. Trajectory
home/profile directories are created after successful publication. Legacy
definitions retain their previous path.

`PackDefinitionFingerprint` retains the Fabric fingerprint ordering and adds
the external descriptor and registry metadata for this source format.
`ModpackPairVerifier` checks NeoForge loader family/version as well as shared
artifact agreement. This does not make Fabric and NeoForge server artifacts
interchangeable.

`ExternalPackPreflightCli` dispatches to the source edge. NeoForge preflight is
pure validation: it does not activate handlers or assets and writes its bounded
report outside the immutable view. The client argument is now
`--external-pack`; the legacy Fabric argument remains accepted. Process
discovery excludes an explicitly different trajectory while retaining
conservative conflicts for missing, ambiguous or unreadable arguments. This
allowed the separate Fabric game to continue running during acceptance.

## Actual managed session

Both cache-only pins were seeded and verified through `modpack cache add
--hash-format sha256`. The prepared view fingerprint was
`9c29834d57e2ce059c905b2ef551bdce15f6c3a8d953d9f054567cf85ceb85ae`.
The original JAR and catalog hashes are recorded in the
[pack instructions](../../../modpacks/mekanism-neoforge/README.md).

The normal managed client joined the isolated server at loopback port 25567
using trajectory `mekanism-managed-20261210`, negotiated 24 registries and
mapped 29,124 states. The shared inventory reported Mekanism 10.5.20.41 as
partial. An Energized Smelter cycle showed 8,750 J and progress 25/200, then
0 J and output eight ingots (seven existing plus one processed). Native output
and hotbar clicks transferred all eight to the player's inventory. Server NBT
confirmed the eight ingots and empty machine; `save-all flush` succeeded.

The existing direct PNG gate now includes these three managed captures: 30
saved images, all 1,170 slot-border samples and both labels per image. Image
preview interpretation alone is not the acceptance oracle; see the earlier
[corrected capture diagnosis](2026-12-10-neoforge-machine-interaction.md).

## Block-entity update defect

The running client logged two `BlockDataS2CP` failures resolving raw ID 97.
The authoritative catalog identifies that type as `mekanism:energized_smelter`.
Remote mapping previously installed block/item/state, sound and argument IDs
but omitted block-entity type IDs. Shared `RemoteRegistryMapping` now prepares
and publishes that registry too, retaining existing native factories by stable
identity. Types without a native factory retain wire identity with an explicitly
unavailable factory that returns null. This permits correct packet decoding;
it does not implement their rendering, state application or gameplay.

The exact-catalog integration test checks every block-entity ID, preserved chest
factory identity, no premature publication, complete ID-97 update packet/NBT
consumption, unavailable factory behavior and repeated-commit rejection.

The managed parent/client stopped through `stop client`; the parent terminated
on the requested signal, managed PIDs and the debug endpoint disappeared, and
the isolated server stayed ready. A normal restart rejoined with the eight
ingots and empty machine intact. Two reversible server block-data updates
(progress 0→1→0) produced no new ID-97/`BlockDataS2CP` decode failures after the
new join boundary. The machine was restored and saved. The log appends across
generations, so historical errors before that boundary must not be counted as
new failures.

## Elevated platform visibility starvation

The first rejoin capture showed a targeted smelter outline but no platform or
machine geometry. Same-frame scene data identified 35 stone blocks and the
smelter with resolved original textures. Terrain diagnostics showed all four
platform section pages READY with nonempty geometry but unselected, while their
chunk columns remained UPLOAD_PENDING with an idle build queue. This was a
publication/scheduling gap rather than missing smelter assets.

Changing only the pitch from 16 to 80, then restoring 16 at the same position,
made the platform and smelter visible. `LoadedMeshes` waits for all required
heightmap surface sections before publishing an outdoor column; `CulledQueue`
previously scheduled only individually visible sections. An elevated visible
platform could consequently wait indefinitely for out-of-view surface sections.
`CulledQueue` now includes those required surface dependencies whenever a column
has a visible section, within the existing view-distance bound. Completely
hidden columns remain culled and unrelated underground sections remain deferred.

The focused `SurfaceDependencySchedulingIntegrationTest` uses actual chunk,
heightmap, culling and queue owners to cover a visible elevated platform with a
hidden surface dependency, an unrelated hidden section, a fully hidden column,
already queued visible sections, and repeated enqueue. A first scheduling
candidate passed the simpler fixtures but still failed the fresh live join:
its visibility scan only considered sections still in the culled queue. The
additional regression covers this entry path, and the final scan considers the
whole column. This supplements the existing outdoor-column publication
fixtures rather than weakening the surface ownership requirement.

Final live acceptance rejoined without moving the camera: the smelter and full
stone platform rendered at (0.5, 100, -3.5), yaw 0, pitch 16. All four platform
columns were READY and contributing coverage with an idle queue. Receipts are
`neoforge-managed-surface-final-cold-join.png/json` and
`neoforge-managed-surface-final-substrate.json`. The earlier
`surface-fixed-cold-join` capture is the rejected first candidate, not acceptance.
The managed reference client remains running with eight ingots; no presentation
time/weather override is active.

## Verification and remaining work

Java 25 checks passed for all play utility tests, root `PlayUtilityTest`, exact
pack preflight/activation rollback integration and the new block-entity packet
regression. All 19 surface-dependency/ChunkRenderer integration checks also pass,
including unchanged outdoor staging, cave/skyless behavior and stale-publication
checks. Local receipts are under the out-of-source inspection directory:
`neoforge-managed-pack-*`, `neoforge-managed-launcher-checks.log`,
`neoforge-managed-pack-regressions.log`, `neoforge-managed-machine-*` and
`neoforge-block-entity-mapping-checks.log`,
`neoforge-managed-mapping-regressions.log` and
`neoforge-surface-dependency-checks.log`. Structural guardrails pass with 361
accepted-debt entries and all four compliance matrices. Raw lifecycle logs are
not tracked.

Other machine menus, specialized item models, managed server provisioning,
generator/sided automation, break/drop fidelity and second-mod energy
interoperability remain open. The main crescent Fabric session was not repacked
or moved. Full Mekanism/full-pack support is not established by this checkpoint.
