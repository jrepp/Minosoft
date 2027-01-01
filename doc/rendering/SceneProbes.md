<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Scene visibility probes and geometry submission

LANTERN-1 / LANTERN-5 / LANTERN-6. Scene probes distinguish expected world
surfaces, resident geometry, diagnostic raster output and actual production
pixels. They do not grant human visual approval or full environmental acceptance.

## Implemented observation paths

1. `ProbeBoxOracle` intersects independently specified analytic geometry.
   `SceneProbeWorldOracle` walks loaded world cells without consulting renderer
   meshes. Full opaque, full-outline cubes qualify. Other shapes, unloaded cells,
   numeric boundaries and exhausted traversal budgets are explicitly incomplete.
   World DDA stops at unsupported cutout content instead of treating it as air.
   The live terrain oracle does not reconstruct entity/particle/weather geometry;
   choose ROIs without those occluders. A depth discrepancy requires attribution,
   rather than automatically proving that terrain geometry is missing.
2. `OpenGlSceneProbeEngine` casts batches against cached triangle BVHs on the GPU.
   Its diagnostic raster replay fetches the same resident positions and returns
   object ID, material class ID, metric distance, geometric normal, diagnostic
   color validity and raw device depth. IDs denote a submitted mesh/partition,
   not individual blocks. Diagnostic color is an identity palette, not an oracle
   for authored shading or lighting. Material/channel fidelity remains separate.
3. The native graph exposes `pre_hand_depth` at the opaque boundary, before
   transparency, late overlays and native foreground. Scheduled PBO transfers
   retain the copy frame and generations. When a scene probe is armed, world
   expectations, camera matrix, render origin and viewport are sampled at that
   same boundary. The verifier independently unprojects raw depth and compares
   metric distances. It does not unproject an 8-bit visualization.
4. Real-GL controls remove cached geometry, suppress a raster draw while retaining
   ray geometry, and corrupt device depth while leaving the diagnostic payload
   intact. Separate opaque, explicit-hole cutout, translucent and near-plane
   foreground fixtures exercise the comparator. These geometry fixtures do not
   establish alpha-texture, water shading or skeletal animation fidelity.

The world oracle remains independent of cached GPU geometry. A missing upload
must not erase the expected surface. The live report records asset resolution,
mesh presence, upload and current selection separately. Per-object physical
production draws are explicitly unobserved; diagnostic replay cannot establish
that a production shader consumed an object.

## Submission, residency and updates

`SceneProbeDevice`, `SceneProbeMetrics` and fixed submission limits live in
`render-contracts`. Terrain capture consumes that backend-neutral contract;
OpenGL realization is selected at the application edge. The synchronous request
and ownership contract remains unchanged for another future device backend.

The backend uses GL 3.3 buffer textures and fragment-shader BVH traversal, including
Apple GL 4.1. It requires neither compute/SSBO support nor hardware ray tracing.
The existing terrain render path remains the producer of canonical mesh bytes.
An opt-in `SceneProbeSubmissions` listener receives successful near-terrain
publications before CPU artifact release. Removal and generation reset withdraw
corresponding cached geometry. Inactive publication pays a volatile null check.
Only a fixed set of at most 27 near sections is captured. Captured terrain is
independent of the current raster selection, so a culled resident surface can
still be found by a ray.

Each submission has a stable object ID, material/domain, monotonic revision and
SHA-256 of immutable geometry/metadata. Equal bytes at a newer revision update
the accepted revision without an upload; reusing a revision with different bytes
and stale revisions reject. A changed mesh builds a balanced BVH and uploads its
candidate position/node buffers once. Publication uses `TransactionalGenerationStore`;
validation, budget or upload failure preserves the previous engine revision.
A live terrain capture failure instead withdraws that page from diagnostic
coverage: it must not pretend that old geometry represents a newer production
publication. Rejected pages and pending coverage remain explicit.

Captured terrain vertices are originally render-origin-relative. The adapter pins
that source origin and subtracts each section's offset to store section-local
positions. A new publication after an origin change rejects until a new probe
is armed; it cannot silently mix vertex coordinate frames. Positions in the
resulting cache are section-local. Camera-origin shifts and translation-only instance
changes update uniforms, without changing vertices or rebuilding a BVH. The
current probe backend does not support arbitrary instance rotation, skinning,
shader displacement or texture alpha sampling. Those need explicit geometry and
material adapters; unsupported paths must not become visual passes.

