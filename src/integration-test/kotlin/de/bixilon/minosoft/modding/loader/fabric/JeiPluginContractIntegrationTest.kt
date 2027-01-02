/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.modding.api.recipe.JeiPlugins
import de.bixilon.minosoft.modding.api.recipe.JeiPresentation
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes.JeiReplay
import de.bixilon.minosoft.gui.rendering.gui.mesh.GuiMeshCache
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureLoader
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureRenderData
import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics
import de.bixilon.minosoft.modding.api.recipe.gui.JeiGuiMappings
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft
import de.bixilon.minosoft.modding.api.recipe.gui.MekanismGui
import de.bixilon.minosoft.modding.api.recipe.JeiLayouts
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import mezz.jei.api.ingredients.IIngredientRenderer
import mezz.jei.api.ingredients.IIngredientType
import de.bixilon.minosoft.modding.api.recipe.RecipePage
import de.bixilon.minosoft.modding.api.recipe.RecipeResource
import de.bixilon.minosoft.modding.api.recipe.ResourceQuantity
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.minosoft.modding.api.recipe.RecipeAliases
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import de.bixilon.minosoft.modding.loader.mod.MinosoftMod
import de.bixilon.minosoft.modding.loader.mod.ModMain
import de.bixilon.minosoft.modding.loader.mod.source.ArchiveSource
import de.bixilon.minosoft.modding.loader.phase.DefaultModPhases
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import javax.tools.ToolProvider

