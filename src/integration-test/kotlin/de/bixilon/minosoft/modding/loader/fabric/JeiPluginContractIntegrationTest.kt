/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.modding.api.recipe.JeiPlugins
import de.bixilon.minosoft.modding.api.recipe.RecipePage
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.recipes.Recipe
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
    @Test
    fun originalCallbackLinksWithoutMinecraftAtRuntime() {
        val jei = Path.of(System.getenv("MINOSOFT_JEI_REFERENCE") ?: throw SkipException("Provide JEI Fabric 17.3.1.5"))
        val intermediary = System.getenv("MINOSOFT_INTERMEDIARY_REFERENCE") ?: throw SkipException("Provide Loom 1.20.4 intermediary for javac")
        val bytes = Files.newInputStream(jei).use { it.readNBytes(8 * 1024 * 1024) }
        assertEquals(Files.size(jei), bytes.size.toLong())
        assertEquals(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
            "cf30903c1014c4782aa9ffbe4ac21491ab307f57de5a7b160272eca8856ae274")
        val directory = Files.createTempDirectory("jei-abi")
        try {
            val source = Files.writeString(directory.resolve("Example.java"), """
                import mezz.jei.api.IModPlugin;
                import mezz.jei.api.JeiPlugin;
                import mezz.jei.api.registration.IModInfoRegistration;
                import mezz.jei.api.registration.IRecipeRegistration;
                import mezz.jei.api.recipe.RecipeType;
                import net.minecraft.class_2960;
                @JeiPlugin
                public final class Example implements IModPlugin, Runnable {
                    private static final RecipeType<String> TYPE = RecipeType.create("example", "press", String.class);
                    private IRecipeRegistration retained;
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
                            case 5 -> recipes.getJeiHelpers();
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
                jei.toString() + File.pathSeparator + intermediary, source.toString()), 0)
            URLClassLoader(arrayOf(directory.toUri().toURL(), jei.toUri().toURL()), javaClass.classLoader).use { loader ->
                assertTrue(runCatching { loader.loadClass("net.minecraft.class_2960") }.exceptionOrNull() is ClassNotFoundException)
                val plugin = loader.loadClass("Example").getConstructor().newInstance()
                verifyRecipes(plugin)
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
}
