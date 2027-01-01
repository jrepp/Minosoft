<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Main reference-helper rollout

LOADOUT-7 remains partial. The [generated-food recipe
checkpoint](2026-12-11-mekanism-generated-food-recipes.md) is now rolled out to the
primary Core + Generators authority. Its main-helper rollout limitation is
closed: the user's normal game exposes forty food descriptions through the
shared catalog. Other compatibility limits in that checkpoint remain open.

## Exact two-module validation

Before changing the main instance, a separate authority at
`server-instances/mekanism-helper-core-test-20261211` boots the exact Core and
Generators artifacts with the replacement helper. It uses isolated world, game
port 25572 and RCON port 25582, copied configuration, existing accepted EULA and
shared immutable loader libraries. No live main-world Anvil data is copied or
read as a deterministic fixture.

Authority 18561 and final client 20673/generation 3 complete a normal native
join using the prepared two-module view. Shared `recipes.inspect` exposes 2,822
named recipes, including all forty food descriptions. The replacement helper
is byte-identical to the one subsequently installed in the main instance.

Two earlier client-launch attempts fail before ordinary play: missing readable
profile directories, then absent local resource-stack configuration. They are
archived separately and excluded. Creating the isolated directories and copying
only the existing local resource/audio settings resolves those fixture issues.
The same verified live authority 18561 is retained across those observations;
no server is replaced because a client readiness wait expired. No official
Minecraft asset retrieval is enabled. Failed clients 18820/19609 exit, and
final client 20673 plus authority 18561 are retired after main acceptance.

## Controlled main restart and backup

The previous main runtime is client 12767/generation 26 and authority 6148,
world `mekanism-generators-reference`, game/RCON ports 25568/25578. Exact role,
process arguments, account, native pose/inventory, root configuration and mod
hashes, logical server properties, world time and three gamerules are recorded
before mutation. The only connected account is NeoForgeSolar and its GUI has no
open container. The older helper is 8,237 bytes and supplies zero generated food
descriptions; ordinary named recipes total 2,782.

After save-all flush, the user client disconnects, the zero-player guard permits
graceful stop, and both old processes are verified exited. The stopped world is
copied independently into
`~/Library/Caches/Minosoft/modpacks/inspection/neoforge-main-helper-backup-20261211/world/`.
All forty-nine files match their stopped originals by SHA-256. The backup also
retains root configuration, administrative/server files, the previous helper,
the candidate helper and a per-world-file manifest. This is a rollback point,
not a live region-read claim.

Only then is the helper atomically replaced. Core and Generators JAR hashes,
all root configuration hashes and logical server-property values remain exact.
The original Java 25 executable, launch flags, loader/version, world name and
ports are reused. New authority 22166 boots successfully, and the independent
world backup still matches its stopped manifest after startup. No rollback is
needed. This intentional restart supersedes prior checkpoints' main-authority
continuity statements; authority 6148 is now retired.

## Actual main-game verification

Client 23103/generation 27 rejoins on the already-tested immutable client build
`generated-food-catalog-20261211`, main JAR SHA-256
`eda6ad6c5057d9a65e8510c39a27165c6e13b5536517d77373917f869af303e5`.
Main helper SHA-256 is
`0b82a3e984edf132dd9a4a19f413393e3d0bd1ff6a5fc8acb09503b8cf770bfc`.
No client or gameplay mod is rebuilt for this rollout.

The actual main catalog now contains 2,822 named recipes, with forty food rows
matching the exact two-module validation. Each normalized row independently
matches the main authority's newly captured binary table and catalog hash.
Original base settings remain 100 ticks and 200 J/t, yielding 20,000 J base cost;
apple/bread/beef retain 200/250/400 mB outputs. The live source supplies these
descriptions rather than a client-side fallback.

All sixteen occupied native inventory slots and native pose/health match
before/after. Eleven complete source account fields match exactly: Inventory,
EnderItems, Pos, Rotation, UUID, Health, XpLevel, XpP, SelectedItemSlot,
playerGameType and Dimension. Recorded world game time continues monotonically
and doDaylightCycle/doWeatherCycle/doMobSpawning values remain exact. The backup
proves a complete stopped save is recoverable; no claim compares changing live
region bytes after gameplay resumes.

Fabric island client 27900 and its authority 27807 remain running without
mutation and the island is render-ready. Isolated validation client/source
processes exit through guarded shutdown and their debug endpoint disappears.
Zero-player stop preconditions are enforced by the bounded RCON drivers; those
drivers do not print their internal list response. Main user readiness and source
availability are verified independently of the default managed-server status
fields, which do not own this custom authority.

## Evidence and remaining scope

Raw evidence uses `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-main-helper-`. `authority-launch.json` and `user-launch.json`
under that prefix now identify the active main runtime. Acceptance verifies
backup hashes, source/helper identities, exact configuration/account/native
state, both two-module joins, forty-row table equality and process retirement.

There are no repository source changes in this rollout. Existing validation for
the unchanged client/helper implementation remains 260 integration checks,
3,365 root tests (804 optional skips), 116 launcher tests and unchanged-baseline
guardrails, as recorded in the preceding checkpoint. This rollout adds actual
two-module and main-runtime evidence rather than rerunning unrelated checks.

Full-goal completion and human approval remain false. NBT-dependent food
variants, other processors/reactors, tools/modules and equipped gear, remaining
rendering, IE formation/wires/local simulation, arbitrary source execution and
combined Fabric/NeoForge authority remain open.
