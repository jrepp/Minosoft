<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Native wind item animation and GUI mesh ownership

LOADOUT-7, extending [glass gear](2026-12-10-neoforge-glass-gear.md).
The original Wind Generator item now renders its body and moving rotor in native
inventory, hand and dropped-item views. The special-item audit falls from two
unresolved identities to one. Wind generator gameplay remains unavailable.

## Shared rigid-part contract

`AnimatedPartsItemRender` contributes a fixed base and at most 32 fixed part
models, a local-pose callback and an animation revision. Pose snapshots validate
count/finiteness and copy matrix backing storage before publication. A fixed
optional GUI envelope keeps the assembly's projection stable as parts move.
The ordinary geometry path remains available for GUI projection and inspection.

`RetainedItemParts` builds material-split native meshes once, then changes only
the draw matrices. Initial setup rolls back partial construction; repeated load
and close are safe, and teardown attempts every owned mesh. Held items use the
existing hand/hand-water material passes. Entity items use the existing entity
shader route and preserve bounded, deterministic stack-copy offsets. The
entity owner preserves resources across queued retirement and terminal teardown;
old queued callbacks cannot unload already-retired resources twice. Failed
cleanup remains owned for retry. No source loader names enter these consumers.

`GUIItemAnimations` weakly tracks only raw item elements that rendered animated
models. Changed revisions invalidate their normal parent caches. Unchanged
revisions preserve the cache; empty/replaced items unregister. Polling callbacks
runs outside registry locks. Three-dimensional meshes remain retained across
pose updates; GUI geometry rebuilds when its animation revision changes. This is
an ownership/animation contract, not a measured performance improvement.

## Pinned source adaptation

Source/artifact identities remain those of the [Generators lane](2026-12-10-neoforge-generators.md),
including Mekanism revision `b66db9e2592b7f848b1379521926c3e17a965223`.
`MekanismWindParts` records all 21 original `ModelWindGenerator` boxes, retaining
the upstream MIT notice and input-file SHA-256. Thirteen static boxes emit 78
faces; eight rotor boxes emit 48 faces. The adapter uses the original
`mekanismgenerators:render/wind_generator.png` (128x128) and item JSON displays.

Rotor zero-angle geometry follows `render()`'s overrides, including blade2 at
-60 degrees and blade3 at +60, rather than retaining their opposite declaration
poses. The native rotor pivot is (0.5,3.5,0.5) after the original center/Z-flip
transform. The source item-renderer policy advances sixteen degrees once per
newly observed client tick, then adds partial tick. It does not catch up by the
number of skipped ticks. Pause behavior and the source's partial-tick addition
even in a blacklisted dimension are covered explicitly.

`MekanismGeneratorConfigurations` accepts the bounded, strict synchronized
`Mekanism/generators.toml` wind dimension blacklist in addition to its existing
Solar storage config. The item adapter supplies these source rules, native
matrices and a revision from the common monotonic client clock. Missing source
configuration freezes the rotor instead of guessing dimension policy. Explicit
resource-pack element replacements retain priority. Registration is owned and
conditional on the exact optional Generators artifact.

The contribution remains partial: equipped/foil fidelity, upstream matched
pixels/frame phase, broader shader-pack references, placed wind geometry,
wind generation/menu behavior and survival acquisition are separate gates.

## GUI leak found by the live check

Allocation tracing attributed two leaked GPU buffers to
`GUIMeshElement.prepareAsync`, not the rigid-part mesh owner. Closing a dynamic
screen discarded its wrapper without retiring its final uploaded mesh.

`GuiMeshOwnership` now owns publication and retirement by identity and epoch.
Closing suspends publication, retires the active mesh, and rejects late async
candidates. Reopening starts a fresh epoch and rebuilds retained cached geometry.
Unuploaded rejected work drops CPU resources immediately; uploaded work releases
on the render thread, immediately when already there or through the context
queue. Terminal cleanup covers current and queued resources, retries failures,
and cannot double-release work already claimed by a queued callback.
`GUIMeshElement` also makes its terminal CPU-buffer cleanup repeatable and
attempts each independently owned cleanup.

