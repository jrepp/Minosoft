<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: shared external-pack activation ownership

Fabric and NeoForge now acquire and retire registrations through the same
`ModActivationSlot` primitive. The normal `ExternalPackLoader` boundary uses it
as well. A returned handle owns one activation identity: closing an old Fabric
handle after a replacement no longer calls a global stop against the new pack.
Original-artifact Fabric → NeoForge → Fabric activation and a fresh normal
Mekanism client join verify the common path. This is lifecycle ownership and
rollback, not a completed atomic registry publication or mod hot-reload system.

## Failure found and implementation

Previously, `ExternalPackLoader.activate` returned a Fabric closure that called
`FabricPackLoader.deactivate()` without identifying its owner. The sequence
activate A, close A, activate B, close A again could therefore retire B. The
NeoForge edge returned a registration scope, which had different behavior for
the same sequence. Fabric activation/deactivation also invoked adapter and
cleanup callbacks while holding the loader object's monitor.

`modding.runtime.lifecycle.ModActivationSlot` owns an empty/activating/active/
retiring/failed state machine and a source-provided registration scope. It:

- Reserves acquisition before invoking source code and rejects overlap.
- Publishes its active handle only after acquisition returns successfully.
- Rolls back failed acquisition through reverse-order `ModRegistrationScope`
  cleanup, preserving the original failure and suppressing cleanup failures.
- Compares handle identity before retirement. Old and repeated handles cannot
  affect a later activation, including a different source format.
- Runs acquisition and cleanup outside its state lock. New acquisition stays
  blocked until retirement finishes. Administrative close during acquisition
  rejects explicitly rather than racing it.
- Blocks further acquisition after incomplete cleanup. A suppressed host-owned
  marker propagates this state through nested source/external owners; an empty
  outer scope cannot treat failed inner rollback as clean recovery. The host
  must restart after that failure.

`ModRegistrationScope` also now tolerates the same exception object being thrown
by multiple cleanup callbacks. Java forbids suppressing an exception onto
itself; attempting that previously interrupted the remaining cleanup callbacks.
The primary exception is retained and independent retirement continues.

`FabricPackLoader.activate`, `current`, and administrative `deactivate` retain
their existing signatures, and `FabricPackActivation` retains its report/scope
constructor and properties while adding an identity-owned `close`. Its legacy
scope remains the registration context; activation callers close the returned
activation handle. Fabric diagnostics retire after its registrations, outside
the state lock. `NeoForgePackLoader.activate` retains its registration-scope
return type and wraps its shared activation lease in that scope. Neither path
adds source-format branches to engine, inventory, or rendering contracts.

## Verification

All 28 focused Java 25 unit tests pass with no skips. They cover `ModActivationSlotTest`,
`ModRegistrationScopeTest`, `ExternalPackActivationTest`,
`FabricPackPreflightTest`, and `ModPackInventoryTest`. They verify stale leases,
repeated cleanup, bounded concurrent observations, overlap rejection,
construction/acquisition failure, reverse rollback, primary failure preservation,
reused exception instances, nested cleanup failure, and preservation of an
unrelated native inventory after late Fabric publication failure.

Four original-artifact integration scenarios pass with their inputs configured:

1. `NeoForgePackInventoryIntegrationTest`: the exact core pack preserves a native
   inventory when late publication fails, then activates/unloads repeatedly.
2. `NeoForgeGeneratorsPackIntegrationTest`: exact two-module dependencies and
   content, both asset providers, and common inventory acquire and retire.
3. The same class's normal external-edge scenario verifies stale handles,
   direct/normal overlap rejection, and unchanged active inventory/providers.
4. `ExternalPackFormatLifecycleIntegrationTest`: original DH/Bliss Fabric pack
   → original Mekanism/Generators → Fabric, in one host process. A stale handle
   cannot retire the other format. A direct competing Fabric activation reaches
   late common-inventory rejection and rolls its hooks back while preserving
   NeoForge inventory/providers. Final asset providers, Fabric renderer hooks,
   loaded-mod environment, and inventory return to their recorded baselines.

