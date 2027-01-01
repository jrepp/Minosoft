<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: original IE login templates become native structure descriptions

IE's original login template packet now normalizes into shared session-local
structure data. A real login capture matches an independently exported original
serializer payload byte for byte. Native integration consumes all 22 templates,
1,364 block entries and 52 NBT-bearing entries. This closes a startup data gap;
normal three-mod activation, structure presentation and formation gameplay remain
separate unfinished work.

## Shared fundamentals

`BlockStructure` retains bounded dimensions, native block states, relative
positions and optional immutable NBT. It preserves air entries explicitly.
Coordinates must be inside the structure, positions unique, each dimension at
most 256 and each part list at most 65,536. Collections are copied and read-only.
The description does not place world blocks or infer source formation rules.

`Registries.structures` is a session-local `BlockStructureCatalog`, independent
of parent registries. It publishes immutable complete snapshots. Source data
leases replace only their own contribution; ID collisions or aggregate budget
failures leave the prior snapshot intact. Catalogs allow 32 concurrent owners,
256 total template IDs and 65,536 total parts. New source leases invalidate older
writers, and an old close cannot clear a newer contribution. Closing releases
owned data; retained snapshots remain readable and unchanged. This is a local
data store, not an additional global callback/publication service family.

`ImmutableNbtCompound` provides shared bounded typed NBT, including detached
snapshots for consumers. Arrays retain their tag kinds and are copied both on
input and export. It reuses the existing exact ingredient predicate's depth,
node and byte budgets. `ExactRecipeNbt` now delegates to this common data type,
preserving its constructor, matching, equality and hashing APIs. World structure
data therefore does not depend on a recipe-specific representation.

## Source adapter and original authority

`ImmersiveEngineeringStructures` owns the existing play-payload channel
`immersiveengineering:multiblock_sync`. Only mapped Minecraft 1.20.4 / NeoForge
20.4.253 / IE 11.7.0-184 sessions are accepted. Bounded counts, source state IDs,
resource IDs, positions and unnamed NBT normalize before a catalog contribution
is touched. Unknown states, malformed dimensions/positions/NBT, duplicate names
and trailing bytes reject the complete update. Retiring the receiver first
quiesces delivery, then removes each session's contribution while attempting all
cleanup. There is no IE branching in the shared structure classes.

The optional `StructureWireExport` reference helper invokes the pinned original
public multiblock APIs and original message serializer. It has no bundled IE
implementation or mandatory IE compile dependency. It exports only when the
exact IE artifact is installed, at the same completed first-tick boundary as the
other reference fixtures, and atomically writes a payload capped at one MiB.
It enumerates the same registered template multiblocks as the source login
listener, including the source template palette and its NBT.

An independent socket probe then completed configuration, briefly joined the
isolated reference world and captured the actual clientbound login payload
(packet ID 24). It sent no gameplay actions and disconnected immediately after
capture. The live payload is 21,273 bytes, SHA-256
`66144ff141e801823826f343137c5808b914e76784991613b6bd848b04bc0adf`,
exactly matching the earlier original serializer export. The native test uses
the actual login generation's catalog, SHA-256
`d987fa99564cfa9019b1bca1d8dc1c2b63f95b361c79fa22538f24a999c736b4`.
The earlier independent export catalog was
`d25cab69280a82a8609bd97582f42541c20023228da347b09c9f5e3629955c32`;
numeric item permutations differ between starts, while the template block-state
wire body remains identical. Original files and probe receipts stay outside source.

## Validation and continuity

The native test dispatches the pinned live body through the existing owned play
receiver in two independent sessions. It verifies template/part/NBT totals,
crusher dimensions 5×3×3 with 45 parts, nine hoppers and seven explicit air entries,
and the 3×3×3 blast furnace with 27 blast-brick entries. NBT exports are detached.
Malformed counts, truncated/trailing data, invalid dimensions, unknown states,
out-of-bounds or duplicate positions, wrong NBT roots and duplicate template IDs
cannot replace the prior complete snapshot. Unmapped sessions reject, sessions
do not share data, and receiver retirement removes both contributions.

Unit cases cover immutable snapshots and arrays, typed array/list/numeric
identity, excessive/cyclic/unsupported NBT, contribution collisions, stale
writers/retirement, owner/template budgets and invalid dimensions. The complete
existing recipe/ingredient suites exercise the moved exact-NBT representation.
Java 25 root suite: 3,329 cases, 2,525 passing, 804 configured skips and zero
failures/errors. All 58 configured integration cases pass without skips. The
opt-in reference helper builds with existing lint/Error Prone gates. Guardrails
cover 4,619 source files and 13 rules with unchanged 361 accepted debts; four
compliance matrices cover 41 rows and 46 pins. Raw receipts
use `neoforge-ie-structures-` in the external inspection store.

The reference authority was saved and stopped with zero players. Three save
files created by the isolated `StructureProbe` profile were removed after their
creation times and UUID were checked; its server user-cache entry remains.
Transfer temporary directories are absent. Both existing native/Fabric clients
and their authorities were not restarted or mutated; both clients remain
joined/render-ready. These observations do not establish adoption of this new
receiver by the running native client or a rendered three-mod Minosoft join.

Normal three-mod activation still needs declaration/recipe revision handling and
source presentation/interaction support. This template data alone does not
implement IE's manual, trigger/master rules, multiblock renderer or electrical
port execution. The original source itself also limits this template sync to
login; it does not supply a general in-world template reload contract.