The diagnostic run after this fix opened/closed four native machine screens,
cycled held wind geometry, and ran two explicit GC/finalization cycles with
allocation tracing enabled. Its bounded generation log has zero buffer-leak or
fatal reports. Earlier allocation stacks remain the negative evidence. This
qualifies the exercised GUI/held path; it is not a global GPU or native-memory
lifecycle proof.

## Verification

Java 25 checks pass:

- `MekanismWindAnimationTest`: tick/partial/pause/blacklist/skipped-frame rules,
  finite time bounds, strict dimension-list parsing and original rotor grouping.
- `GuiMeshOwnershipTest`: screen-close retirement, stale candidate rejection,
  fresh reopen epochs, terminal/queued cleanup, idempotence and failed cleanup retry.
- `MekanismWindItemModelsIntegrationTest`: original JAR texture/model, replacement
  priority, duplicate/owned registration, 126 native faces, fixed GUI projection,
  copied pose matrices, invalid-pose rejection, retained mesh identity across
  updates, shared stack-copy meshes, GUI revision invalidation and cleanup.
- Machine-screen integration, including actual final-mesh release on close,
  reopening the cached screen, repeated unload and existing idle-cache checks.
- Core/two-module pack activation and rollback, glass gear, ordinary item-feature
  predicates and Fabric registry synchronization regressions.
- `MekanismWindCaptureIntegrationTest`: saved ordinary OpenGL frames. The wind
  icon changes at 76 pixels while its positive tower-foot control and all seven
  neighboring icons remain unchanged. Hand and dropped-view regions change at
  9,439 and 2,785 pixels respectively. Dropped views also include ordinary entity
  bob/turn motion; they do not isolate rotor timing. A lower tower control below
  the rotor's reach avoids treating rotor occlusion as projection drift.

## Real fixture and restoration

The original two-module server at 25568 stayed running. Separate creative actor
`NeoForgeGear`, trajectory `mekanism-gear-20261210`, began with seven retained
gear fixtures. An explicit original-server grant added one Wind Generator to
slot 7. This is rendering evidence from granted ingredients, not obtaining,
crafting or placing a working wind generator.

Native selection showed the animated held model. A native Solar screen showed
the animated icon with a stationary tower foot. Native Q dropped exactly one
Wind Generator; the original server recorded its item entity and the inventory
lost exactly that item. Native walking recovered it, with no remaining nearby
item entity. All eight fixture items survive subsequent client rejoins byte for
byte. No world blocks were changed. Captures were inspected; no human approval
or matched upstream pixel parity is claimed.

The fixture client is stopped. The normal Solar session is restored at endpoint
`client-73793-1-c3a3469c`, joined/render-ready, original creative pose
(0.5,100,-3.5), yaw 0, pitch 4, clear authoritative noon and built-in shaders.
Its sixteen-item inventory and presentation state are checked against the
pre-test receipts. GPU allocation tracing is omitted from the restored launch.
The main Fabric crescent island remains separately joined/render-ready and
unchanged.

Final special-item audit: zero precise, eighteen partial contributions and one
unresolved identity, `mekanism:atomic_disassembler`. Other machine menus,
acquisition/crafting, placed-model fidelity, managed NeoForge server provisioning,
full contribution-generation transactions, combined-pack operation and cross-mod
energy interoperability remain open parts of the full adapter goal.

Out-of-source receipts live under the configured modpack store's `inspection/`,
prefix `neoforge-wind-`: source inventory/drop/pickup receipts, native PNGs,
acceptance data, original leak stacks, post-fix bounded generation log, focused
build/test/guardrail logs and restoration samples. The cleanup acceptance JSON
names the traced generation and limits the scope of its zero-leak observation.

The subsequent [disassembler checkpoint](2026-12-10-neoforge-disassembler-item.md)
closes the remaining special-item model identity through common blend materials;
the full adapter goal remains open.
