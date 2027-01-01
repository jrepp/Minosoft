<!-- Copyright (C) 2026 Jacob Repp -->

# Client evidence map

The [heater checkpoint](../evidence/2026-12-11-mekanism-heaters.md) adds a shared
fuel row and numeric energy-demand editor to native machine screens. Thermal
updates preserve an edited draft, source acknowledgement updates its label, and
zero-capacity storage renders as zero/zero. The UI consumes common typed state
and callbacks; original protocol details remain in the adapter.

## Boundary

The client layer composes boot, profiles/accounts, status/play sessions, outbound
input and commands, the Eros launcher, terminal/headless interaction, and the
network protocol client. Graphics has its own map even though it is currently
constructed from a play session.

## Evidence map

| Status | Claim | Evidence |
| --- | --- | --- |
| Observed | One process can create multiple play/status sessions. | Session construction is instance-based; `PlaySession` tracks session-owned registries/world/settings and companion collections of active connections. |
| Observed | Eros and CLI are two application surfaces over shared runtime/session behavior. | `gui/eros/`, `terminal/`, boot options in `Minosoft.kt`. |
| Observed | The network client is Netty-backed and stateful. | `protocol/network/network/client/netty/`, `NetworkConnection`, and protocol states. |
| Observed | Packet classes perform explicit version-aware decoding/handling. | `protocol/packets/` and protocol integration fixtures. |
| Observed | `PlaySession` directly constructs `Rendering` today. | `PlaySession.rendering` is marked deprecated pending a module split. |
| Verified | CI exercises the unit and integration suites on Linux. Windows and macOS wait for the nightly job of the [CI plan](../program/ci-plan.md). | `.github/workflows/build.yml`. |
| Verified | The pause menu exposes active Fabric pack functionality and process-local load/hook/performance diagnostics without requiring Eros or JavaFX. | `FabricModSettingsMenu`, `FabricModDiagnosticsMenu`, and [2026-07-22 catalog/diagnostics evidence](../evidence/2026-07-22-fabric-catalog-diagnostics.md). |
| Verified | Source-native configuration screens provide categories/tabs, focused search, hover descriptions, virtualized clipped rows/grids, dialogs, banners, map interaction, and synchronized machine presentation models. The Mod settings catalog decodes descriptions, icon paths, badges, parents, and dependencies and routes configurable owners directly to their schemas. | `SettingsFormMenu`, `ClippedVirtualGridElement`, `MapCanvasElement`, `FabricMachineScreens`, `FabricModSettingsMenu`, focused tests, and [Fabric UI evidence](../evidence/2026-07-24-fabric-ui-framework.md). |
| Verified | The exact Distant Horizons adapter registers native persisted rendering, generation, storage, and multiplayer settings. Its remote path waits for an advertised source-native server capability, requests explicit missing positions from the immediate neighbouring chunks outward, using retained tiles rather than a square native-distance exclusion, retains at most 32 pending tiles, expires stale requests, and decodes bounded responses into the same detached store used by exploration and persistence. Modern Fabric payloads use the protocol packet's raw remainder rather than adding a nested byte-array length. | `DistantHorizonsOptions`, `DistantLodNetworkClient`, `DistantLodProtocol`, `FabricClientPayloadChannels.send`, focused tests, managed-server counters, [missing-ring regression evidence](../evidence/2026-09-07-small-survival-render-inputs-and-lod-coverage.md), and [DH/Bliss integration evidence](../evidence/2026-07-29-distant-horizons-bliss-integration.md). |
| Verified | The pause menu exposes profile-backed Audio and Advanced Audio pages with a live engine state, bounded volume changes, sound-family policies, test output, stop-all, and an explicit restart boundary for engine startup. | `AudioMenu`, `AudioAdvancedMenu`, `AudioControls`, and [audio-menu evidence](../evidence/2026-07-22-audio-menu.md). |
| Verified | Client debug automation exposes framebuffer capture/sampling, normal-path key/text/mouse/scroll injection, immutable session/player/world DTOs, loaded-only block/AOI sampling, and mod providers through an opt-in user-owned endpoint. | `ClientDebugChannel` and [debug control-plane evidence](../evidence/2026-07-22-debug-control-plane.md). |
| Verified | The standard Minecraft F2 binding captures the final framebuffer and stores `yyyy-MM-dd_HH.mm.ss[_N].png` directly beneath the active game home's `screenshots/` directory. Capture readback stays on the render path, PNG storage stays on the I/O pool, and the existing clickable saved/delete chat response remains intact. | `DefaultKeyBindings.SCREENSHOT`, `ScreenshotTaker`, focused naming/storage tests, live injected F2 acceptance, and [screenshot/terrain evidence](../evidence/2026-07-28-screenshot-and-terrain-stability.md). |
| Verified | The Fabric source bridge exposes owned start/end client-tick callbacks around one ordered play-session cycle at 20 Hz. | `FabricClientTickEvents`, `SessionTicker`, and [tick evidence](../evidence/2026-07-22-fabric-client-tick-events.md). |
| Verified | Fabric API can observe session-asset, shader, and texture reload transactions through owned prepare/apply/complete/failed callbacks; initial session assets are prepared before publication. | `FabricResourceReloadEvents`, `PlaySession.load`, `ReloadCommand`, and [resource-reload evidence](../evidence/2026-07-22-fabric-resource-reload-events.md). |
| Verified | Normalized key, character, mouse-move, and scroll observations share the normal GLFW/debug-injection path; source-native configurable bindings attach to every render session and remove individual callbacks on close. | `FabricInputEvents`, `FabricKeyBindings`, `InputManager`, and [input/connection evidence](../evidence/2026-07-22-fabric-input-connection-events.md). |
| Verified | Each play session publishes owned created, state-changed, joined, and disconnected callbacks directly from its observable state machine. | `FabricClientConnectionEvents`, `PlaySession`, and [input/connection evidence](../evidence/2026-07-22-fabric-input-connection-events.md). |
| Verified | Server-announced view distance from modern initialization and runtime update packets remains authoritative across incomplete chunk delivery, movement, unload, and respawn. Protocols without an announcement retain the loaded-chunk-bounds estimate. | `InitializeS2CP`, `ViewDistanceS2CP`, `WorldView`, and `WorldViewServerDistanceTest`. |
| Verified | Local survival mining emits the target block sound group's positional `hit` event at a monotonic 200 ms cadence, while remote block-break animation packets emit the same event from the packet's world position and exclude the local player. Completion remains the separate world `destroy` event. | `SurvivalDigger`, `BlockHitAudio`, `BlockHitCadence`, `BlockBreakAnimationS2CP`, and [harvesting evidence](../evidence/2026-07-22-resource-pack-opengl-audio.md). |
| Verified | Chat execution expands the exact `/gamemode c` and `/gamemode s` aliases to vanilla command arguments before server-command-tree parsing, then uses the normal version-aware command transport; unrelated commands and chat remain unchanged. | `CommandAliases`, `ChatNode`, focused unit/integration tests, and [gamemode alias evidence](../evidence/2026-07-23-creative-catalog-gamemode-aliases.md). |
| Verified | Creative creature spawning is permission-aware: the UI enables `Spawn` only when the server command tree grants `/summon`, then sends an absolute three-block-ahead request through the normal command transport without locally mutating the world. | `CreatureSpawnCommand`, `CommandNode.hasDirectChild`, focused tests, and [creature catalog evidence](../evidence/2026-07-26-creative-creature-catalog.md). |
| Verified | Creative sheep entries expose fixed woolly/sheared presets. Their command suffixes are closed enum values rather than user-provided NBT, and the world renderer gates an inflated dye-tinted wool feature from synchronized sheared state. | `CreatureSpawnVariant`, `SheepRenderer`, sheep skeletal resources, focused tests, and [creature catalog evidence](../evidence/2026-07-26-creative-creature-catalog.md). |
| Verified | Eros opens on a Minecraft-style title activity whose Multiplayer, Profiles & Options, Mods, and Quit actions reuse existing launcher flows. Direct-connect, `--no-eros`, and headless launch remain outside this JavaFX boundary. | `TitleController`, `ErosMainActivities`, `MainErosController`, focused resource tests, and [mob/title evidence](../evidence/2026-07-23-mob-rendering-title-menu.md). |
| Verified | Double-tapping forward within the shared 300 ms window publishes one accumulated start-sprint action; typing consumers and input clear boundaries do not feed the movement binding, and held Control remains unchanged. | `CameraInput`, `KeyActionFilter.DoublePress`, `PersonView`, focused tests, and [double-tap sprint evidence](../evidence/2026-07-23-double-tap-sprint.md). |
| Verified | A win-game event opens scrolling Minosoft credits assembled only from the project-local `minosoft:texts/credits.json` resource and same-key local pack/mod contributions; closing or completing it uses the ordinary respawn action. | `CreditsContent`, `CreditsScreen`, focused tests, and [credits parity evidence](../evidence/2026-07-23-credits-parity.md). |

