<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: first shared energy primitive

The [adaptation design](../backlog/loader-neutral-mod-adaptation.md) records the
owner's request to normalize Fabric, NeoForge and native contributions before
engine/tool consumption. This evidence covers only its first storage slice.

`modding.api.energy.EnergyStorage` defines bounded integer insert/extract and
read-only simulation. `BoundedEnergyStorage` owns the implementation, including
synchronized reads and mutations. The existing Fabric energy facade delegates
to it and exposes `hostStorage`, preserving its constructor, property getters
and transfer methods. The shared API has no loader or rendering dependencies.

Verified on macOS with Homebrew OpenJDK 25:

```sh
./gradlew :test \
  --tests de.bixilon.minosoft.modding.api.energy.EnergyStorageTest \
  --tests de.bixilon.minosoft.modding.loader.fabric.FabricTechCapabilitiesTest \
  :guardrails:check
./dev/guardrails.sh
git diff --check
```

The focused suite passed all nine tests. It covers native/Fabric shared storage
semantics, simulation, invalid construction, negative transfers, zero capacity,
maximum-long arithmetic, concurrent conservation, existing content decoding,
expansion rejection and owned registration cleanup. Application Kotlin/Java and
test compilation passed; guardrails and compliance-matrix checks passed.

An initial invocation used unqualified `test`, which also selected subproject
tests and failed because the root-specific test filter matched no character-test
tests. The successful invocation above addresses `:test` explicitly.

No game/server process, world, trajectory, pack pin or compliance claim was
changed at this checkpoint. The subsequent [NeoForge discovery and reference
server work](2026-12-10-neoforge-discovery.md) adds metadata import, not a working
Mekanism gameplay adapter yet. Energy
units, conversion, sided ports, rates and multi-store transactions remain target
contracts; the tests do not establish cross-mod energy compatibility or upstream
binary linkage. Full-suite, live gameplay and performance tests were not run for
this storage extraction.

## Follow-up: typed atomic local transfers

The [atomic transfer checkpoint](2026-12-10-energy-atomic-transfers.md) supersedes
the individual-operation-only implementation above. It adds explicit units,
128-bit stores, coherent pair snapshots and two-store commits while preserving
legacy constructors. Conversion, network policies, native machine authority and
actual second-mod interoperability remain unqualified.
