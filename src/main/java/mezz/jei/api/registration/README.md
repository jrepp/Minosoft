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

## Archive discovery and GUI mapping

ArchiveSource automatically detects the JEI 4 and JEI 17 plugin annotations
and maps classes referencing JEI. Intermediary references select Fabric
1.20.4, named references use the NeoForge 1.20.4 subset and the old marker
selects Forge 1.12.2. Override individual entry paths for helper classes.
The owner supplies a session adapter and calls mod.jei.register on its
scope to activate all entries in deterministic order. Discovery alone
never runs the plugins. Do not bundle the JEI implementation.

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
intended for trusted code. No transfer rights are added.

## Class loading

The host provides shared JEI interfaces. The modern ingredient phase
accepts 128 types and 65,536 values in total. A registered renderer serves
typed slots unless a slot overrides it. LegacyJei translates JEI 4 wrapper
factories, recipe lists, typed ingredient groups, catalyst slots and text
callbacks to native layouts. An owner can supply live legacy recipe objects
for factories. External Forge world state, old custom draw calls and
automatic machine transfers remain unsupported.

For game-dependent plugins already running in an isolated class loader in
the same JVM, use scope.own(JeiRuntimeRecipes.register(owner, runtime,
version, translator)). Call it on the game owner thread. The translator
maps visible categories and records to live native bindings, returning
null to skip unrelated records. The snapshot closes lookup streams and
publishes after collection succeeds. Reimport on recipe reload. The caller
owns runtime startup and shutdown. Minosoft does not bootstrap a second
Minecraft installation or connect to another process through this API.

AutoRegLib 1.3-32 can enumerate grouped crafting recipes during registration.
Supply LegacyApi.MultiRecipe groups of wrappers via legacyRecipes. The scoped
CraftingManager view expires after registration. The host supplies these
groups because the original Forge crafting registry is absent in Minosoft.