## Stable contracts

- Preserve multi-session isolation and protocol-version compatibility.
- Headless and `--no-eros` paths must not construct JavaFX controls.
- Keep transport framing, packet decoding, domain mutation, and presentation
  distinguishable so failures retain packet/state context.
- Online authentication/encryption and offline accounts are distinct modes; do
  not silently downgrade when a server requests encryption.
- Long-running network/asset work stays off the JavaFX application thread.

## Trajectory

**Target:** make client orchestration a replaceable client generation behind
explicit server, model, simulation, and graphics ports. Replace the deprecated
`PlaySession` → concrete `Rendering` link with a lifecycle boundary that supports
headless testing, reloadable mod extensions, and whole-client generation restart.

The first clean client reload may disconnect and recreate sessions rather than
migrating a live object graph. Persist only a stable launch/reconnect descriptor
across the boundary; add state migration later only for explicitly versioned
data. A client-generation reload also disposes its child mod generations.

## Next evidence

1. Trace boot to status/play session creation for Eros and CLI independently.
2. Map session lifecycle states, owners, cleanup, and retry behavior.
3. Map packet decode → model update → event → presentation for representative
   login, chunk, entity, chat, and light paths.
4. Identify client extension points that can become stable mod API.
5. Separate the minimum stable launch descriptor from live session/model state.

