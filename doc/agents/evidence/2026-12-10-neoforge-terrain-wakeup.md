<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# Stationary terrain dependency wakeup

LOADOUT-7. This resolves the stationary-column stall observed during the
[tank model pass](2026-12-10-neoforge-tank-models.md). It is a shared near-terrain
scheduling fix; the renderer contains no NeoForge or Mekanism condition.

## Diagnosis and change

The exact two-module client remained joined with the machine blocks loaded.
The column at (-1,0) had its machine mesh in section 6 and uploaded section 3,
but its required surface section 4 was missing. Native surface ownership was
therefore upload-pending and the whole column was withheld. Build and upload
queues were idle. The same-pose framebuffer showed sky in place of the machines.

`CulledQueue` correctly knew how to schedule hidden surface dependencies of a
visible elevated section. However, its drain ran only through the camera
visibility-change path. A deferred invalidation arriving after the camera
settled had no wakeup. A one-degree authoritative camera turn restored section 4,
surface ownership and visible candidacy immediately; the actor was then restored
to yaw 0, pitch 4 at its unchanged (0.5,100,-3.5) position.

Whole-column and section additions now invalidate the dedicated `CULLED_WORK`
reason. View-distance queue migration uses the same wakeup. The visibility loop
drains deferred work on either camera changes or this new-work event. It keeps
the existing frustum/view-distance/dependency checks; fully hidden columns do
not become mandatory builds. There is no unconditional per-frame deferred scan,
surface bypass or source-loader-specific rendering path.

Two new stationary visibility-loop tests failed before the fix: newly deferred
whole columns and newly deferred surface replacements. Both pass after it.
The previous tests had manually drained the queue, so they established the
dependency-selection policy but did not cover its runtime wakeup.

## Read-only section evidence

`render.query` coverage for a selected section now exposes
`requiredSurfaceSections`, `uploadedSurfaceSections` and `missingSurfaceSections`.
Uploaded values are restricted to the required set, rather than all meshes in
the column. The heightmap has 256 entries, bounding each diagnostic set to at
most 256 distinct section heights. This is an on-request render-owned sample.
The existing response byte/row bounds remain in force.

`DebugNativeSectionEvidence` owns the section serializer extracted from
`DebugRenderQueries`. Its fixture checks the partition before and after the
required surface uploads, excludes unrelated uploaded sections and preserves
`submitted: null`: visibility candidacy is not an exact draw assertion.
The extraction reduces the existing large query file below its accepted-debt
ceiling without increasing any baseline allowance.

## Validation and scope

Java 25 checks cover the stationary wakeup, existing surface dependency policy,
fully hidden negative control, renderer publication/replacement/cleanup,
heightmap boundaries, conservative surface ownership and bounded query parsing.
Direct framebuffer acceptance additionally checks both gray machine-face regions
across the stationary captures, with the prior missing-column frame as an
independent negative control. These named scene checks do not establish general
terrain or upstream framebuffer parity.

The installed normal managed client (`client-46015-1-d4bd75fa`) passed seven
stationary observations over 120 seconds, including a native F3+A cache reload.
Both fixture columns retained machine meshes, required/uploaded surface sets
`[3,4,6]`, empty missing sets and visible candidacy. Player position/yaw/pitch
were unchanged throughout. Four accepted framebuffer captures pass the direct
machine-face gate; the old missing-column frame fails that oracle as required.
The 37 processor and five Solar screen captures also still pass their existing
pixel checks.

A separate off-screen section-4 light probe conditionally placed glowstone at
(-1,70,15) only after verifying air. The stationary machine column remained
complete/visible after the light update and again after removing the owned
glowstone. A server-side conditional read confirms air was restored. This probe
records a real upstream block/light event, separate from the cache reload.

Native right-click then reopened the Solar screen with synchronized 96,000 J
storage/capacity and 88.7900 J/t maximum output; Escape returned to the world.
The actor retained its ingot, charged tablet and five empty tank fixtures.
The isolated client remains running at (0.5,100,-3.5), yaw 0, pitch 4, clear
frozen noon with no time/weather override or debug HUD. The main Fabric client
also remains joined/render-ready. Focused Java 25 checks and structural
guardrails pass: 361 accepted-debt entries, 40 compliance rows, 43 pinned
artifacts; no baseline increase.

The first post-reload capture attempt retained the F3 debug HUD, obscuring a
machine face. The pixel gate rejected it. Those diagnostics are preserved under
`neoforge-terrain-wakeup-overlay-run-*` and excluded from accepted pixels. The
repeat explicitly restores that HUD state after the native reload; the pixel
thresholds were not relaxed.

Runtime artifacts and logs remain under the out-of-source modpack store's
`inspection/`: `neoforge-terrain-diagnostic-*`, `neoforge-terrain-wakeup-red.log`,
`neoforge-terrain-wakeup-{checks,final-checks,unit-checks,guardrails}.log`,
`neoforge-terrain-wakeup-accept.{py,json,log}` and
`neoforge-terrain-wakeup-{cold,before-reload,after-reload,final}.png`.
The light probe uses `neoforge-terrain-wakeup-light-probe.{py,json,log}`;
final server/player and Solar screen receipts share the same wakeup prefix.
The reference world/ports, pack pins and main Fabric world remain as recorded
in the [Generators lane](2026-12-10-neoforge-generators.md).

Broader Mekanism work remains: dynamic tank contents and color-atlas overrides,
14 special item renderers, remaining menus and controls, native atomic energy
transactions/cross-mod interoperability, obtain/place/break/drop fidelity and
managed NeoForge server provisioning. This fix does not complete adaptation.
