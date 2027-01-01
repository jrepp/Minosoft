<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: Bio-Generator and independent machine activity

## Source schema and native contracts

The pinned Bio-Generator now uses the shared MachineContainer screen, fluid
storage, energy, redstone and muffling controls. Original observation confirms
six base trackers: access, security, redstone, fluid, energy received and stored
energy. Muffling progress/count append at indices 6/7. Both visible inventory
slots reuse the fuel/charging layout; the two upgrade slots remain gated by
accepted upgrade state. No new engine screen or source-format branch was added.

MekanismBioGeneratorConfigurations requires synchronized generator-storage.toml
(storage.bioGenerator) and generators.toml (bio_generator tankCapacity and
bioGeneration). Capacities/rates retain exact four-place energy quanta and
unsigned source saturation; tank capacity must be a positive signed integer.
Partial config, duplicates, bad bounds/types/precision and oversized input do
not become usable limits. Configuration remains session-owned.

Unlike the Gas-Burning Generator, the Bio-Generator does not send a production
tracker. Its original GUI selects configured production using replicated active
block state. The adapter therefore combines that state with accepted inventory
properties before publishing a native snapshot. MekanismMachinePropertyState
can rebuild complete accepted values at a new monotonically increasing revision;
incomplete tracker/upgrade state does not produce a refreshed snapshot.
MekanismMachineActivity owns a quiescent world-update observer. It checks only
an opened owned Bio menu in the affected chunk, refreshes only when activity
changes, and retires before its machine decoders. This avoids a frame/tick poll
or a permanently stale rate when no inventory property changes.

Machine diagnostics now read production and revision from the same current
native snapshot. The first native candidate rendered correctly but retained the
last property revision in diagnostics after an activity-only update. The final
candidate fixes that mismatch and has an explicit regression assertion.

## Tests and original artifacts

The original pinned authority emitted the 31-byte base payload, SHA-256
9950b3ab473beb0f392953efa0ea46d0b1029fe66825ea2a00eb91118f8ace05.
The explicit reference fixture corpus now includes 36 factories plus 15 single
machines: 51 upgrade cases. Payloads and source configs are retained under
inspection/neoforge-bio-original-20261211. They remain original-object fixtures,
not native pixels or claims of executing upstream source inside Minosoft.

Integration follows public menu/payload and world-update paths. It requires both
config halves, checks malformed settings preserve pending configuration, decodes
the original payload, switches activity without inventory packets, rejects fuel
over capacity, verifies duplicate activity does not advance revision, and checks
observer retirement. The session fixture explicitly uses production event
parenting; its default deliberately isolates GlobalEventMaster, which initially
prevented this new observer check from receiving updates.

Final Java 25 regression: 3,351 root cases (804 skipped), 116 launcher cases,
192 integration cases across 52 classes, zero failures/errors. Helper build,
installDist, git diff --check and guardrails pass: 4,703 sources, 361 accepted
debt entries, with no baseline changes in this checkpoint.

## Native gameplay evidence

The original isolated mixed authority was PID 96907 on 25570. First candidate
22648/generation 7 verified gameplay; final candidate 31357/generation 8 also
verified corrected diagnostics. Final immutable distribution is
build/install/minosoft-hot-reload/bio-generator-final-20261211, main JAR SHA-256
d665502aca2efd0a5b47d98e0cf80091c99ab2f4cb18b5f54a8aa80e7a23d2cf.

Originally-air cells (4,-60,3) and (5,-60,3) held an east-facing Bio-Generator
and a basic input-only energy cube. Both began empty; source high-redstone mode
kept the generator stopped. One granted Bio Fuel item was inserted through native
inventory actions. The source consumed it into 200 mB of bioethanol, and the
native menu showed 200/24000 mB, 0/160000 J and zero production. Native high-to-low
redstone control started generation. Captures show 350 J/t production, 700 J/t
maximum output, falling fluid and the replicated energy buffer. At completion,
source NBT shows no fuel/stored energy in the generator and exactly 70,000 J in
the cube (200 * 350). The native screen returned to zero production.

The final candidate repeated the complete item-fueling cycle, taking cube energy
from 70,000 to 140,000 J. Its native production/diagnostics correctly changed from
350.0000 to 0.0000 J/t. The muffling panel synchronized 0/1, and a fresh window 2
reopen had clean base state without retaining the earlier upgrade stream.
Actual Bio muffling installation/removal and energy-item charging were not part
of this native check; their normalized paths and the source upgrade corpus are
covered separately. Audio and exact block-render parity remain unqualified.

Reference UI was closed, both fixtures compare-owned restored and verified air,
actor inventory confirmed empty, advancements revoked and actor returned to flat
spawn. Both probe processes exited and their endpoint retired. The isolated
server stopped only after zero players. No test fixture was added to a user world.

## User adoption and scope

User client 36666/generation 8 now runs the final accepted binary, replacing
78815/generation 7 on mekanism-solar-20261210. The account, pack root, home,
profiles and world are unchanged. Immediate complete source-NBT comparisons
match Inventory, EnderItems, Pos, Rotation, UUID, Health, XP fields, selected
slot, game type and dimension. Native state preserves all 16 occupied slots,
exact pose and health 20. Authority 6148 was not restarted; Fabric island client
27900 remains joined/render-ready and unchanged.

Raw evidence is indexed by inspection/neoforge-bio-acceptance.json, with matching
neoforge-bio-* records and PNGs. Six standalone generators now have native menus;
this does not qualify reactor/multiblock gameplay, remaining machine/tool/port
behavior, arbitrary NeoForge execution or a combined Fabric/NeoForge authority.
LOADOUT-7 and the full active goal remain open.
