<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Wizard character laboratory

## Implemented boundary

`character-test-fabric` is an opt-in server-only module for Fabric 1.20.4 on
Java 25. It reads a bounded content-forge catalog, precomputes affine transforms,
and publishes ordinary item-display metadata. Two server-only access-widener
entries expose the existing transformation/interpolation setters; the tick loop
does not rebuild item stacks, parse expressions, or decompose matrices.

Operator commands spawn, select a named clip, list, and remove characters. One
rig per character, four active rigs, 128 parts per rig, bounded catalog bytes,
and bounded clip counts/durations limit the test workload. Displays are not
saved; removal, unloaded chunks, and server stop discard owned parts. The
optional join preview goes through the normal permission-checked command path.

The separate content-forge CLI reads the retained wizard source with SHA-256
`bcaba4dfe163913a50a1661180b551143bf8f2c8cc7ab426465ff434cde997da`.
It exports 40 part models, 13 textures, five 20-Hz clips, exact source bytes,
and a hashed fidelity report. The source format is Blockbench `free`; supported
ZYX transforms, inflation, UVs, and degree-based expressions are explicit.
Unsupported inputs fail instead of being silently dropped. The output is a
development candidate, separate from hosted workspace approval/publication.

Minosoft's item feature accepts the exact additive-material NBT marker only
on item displays. It suppresses additive shadows and depth writes, uses
source-alpha/one blending, and restores the ordinary layer state in `finally`.
Server brightness supplies emissive lighting. Texture flipbooks are resampled
at 20 Hz and preserve interpolation metadata.

## Verified on 2026-10-07

- Java 25.0.4.1: module compile/remap, six catalog/transform tests, root
  `compileKotlin`, and all three `ItemFeaturePredicateTest` integration tests.
  The producer's actual exported wizard passes consumer parsing and finite
  matrix/quaternion validation.
- content-forge: all 49 tests pass, including deterministic output, source
  retention, clip counts, cube inflation, noncommuting rotations, actual
  interpolated smoke pixels, and unsupported-expression/source rejection.
- Initial `character-lab` preflight: Fabric API adapted, empty blocker/dependency
  lists, one wizard resource pack and no mounted content fixtures. The shader
  stack addition below supersedes the initial shader-free configuration.
- Real isolated Fabric server smoke: 40 parts spawned; `idle`, `walk`,
  `look_at`, `fidget`, and `work_table` selected with real ticks between changes;
  tagged displays present; removal left none; a fresh spawn/remove also passed.
  The server stopped/saved with exit code zero. Final endpoint discovery was
  empty and all status readiness fields were false.

The server smoke receipt pins mod SHA-256
`747e673a59e3583ea38f35d398fc9723ee305f1f457295384cd37989be354e23`
and catalog SHA-256
`1ca828aa5a10e3300a2b5396b7c2e3f589f5ad696886d8ab2fa9d9ef58e91ae3`.
`modpacks/character-lab/server-smoke.py` reproduces it and writes the receipt
under the configured out-of-source store's `evidence/` directory.

## Live preview and shader stack

The standalone VoxeLibre/content-forge client reached render-ready and displayed
all 40 wizard parts. A front-facing native preview was captured before adding
shaders; full animation, texture timing, and additive/emissive parity remain
separate acceptance gates.

Character-lab now copies the exact `fabric-stack` manifests for Bliss 2.1.0,
Iris 1.7.2, Sodium 0.5.8, and Distant Horizons 2.4.4-b during preparation.
The source pack index and aggregate dependency manifest include the complete
combination. A launch without DH failed at Bliss's undeclared numeric
`DH_KNOWN_ISSUES` selector; the existing planner supplies that selector when
DH is enabled. No renderer change or third-party archive edit was made.

Java 25 preparation, exact shared-manifest/index hash checks, and pack preflight
passed. All four client artifacts activated with empty blocker/dependency lists;
the server retained only Fabric API and the character test mod plus its debug
bridge. The final immutable pack identity is
`7dccf90b36c6c7892521380a5551715916867983c61e0129fabc45a7e016bdbc`.
The live Iris generation reported Bliss fingerprint
`0d08296d769374f7e8991c2fa4cd2e591b18b11a213f62908f825f23542262da`,
79 compiled main scene programs, seven shadow scene programs, and empty rejected
and fallback scene-bind maps. This verifies activation, not pixel fidelity.

**Open visual defect:** the wizard appears reflective/translucent under Bliss
instead of retaining its native opaque colors. It persists after camera settling.
The capture and substrate receipt are stored beneath the configured out-of-source
store as `evidence/wizard-bliss-preview.png` and
`evidence/wizard-bliss-substrate.json`; the captured PNG SHA-256 is
`ceb965ddf8783bb4d181b32a0e411c1758fea24485b733337304d8c356e8e83e`.

The explicit restart cleaned up the previous endpoints before replacement.
The final parent/server/client PIDs were 88811/88878/89048, with generation-1
endpoints re-resolved and every status readiness flag true. The shader-enabled
lab is intentionally left running at the preview pose `(60, -60, 44.5)`, yaw
`-105.8`, pitch `7`, in the overworld. World time/weather remain authoritative;
no transient reference/canary suppression is active. The ordinary Small Survival
world was not changed. General reload failure/recovery and cross-driver gates
were not repeated for this manifest-only change.

Use the [pack instructions](../../../modpacks/character-lab/README.md) and its
`run.py` wrapper for the exact isolated server identity. Remaining acceptance
includes all five visible animations, material/texture inspection with Bliss,
and disappearance after removal.
