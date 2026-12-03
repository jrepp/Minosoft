<!-- Copyright (C) 2026 Jacob Repp -->

# Chunk-load visual inspection

## Verdict

**Partial visual acceptance.** The inspected outdoor views did not expose the
previous underground/cave layers, and the hand stayed correctly in the foreground.
Loading is still visibly abrupt. Cold arrival initially shows no terrain fallback;
nearby surfaces then arrive in patches. Distant mountain silhouettes continue
filling in/changing through a 40-second repeat capture. The tests do not establish
smooth motion, complete coverage, or absence of cave exposure at other poses.

[Interactive capture sequence](artifacts/2026-09-07-chunk-load-visual/viewer.html)
contains 17 overhead captures. Representative images:

- [Cold arrival](artifacts/2026-09-07-chunk-load-visual/elevated-0.png).
- [First visible surface, about 4.55 seconds after first capture](artifacts/2026-09-07-chunk-load-visual/elevated-7.png).
- [Cold area after 30 seconds](artifacts/2026-09-07-chunk-load-visual/elevated-30s.png).
- [Repeat after 40 seconds](artifacts/2026-09-07-chunk-load-visual/repeat-timed3.png).

## Workload and observations

The running Small Survival generation was preserved: client PID 63233,
`client-63233-1-a417efc6`, server PID 63126, Java 25, Minecraft 1.20.4,
Bliss 2.1.0 fingerprint
`470f848b4aef17276579e132370d27989171d3b4524fe3f91794e901c019da2e`.
Client/server native distance was 32, server heap 16 GB, and the bounded stress
DH dispatch configuration from the preceding audit remained active. The pack
had no content fixtures. Framebuffer: 1800×1000, world scale 0.75. Presentation
was temporarily fixed to daytime/clear weather with HUD/hitboxes hidden and
background throttling disabled. Normal entities, particles and hand were retained.

Each excursion used guarded server teleportation from the recorded player pose
(-120.55286852323039, 67.83984232910339, -489.3747461060489), yaw -46.286777,
pitch 2.2617204. The outdoor destination was 1152 blocks east at
(1031.4471314767695, 220, -489.3747461060489), yaw -90, pitch 30. This deliberately
exceeded the currently loaded native area. No renderer/configuration changes or
client/server restart were made during this inspection.

The first run scheduled eight full-frame captures on exact render frames, from
arrival through +240 frames, plus a still after 30 seconds. All scheduled copies
met their requested frame and used the PBO/fence backend. The first seven
samples, spanning approximately 3.29 seconds, showed sky/empty terrain. Small
surface patches appeared in the +240-frame sample at 4.55 seconds. The 30-second
image showed a coherent nearby canopy with a sharp unfinished distant boundary.
This destination did not yet have a visible fallback; the inspection does not
prove a retained fallback was incorrectly discarded. Arrival block samples were
explicitly not loaded, not evidence of air or world corruption.

A lower excursion at y=140 was rejected for outdoor acceptance. Its final
loaded-block sample placed the eye at (1031,141,-490) inside oak leaves. The
nearby red mushroom and canopy planes therefore cannot be used as evidence of
broken terrain publication. The rejected pose, block sample and restoration are
retained in [excluded-canopy-view.json](artifacts/2026-09-07-chunk-load-visual/excluded-canopy-view.json).

The overhead repeat added captures at roughly 10, 20, 30 and 40 seconds. All 80
sampled cells around the final camera were loaded air. Nearby canopy remained
coherent, but the far-left mountain acquired and changed large silhouette pieces
through the later captures. Native queue/upload depths at those boundaries were
12/140, 0/2, 0/0 and 0/0 respectively. That separates the continued distant visual
changes from an outstanding native upload backlog at the last two boundaries;
it does not by itself identify the distant provider's root cause. No alternate
shader/provider A/B was needed to classify the visible result, and none was run.

This is a teleport/loading visual stress inspection, not a walking-motion test
or a baseline/candidate performance comparison. Destination cache state changed
between excursions; elapsed capture times must not be read as a speedup result.

## Restoration and evidence

All three probe runs completed and restored their recorded pose, presentation
fields and capture schedules without conflicts. The initial transient GUI stack
was cleared. The game remains running with the intentional 32-chunk stress
configuration; no canary or presentation override remains. Destination exploration
and warmed terrain caches are expected persistent consequences of the load test.
[Final readiness](artifacts/2026-09-07-chunk-load-visual/final-readiness.json).

Reproducible plans and full boundary/capture metadata:
[elevated plan](artifacts/2026-09-07-chunk-load-visual/elevated-plan.json),
[elevated report](artifacts/2026-09-07-chunk-load-visual/elevated-report.json),
[repeat plan](artifacts/2026-09-07-chunk-load-visual/repeat-plan.json),
[repeat report](artifacts/2026-09-07-chunk-load-visual/repeat-report.json).