Pinned prepared inputs remain outside source:

| Input | Immutable view suffix |
| --- | --- |
| DH/Bliss Fabric | `distant-horizons-bliss/63bc96772499560070c42c4b2a4408abfd7dd1bfc727d981261b1fe05c8e7cd5` |
| Mekanism core | `mekanism-neoforge/6fcf6db4b4733f27cda1440d172837a3d0064edaf74359693f6adf70eee0c4b4` |
| Mekanism + Generators | `mekanism-generators-neoforge/042d2a4f3233eaa9c34a77820f13b4a54ac241611a2e981a5e481a3a21c5441f` |

Run the unit and integration tasks with their own filters, separately:

```sh
JAVA_HOME=/path/to/jdk25 ./gradlew :test \
  --tests '*ModActivationSlotTest' --tests '*ModRegistrationScopeTest' \
  --tests '*ExternalPackActivationTest' --tests '*FabricPackPreflightTest' \
  --tests '*ModPackInventoryTest'

# Set all three variables to the prepared views above; missing inputs skip.
MINOSOFT_REFERENCE_FABRIC_PACK=/absolute/fabric-view \
MINOSOFT_NEOFORGE_PACK=/absolute/core-view \
MINOSOFT_NEOFORGE_GENERATORS_PACK=/absolute/generators-view \
JAVA_HOME=/path/to/jdk25 ./gradlew :integrationTest \
  --tests '*NeoForgePackInventoryIntegrationTest' \
  --tests '*NeoForgeGeneratorsPackIntegrationTest' \
  --tests '*ExternalPackFormatLifecycleIntegrationTest'
```

An unfiltered root-unit run also executed: 3,249 tests, 19 failures, 783 skips.
Its failures are retained separately: seventeen Gecko baked-reference cases
received missing-reference-artifact assumption failures inside exception
assertions, one Naturalist alligator glow-mask reference required a missing
value, and one Iris reference shader-contract assertion differed. That run is
not a passing broad-suite claim. The later [reference-suite repair](2026-12-10-reference-validation.md)
resolves those default-suite failures and separately verifies configured geometry
and the missing model shader route in OpenGL. The focused activation regressions and four
configured artifact integration scenarios pass. Structural guardrails pass
without changing accepted-debt limits.

## Native client evidence

The prior Solar client was recorded and stopped before replacing its installed
distribution. Its endpoint retired while its original NeoForge reference server
remained game-ready. Normal `play.sh start client` rebuilt/installed the updated
code and restored trajectory `mekanism-solar-20261210`, actor `NeoForgeSolar`,
against `127.0.0.1:25568` with the same two-module pack and standalone content.

The new client reports negotiated 24 registries, 29,360 states, ten configs,
common two-entry partial mod inventory, joined and render-ready state. A native
right-use opened the existing Solar Generator menu, then Escape closed it.
The updated client was then stopped; its process and endpoint retired without
an error in the captured shutdown interval. A second normal start restored the
Solar session with the same code. Original inventory, pose, dimension, clear
frozen noon, presentation and shader state are checked against the recorded values. The main Fabric crescent island
retains its existing processes and readiness. No fixture blocks or inventory
contents were changed for this checkpoint.

Raw evidence is under the out-of-source inspection root with prefix
`neoforge-activation-`: focused tests, configured integration tests, separate
broad-suite failure receipts, original/stopped/restored endpoint and state,
native Solar framebuffer/menu capture, authoritative inventory comparison, and
structural checks.

## Remaining boundary

Registration callbacks still publish into their individual services during
acquisition. These leases serialize source lifecycle at the startup safe point;
they do not make concurrent reads across all services see one atomic snapshot.
Preparing a candidate beside a live previous generation, swapping all services
atomically, session migration, GPU retirement, classloader collection and
general mod-only reload remain unqualified. This checkpoint does not upgrade
Mekanism's partial gameplay/model coverage, prove combined-loader authority, or
establish energy interoperation with another mod. See the
[loader-neutral backlog](../backlog/loader-neutral-mod-adaptation.md).
