# NeoForge machine interaction checkpoint — 2026-12-10

This checkpoint extends [recipes and rendering](2026-12-10-neoforge-recipes-render.md).
It establishes one client-driven processor against the original upstream server;
Mekanism support remains partial. It does not add Mekanism to the existing Fabric
crescent island or establish that Fabric and NeoForge server mods run together.

## Pinned authority and native contracts

The isolated Minecraft 1.20.4 / NeoForge 20.4.253 server runs the original
Mekanism 10.5.20.41 artifact pinned in the discovery evidence. Its exported
registry SHA-256 remained
`efbf7557b9068da5f2ec66d97e5ab4d771b22e751b8b1e7dab72749d092548c5`
after a full server restart. No upstream mod classes execute inside Minosoft.

`ClientPayloadChannels` supplies owned, bounded play payloads to source adapters.
The Fabric facade retains its physical context class and legacy dispatch. The
NeoForge edge translates `neoforge:advanced_open_screen` and
`mekanism:update_container` into a native `MachineContainer`, native inventory
clicks and shared machine energy/progress/access snapshots. Only the Energized
Smelter menu is implemented; other source menus reject explicitly. Pack cleanup
quiesces handlers and closes only containers owned by that adapter.

The exact smelter tracker order contains **13** entries: security-frequency byte
array, security mode, redstone mode, last energy received, energy capacity,
energy per tick, current energy, four recipe error flags, progress and required
ticks. The initial capacity/rate/tick prelude is staged privately. Publication
waits for a complete valid snapshot. Fraction-only energy updates retain the
four decimal places of the upstream unsigned FloatingLong representation.
Malformed updates leave published state intact; stale window IDs are ignored.

Original locale files now supply bounded virtual aliases to the common locale
reader, without modifying the source JAR. The native smelter title resolves in
English. Base standalone English coverage is incomplete: raw vanilla tooltip
keys remain visible. Weighted block models now retain successful bake entries
without null holes; the prior weighted-render exception did not recur in the
rebuilt probe. These changes do not implement the 18 unsupported special item
models reported by the asset loader.

## Actual interaction and persistence

The owned normal-rendering probe joined the separate server on port 25567 and
opened the smelter at `(0,100,0)` using ordinary world interaction. Native GUI
clicks moved one redstone into its energy slot and one raw iron into its input.
A synchronized sample showed 9,350 J and progress 13/200; an immediately later
server sample showed 9,250 J and 15/200. The completed cycle consumed 10,000 J
and added one iron ingot to the previously present output ingot.

Native output and player-slot clicks took both ingots. Authoritative server NBT
confirmed two ingots in the probe inventory and no input/output or energy left
in the machine. Save/flush and client rejoin preserved that state. The probe was
then disconnected, zero players verified, the server saved and stopped, its
process exit observed, and the original server restarted. Rejoining preserved
both player ingots and the empty machine. This is full server restart evidence,
not merely a client reconnect.

Subsequent client-driven cycles consumed redstone energy and produced additional
ingots. The latest authoritative block receipt contains seven output ingots;
the two previously taken player ingots remain separate.

## GUI evidence correction and cache ownership

The earlier disappearing-widget diagnosis was a mistaken reading of rendered
image previews. It was not corroborated by the saved PNG pixels. Direct ImageIO
checks of 27 captures, including the restart image and every purported failing
cycle, verify all 39 slot borders and both native labels: **1,053 slot checks**.
Tooltip-covered captures are excluded from this particular all-slot gate. The
tracked `MekanismMachineCaptureIntegrationTest` repeats the pixel gate when
`MINOSOFT_MACHINE_CAPTURE_ROOT` points to the local inspection directory. Its
successful receipt is `neoforge-inventory-pixels-build.log`; the standalone
cross-check is `neoforge-machine-pixel-validation.log`.

GPU diagnostics independently found zero differences across all 3,912 vertex
words in processing captures. Every read-back triangle index matches the quad
index sequence, and actual VAO attribute/index bindings reference the intended
buffers. The supported smelter screen is therefore accepted for these repeated
processing captures. **Do not retain the previous visual-failure claim as an
open bug on the basis of these images.** Broader menu/model support remains
partial for separate, explicit reasons.

