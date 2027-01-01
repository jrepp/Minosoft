/*
 * Minosoft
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

package de.bixilon.minosoft.gui.rendering.models.loader

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.assets.IntegratedAssets
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.multi.PriorityAssetsManager
import de.bixilon.minosoft.data.colors.DyeColors
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["models", "items"])
class ItemShapesTest {
    private val drawnByCode = ItemModel(textures = emptyMap(), builtinEntity = true)

    private fun apply(name: String, vararg textures: String, raw: JsonObject = emptyMap(), model: ItemModel = drawnByCode, packFormat: Int = 22): ItemModel {
        val pack = MemoryAssetsManager()
        for (texture in textures) pack.push(minecraft(texture).texture(), ByteArray(0))
        val assets = PriorityAssetsManager(pack, IntegratedAssets.DEFAULT)
        return ItemShapes(assets, packFormat).apply(minecraft("models/item/$name.json"), raw, model)
    }

    fun `every color has a bed and a banner and a shulker box`() {
        for (color in DyeColors) {
            val name = color.name.lowercase()
            assertEquals(apply("${name}_bed", "entity/bed/$name").elements?.size, 6, name)
            assertEquals(apply("${name}_banner", "entity/banner_base", "entity/banner/base").elements?.size, 3, name)
            assertEquals(apply("${name}_shulker_box", "entity/shulker/shulker_$name").elements?.size, 2, name)
        }
    }

    fun `missing art keeps the model of the pack`() {
        assertSame(apply("player_head"), drawnByCode)
    }

    fun `unknown items are left alone`() {
        assertSame(apply("apple"), drawnByCode)
    }

    fun `a pack with its own shape wins`() {
        val own = ItemModel(textures = emptyMap())
        assertSame(apply("shield", "entity/shield_base_nopattern", model = own), own)
        assertSame(apply("shield", "entity/shield_base_nopattern", raw = mapOf("elements" to emptyList<Any>())), drawnByCode)
    }

    fun `a chest that inherits from another one has its own art`() {
        val chest = apply("trapped_chest", "entity/chest/trapped")
        assertTrue(chest.hasGeometry)
        val ender = apply("ender_chest", "entity/chest/ender", model = chest)
        assertEquals(ender.textures?.get("chest"), minecraft("entity/chest/ender").texture())
    }

    fun `chests of old packs stand like new ones`() {
        val old = apply("ender_chest", "entity/chest/ender", packFormat = 4).elements!!
        val new = apply("ender_chest", "entity/chest/ender").elements!!
        assertEquals(old.map { it.from to it.to }, new.map { it.from to it.to })
        assertTrue(old.map { it.faces } != new.map { it.faces }, "art is laid out differently")
    }
}
