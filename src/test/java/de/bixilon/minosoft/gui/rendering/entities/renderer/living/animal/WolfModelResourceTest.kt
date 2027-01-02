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

package de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.gui.rendering.entities.model.animal.WolfModelFeature
import de.bixilon.minosoft.util.json.Jackson
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals

class WolfModelResourceTest {
    private val model = requireNotNull(javaClass.getResourceAsStream("/assets/minecraft/models/entities/wolf/wolf.smodel")).use(Jackson.MAPPER::readTree)
    private val elements = model.path("elements")

    private fun JsonNode.floats() = map { it.floatValue() }

    private fun assertBox(element: JsonNode, size: List<Float>, uv: List<Int>) {
        val from = element.path("from").floats()
        val to = element.path("to").floats()
        for (axis in 0..2) assertEquals(size[axis], to[axis] - from[axis], 0.0001f)
        assertEquals(uv, element.path("uv").map { it.intValue() })
    }

    @Test
    fun `boxes match the layout of the vanilla texture`() {
        assertBox(elements.path("body"), listOf(6f, 9f, 6f), listOf(18, 14))
        assertBox(elements.path("upper_body"), listOf(8f, 6f, 7f), listOf(21, 0))
        assertBox(elements.path("tail"), listOf(2f, 8f, 2f), listOf(9, 18))
        for (leg in LEGS) assertBox(elements.path(leg), listOf(2f, 8f, 2f), listOf(0, 18))

        val head = elements.path("head")
        assertBox(head, listOf(6f, 6f, 4f), listOf(0, 0))
        assertBox(head.path("children").path("snout"), listOf(3f, 3f, 4f), listOf(0, 10))
        for (ear in listOf("left_ear", "right_ear")) assertBox(head.path("children").path(ear), listOf(2f, 2f, 1f), listOf(16, 14))
    }

    @Test
    fun `every part can be moved and legs stand on the ground`() {
        for ((name, element) in elements.properties()) {
            assertEquals(name, element.path("transform").textValue())
            assertEquals(3, model.path("transforms").path(name).path("pivot").size(), name)
        }
        for (leg in LEGS) assertEquals(0.0f, elements.path(leg).path("from").floats()[1])
    }

    @Test
    fun `tail of a tamed wolf shows its health`() {
        for ((health, max, expected) in listOf(Triple(20.0, 20.0, 0.55), Triple(10.0, 20.0, 0.35), Triple(0.0, 20.0, 0.15), Triple(40.0, 40.0, 0.55), Triple(20.0, 40.0, 0.35), Triple(30.0, 20.0, 0.55))) {
            assertEquals((expected * PI).toFloat(), WolfModelFeature.tamedTail(health, max), 0.0001f, "$health/$max")
        }
    }

    private companion object {
        val LEGS = listOf("front_left", "front_right", "hind_left", "hind_right")
    }
}
