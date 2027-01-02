<!-- Copyright (C) 2027 Jacob Repp -->

# M4 native recipe browser and JEI contract validation

On 2027-01-02, 127 targeted tests passed with Java 25. The JEI Fabric
17.3.1.5 fixture compiled against the original API and ran its
registerModInfo callback with Minecraft absent at runtime. Both alias
overloads are covered. This is one of 15 default IModPlugin hooks.
Discovery, category registration, custom ingredient rendering, JEI transfer
and runtime callbacks remain outside the bridge. Other versions are unverified.

Only explicitly trusted code should run in process. The callback guard
disables a failing native provider after a runtime or linkage failure and
propagates cancellation. It cannot contain hostile code or prevent a slow
handler from blocking the UI. Tests cover registration lifetime, invalid
preferences, recipe identity and transfer packet selection. Transfers
require the original container and current registered recipe.

## Performance

The same headless GUI fixture at 482 by 279.5 logical units decoded a
Mekanism reference packet with 2,747 recipes including 1,246 processing
recipes across 26 serializers. The browser had 2,764 entries. After one
warmup cycle, four cycles of five queries measured synchronous field updates
including rebuilding the results. Times are wall clock milliseconds.

| Implementation | Open once | Median update | p95 update | Max update |
| --- | ---: | ---: | ---: | ---: |
| All cards | 1124 | 5.028 | 479.679 | 508.756 |
| Paged | 37 | 2.473 | 3.888 | 4.234 |

The first page builds 12 cards and one navigation row. These measurements
exclude GPU rendering and network latency. They do not establish frame rate
or a latency guarantee.

## Disposable Fabric 1.20.4 check

The inventory-check lab verified 9 of 9 sample placements. The inventory
browser showed 1,465 results, scrolled to 13-24 and reset to 1-12 of 48
when searching for chest. Send the opening E character event along with
its key press when using debug input. Otherwise suppression of the opening
character can consume the first synthetic search character.

At a crafting table, R displayed the hollow 3 by 3 chest pattern.
Shift-transfer filled eight slots with three oak planks each. Taking one
output left two planks per occupied slot. The server confirmed the new
chest in slot 13. The lab stopped without using the active world.
This check covers native crafting. Machine transfers and other servers
need separate acceptance runs.

## Reproduction

Supply MINOSOFT_JEI_REFERENCE, MINOSOFT_INTERMEDIARY_REFERENCE and
MINOSOFT_REFERENCE_CATALOG privately. Force the test tasks to run again
when changing fixtures. Confirm the callback pass, ORIGINAL_RECIPES_DECODED
and JEI_BROWSER in the output.

```sh
MINOSOFT_JEI_BENCH=1 ./gradlew --offline :test \
  --tests '*RecipeAliasesTest' \
  --tests '*JeiLayoutTest' \
  --tests '*InventoryActionsTest' \
  --tests '*RecipePagesTest' \
  --tests '*FabricPackPreflightTest' \
  --tests '*FabricAdapterOptionStoreTest' \
  --tests '*FabricLabRegistryTest' \
  --tests '*InventoryScreenTest' \
  --tests '*Recipe*Test' \
  --tests '*Gui*LayoutTest' \
  --tests '*TextInputEditingTest' \
  --tests '*CreativeInventory*Test' \
  --tests '*ContributionPublicationTest' \
  --tests '*QuiescentCallbackTest' \
  --tests '*ClippedScrollPanel*' \
  --tests '*CreativeInventoryLayoutTest' \
  --tests '*PublishedCallbacks*' \
  :integrationTest \
  --tests '*RecipeTransferIntegrationTest' \
  --tests '*data.container.actions.*' \
  --tests '*data.container.stack.ItemStackTest' \
  --tests '*data.registries.blocks.DirtTest' \
  --tests '*data.registries.items.CoalTest' \
  --tests '*JeiPluginContractIntegrationTest' \
  --tests '*GenericContainerScreenIntegrationTest' \
  --tests '*MekanismRecipesIntegrationTest'
```
