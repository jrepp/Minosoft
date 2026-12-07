<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# GeckoLib-compatible content in Minosoft

This directory contains Minosoft's source-native parser and compatibility
runtime for selected GeckoLib content and behavior. It converts supported data
into Minosoft's skeletal model and animation structures; it is not a general
binary implementation of GeckoLib, Minecraft, or a mod loader. The implementation
also spans the skeletal runtime and renderer outside this directory. See
[asset support](../../../../../../../../../../doc/Assets.md#geckolib) for entry points
and [the acceptance coverage ledger](../../../../../../../../../../doc/agents/acceptance/geckolib-coverage.md)
for tested versions, evidence, and open gaps. Successful tests or asset renders
are not a claim of full compatibility or artistic approval.

## Implementation and reference boundaries

- Production behavior lives in Minosoft's own namespaces and uses its own
  model, animation, and rendering APIs. At the time of this record, the
  `src/main` tree contains no `software.bernie` imports or packages. This
  observation is not a complete authorship or dependency audit.
- The optional reference tests load a locally supplied, hash-pinned GeckoLib
  Fabric 4.4.4 jar, Minecraft 1.20.4 artifacts, and supporting libraries. The
  tests compare selected behaviors and geometry with Minosoft. The separate
  [reference client](../../../../../../../../../../acceptance/geckolib-reference-client/README.md)
  is a test-only Fabric project that directly imports GeckoLib and runs inside
  Minecraft. It is not the production adapter.
- Some acceptance diagnostics examine upstream bytecode, read Minecraft shader
  sources from a supplied game jar, or extract assets from a supplied Naturalist
  mod jar. The generated reports can contain third-party assets, bytecode
  descriptions, shader-derived results, screenshots, or other derived material.
  Treat each report as a separate distribution artifact; a passing test does not
  establish permission to publish it.
- Synthetic Blockbench fixtures and their editable sources are isolated from
  production assets. Their manifests identify inputs and editor builds. Real-mod
  snapshots and third-party artifacts have separate origins and terms; a hash
  identifies bytes but does not grant rights to use or redistribute them.

The diagnostic positive-determinant normal-scale helper uses an iterative
numerical approximation with a seed fitted to observed outputs of the pinned
Minecraft binary. Its retained range and boundary tests document the inputs
and results. This change was made within the reference-informed workflow
above; the record does not establish independent implementation separation or
legal clearance. Subsequent tests extend the helper to reflected and zero inputs, including
signed zeros and selected extreme finite values; this remains bounded reference
evidence rather than a completeness or legal-clearance claim.

The present work is **reference-informed**. It includes direct execution and
inspection of upstream artifacts, and the available history does not establish
independent teams, controlled information flow, or a complete provenance audit.
Do not describe the existing implementation as a verified formal clean-room
reimplementation or claim that its licensing status has been independently
certified. In particular, behavioral parity and matching pixels are evidence of
behavior, not evidence of independent authorship or legal clearance.

The December 2026 entity-facing investigation is also reference-informed. In
addition to comparing retained live screenshots, the same investigator inspected
disassembled bytecode from the locally retained GeckoLib Fabric 1.20.4 4.4.4
artifact (SHA-256 `8c11f943399fec3790d63686a7233cbb5731ccbcf60f490090c700b5dce819d0`)
using `javap`. No independent research/implementation separation was maintained
for this investigation; its results are not evidence of clean-room provenance.

## Process for future compatibility work

Use a clean-room-style separation when independent implementation provenance is
a requirement, and record the scope for each change:

1. The reference/research side records the exact artifact, version, hash,
   applicable license and acquisition source. It produces a behavioral contract
   expressed in independently written terms: inputs, outputs, coordinate and
   time conventions, edge cases, and executable examples. Flag facts obtained
   from source, decompilation, bytecode, or documentation and identify any
   restrictions on passing material to an implementer.
2. A reviewer checks the contract and its provenance before it reaches the
   implementation side. Do not copy upstream implementation text, comments,
   code, shaders, assets, or nonessential internal structure into that handoff.
   Public identifiers and file-format vocabulary may be necessary for the
   compatibility interface; record their purpose and source.
3. An implementation author who has not had access to the restricted reference
   material for the scoped change implements against the approved contract and
   records the author, source inputs, relevant commits, and tests. Preserve the
   separation and review records; if it cannot be maintained, label the work
   reference-informed instead of asserting independent separation.
4. A separate validation step runs the independent implementation against pinned
   reference artifacts and synthetic fixtures. Retain exact inputs, hashes,
   versions, observed differences, and limitations. A discrepancy updates the
   behavioral contract through review; it does not justify copying implementation
   details into production.
5. Before distributing code, fixtures, or reports, inventory their actual
   contents, provenance, third-party components, notices, and applicable terms.
   Escalate unresolved authorship, derivative-work, license-compatibility, or
   redistribution questions for qualified review. Record the decision and its
   scope; neither this process nor a test result itself grants legal clearance.

This is a prospective workflow, not a retrospective attestation. It does not
replace a review of existing contributions and generated artifacts.

## Third-party material and notices

Minosoft source files carry their own applicable notices; the repository's
[GPL license](../../../../../../../../../../LICENSE.md) and individual file headers
should be checked for the specific distributed files. The pinned GeckoLib
4.4.4 jar examined for these tests identifies its license as MIT and includes a
`LICENSE` file with a 2023 GeckoThePecko copyright notice. The exact jar's
notice, not a later branch's potentially changed notice, is the relevant starting
point for that artifact; its [package listing](https://cloudsmith.io/~geckolib3/repos/geckolib/packages/detail/maven/geckolib-fabric-1.20.4/latest/a%3Dnoarch%3Bxg%3Dsoftware.bernie.geckolib/)
also identifies MIT. Check the license and notices of bundled dependencies
individually, including the jar's embedded mclib; the GeckoLib label alone does
not settle their terms.

Minecraft assets, binaries, names, and screenshots have their own terms; consult
the current [Minecraft EULA](https://www.minecraft.net/en-us/eula) and
[usage guidelines](https://www.minecraft.net/en-us/usage-guidelines) for the
specific use. Naturalist, Blockbench, other mods, and assets likewise require
artifact-specific review. Keep supplied game/mod jars out of the repository,
and do not assume that generated or extracted test output is automatically
redistributable. Retain required attribution and notices when material is used
or distributed under its license.
