<!-- Copyright (C) 2026 Jacob Repp -->

# Hand composition and terrain streaming

## Result and scope

The Small Survival hand masking/particle leak came from the host's hand pass
order. Pinned Iris 1.7.2 renders solid hands before beginning translucency;
Minosoft rendered them after world translucency. Bliss therefore consumed a
pre-translucent depth buffer without the hand when composing forward particles
and water masks. Opaque hands now precede the depthtex1 snapshot and deferred
passes; translucent held items follow world translucency. The pre-hand depthtex2
snapshot stays before solid hands. Native rendering keeps hands in its late phase.
Skeletal animation/events advance once and their late layers reuse that pose.
This completes the earlier hand shader-depth/TAA corrections; a shader-only fix
was insufficient.

Outdoor native terrain also published underground sections as soon as each GPU
upload completed. `LoadedMeshes` now stages new columns until all heightmap
surface sections are uploaded, publishes their staged sections together, and
uses the same gate for shadow traversal. The existing DH surface remains the
fallback until native surface readiness. Already published geometry and coverage
survive replacement builds. Removing required geometry withdraws readiness.
A camera below its local skylight heightmap, in a skyless dimension, or without
a known camera chunk uses incremental publication. This conservative exception
preserves caves and vertical-range behavior; it also permits partial columns
under a canopy. This is an atomic publication gate, not a temporal fade. At section boundaries,
coverage distinguishes skylight-filtering surfaces at the reported height from
opaque surfaces one block below it; real block-state regression tests prevent
publishing their lower section prematurely.

## Diagnosis

The stationary baseline used Small Survival, Minecraft 1.20.4, Java 25, Apple
OpenGL 4.1, Bliss 2.1.0, no content fixtures, a 1800×1000 framebuffer at 0.75 world
scale, native effective radius 6 (client request 10), and 17 terrain workers.
Pose: overworld (-120.55286852323039, 67.83984232910339,
-489.3747461060489), yaw -54.99842, pitch 10.822734. Loaded camera blocks were air;
GUI state was cleared before visual checks. Content stack fingerprint:
`902a794e39ab982fbc6cc356b91fbc13e5a8db01e1c5895ed3553f0a505b45f2`.

A five-second warm-up preceded a 30-second interval with background throttling
disabled. Detailed substrate and metrics were sampled at both boundaries.
The interval completed 210 builds, cancelled 5, marked 2 stale, and uploaded
308,963,736 bytes. Build/upload queues were empty at both boundaries; outstanding
work changed 0→1 and visible sections stayed 161. Worker utilization over the
interval was 12.56% of the 17-worker budget. Of 218 requests, 186 were lighting
changes and 32 block changes.

| Phase | Samples | Median bucket upper bound | p95 bucket upper bound |
| --- | ---: | ---: | ---: |
| Queue wait | 218 | 0.25 ms | 50 ms |
| Snapshot | 218 | 10 ms | 50 ms |
| Mesh build | 217 | 25 ms | 2500 ms |
| Worker busy | 217 | 50 ms | 2500 ms |
| Visibility | 112 | 0.5 ms | 1 ms |
| Upload | 210 | 0.25 ms | 2.5 ms |

Upload time totaled 92.57 ms; mesh build time totaled 61.75 worker-seconds.
A separate 30-second JFR diagnostic found 1,934 of 3,760 client execution samples
with `IrisIdMaps.block` or `IrisBlockIdRule.matches` as the first application frame.
Rules were linearly scanned for every block. Identifier indexing now avoids
unrelated rules and temporary property maps while preserving authored precedence
and live tag membership. The recording contained no slow file-read events and
five server writes of roughly 1–6.32 ms. These thresholded samples support a CPU
and dispatch diagnosis; they do not establish that disk I/O is absent under all
workloads. Raw recordings are local only because they include process metadata.

The server delivered exactly 30 distant tiles during 603 ticks in the same
interval. The source hard-coded one tile per 20 ticks. Validated dispatch controls
now allow stress settings while keeping the normal defaults and queue caps.
The soft dispatch budget bounds admission checks, not generation completion.

## Stress configuration and live evidence