## Validation

- Protocol unit/integration packages and packet fixtures
- Config and Eros integration packages for launcher/profile changes
- Normal graphical launch plus headless/no-Eros launch for boundary changes
- At least the versions adjacent to any changed packet boundary

## References

- [Architecture: Core and Eros](../../Architecture.md)
- [Headless mode](../../Headless.md)
- [Version support](../../VersionSupport.md)

LOADOUT-7 [access-mode checkpoint](../evidence/2026-12-11-mekanism-security-controls.md): 66 supported machine/storage variants expose owner-only local access controls through shared native snapshots and request callbacks. Original 198 states / 396 exact commands and 396 rejected non-owner requests pass. World initialization now retains the login UUID instead of falling back to a different offline account identity. Native owner modes, reopen persistence, non-owner denial and tank equipment separation pass; twelve PNGs retain 480 slot borders. User generation 17 preserves inventory/pose and eleven source fields; 236 integration tests pass. Owner policy/desk editing and wider compatibility remain partial.

LOADOUT-7 [effective-policy checkpoint](../evidence/2026-12-11-mekanism-security-policy.md): synchronized protection and original restriction ordering become typed local/effective access state before native consumption. All 2,376 original cases across 66 variants pass. Native owner-policy changes, private-vs-trusted ordering, reopen and non-owner denial pass; twelve PNGs retain 476 slots and effective captions. Config hash and original policy are restored; user generation 18 preserves inventory/pose and eleven source fields. 238 integration checks pass. Security Desk/trust editing and broader compatibility remain partial.

LOADOUT-7 [Security Desk checkpoint](../evidence/2026-12-11-mekanism-security-desk.md): Native Security Desk mode/override/trust editing, complete account input and two-row pagination now work. Remote GUI initialization respects protocol container ownership; forced server close clears the active native menu without a close-packet echo. Live trust revocation closes an open visitor menu and denies a fresh open. Final regression: 243 integration checks; the broader deliverable remains partial.

LOADOUT-7 [chemical processor checkpoint](../evidence/2026-12-11-mekanism-chemical-processors.md): Native Chemical Oxidizer and Chemical Infuser menus, a recovered-container processing chain, routing/ejection and speed-upgrade actions pass. Native layouts reserve room for low source slots and the common energy bar. User generation 20 adopts with inventory/pose/source fields preserved. Final regression: 245 integration checks; the wider deliverable remains partial.

LOADOUT-7 [ore-refining checkpoint](../evidence/2026-12-11-mekanism-ore-refining.md): Three native ore-refining menus complete iron ore → dirty slurry → clean slurry → five crystals. Compact native Washer geometry keeps the access tab and every slot on screen; GUI input targets are regression-tested. Generation 21 adopts with account state preserved. Final regression: 248 integration checks; the broader deliverable remains partial.

LOADOUT-7 [conversion/reaction checkpoint](../evidence/2026-12-11-mekanism-conversion-reaction.md): The optional common conversion panel uses acknowledged state and fits beside existing redstone/port controls. Rotary bucket round trip and two PRC recipes pass native input, physical gas transfer, slot-pixel and source restart checks. User generation 22 adopts with account state preserved. Final regression: 251 integration checks; the broader deliverable remains partial.

