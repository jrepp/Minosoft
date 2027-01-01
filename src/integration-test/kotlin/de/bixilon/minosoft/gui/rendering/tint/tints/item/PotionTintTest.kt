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

package de.bixilon.minosoft.gui.rendering.tint.tints.item

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.text.formatting.color.Colors
import de.bixilon.minosoft.data.text.formatting.color.RGBColor.Companion.rgb
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import de.bixilon.minosoft.test.ITUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["tint"], dependsOnGroups = ["version"])
class PotionTintTest {

    private fun tint(vararg nbt: Pair<String, Any>, index: Int = 0): Int {
        ITUtil.skipWithoutData("1.20.4")
        val registries = SessionTestUtil.createSession(version = "1.20.4").registries
        val stack = ItemStack(registries.item[minecraft("potion")]!!, nbt = NbtProperty(mapOf(*nbt)))
        return PotionTint(registries).getItemTint(stack, index).rgb
    }

    fun `color of the effect`() = assertEquals(tint("Potion" to "minecraft:healing"), 16262179)

    fun `water has no effect`() = assertEquals(tint("Potion" to "minecraft:water"), PotionTint.WATER.rgb)

    fun `bottle without content`() = assertEquals(tint(), PotionTint.NOTHING.rgb)

    fun `own color wins`() = assertEquals(tint("Potion" to "minecraft:healing", "CustomPotionColor" to 0x123456), 0x123456.rgb().rgb)

    fun `glass is not colored`() = assertEquals(tint("Potion" to "minecraft:healing", index = 1), Colors.WHITE_RGB.rgb)

    fun `stronger effects count more`() {
        val effects = listOf(
            mapOf("id" to "minecraft:speed", "amplifier" to 2),
            mapOf("id" to "minecraft:slowness", "amplifier" to 0),
        )
        // (3 * 0x33EBFF + 0x8BAFE0) / 4
        assertEquals(tint("custom_potion_effects" to effects), 0x49DCF7)
    }
}
