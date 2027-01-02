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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.entities.entities.AgeableMob
import de.bixilon.minosoft.data.entities.entities.TamableAnimal
import de.bixilon.minosoft.data.entities.entities.animal.Wolf
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil.create
import de.bixilon.minosoft.gui.rendering.entities.model.animal.WolfModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.assertPart
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.assertSwing
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.frame
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.mob
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.move
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.walk
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entity_renderer", "rendering"])
class WolfRendererTest {

    fun `texture and collar follow the state`() {
        data class State(val name: String, val flags: Int, val anger: Int, val expected: List<ResourceLocation>)

        val states = listOf(
            State("wild", 0x00, 0, listOf(WolfRenderer.WILD)),
            State("sitting", 0x01, 0, listOf(WolfRenderer.WILD)),
            State("angry", 0x00, 100, listOf(WolfRenderer.ANGRY)),
            State("angry before 1.16", 0x02, 0, listOf(WolfRenderer.ANGRY)),
            State("tamed", 0x04, 0, listOf(WolfRenderer.TAMED, WolfRenderer.COLLAR)),
            State("tamed and angry", 0x04, 100, listOf(WolfRenderer.TAMED, WolfRenderer.COLLAR)),
        )
        for ((name, flags, anger, expected) in states) {
            val renderer = wolf { data[TamableAnimal.FLAGS_DATA] = flags; data[Wolf.ANGER_TIME_DATA] = anger }
            renderer.frame()

            val skeletal = renderer.renderer.context.models.skeletal
            val feature = renderer.features.filterIsInstance<WolfModelFeature>().single()
            val meshes = listOfNotNull(feature.instance.model.mesh, feature.layers.singleOrNull()?.instance?.model?.mesh)
            assertEquals(meshes, expected.map { skeletal[it]!!.mesh }, name)
        }
    }

    fun `taming replaces the model without a frame in between`() {
        val renderer = wolf()
        renderer.frame()
        val wild = renderer.features.filterIsInstance<WolfModelFeature>().single()
        assertTrue(wild.isVisible())

        renderer.entity.data[TamableAnimal.FLAGS_DATA] = 0x04
        renderer.entity.forceTick()
        renderer.frame()
        renderer.frame()

        val tamed = renderer.features.filterIsInstance<WolfModelFeature>().single()
        assertNotSame(tamed, wild)
        assertTrue(tamed.isVisible())
        assertEquals(tamed.layers.size, 1)

        renderer.entity.data[TamableAnimal.FLAGS_DATA] = 0x00
        renderer.entity.forceTick()
        renderer.frame()
        renderer.frame()
        assertTrue(renderer.features.filterIsInstance<WolfModelFeature>().single().layers.isEmpty())
    }

    fun `a standing wolf is not moved`() {
        val renderer = wolf()
        renderer.frame()
        for (part in PARTS) renderer.assertPart(part, Vec3f(1.0f, 2.0f, 3.0f), Vec3f(1.0f, 2.0f, 3.0f))
    }

    fun `a sitting wolf`() {
        val renderer = wolf { data[TamableAnimal.FLAGS_DATA] = 0x01 }
        renderer.frame()
        renderer.assertPart("body", Vec3f(0.0f, 10.0f, -2.0f), Vec3f(0.0f, 6.0f, 0.0f))
        renderer.assertPart("upper_body", Vec3f(-1.0f, 10.0f, 3.0f), Vec3f(-1.0f, 8.0f, 3.0f))
        renderer.assertPart("tail", Vec3f(-1.0f, 12.0f, -8.0f), Vec3f(-1.0f, 3.0f, -6.0f))
        // the hind legs lie on the ground and point to the front
        renderer.assertPart("hind_left", Vec3f(0.5f, 8.0f, -7.0f), Vec3f(0.5f, 1.3f, -2.0f))
        renderer.assertPart("hind_left", Vec3f(0.5f, 0.0f, -7.0f), Vec3f(0.5f, 1.3f, 6.0f))
        renderer.assertPart("head", Vec3f(1.0f, 2.0f, 3.0f), Vec3f(1.0f, 2.0f, 3.0f))
    }

    fun `a puppy has a small body and a big head`() {
        val renderer = wolf { data[AgeableMob.BABY] = true }
        renderer.frame()
        renderer.assertPart("head", Vec3f(-3.0f, 7.5f, 5.0f), Vec3f(-3.0f, 2.5f, 3.0f))
        renderer.assertPart("head", Vec3f(3.0f, 13.5f, 9.0f), Vec3f(3.0f, 8.5f, 7.0f))
        for (part in PARTS - "head") renderer.assertPart(part, Vec3f(2.0f, 8.0f, -6.0f), Vec3f(1.0f, 4.0f, -3.0f))
    }

    fun `legs swing in diagonal pairs`() {
        val renderer = wolf()
        renderer.frame()
        renderer.walk()
        renderer.assertSwing(listOf("front_left", "hind_right"), listOf("front_right", "hind_left"), minimum = 1.0f)
    }

    fun `the head turns to the side`() {
        val renderer = wolf { setHeadRotation(30.0f) }
        renderer.frame()
        val nose = renderer.move("head", Vec3f(-1.0f, 10.5f, 12.0f))
        assertEquals(nose.x, -1.0f - 2.5f, 0.05f) // yaw turns clockwise, from +z to -x
        assertEquals(nose.z, 7.0f + 4.33f, 0.05f)
    }

    companion object {
        val PARTS = setOf("head", "body", "upper_body", "tail", "front_left", "front_right", "hind_left", "hind_right")

        private fun create() = MobRendererTestUtil.createEntities(listOf(WolfRenderer), listOf(WolfRenderer.WILD), listOf("wolf", "wolf_tame", "wolf_angry", "wolf_collar").map { "wolf/$it" })

        fun wolf(setup: Wolf.() -> Unit = {}): WolfRenderer = create().mob(Wolf, setup)
    }
}