class JeiPluginContractIntegrationTest {
    private fun verifyJar(path: Path, limit: Int, expected: String) {
        val bytes = Files.newInputStream(path).use { it.readNBytes(limit) }
        assertEquals(Files.size(path), bytes.size.toLong())
        assertEquals(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }, expected)
    }

    @Test
    fun mekanismChemicalRendererLinksToHostWithoutMinecraft() {
        val jar = Path.of(System.getenv("MINOSOFT_MEKANISM_REFERENCE") ?: throw SkipException("Provide Mekanism 10.5.20.41"))
        val guava = Path.of(System.getenv("MINOSOFT_JEI_GUAVA") ?: throw SkipException("Provide Guava 32.1.2-jre for Mekanism"))
        verifyJar(jar, 16 * 1024 * 1024, "f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32")
        verifyJar(guava, 4 * 1024 * 1024, "bc65dea7cfd9e4dacf8419d8af0e741655857d27885bb35d943d7187fc3a8fce")
        val urls = arrayOf(jar.toUri().toURL(), guava.toUri().toURL())
        URLClassLoader(urls, javaClass.classLoader).use { loader ->
            val rendererClass = loader.loadClass("mekanism.client.recipe_viewer.jei.ChemicalStackRenderer")
            assertTrue(rendererClass.classLoader === loader)
            val constructor = rendererClass.getConstructor(Long::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            val renderer = constructor.newInstance(1000L, 18, 48) as IIngredientRenderer<*>
            assertEquals(renderer.width, 18)
            assertEquals(renderer.height, 48)
        }
        val name = "mekanism.client.recipe_viewer.jei.ChemicalStackRenderer"
        object : URLClassLoader(urls, javaClass.classLoader) {
            override fun findClass(className: String): Class<*> {
                if (!className.startsWith(name)) return super.findClass(className)
                val resource = requireNotNull(findResource(className.replace('.', '/') + ".class"))
                val data = resource.openStream().use { it.readNBytes(4194305) }
                val mapped = JeiGuiMappings.MEKANISM_CHEMICAL_105.adapt(data)
                return defineClass(className, mapped, 0, mapped.size)
            }
        }.use { loader ->
            val renderer = loader.loadClass(name).getConstructor(Long::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).newInstance(1000L, 18, 48)
            val gas = MekanismGui.Chemical(JeiMinecraft.Id("mekanism:oxygen"), JeiMinecraft.Id("mekanism:gas/oxygen"), 0x2288dd, "Oxygen")
            val sample = MekanismGui.Quantity(gas, 500L)
            val graphics = JeiGraphics(18, 48)
            renderer.javaClass.getMethod("render", JeiGraphics::class.java, Any::class.java).invoke(renderer, graphics, sample)
            val tiles = graphics.finish()
            assertEquals(tiles.size, 4)
            assertEquals(tiles.minOf { it.y }, 24f)
            assertEquals(tiles.maxOf { it.right }, 18f)
            assertTrue(tiles.all { it.argb == 0xff2288dd.toInt() && it.texture == gas.icon })
            val gui = GuiRenderTestUtil.create()
            val mesh = GuiMeshCache(gui.context, Vec2f(100f))
            val replay = JeiReplay(gui, mesh, null)
            val frame = JeiPresentation.Frame(18, 48, tiles)
            assertFalse(replay.paint(frame, Vec2f.EMPTY, Vec2f(16f)))
            assertEquals(mesh.data.size, 0)
            val texture = gui.context.textures.static.create(ResourceLocation("mekanism", "textures/gas/oxygen.png"), false, DummyTextureLoader)
            texture.load(gui.context)
            texture.renderData = DummyTextureRenderData
            assertTrue(replay.paint(frame, Vec2f.EMPTY, Vec2f(16f)))
            assertTrue(mesh.data.size > 0)
            val tooltip = renderer.javaClass.getMethod("getTooltip", Any::class.java, JeiMinecraft.Flag::class.java)
            val lines = tooltip.invoke(renderer, sample, JeiMinecraft.Flag.ADVANCED) as List<*>
            assertEquals(lines.map { (it as JeiMinecraft.Component).string }, listOf("Oxygen", "§7500 mB§r", "§8mekanism:oxygen§r"))
        }
    }

    @Test
    fun originalCallbackLinksWithoutMinecraftAtRuntime() {
        val jei = Path.of(System.getenv("MINOSOFT_JEI_REFERENCE") ?: throw SkipException("Provide JEI Fabric 17.3.1.5"))
        val intermediary = System.getenv("MINOSOFT_INTERMEDIARY_REFERENCE") ?: throw SkipException("Provide Loom 1.20.4 intermediary for javac")
        val classpath = listOfNotNull(jei.toString(), intermediary, System.getenv("MINOSOFT_JEI_BRIGADIER")).joinToString(File.pathSeparator)
        verifyJar(jei, 8 * 1024 * 1024, "cf30903c1014c4782aa9ffbe4ac21491ab307f57de5a7b160272eca8856ae274")
        val directory = Files.createTempDirectory("jei-abi")
        try {
            val source = Files.writeString(directory.resolve("Example.java"), """
                import mezz.jei.api.IModPlugin;
                import mezz.jei.api.JeiPlugin;
                import mezz.jei.api.registration.IModInfoRegistration;
                import mezz.jei.api.registration.IRecipeRegistration;
                import mezz.jei.api.recipe.RecipeType;
                import mezz.jei.api.registration.IRecipeCategoryRegistration;
                import mezz.jei.api.recipe.category.IRecipeCategory;
                import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
                import mezz.jei.api.gui.drawable.IDrawable;
                import mezz.jei.api.ingredients.IIngredientType;
                import mezz.jei.api.ingredients.IIngredientRenderer;
                import mezz.jei.api.recipe.IFocusGroup;
                import static mezz.jei.api.recipe.RecipeIngredientRole.*;
                import net.minecraft.class_2960;
                @JeiPlugin
                public final class Example implements IModPlugin, Runnable {
                    private static final RecipeType<String> TYPE = RecipeType.create("example", "press", String.class);
                    private IRecipeRegistration retained;
                    public void registerCategories(IRecipeCategoryRegistration registration) {
                        IRecipeCategory<String> press = new IRecipeCategory<>() {
                            public RecipeType<String> getRecipeType() { return TYPE; }
                            public net.minecraft.class_2561 getTitle() { throw new AssertionError(); }
                            public IDrawable getBackground() {
                                return registration.getJeiHelpers().getGuiHelper().createBlankDrawable(140, 54);
                            }
                            public void draw(String value, mezz.jei.api.gui.ingredient.IRecipeSlotsView slots,
                                             net.minecraft.class_332 graphics, double x, double y) {
                                if (slots.findSlotByName("tank").isPresent()) graphics.method_25294(2, 3, 8, 9, -1);
                            }
                            public IDrawable getIcon() { throw new AssertionError(); }
                            public boolean isHandled(String record) { return record.equals("plate"); }
                            public void setRecipe(IRecipeLayoutBuilder layout, String value, IFocusGroup focuses) {
                                if (!focuses.isEmpty() || !focuses.getAllFocuses().isEmpty()) throw new AssertionError();
                                IIngredientType<String> material = () -> String.class;
                                layout.addSlot(OUTPUT, 90, 18).addIngredient(material, "plate");
                                for (int i = 8; i >= 0; i--) {
                                    if (i == 4) continue;
                                    var slot = layout.addSlot(i == 8 ? CATALYST : INPUT, i % 3 * 18, i / 3 * 18);
                                    slot.setSlotName("input_" + i);
                                    if (i == 0) slot.addIngredients(material, java.util.List.of("iron", "copper"));
                                    else slot.addIngredientsUnsafe(java.util.List.of("part" + i));
                                }
                                layout.addSlot(RENDER_ONLY, 2, 2).addItemStacks(java.util.List.of());
                                layout.addSlot(INPUT, 120, 5).setFluidRenderer(1000L, true, 16, 48)
                                    .addIngredient(material, "water").setSlotName("tank")
                                    .setOverlay(registration.getJeiHelpers().getGuiHelper().getSlotDrawable(), 0, 0)
                                    .addTooltipCallback((view, lines) -> lines.add(net.minecraft.class_2561.method_43470(
                                        view.getSlotName().orElseThrow() + ":" + view.getDisplayedIngredient(material).orElseThrow())))
                                    .setCustomRenderer(material, new IIngredientRenderer<String>() {
                                        public int getHeight() { return mode == 10 ? 0 : 48; }
                                        public void render(net.minecraft.class_332 context, String value) {
                                            context.method_51448().method_22903();
                                            context.method_51448().method_22904(2.0, 4.0, 0.0);
                                            context.method_25294(0, 0, 14, 16, 0xff00aaff);
                                            context.method_51448().method_22909();
                                        }
                                        public java.util.List<net.minecraft.class_2561> getTooltip(String value, net.minecraft.class_1836 flag) {
                                            return java.util.List.<net.minecraft.class_2561>of(net.minecraft.class_2561.method_43470(
                                                flag.method_8035() ? "Advanced" : "Normal"));
                                        }
                                    });
                                if (mode == 7) layout.setShapeless(3, 5);
                                if (mode == 8) layout.addSlot(INPUT, 0, 0);
                                if (mode == 9) throw new IllegalStateException("layout failed");
                            }
                        };
                        registration.addRecipeCategories(press);
                        if (mode == 6) registration.addRecipeCategories(press);
                    }
                    private final int mode;
                    public Example() { this(0); }
                    public Example(int mode) { this.mode = mode; }
                    public void run() { retained.addRecipes(TYPE, java.util.List.of("late")); }
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    public void registerRecipes(IRecipeRegistration recipes) {
                        retained = recipes;
                        recipes.addRecipes(TYPE, java.util.List.of("plate", "unknown"));
                        switch (mode) {
                            case 1 -> throw new IllegalStateException("fixture");
                            case 2 -> recipes.addRecipes(TYPE, java.util.List.of("plate"));
                            case 3 -> recipes.addRecipes(TYPE, (java.util.List) java.util.List.of(7));
                            case 4 -> recipes.addRecipes(TYPE, java.util.Collections.nCopies(16385, "unknown"));
                            case 5 -> recipes.getJeiHelpers().getIngredientManager();
                        }
                    }
                    public class_2960 getPluginUid() { return new class_2960("example", "plugin"); }
                    public void registerModInfo(IModInfoRegistration info) {
                        info.addModAliases("example", "Demo");
                        info.addModAliases("example", java.util.List.of("Factory"));
                    }
                }
            """.trimIndent())
            val compiler = ToolProvider.getSystemJavaCompiler()
            assertEquals(compiler.run(null, null, null, "-proc:none", "--release", "17", "-classpath",
                classpath, source.toString()), 0)
            verifyLoadedMod(directory)
            // Keep the original interface path covered independently of the host subset.
            val urls = arrayOf(directory.toUri().toURL(), jei.toUri().toURL())
            object : URLClassLoader(urls, javaClass.classLoader) {
                override fun loadClass(name: String, resolve: Boolean): Class<*> {
                    if (name != "mezz.jei.api.IModPlugin") return super.loadClass(name, resolve)
                    return findLoadedClass(name) ?: findClass(name)
                }
            }.use { loader ->
                assertTrue(loader.loadClass("mezz.jei.api.IModPlugin").classLoader === loader)
                assertTrue(runCatching { loader.loadClass("net.minecraft.class_2960") }.exceptionOrNull() is ClassNotFoundException)
                val plugin = loader.loadClass("Example").getConstructor().newInstance()
                verifyRecipes(plugin)
                verifyLayouts(plugin)
                val owner = minecraft("jei_test")
                JeiPlugins.registerModInfo(owner, plugin).use {
                    assertEquals(de.bixilon.minosoft.modding.api.recipe.RecipeAliases.searchTokens("example"), " @demo @factory")
                }
                assertFalse(de.bixilon.minosoft.modding.api.recipe.RecipeAliases.searchTokens("example").contains("@demo"))
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private fun verifyLoadedMod(directory: Path) {
        val archive = Files.createFile(directory.resolve("plugin.jar"))
        val mappings = mutableMapOf<String, JeiGuiMappings>()
        JarOutputStream(Files.newOutputStream(archive)).use { jar ->
            Files.newDirectoryStream(directory, "*.class").use { files ->
                for (file in files) {
                    mappings[file.fileName.toString()] = JeiGuiMappings.FABRIC_1204
                    jar.putNextEntry(JarEntry(file.fileName.toString()))
                    Files.copy(file, jar)
                    jar.closeEntry()
                }
            }
        }
        val mod = MinosoftMod(ArchiveSource(archive.toFile(), mappings), DefaultModPhases.PRE, SimpleLatch(0))
        val owner = minecraft("loaded_plugin")
        val id = minecraft("loaded_plate")
        val recipe = object : Recipe { override val category = null }
        val adapter = object : JeiLayouts.ResourceAdapter {
            override fun resource(type: IIngredientType<*>?, value: Any) =
                if (value == "water") ResourceQuantity(RecipeResource(minecraft("fluid"), minecraft("water")), 250L) else null
            override fun resolve(category: ResourceLocation, record: Any) = JeiLayouts.Target(id, recipe)
            override fun stack(type: IIngredientType<*>?, value: Any) = ItemStack(object : Item(minecraft(value as String)) {}, 1)
        }
        val main = object : ModMain() {
            override fun init() {
                val plugin = mod.classLoader.loadClass("Example")
                assertTrue(plugin.classLoader === mod.classLoader)
                assertTrue(plugin.interfaces.contains(mezz.jei.api.IModPlugin::class.java))
                val invalid = plugin.getConstructor(Int::class.javaPrimitiveType).newInstance(9)
                assertTrue(runCatching { modRegistrations.registerJei(owner, invalid, adapter) }.exceptionOrNull() is IllegalStateException)
                assertFalse(RecipeAliases.searchTokens("example").contains("@demo"))
                assertTrue(RecipePages.snapshot().describe(id, recipe).isEmpty())
                modRegistrations.registerJei(owner, plugin.getConstructor().newInstance(), adapter)
            }
        }
        mod.main = main
        lateinit var hooks: JeiPresentation
        val pages = try {
            mod.source.process(mod)
            main.init()
            assertTrue(RecipeAliases.searchTokens("example").contains("@demo"))
            RecipePages.snapshot().also {
                val page = it.describe(id, recipe).single()
                assertEquals(page.inputs.size, 9)
                hooks = requireNotNull(page.presentation)
                assertTrue(hooks.canvas(80) == null)
                assertEquals(requireNotNull(hooks.canvas(300)).slots[9], JeiPresentation.Box(120, 5, 16, 48))
                val layers = requireNotNull(hooks.draw(9, 0))
                val rect = requireNotNull(layers.content).commands.single()
                assertEquals(rect.x, 2f)
                assertEquals(rect.bottom, 20f)
                assertEquals(requireNotNull(layers.overlay).commands.size, 2)
                assertEquals(hooks.tooltip(9, 0, true, ""), listOf("Advanced", "tank:water"))
                assertEquals(hooks.tooltip(9, 0, false, ""), listOf("Normal", "tank:water"))
                assertEquals(requireNotNull(hooks.category(emptyList(), 140, 54)).commands.single().x, 2f)
            }
        } finally {
            mod.unload()
        }
        assertFalse(hooks.active)
        assertTrue(hooks.draw(9, 0) == null)
        assertTrue(hooks.tooltip(9, 0, true, "") == null)
        assertFalse(RecipeAliases.searchTokens("example").contains("@demo"))
        assertTrue(pages.describe(id, recipe).isEmpty())
    }

    private fun verifyRecipes(plugin: Any) {
        val owner = minecraft("jei_contract")
        val id = minecraft("jei_plate")
        fun nativeRecipe() = object : Recipe { override val category = null }
        val recipe = nativeRecipe()
        val adapter = JeiPlugins.Adapter { type, record ->
            assertEquals(type.toString(), "example:press")
            if (record == "plate") JeiPlugins.Binding(id, recipe, RecipePage(type, emptyList(), emptyList(), description = "Pressed plate"))
            else null
        }
        val constructor = plugin.javaClass.getConstructor(Int::class.javaPrimitiveType)
        for (mode in 1..5) {
            val invalid = constructor.newInstance(mode)
            val failure = runCatching { JeiPlugins.registerRecipes(owner, invalid, adapter) }.exceptionOrNull()
            when (mode) {
                1 -> assertTrue(failure is IllegalStateException)
                5 -> assertTrue(failure is IllegalArgumentException && failure.cause is NoSuchMethodError)
                else -> assertTrue(failure is IllegalArgumentException)
            }
            assertTrue(RecipePages.snapshot().describe(id, recipe).isEmpty())
        }
        val registration = JeiPlugins.registerRecipes(owner, plugin, adapter)
        val pages = RecipePages.snapshot()
        registration.use {
            assertEquals(pages.describe(id, recipe).single().description, "Pressed plate")
            assertTrue(pages.describe(id, nativeRecipe()).isEmpty())
            assertTrue(pages.describe(owner, recipe).isEmpty())
            assertTrue(runCatching { (plugin as Runnable).run() }.exceptionOrNull() is IllegalStateException)
        }
        assertTrue(pages.describe(id, recipe).isEmpty())
    }

    private fun verifyLayouts(plugin: Any) {
        val owner = minecraft("jei_category")
        val id = minecraft("test_plate")
        val recipe = object : Recipe { override val category = null }
        val constructor = plugin.javaClass.getConstructor(Int::class.javaPrimitiveType)
        var missing = false
        val adapter = object : JeiLayouts.ResourceAdapter {
            override fun resource(type: IIngredientType<*>?, value: Any) =
                if (value == "water") ResourceQuantity(RecipeResource(minecraft("fluid"), minecraft("water")), 250L) else null
            override fun resolve(category: ResourceLocation, record: Any) = JeiLayouts.Target(id, recipe)
            override fun stack(type: IIngredientType<*>?, value: Any): ItemStack? {
                if (missing && value == "copper") return null
                return ItemStack(object : Item(minecraft(value as String)) {}, 1)
            }
        }
        fun pages() = RecipePages.snapshot().describe(id, recipe)
        fun register(mode: Int) = JeiPlugins.registerLayouts(owner, constructor.newInstance(mode), adapter)
        for (mode in listOf(6, 9, 10)) {
            val failure = runCatching { register(mode) }.exceptionOrNull()
            if (mode == 9) assertTrue(failure is IllegalStateException) else assertTrue(failure is IllegalArgumentException)
            assertTrue(pages().isEmpty())
        }
        register(8).use { assertTrue(pages().isEmpty()) }
        missing = true
        register(0).use { assertTrue(pages().isEmpty()) }
        missing = false
        register(0).use {
            val page = pages().single()
            assertEquals(page.resourceInputs.single().choices.single().amount, 250L)
            assertEquals(page.columns, 3)
            assertEquals(page.inputs.size, 9)
            assertTrue(page.inputs[4].stacks.isEmpty())
            assertEquals(page.inputs.first().stacks.map { it!!.item.identifier.path }, listOf("iron", "copper"))
            assertEquals(page.inputs[8].stacks.single()!!.item.identifier.path, "part8")
            assertEquals(page.description, "Keep slot 9")
            assertEquals(page.outputs.single().item.identifier.path, "plate")
        }
        assertTrue(pages().isEmpty())
        register(7).use {
            val page = pages().single()
            assertEquals(page.inputs.size, 8)
            assertEquals(page.description, "Shapeless, Keep slot 8")
        }
    }
}
