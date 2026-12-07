# Per-face UV acceptance fixture

This isolated synthetic project was derived from the retained bone-rotation
ladder by changing the body cube to per-face UV mode and assigning six
asymmetric rectangles. The retained source was loaded into the pinned
Blockbench editor through the Content Forge automation protocol and exported
using the Bedrock Entity codec. It is a test fixture, not a production asset.

The manifest binds the editable source, geometry, animation, texture, editor
build and editor revision. Exporting the same source twice reproduced all four
file hashes. To repeat from Content Forge, use a fresh output directory:

```sh
npm run acceptance:gecko:fixture -- NEW_DIRECTORY --source /absolute/path/to/source.bbmodel
```

The source audit checks the six rectangles, including Blockbench's top and
bottom reversal, alongside the cube and bone transforms. The candidate
reference and same-shader image comparisons are scoped to the pinned artifacts
and sampled views. They do not capture a Minecraft game framebuffer or verify
all per-face material, mirroring, or animation behaviors.