The user explicitly requested maximum server delivery and client performance
stress. The shared dedicated server was gracefully stopped/saved before edits.
`server.properties` now has view-distance=32; simulation-distance remains 6.
The trajectory block profile requests view_distance=32. Other rendering settings,
world, resource stack and fixture list were preserved. The running server uses
16 GB heap and the following environment (heap/dispatch must be supplied again
on a fresh plain launch; view distances persist in their configuration files):

```sh
MINECRAFT_SERVER_MEMORY=16G \
MINOSOFT_DH_INTERVAL_TICKS=1 \
MINOSOFT_DH_PAGES_PER_INTERVAL=32 \
MINOSOFT_DH_IN_FLIGHT_PAGES=128 \
MINOSOFT_DH_DISPATCH_BUDGET_MS=8 \
MINOSOFT_SERVER_MODPACK=distant-horizons-bliss \
MINOSOFT_CONTENT_DIRECTORIES=/Users/jrepp/d/content-forge/out \
./play.sh start both --trajectory small-survival --content-stack standalone
```

A stationary sky-facing 30-second interval delivered 545 distant tiles at 18.13
server ticks/sec while native chunks increased from 1333 to 1848. Native meshing
had no samples in that view, so it is not a meshing benchmark.

The subsequent fixed-daytime horizon interval used the diagnostic pose above,
a five-second warm-up, and the larger radius. It completed 1,973 builds over
30.075 seconds, with one cancellation, 19 stale results and no build failures.
The queue drained 1474→0 and pending uploads 145→0; visible sections rose
629→2245. Surface coverage reached 809 columns. It delivered 340 distant tiles
at 16.19 server ticks/sec. These maximum settings exert pressure on server world
generation as well as the client; they are not a server-isolated client benchmark.

Histogram deltas and all boundary gauges, bytes, phase totals, current/cumulative
worker utilization, endpoints and poses are retained in
[intervals.json](artifacts/2026-09-07-hand-streaming/intervals.json).
The cold horizon queue-wait median/p95 overflowed the >5-second bucket while
admission/upload backpressure drained the burst. Its 1,984 mesh samples had
median/p95 bounds 2.5/25 ms and 2,084 uploads had 0.1/2.5 ms bounds.
These are observations from a different radius/cache/workload, **not a measured
baseline-to-candidate speedup**. No new telemetry was introduced; an interleaved
instrumentation overhead gate and matched baseline/candidate trials remain
required before a comparative client performance claim.

[Before](artifacts/2026-09-07-hand-streaming/hand-before.png) shows foreground
water shading/particles. [Daytime candidate](artifacts/2026-09-07-hand-streaming/hand-after-day-stress.png)
shows a clean hand, coherent horizon and surface after the burst. A
[particles-suppressed capture](artifacts/2026-09-07-hand-streaming/hand-after-day-no-particles.png)
was also inspected. Earlier same-pose captures differed in world time and are
visual diagnostics, not pixel-equivalence tests. This still does not qualify
motion/fading or every cave transition.

The final translucent slime-item canary drew successfully and restored the exact
prior empty hand. Camera input changed during that check; compare-and-restore
correctly preserved the new pose and reported a camera restoration conflict.
All item and presentation overrides were restored. No fixture/canary remains.

## Validation

Java 25 `compileKotlin`, root `test`, `:render-contracts:test`, focused
`RendererPipelineTest`, `IrisTerrainMaterialTest`, `ChunkRendererTest`,
`:debug-server-fabric:test`, `:debug-server-fabric:remapJar`, and `assemble` passed.
Tests cover both hand phases/depth ordering, identifier/tag/property precedence,
replacement maps, outdoor lower-before-top publication and shadow exclusion,
retained replacement coverage, underground/skyless behavior, filtering surfaces
at positive/negative section boundaries, real water/ice/shulker states, and dispatch bounds.
The existing unrelated full-integration InputManager/BindingManager fixture
failures were not modified. Final [live readiness and pose](artifacts/2026-09-07-hand-streaming/final-readiness.json)
are recorded beside this report; the game remains running with the intentional stress configuration.
