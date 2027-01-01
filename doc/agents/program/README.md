<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Program: full-stack survival capstone

This directory is the single place that says what the fork is delivering, in
what order, and how progress is judged. Evidence maps (`../areas/`) describe
what is true; backlogs (`../backlog/`) hold detailed technical plans; this
program decides sequence and scope across them.

- [Capstone definition](capstone.md): the target experience, the full stack,
  and the exit gate.
- [Workstreams](workstreams.md): ordered deliverables and gates per stream.
- [CI and checks plan](ci-plan.md): which checks run at which tier (GUARD-7).
- [Launcher design](launcher-design.md): the proposed modpack-aware launcher
  (COURIER-12), its journeys, options and delivery plan.
- [Pack contract](pack-contract.md): draft, awaiting owner approval, of the
  pack format shared by content-forge and Minosoft (FORGE-6).
- [Asset provenance map](../guides/asset-provenance.md): where each asset
  family is authored, generated, mounted and pinned today (FORGE-5).

Established 2026-12-03. Later status updates link dated evidence.

## Goal

A harvesting-focused survival playthrough on one fresh world, with every mod in
the capstone stack active, shader lighting and water at a playable frame rate,
and generated content in the gameplay loop. It is delivered as a repeatable,
pinned client/server pack pair, not as a one-off session.

## Where we start

- Nothing has been played in survival. The `small-survival` world is forced to
  creative; survival evidence is limited to mining feedback, one block break
  and the death/respawn screen.
- No pack holds every mod. Tech Reborn runs only in a local world and is
  deferred from the capstone; EMF/ETF and the wizard each live in a separate
  pack or server.
- Play depends on a launcher-managed official Minecraft 1.20.4 Fabric server.
  Client and server packs are selected independently and nothing verifies
  that the pair is compatible.
- The tuned Bliss shader options exist only in a local cache directory.
- Code structure has drifted: 370 baselined structural violations and 19
  production files above 800 lines, most added by this fork.

## Milestones

Milestones are sequential. Each has one exit gate; a milestone is done when its
gate is recorded as evidence, not when the code is merged.

| ID | Milestone | Exit gate | Status |
| --- | --- | --- | --- |
| M0 | Foundation | Commit gates on locally; all in-flight work landed on `origin/main` | Done 2026-12-03 |
| M1 | Gates in CI | The CI and checks plan is written and delivered: `check`, guardrails, Java lint, pack and matrix validation run on `main` and on pull requests as required checks | In progress |
| M2 | One stack, one world | The capstone pack pair resolves and verifies; a fresh survival world runs on an isolated server instance; the client joins with every stack mod reporting its adapter | Not started |
| M3 | Vanilla harvest loop | Scenario-proven in survival: break, drop, pickup, craft, tool tiers, smelt, farm, eat, sleep, die and respawn | Not started |
| M4 | Modded harvest loop | Naturalist animals harvested, JEI consulted for a recipe and Inventory Management used on storage, all against the server | Not started |
| M5 | Lighting and water | Chosen shader pack passes the water, lighting and Distant Horizons gates at 60 FPS, with options checked in | In progress ([basic acceptance](../evidence/2026-12-08-far-terrain-basic-validation.md)) |
| M6 | Generated content in the loop | Generated blocks and items are obtainable, placeable, craftable and correctly rendered in the capstone world | Not started |
| M7 | Capstone run | Scripted run passes twice, then a 60 to 90 minute human playthrough completes with a recorded evidence bundle | Not started |

M1 is planned first and runs alongside M2 so it does not delay the pivot to
production work, but it must close before M3 starts. M5 and M6 may proceed in
parallel with M3 and M4 once M2 is done. M7 requires all of M1 to M6.

## Workstreams

| Name | Deliverable prefix | Scope | Primary maps | Feeds |
| --- | --- | --- | --- | --- |
| **Trunk** | `TRUNK-n` | Integration and branch hygiene | 07 | M0 |
| **Guardrail** | `GUARD-n` | Code health, guardrails and CI | all | M0, M1, continuous |
| **Courier** | `COURIER-n` | Content and pack delivery, launcher | 04, 07, 08 | M2, M7 |
| **Loadout** | `LOADOUT-n` | Unified capstone stack | 08 | M2, M4 |
| **Harvest** | `HARVEST-n` | Survival and harvest loop | 02, 03, 06 | M3, M4 |
| **Lantern** | `LANTERN-n` | Shaders, lighting and water | 05 | M5 |
| **Fauna** | `FAUNA-n` | Entities and creatures | 02, 05, 08 | M4 |
| **Forge** | `FORGE-n` | Generated content | 01, 05, 08 | M6 |
| **Workbench** | `BENCH-n` | Trajectory, acceptance and performance tooling | 07, 09 | all |

## Order of attack

1. Trunk to close M0 quickly: commit the in-flight work and get it onto
   `origin/main`, then pivot. Everything else lands on a clean `main`.
2. Guardrail writes the M1 CI and checks plan and delivers it alongside the
   next step.
3. Courier and Loadout to close M2. The pack pair and isolated server are the
   substrate every later gate is measured on; proving gameplay on the current
   split packs would have to be repeated.
4. Harvest on vanilla verbs (M3) with Lantern and Forge in parallel.
5. Fauna and Harvest modded verbs (M4).
6. Freeze the stack, prove a clean-clone reproduction, run M7.

## How work is tracked

- **Isolation:** one git worktree and branch per deliverable, named for its
  ID (for example `courier-4-verify-pair`), merged to `main` by pull request.
  Do not accumulate several deliverables in one working tree.
- **Unit of work:** a deliverable in `workstreams.md` with an ID such as
  `COURIER-2`. Commits and evidence files cite the ID.
- **Status vocabulary:** `Not started`, `In progress`, `Blocked (reason)`,
  `Done (evidence link)`. A deliverable is `Done` only with a linked evidence
  file or passing scenario.
- **Evidence:** durable conclusions go to `../evidence/YYYY-MM-DD-topic.md`;
  the owning area map and ladder row are updated in the same change.
- **Scope control:** new work is attached to an existing deliverable or added
  as a new one with a milestone. Work that serves no milestone goes to a
  backlog file, not into the program.
- **Decisions:** open decisions are listed in `capstone.md`. Record the
  decision, date and reason there when it is made.
- **Review cadence:** update the status columns here when a gate closes or a
  blocker appears; do not record session-level progress.
