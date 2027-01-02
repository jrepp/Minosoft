# JEI mod information API

Minosoft uses this single portable upstream interface for the original
registerModInfo callback, including the default varargs overload.
The client ships its MIT notice in META-INF/licenses/JEI-MIT.txt.

Source revision [mezz/JustEnoughItems 37242f85](https://github.com/mezz/JustEnoughItems/blob/37242f8539878daa745b858e0ac1f9deee579015/CommonApi/src/main/java/mezz/jei/api/registration/IModInfoRegistration.java)
targets Minecraft 1.20.4. The unmodified Java source has SHA-256
9431d361531ebf38e0991c28a59d101923aa085de5196b35f7fc53836d611a81.

To update, compare both overloads against the target JEI artifact,
copy the upstream file, preserve the project notice and prepend LICENSE.txt as a block comment, refresh
the packaged notice and hashes, and run the plugin contract test.
0c54f36f73222259a7320be60b189df6579d1982d07c6bedce11a6c0b2dccda5  src/main/java/mezz/jei/api/registration/IModInfoRegistration.java
108c93a97f3011c196b8226f5019a9c09ade318fe3a802be2f7f5ddb2c3a0d04  src/main/resources/META-INF/licenses/JEI-MIT.txt

## Portable recipe registration

IRecipeRegistration.java and ../recipe/RecipeType.java are native
implementations of a subset of the JEI Fabric 17.3.1.5 binary API.
The supported path uses RecipeType.create(namespace, path, recipeClass),
getRecipeClass and addRecipes. The type key includes both the resource
identifier and record class. The adapter accepts up to 1,024 synchronous
calls and 16,384 records per registration, including skipped records.

Mapped resource identifiers support the RecipeType constructor and getUid.
createFromVanilla and ingredient information remain unsupported. Keep these classes in Minosoft's shared
loader. Never inject them into a Minecraft or JEI installation. See
JeiPluginContractIntegrationTest for a plugin compiled against the original jar.

## Portable category layouts

The native category interfaces use the JEI Fabric 17.3.1.5 JVM signatures
for addRecipeCategories, getRecipeType, isHandled, setRecipe, addSlot,
setShapeless, setSlotName and the three generic ingredient methods.
Plugins can check isEmpty and getAllFocuses. Their class loader must
delegate these types to Minosoft. Compile plugins against the actual JEI API.

The browser sorts coordinates into a compact native grid, preserving holes
at row and column intersections and recording catalysts as retained inputs.
Missing mappings, overlapping inputs, unsupported dimensions and ambiguous
outputs skip the page. Item lists and mapped addItemStack and addFluidStack
calls use the owning adapter. The fluid helper uses millibuckets. Owners
using other units must convert at their platform boundary.

## Opt-in GUI mapping

Trusted integrations pass a map of jar entry paths to ArchiveSource.
Use JeiGuiMappings.FABRIC_1204 for intermediary names and NEOFORGE_1204
for Mojang names. Include every participating nested class. GUI references
are mapped to JeiMinecraft and JeiGraphics. No mapping happens by default.
Only the listed methods are available. Registry boot, NBT, arbitrary game
objects, GL calls and other platform services remain outside this bridge.

setCustomRenderer accepts dimensions from 1 through 4096. During drawing,
the renderer records up to 512 commands per layer with clipped rectangles,
texture regions, text and items. The pose supports translation and positive
axis scaling. When a category background fits and its slots do not overlap, the browser
uses plugin positions, renderer dimensions and local mouse coordinates.
Other layouts use the compact grid with 16 pixel cells. GUI helpers
support static images, sprite masks and tick animations.
Textures must already be present in the active resource generation.

Hover runs getTooltip and then the slot callbacks in order, using the
displayed choice and a mutable list. Shift requests advanced details.
At most 16 callbacks per slot and 64 lines with 8192 characters in total
are supported. Faults disable the affected callback group until reload.
Unloading retires callbacks held by stale recipe cards. This is a trusted
in-process API. Command bounds cannot preempt arbitrary plugin code.

A registration accepts 256 categories and 262,144 ingredient values total.
A page accepts 48 slots with up to 4,096 choices per slot. Native page
limits still apply. Resolution and layout execution are synchronous and
intended for trusted code. No plugin discovery or transfer rights are added.

## Class loading

The parent class loader provides a portable IModPlugin and a runtime
JeiPlugin marker. The default methods cover mod info, categories and recipes.
Use the original JEI API as a compile-only dependency. Do not bundle copies
of the interfaces in the mod. A trusted owner explicitly supplies the plugin
instance, identifier and adapter through ModRegistrationScope.registerJei.
The host does not call getPluginUid or scan arbitrary jars. JEI 4 plugins
use different packages and callbacks and require separate porting.