The default geometry budget is 64 MiB, with at most 128 meshes and 65,536 triangles
per mesh. Admission includes the old mesh and the entire replacement candidate.
BVH nodes and position textures count as geometry bytes; render targets, programs
and the small reusable ray buffer are separately owned fixed diagnostic overhead.
Ray and raster work use separate grow-only render targets. Repeated mode or
viewport changes within established capacity reuse their attachments. Three
RGBA32F attachments plus depth require 52 bytes per retained pixel; target bytes
and storage-allocation counts are separate from geometry residency. Linked shader
parameter locations resolve once, outside submission. Individual batches contain at most 256 rays. Results are synchronously read back
before a request ends; GL command ordering and object deletion semantics protect
queued uses. No asynchronous reader can outlive a request in this API. Extending
it to asynchronous casting requires retaining generation leases through a GPU
completion fence, as the production terrain submission system already does.

The probe currently stores a derived XYZ stream alongside the ordinary terrain
VBO. Raycasting and diagnostic raster replay share this derived stream. This is
not zero-copy access to the existing terrain arenas. The adapter decodes the
versioned near-terrain indexed ABI and validates indices and outward normals.
Source material texture/tint channels remain in their production owners.

BVH preparation is currently bounded synchronous diagnostic work at publication.
Requests conservatively select instance bounds on the CPU, then issue GPU
traversal per candidate mesh. This is suitable for a bounded inspection region;
it has not been qualified as a whole-world gameplay or lighting renderer.

For a production lighting consumer, preserve this submission identity and change
only the realization where measurements justify it:

- Prepare BVHs on the existing meshing workers, with immutable build identities;
  reject stale completions before upload.
- Keep stable arena ranges and buffer-texture views of canonical terrain storage
  where vertex format/alignment permits. BVH leaves can reference original
  index/base-vertex ranges. Pin those ranges through each cast's completion fence.
- Publish geometry, acceleration data and material bindings atomically. Arena
  migration must publish new range generations; stale addresses must never be
  interpreted against a new arena. Budget old, candidate and retired storage.
- Update instance transforms without touching static geometry. Refit bounds for
  supported deforming geometry; rebuild on topology changes. Account for alpha
  tests, animated textures, fluids and vertex displacement in the hit contract.
- Add a top-level acceleration structure when candidate-instance submission
  dominates, rather than rebuilding a global triangle BVH for each local edit.
- Give probe refreshes explicit time/byte budgets, priority and cancellation.
  Separate upload/build/query/readback measurements and cold/warm workloads.

These are the next scaling requirements, not performance claims about this
bounded implementation. Lighting probes can reuse the cache after material,
visibility, update and supported-backend contracts are established.

## Commands and evidence

Use Java 25, an isolated local-world acceptance trajectory, and root AGENTS.md's
runtime contract. No shared dedicated server is needed.

```sh
./gradlew :render-contracts:test sceneProbeGpuTest
python3 -m unittest discover -s dev/tests -p test_scene_probe_report.py
python3 dev/scene-probe.py --trajectory whole-scene-REVIEW --output NEW_OUTPUT
python3 dev/scene-probe-report.py NEW_OUTPUT
```

The driver composes the existing restoring workload, arms the upload tap,
invalidates at most 27 loaded sections, awaits known selected resident publications,
repeats cached queries, captures matched framebuffer/depth and restores every
journal. Empty/unobserved sections are not converted into completeness claims.
Its fixed `[600,350,64,64]` ROI requires a sufficiently large world framebuffer;
edit the named workload for another viewport. Raw samples are distributed over
both ROI axes, with at most 64 points.

`render.scene-probe.begin {sectionRadius:0|1}` returns a connection-owned token.
`render.scene-probe.sample {token,statusOnly?:boolean}` reports cache progress or
64 camera rays and diagnostic raster samples. `render.scene-probe.end {token}`
releases the listener/cache. Disconnect and render stop also release ownership.
Only the owning connection can sample or end a session. Operations are advertised
through `core.capabilities` and execute on the render thread.

The live HTML gallery overlays qualified matches, mismatches and incomplete
samples on exact captured bytes; hover markers show metric distances. The
verifier checks artifact hashes, copy-frame/generation/state correlation,
restoration, sample inventory, finite depth and repeated cache upload counts.
Its exit status reports evidence integrity; `pixelAcceptance` separately reports
PASS, FAIL or INCOMPLETE. A valid report containing a rendering failure must be
retained. Source/input identity is stored alongside the plan.

The real-GL fixture uses a declared 1 cm raster distance tolerance at 16×16
resolution to accommodate fixed subpixel rasterization. Analytic unit controls
use tighter tolerances. Live cube/depth comparisons use 5 cm. Exact edge normals
are ambiguous; fixture probes avoid cube corners. Ray shared-edge tests still
exercise triangle seams. Live shader-pack depth domains remain unqualified;
no native unprojection is applied to Iris's distinct depth domains.
