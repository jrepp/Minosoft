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

package de.bixilon.minosoft.gui.rendering.gui.gui.popper.item

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.stack.properties.NbtProperty
import de.bixilon.minosoft.data.language.translate.Translator
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import de.bixilon.minosoft.test.ITUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

@Test(groups = ["gui"], dependsOnGroups = ["version"])
class PotionTextTest {
    /** Says which key it was asked for. */
    private object Keys : Translator {
        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent = TextComponent(key?.path)
    }

    private fun registries() = SessionTestUtil.createSession(version = "1.20.4").registries

    fun `name and effects`() {
        ITUtil.skipWithoutData("1.20.4")
        val registries = registries()
        val stack = ItemStack(registries.item[minecraft("splash_potion")]!!, nbt = NbtProperty(mapOf("Potion" to "minecraft:strong_swiftness")))
        assertEquals(PotionText.name(stack, registries, Keys)?.message, "item.minecraft.splash_potion.effect.swiftness")
        assertEquals(PotionText.effects(stack, registries, Keys).map { it.message }, listOf("effect.minecraft.speed II"))
    }

    fun `anything else keeps its name`() {
        ITUtil.skipWithoutData("1.20.4")
        val registries = registries()
        val stack = ItemStack(registries.item[minecraft("stone")]!!)
        assertNull(PotionText.name(stack, registries, Keys))
        assertEquals(PotionText.effects(stack, registries, Keys), emptyList<ChatComponent>())
    }
}