LOADOUT-7 [pigment-processing checkpoint](../evidence/2026-12-11-mekanism-pigment-processing.md): Three pigment menus reuse shared layouts and chemical/port controls. Native red/blue dye → purple pigment → purple wool processing, all slot hit targets, restart retention and upper Mixer interaction pass. User generation 23 adopts with inventory and pose preserved. Final regression: 254 integration checks; the broader deliverable remains partial.

LOADOUT-7 [food/Combiner checkpoint](../evidence/2026-12-11-mekanism-food-combiner.md): Combiner and Nutritional Liquifier reuse common slots, fluid/port/upgrade/access controls. Native two-item gravel processing and apple/bread paste conversion, bucket recovery, source restart and slot-pixel checks pass; user generation 24 adopts with account state preserved. Final regression: 257 integration checks; the broader deliverable remains partial.

LOADOUT-7 [generated-food recipe checkpoint](../evidence/2026-12-11-mekanism-generated-food-recipes.md): Generic read-only recipes.inspect exposes bounded native processing descriptions and exact name associations. Final normal joins expose 3,930 named rows including forty source-generated food descriptions; reconnect and three-page equality pass. User generation 26 joins the older helper without inventing unavailable food data. Final regression: 260 integration checks; the broader deliverable remains partial.

LOADOUT-7 [main helper rollout](../evidence/2026-12-11-mekanism-main-helper-rollout.md): User generation 27 now receives all forty default-food descriptions in the actual two-module game (2,822 named recipes total). Sixteen native slots, pose/health and complete account fields survive the controlled source helper restart. This runtime rollout reuses the unchanged implementation with 260 integration checks; the broader deliverable remains partial.

LOADOUT-7 [Electric Pump checkpoint](../evidence/2026-12-11-mekanism-electric-pump.md): The native Electric Pump screen preserves all real slot IDs and shows selected fluid, activity and actual consumption. Forty-one framebuffer slot borders and native filter insertion/removal/recovery pass. Shared machine screens now show consumption when no maximum output rate occupies that line. The broader deliverable remains partial.

LOADOUT-7 [Fluidic Plenisher checkpoint](../evidence/2026-12-11-mekanism-fluidic-plenisher.md): The native fluid-device layout now serves Pump and Plenisher without source checks in shared presentation. Discovery and activity captions remain independent; native bucket/upgrade actions and all 41 slot borders pass, along with discovery-label and hit-routing integration checks. The broader deliverable remains partial.

LOADOUT-7 [Solar Neutron Activator checkpoint](../evidence/2026-12-11-mekanism-solar-neutron-activator.md): The shared machine screen supports the Activator without energy, upgrades or fabricated progress. Native chemical-container transfer, upper bounding-block interaction, gas auto-output and 38 slot borders pass; the shared port panel disables fixed-side controls. The broader deliverable remains partial.

LOADOUT-7 [Isotopic Centrifuge checkpoint](../evidence/2026-12-11-mekanism-isotopic-centrifuge.md): Native Centrifuge presentation retains three real container/power slots, two upgrade slots and measured consumption without fabricated recipe progress. Native processing shows 200/400 J per tick, all 41 slot borders pass, and output containers/upgrades are recovered. The broader deliverable remains partial.

LOADOUT-7 [Robit item-skin checkpoint](../evidence/2026-12-11-mekanism-robit-item-skins.md): A native negative control reproduces thirteen invisible Robit icons despite occupied slots. The corrected build renders thirteen distinct skin crops, Allay geometry and a held model; native take/return preserves all source stacks. Main generation 36 adopts with inventory/account preserved. The broader deliverable remains partial.

LOADOUT-7 [QIO world-model checkpoint](../evidence/2026-12-11-mekanism-qio-world-models.md): A connected Adapter is invisible on the previous client; same-authority native comparison verifies corrected geometry, emission and three frequency colors. Main generation 37 adopts with account/inventory/pose preserved. The broader deliverable remains partial.

LOADOUT-7 [QIO Drive Array checkpoint](../evidence/2026-12-11-mekanism-qio-drive-array.md): The previously unsupported original Drive Array menu now works through native slots/frequency controls. Native placement, source capacity, three group modes, item recovery and restart pass; generation 38 adopts with inventory/account/pose preserved. The broader deliverable remains partial.

LOADOUT-7 [QIO transfer checkpoint](../evidence/2026-12-11-mekanism-qio-transfer.md): Native item-rule editing now supports ghost references through carried-item drag events, acknowledged exact/fuzzy/pattern filters and paged row controls. Eighteen native frames verify 666 slot borders and visible sidebar headers; generation 39 adopts with source account/inventory preserved. The broader deliverable remains partial.
