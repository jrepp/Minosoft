# Inherited mirror diagnostic

This isolated synthetic source was derived from the bone-rotation ladder by
enabling mirror UV on the root group and its body cube. The pinned Blockbench
Bedrock exporter writes `mirror: true` on the bone and omits the cube flag.
The GeckoLib 4.4.4 geometry ladder observes that the pinned baker uses the cube
flag rather than inheriting the bone flag, so candidate preflight requires
review of this export. This fixture is not a production asset.

The manifest retains hashes and editor identity. Exporting the same source
twice reproduced source, geometry, animation and texture bytes. To repeat
from Content Forge with a fresh destination:

```sh
npm run acceptance:gecko:fixture -- NEW_DIRECTORY --source /absolute/path/to/source.bbmodel
```

The finding does not claim that every target renderer handles inherited mirror
the same way or that this is an artistic defect.
