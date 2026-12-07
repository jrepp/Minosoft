# Explicit mirror export fixture

This is the same isolated editable source, animation and texture as the sibling
`blockbench-gecko-inherited-mirror` diagnostic, re-exported by the local
Blockbench 5.1.6 build identified in `manifest.json` after its Bedrock exporter
was changed to emit the cube's mirror flag explicitly. The only geometry value
changed is `minecraft:geometry[0].bones[0].cubes[0].mirror = true`. This retains
Bedrock's effective inherited value while supplying the cube flag read by the
pinned GeckoLib 4.4.4 bake. It is a synthetic test fixture, not a production
asset or artistic approval.

The editor's four bone/cube mirror combinations can be checked in Content Forge
with `npm run workspace:editor-build` followed by
`npm run acceptance:gecko:mirror-check`. To check this particular export
against GeckoLib and Minosoft, pass this directory as `--candidate` to the
consolidated acceptance runner with the pinned reference jars. Keep the sibling
old export as a regression and compatibility diagnostic for existing files.
