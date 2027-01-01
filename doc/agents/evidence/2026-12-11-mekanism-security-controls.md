# Native machine access modes and login identity

LOADOUT-7 remains partial. This checkpoint adds native owner-only local access-mode
controls for the 66 supported Mekanism machine/storage variants, preserving the
original server's authority. It does not implement a Security Desk or trust-list
editor, reproduce arbitrary NeoForge execution, or complete the mod pack.

## Architecture and source contract

`MachineSecurityState` carries the accepted machine-local mode and owner through
the existing shared screen snapshot. The independent owner-frequency policy
remains `MachineAccessState`; its mode must not replace the machine's local mode.
The source tracker decoder decorates every supported snapshot before publication.
Invalid local modes reject the candidate without replacing accepted state.

`MachineContainer` exposes an optional typed next/previous request. The source edge
checks active session, current owned container, synchronized revision, loaded block
identity and exact owner UUID before sending the pinned commands. Original
PacketGuiInteract INT envelope and interaction ordinals 30/31 stay in
`MekanismSecurityControl`. The existing quiescent command owner retires callbacks.
No optimistic mode mutation or owner-name comparison authorizes a request.

The native panel shows accepted local mode and owner. With upgrades, an Access /
Upgrades selector switches the right column. Passive storage places access controls
below equipment, preserving all slot hit targets. Owner policy overrides and
Security Desk editing remain separate incomplete behavior; this local-mode panel
is not a complete effective-permission or trust-list editor.

## Login identity defect

The first native probe correctly placed a source-owned Smelter, but owner controls
were disabled. `SuccessS2CP` indexed the server's UUID; `InitializeS2CP` then cleared
the local entity indexes and re-added the player with a null UUID. Offline sessions
fell back to a different local account UUID.

`WorldEntities.initializeLocal` captures the accepted UUID before clearing and
re-indexes it with the assigned entity ID. The ordinary initialization handler
uses this shared operation. An integration test exercises repeated initialization
with a login UUID distinct from the account fallback. Six existing packet fixtures
from 1.7.10 through 1.20.2 still parse correctly. Native 1.20.4 proves the retained
identity now enables the original owner's controls and rejects a different actor.
The earlier disabled-owner probe is diagnostic evidence, not accepted behavior.

## Evidence

The opt-in isolated original helper creates unattached original tiles/menus for
all 66 supported variants: nine processors, 36 factories, five energy cubes,
five fluid tanks, five chemical tanks and six generators. Each exports unowned
state, three local modes with an original owner-frequency tracker, and both
serialized commands. The helper does not join a player or place these blocks.

Headless consumer tests accept 198 original mode states and compare 396 command
payloads byte for byte. All 396 non-owner attempts reject without sending. Unowned,
unsynchronized, malformed-mode and retired-container cases reject, and requests
preserve the accepted snapshot until an original update arrives. The panel and
storage equipment hit-target tests exercise native GUI geometry and controls.

Final native build generation 26 uses CombinedProbe to open its source-owned
Energized Smelter. Next/previous clicks cover public, private and trusted modes;
source NBT and accepted native snapshots agree. Private mode persists into window
2 after close/reopen, and a native request restores public. A newly placed Basic
Chemical Tank separately changes public → private → public through the native
controls below its five equipment slots.

Generation 27 uses the separate AccessVisitor account. Its public Smelter menu
shows disabled owner controls; clicking them leaves source state unchanged. A
source-seeded private fixture denies reopening at the original server. Restoring
public and the recorded camera pose reopens window 2 with controls still disabled.
An earlier reopen attempt after world-only capture changed the camera; resetting
the pose resolves that fixture issue without a client change.

Twelve final PNGs pass 480 exact slot-border checks and twelve Inventory-label
checks at 1928x1118, GUI scale four, origin (612,211). The private-denial world-only
frame fails the same screen oracle. Nine Smelter captures retain 39 slots each;
three tank captures retain 43 each, including all equipment. These are saved-pixel
visibility checks, not human approval or evidence of arbitrary model fidelity.

## Validation and adoption

The final regression passes 236 integration tests in 68 classes with no skips,
3,361 root tests in 381 classes with 804 optional skips, and 116 launcher tests
in 23 classes. All have zero failures/errors. Guardrails pass 4,741 sources and
four compliance matrices at the unchanged 361-entry baseline.

Both compare-owned fixture blocks are restored to air and the surrounding checked
cells remain air. Test inventories are cleared, advancements revoked and spawn
poses restored. All prototype/intermediate/final clients exit. The guarded stop
records zero players before isolated authority 13046 exits; its debug endpoint is
absent. The primary authority is not restarted or modified for these fixtures.

User client 26733/generation 17 adopts immutable `machine-security-layout-20261211`,
main JAR SHA-256
`9fa59dbfb5dd6a74702a69a57786a3b1c72f7e51b11441e996c16fc34530e8dc`.
All 16 occupied native slots, pose and eleven complete source account fields match
before/after. Authority 6148 and Fabric island client 27900 stay running. Previous
user client 8040 exits. The source files and evidence hashes are recorded in
`~/Library/Caches/Minosoft/modpacks/inspection/neoforge-security-acceptance.json`.
Original fixtures are `neoforge-security-original-20261211`; final raw evidence has
prefix `neoforge-security-`. Intermediate native output is retained separately in
`neoforge-security-pre-layout-20261211` and does not qualify the final binary.

Remaining work includes owner policy overrides and Security Desk/trust editing,
additional machine menus and tools/modules, fluid world tier tint and item-layer
ExtraFaceData, broader IE formation/wires and local simulation, arbitrary source
mod execution and combined Fabric/NeoForge authority. The adapter still reports
partial; LOADOUT-7 and the full thread goal are not complete.

The follow-up [effective-policy checkpoint](2026-12-11-mekanism-security-policy.md)
now distinguishes local/effective mode and applies synchronized protection plus
owner policy in the frontend. Security Desk/trust editing remains incomplete.
