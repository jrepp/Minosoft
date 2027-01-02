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

package de.bixilon.minosoft.gui.rendering.entities.renderer.living.npc

import de.bixilon.minosoft.data.entities.entities.npc.villager.data.VillagerData
import de.bixilon.minosoft.data.registries.entities.villagers.VillagerProfession
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.npc.VillagerClothes.Hat
import kotlin.test.Test
import kotlin.test.assertEquals

class VillagerClothesTest {
    private val models = setOf(
        VillagerClothes.model("type", Hat.NONE, minecraft("plains")), VillagerClothes.model("type_headless", minecraft("plains")),
        VillagerClothes.model("type", Hat.FULL, minecraft("desert")), VillagerClothes.model("type_headless", minecraft("desert")),
        VillagerClothes.model("profession", Hat.FULL, minecraft("farmer")),
        VillagerClothes.model("profession", Hat.PARTIAL, minecraft("butcher")),
        VillagerClothes.model("profession", Hat.NONE, minecraft("mason")),
        VillagerClothes.model("profession", Hat.NONE, minecraft("nitwit")),
        VillagerClothes.model("profession_level", minecraft("stone")), VillagerClothes.model("profession_level", minecraft("diamond")),
    )

    private fun layers(type: String, profession: String, level: Int = 1, baby: Boolean = false) = VillagerClothes
        .layers(VillagerData(minecraft(type), VillagerProfession(minecraft(profession)), level), baby, models::contains)
        .map { it.model.path.removePrefix("models/entities/villager/").removeSuffix(".smodel") }

    @Test
    fun `only one hat at a time`() {
        assertEquals(listOf("type/full/desert", "profession/none/mason", "profession_level/stone"), layers("desert", "mason"))
        assertEquals(listOf("type_headless/desert", "profession/full/farmer", "profession_level/stone"), layers("desert", "farmer"))
        assertEquals(listOf("type_headless/desert", "profession/partial/butcher", "profession_level/stone"), layers("desert", "butcher"))
        assertEquals(listOf("type/none/plains", "profession/partial/butcher", "profession_level/stone"), layers("plains", "butcher"))
        assertEquals(listOf("type_headless/plains", "profession/full/farmer", "profession_level/stone"), layers("plains", "farmer"))
    }

    @Test
    fun `no work, no badge`() {
        assertEquals(listOf("type/none/plains"), layers("plains", "none"))
        assertEquals(listOf("type/none/plains", "profession/none/nitwit"), layers("plains", "nitwit"))
        assertEquals(listOf("type/full/desert"), layers("desert", "farmer", baby = true))
    }

    @Test
    fun `levels out of range and unknown clothes`() {
        assertEquals("profession_level/diamond", layers("plains", "farmer", level = 99).last())
        assertEquals("profession_level/stone", layers("plains", "farmer", level = 0).last())
        assertEquals(listOf("profession_level/stone"), layers("modded", "modded"))
    }
}
