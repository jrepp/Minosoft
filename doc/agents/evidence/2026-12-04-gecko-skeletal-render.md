<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# Blockbench Gecko skeletal rendering: FORGE-4 / FORGE-12

The [retained fixture](../../../src/integration-test/resources/content_fidelity/blockbench-gecko/README.md)
is a synthetic, textured two-bone Blockbench export. `:geckoRenderTest` verifies
its recorded hashes, loads it through `ContentFidelityLoader`, binds and bakes
its real skeletal mesh, and applies the source-native Gecko controller and
retained hierarchical transforms. An isolated OpenGL context renders at 0 and
0.5 seconds with a small diagnostic shader and then with Minosoft's actual
`skeletal/normal` vertex and fragment shaders, skeletal uniform buffer, and
production static texture-array upload including neutral material companions.
The test checks diagnostic texture color, bounded raster extents, expected native
face shading, visible animation, GL errors, and tracked GPU resource cleanup.

Two independent Java 25 runs on Apple M5 Max, OpenGL 4.1 Metal, produced
byte-identical native images: `77f902b53bc5ec3e729b57e5ed61a678634b03b7ed6d32892ab57a78fb2a94ef`
and `92fb7b27c62660c58bcf2a39688346c766bfa5180e3faf568d0c9f3a540041d9`.
The local evidence bundle's manifest records hashes of the fixture manifest,
shader sources and screenshots, the test source, GL identity, repository revision,
and a dirty-tree flag. The worktree contained uncommitted changes; its commit ID
alone does not pin the source. Run with `-PgeckoRenderOutput=<new directory>`
to retain a fresh bundle. The output is test evidence, not a baseline approval.

This proves the bounded fixture's mesh, UBO, native shader, static texture array,
and pixels, but it does not exercise the full production texture manager, an entity/world scene, Iris shader
packs, upstream GeckoLib rendering, network behavior, other drivers, or artistic
acceptance. Those remain open; this check does not establish full compatibility.

Candidate preflight also enumerates feature types and produces path-specific
findings for unknown geometry fields, unverified keyframe modes, material modes,
texture animation/selection, and source/export discrepancies. Its feature
assessments remain `unverified` and its overall assessment remains incomplete.
`GeckoCandidateFeatureAuditTest` covers fixture detection, unrepresented inputs,
image/UV aspect-ratio handling, and oversized names. It is not a comprehensive
semantic parser or an artistic approval.