An idle-preparation regression did expose a distinct concrete cache ownership
problem: creating another `GuiMeshBuilder` cleared the same native storage bound
to the retained element cache, shrinking a 24-float cache to zero without
invalidation. `GUIMeshElement` now retains element geometry separately from
upload storage, updates the cache first, and copies/bakes only changed cache
revisions. Direct rendering into an element's own cache uses identity and never
appends the cache to itself. The regression fails before the change and passes
afterward. The machine fixture exercises 20 state changes with idle preparation,
checks geometry retention and verifies idle GPU mesh identity reuse. The GUI
integration suite (22 cases), GUI index unit checks and guardrails pass. This
ownership repair is a separate finding; no claim ties it to nonexistent widget
loss in the captured PNGs.

`GuiCapture` supplies bounded root state/count/revision metadata on the render
thread. Optional `includeGuiGeometry: true` on `visual.capture` adds at most 256
packed quad samples and 4,096 raw vertex/index words per root, with exact
CPU/GPU mismatch counts and binding checks. Ordinary capture does not perform
these additional GPU readbacks. The backend-neutral vertex-buffer diagnostic
methods return unsupported/null for other backends. OpenGL readback uses the
copy-read target, restores its binding, and does not change VAO attachments.
The real OpenGL tessellation pixel fixture verifies vertex/index contents,
partial reads, invalid bounds, draw bindings, restored copy binding, successful
rasterization afterward and GPU resource cleanup. Its receipt is
`neoforge-gpu-readback-checks.log`.

`FramebufferCapture` owns readback, PNG attachment and correlated metadata;
framebuffer bounds are checked before allocation. No new debug operation or
per-frame diagnostic allocation was introduced. Local GPU diagnostic captures
are `neoforge-gpu-words-*`, `neoforge-gpu-process-*`, `neoforge-gpu-quads-*` and
`neoforge-gpu-bindings-*`. Earlier `neoforge-screen-fixed-*` names identify a
build attempt, not a visual defect or its repair.

## Recipe capture after restart

The restart rewrote the recipe export with a different serialization order. The
registry hash stayed identical; the recipe packet SHA-256 changed from
`226afa6876251177a1e2d5c37efce6af30d983541c9d35fcde88e6c53f26cf39` to
`8a98f6dcda61dd28722c07bf32a013074bc928f33152579304911116c3071319`.
The recipe integration check accepts these two exact captured packets and checks
the same recipe counts, serializers and semantic values for either. The second
capture and matching registry are now archived under local inspection
`reference-fixtures/8a98f6dcda61dd28722c07bf32a013074bc928f33152579304911116c3071319/`
to keep future checks independent of the mutable live export path. An initial
rerun caught this changed packet pin; the subsequent semantic rerun is the
acceptance check.

## Checks and local evidence

Focused Java 25 checks pass for source payload ownership, Fabric compatibility,
smelter tracker/security parsing and cleanup, all original recipe payloads,
registry catalogs, locale rollback, weighted model fallback and guardrails. The
machine screen fixture rebuilds native geometry through repeated state changes
and native buffer baking; it is not a GPU visual acceptance test.

Local inspection artifacts (outside source control) include:

- `neoforge-machine-final-checks.log` (changed capture pin detected),
  `neoforge-machine-restart-checks.log` (all five integration fixtures and
  guardrails pass), and `neoforge-machine-screen-checks.log`.
- `neoforge-machine-processing.json` and server inventory/block NBT receipts.
- `neoforge-machine-rejoined.json`, restart player/summary receipts and
  `neoforge-smelter-after-restart.txt`.
- `neoforge-machine-cache-processing.png/json`, which record a complete processing UI;
  `neoforge-screen-cycle3-*` also passes the direct pixel gate after correction.
- `neoforge-machine-cache-now.png`, which shows the subsequent complete idle UI.

The reference server and probe remain running for diagnosis. The original Fabric
crescent game was not repacked, moved or restarted. The [shared inventory checkpoint](2026-12-10-external-pack-inventory.md) adds UI/tooling visibility. Regular pack provisioning,
other machine menus, special models, generator
and sided energy transfer, placement/mining/drop fidelity, and a second mod's
energy interoperability remain unverified. Negotiated channels are not a list of
implemented handlers. No complete Mekanism, full-pack or performance acceptance
is claimed.
