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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.minosoft.data.entities.entities.AgeableMob
import de.bixilon.minosoft.data.entities.entities.TamableAnimal
import de.bixilon.minosoft.data.entities.entities.animal.Wolf
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil.create
import de.bixilon.minosoft.gui.rendering.entities.model.animal.WolfModelFeature
import de.bixilon.minosoft.gui.rendering.entities.visibility.EntityVisibilityLevels
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureManager
import de.bixilon.minosoft.protocol.network.session.play.tick.TickUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.abs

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
            val meshes = listOfNotNull(feature.instance.model.mesh, feature.collar?.model?.mesh)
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
        assertNotNull(tamed.collar)

        renderer.entity.data[TamableAnimal.FLAGS_DATA] = 0x00
        renderer.entity.forceTick()
        renderer.frame()
        renderer.frame()
        assertNull(renderer.features.filterIsInstance<WolfModelFeature>().single().collar)
    }

    fun `a standing wolf is not moved`() {
        val renderer = wolf()
        renderer.frame()
        for (part in PARTS) assertPart(renderer, part, Vec3f(1.0f, 2.0f, 3.0f), Vec3f(1.0f, 2.0f, 3.0f))
    }

    fun `a sitting wolf`() {
        val renderer = wolf { data[TamableAnimal.FLAGS_DATA] = 0x01 }
        renderer.frame()
        assertPart(renderer, "body", Vec3f(0.0f, 10.0f, -2.0f), Vec3f(0.0f, 6.0f, 0.0f))
        assertPart(renderer, "upper_body", Vec3f(-1.0f, 10.0f, 3.0f), Vec3f(-1.0f, 8.0f, 3.0f))
        assertPart(renderer, "tail", Vec3f(-1.0f, 12.0f, -8.0f), Vec3f(-1.0f, 3.0f, -6.0f))
        // the hind legs lie on the ground and point to the front
        assertPart(renderer, "hind_left", Vec3f(0.5f, 8.0f, -7.0f), Vec3f(0.5f, 1.3f, -2.0f))
        assertPart(renderer, "hind_left", Vec3f(0.5f, 0.0f, -7.0f), Vec3f(0.5f, 1.3f, 6.0f))
        assertPart(renderer, "head", Vec3f(1.0f, 2.0f, 3.0f), Vec3f(1.0f, 2.0f, 3.0f))
    }

    fun `a puppy has a small body and a big head`() {
        val renderer = wolf { data[AgeableMob.BABY] = true }
        renderer.frame()
        assertPart(renderer, "head", Vec3f(-3.0f, 7.5f, 5.0f), Vec3f(-3.0f, 2.5f, 3.0f))
        assertPart(renderer, "head", Vec3f(3.0f, 13.5f, 9.0f), Vec3f(3.0f, 8.5f, 7.0f))
        for (part in PARTS - "head") assertPart(renderer, part, Vec3f(2.0f, 8.0f, -6.0f), Vec3f(1.0f, 4.0f, -3.0f))
    }

    fun `legs swing in diagonal pairs`() {
        val renderer = wolf()
        renderer.frame()
        for (x in 1..3) {
            renderer.entity.forceTeleport(Vec3d(1.0 + x * 0.2, 1.0, 1.0))
            renderer.entity.forceTick()
            renderer.frame()
        }
        val feet = listOf("front_left", "hind_right", "front_right", "hind_left").map { part ->
            val pivot = renderer.part(part).pivot * 16.0f
            (renderer.move(part, Vec3f(pivot.x, 0.0f, pivot.z)) - pivot).z
        }
        assertTrue(abs(feet[0]) > 1.0f)
        assertEquals(feet[1], feet[0], 0.01f)
        assertEquals(feet[2], -feet[0], 0.01f)
        assertEquals(feet[3], -feet[0], 0.01f)
    }

    fun `the head turns to the side`() {
        val renderer = wolf { setHeadRotation(30.0f) }
        renderer.frame()
        val nose = renderer.move("head", Vec3f(-1.0f, 10.5f, 12.0f))
        assertEquals(nose.x, -1.0f - 2.5f, 0.05f) // yaw turns clockwise, from +z to -x
        assertEquals(nose.z, 7.0f + 4.33f, 0.05f)
    }

    private fun assertPart(renderer: WolfRenderer, part: String, point: Vec3f, expected: Vec3f) {
        val actual = renderer.move(part, point)
        for ((a, e) in listOf(actual.x to expected.x, actual.y to expected.y, actual.z to expected.z)) assertEquals(a, e, 0.02f, "$part: $actual")
    }

    companion object {
        val PARTS = setOf("head", "body", "upper_body", "tail", "front_left", "front_right", "hind_left", "hind_right")

        private const val TEXTURE = "/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0.png" // any image

        private fun resource(path: String) = requireNotNull(WolfRendererTest::class.java.getResourceAsStream(path)).readAll()

        private fun create(): EntitiesRenderer {
            val entities = EntityRendererTestUtil.create()
            val context = entities.context
            context::profile.forceSet(context.session.profiles.rendering)
            context::textures.forceSet(DummyTextureManager(context)) // only with the textures of the wolf, loading waits forever for missing ones
            context.session.assets.add(MemoryAssetsManager().apply {
                push(WolfRenderer.WILD, resource("/assets/minecraft/${WolfRenderer.WILD.path}"))
                for (texture in listOf("wolf", "wolf_tame", "wolf_angry", "wolf_collar")) push(minecraft("textures/entity/wolf/$texture.png"), resource(TEXTURE))
            })
            WolfRenderer.register(context.models)
            context.models.skeletal.load(SimpleLatch(0))
            context.textures.static.load(SimpleLatch(0))
            context.textures.static.upload(SimpleLatch(0))
            context.models.skeletal.bake(SimpleLatch(0))
            return entities
        }

        fun wolf(setup: Wolf.() -> Unit = {}): WolfRenderer {
            val entities = create()
            entities.profile.animal.randomScale = false
            val renderer = entities.create(Wolf) as WolfRenderer
            renderer.entity.forceRotate(EntityRotation.EMPTY)
            renderer.entity.setup()
            renderer.entity.forceTick()
            return renderer
        }

        fun WolfRenderer.frame() {
            updateVisibility(EntityVisibilityLevels.VISIBLE)
            update(entity.lastTickTime + TickUtil.TIME_PER_TICK, false, true)
            enqueueUnload()
        }

        fun WolfRenderer.part(name: String) = features.filterIsInstance<WolfModelFeature>().first().instance.transform[name]!!

        /** Moves a point with the part, without the position and rotation of the wolf itself */
        fun WolfRenderer.move(name: String, point: Vec3f): Vec3f {
            val instance = features.filterIsInstance<WolfModelFeature>().first().instance
            return (instance.transform[name]!!.matrix.unsafe * (point / 16.0f) - instance.matrix.unsafe * Vec3f.EMPTY) * 16.0f
        }
    }
}
