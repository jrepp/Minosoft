/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.loader.mod

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.minosoft.modding.loader.ModList
import de.bixilon.minosoft.modding.loader.mod.manifest.ModManifest
import de.bixilon.minosoft.modding.loader.mod.manifest.load.LoadM
import de.bixilon.minosoft.modding.loader.mod.manifest.packages.PackagesM
import de.bixilon.minosoft.modding.loader.mod.source.ArchiveSource
import de.bixilon.minosoft.modding.loader.phase.DefaultModPhases
import de.bixilon.minosoft.terminal.RunConfiguration
import java.io.FileOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.modding.api.recipe.RecipeAliases
import de.bixilon.minosoft.modding.api.recipe.JeiPlugins
import mezz.jei.api.IModPlugin
import mezz.jei.api.registration.IModInfoRegistration

internal class MinosoftModTest {

    private class UnloadTrackingMain : ModMain() {
        var unloaded = false

        override fun init() = Unit

        override fun unload() {
            unloaded = true
        }
    }

    private fun createMod(): MinosoftMod {
        val zip = RunConfiguration.temp.resolve("test.zip").toFile()
        FileOutputStream(zip).close()
        return MinosoftMod(ArchiveSource(zip), DefaultModPhases.PRE, SimpleLatch(0))
    }

    @Test
    fun testDependsOn1() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testDependsOn2() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", packages = PackagesM(setOf("dependency", "ccc"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testDependsOn3() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", packages = PackagesM(setOf("dependency", "bbb"))) }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testDependsOn4() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", packages = PackagesM(setOf("bbb"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testLoadingOrder1() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", load = LoadM(after = setOf("bbb"))) }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testLoadingOrder2() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", load = LoadM(before = setOf("bbb"))) }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, c, b))
    }

    @Test
    fun `removing a mod invokes its owned unload lifecycle`() {
        val main = UnloadTrackingMain()
        val mod = createMod().apply {
            manifest = ModManifest("unloadable", version = "1", main = "")
            this.main = main
        }
        val list = ModList().apply { this += mod }

        list -= mod

        assertTrue(main.unloaded)
        assertTrue("unloadable" !in list)
    }

    @Test
    fun `clearing the mod list unloads every generation`() {
        val firstMain = UnloadTrackingMain()
        val secondMain = UnloadTrackingMain()
        val first = createMod().apply {
            manifest = ModManifest("first", version = "1", main = "")
            main = firstMain
        }
        val second = createMod().apply {
            manifest = ModManifest("second", version = "1", main = "")
            main = secondMain
        }
        val list = ModList().apply {
            this += first
            this += second
        }

        list.clear()

        assertTrue(firstMain.unloaded)
        assertTrue(secondMain.unloaded)
        assertTrue(list.none())
    }

    @Test
    fun ownedJeiAliasesRetireEvenWhenModUnloadFails() {
        val main = object : ModMain(), IModPlugin {
            override fun registerModInfo(registration: IModInfoRegistration) {
                registration.addModAliases("fixture", "Loaded")
            }
            override fun init() {
                modRegistrations.own(JeiPlugins.registerModInfo(minecraft("owned_alias"), this))
            }
            override fun unload() = error("fixture unload")
        }
        val mod = createMod().also { it.main = main }
        main.init()
        assertTrue(RecipeAliases.searchTokens("fixture").contains("@loaded"))
        assertFailsWith<IllegalStateException> { mod.unload() }
        assertEquals("", RecipeAliases.searchTokens("fixture"))
        mod.unload()
    }
}
