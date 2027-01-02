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

package de.bixilon.minosoft.gui.rendering.entities.renderer.living

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.entities.entities.AgeableMob
import de.bixilon.minosoft.data.entities.entities.LivingEntity
import de.bixilon.minosoft.data.entities.entities.Mob
import de.bixilon.minosoft.data.entities.entities.animal.Chicken
import de.bixilon.minosoft.data.entities.entities.animal.Cow
import de.bixilon.minosoft.data.entities.entities.animal.Mooshroom
import de.bixilon.minosoft.data.entities.entities.animal.Pig
import de.bixilon.minosoft.data.entities.entities.animal.Sheep
import de.bixilon.minosoft.data.entities.entities.monster.CaveSpider
import de.bixilon.minosoft.data.entities.entities.monster.Creeper
import de.bixilon.minosoft.data.entities.entities.monster.Skeleton
import de.bixilon.minosoft.data.entities.entities.monster.Spider
import de.bixilon.minosoft.data.entities.entities.monster.Stray
import de.bixilon.minosoft.data.entities.entities.monster.WitherSkeleton
import de.bixilon.minosoft.data.entities.entities.npc.villager.Villager
import de.bixilon.minosoft.data.entities.entities.npc.villager.WanderingTrader
import de.bixilon.minosoft.data.entities.entities.npc.villager.data.VillagerData
import de.bixilon.minosoft.data.registries.entities.EntityFactory
import de.bixilon.minosoft.data.registries.entities.villagers.VillagerProfession
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.anyMob
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.assertPart
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.assertSwing
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.feature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.foot
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.frame
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.mob
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.move
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.tick
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobRendererTestUtil.walk
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.ChickenRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.CowRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.PigRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.animal.SheepRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.CreeperRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.SkeletonRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.monster.SpiderRenderer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.npc.VillagerRenderer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entity_renderer", "rendering"])
class MobRendererTest {

    fun `four legs swing in diagonal pairs`() {
        for (factory in listOf(Cow, Pig, Sheep, Creeper)) {
            val renderer = entities.anyMob(factory)
            renderer.frame()
            for (leg in listOf("front_left", "front_right", "hind_left", "hind_right")) assertEquals(renderer.foot(leg), 0.0f, 0.001f)
            renderer.walk()
            renderer.assertSwing(listOf("front_left", "hind_right"), listOf("front_right", "hind_left"))
        }
    }

    fun `two legs swing in turn`() {
        for (factory in listOf(Chicken, Skeleton, Villager)) {
            val renderer = entities.anyMob(factory)
            renderer.walk()
            renderer.assertSwing(listOf("right_leg"), listOf("left_leg"))
        }
    }

    fun `a young animal has a small body and a big head`() {
        for ((factory, head) in listOf(Cow to Vec3f(0.0f, 10.0f, 4.0f), Pig to Vec3f(0.0f, 8.0f, 2.0f), Sheep to Vec3f(0.0f, 10.0f, 4.0f), Chicken to Vec3f(0.0f, 4.0f, 2.0f))) {
            val renderer = entities.anyMob(factory) { data[AgeableMob.BABY] = true }
            renderer.frame()
            renderer.assertPart("head", renderer.feature.instance.transform["head"]!!.pivot * 16.0f, head)
            renderer.assertPart("body", Vec3f(2.0f, 8.0f, -6.0f), Vec3f(1.0f, 4.0f, -3.0f))
        }
    }

    fun `growing up does not need a new model`() {
        val renderer: MobRenderer<*> = entities.mob(Cow) { data[AgeableMob.BABY] = true }
        renderer.frame()
        val feature = renderer.feature
        renderer.entity.data[AgeableMob.BABY] = false
        renderer.tick()
        assertSame(renderer.feature, feature)
        renderer.assertPart("body", Vec3f(2.0f, 8.0f, -6.0f), Vec3f(2.0f, 8.0f, -6.0f))
    }

    fun `a saddle is put on`() {
        val renderer: MobRenderer<*> = entities.mob(Pig)
        renderer.frame()
        val skeletal = entities.context.models.skeletal
        assertSame(renderer.feature.instance.model.mesh, skeletal[PigRenderer.PIG]!!.mesh)
        renderer.entity.data[Pig.SADDLED] = true
        renderer.tick()
        renderer.frame()
        assertSame(renderer.feature.instance.model.mesh, skeletal[PigRenderer.SADDLED]!!.mesh)
    }

    fun `wings only flap while falling`() {
        val renderer: ChickenRenderer = entities.mob(Chicken)
        renderer.tick()
        assertEquals(renderer.flap.angle(1.0f), 0.0f)
        for (y in 1..4) {
            renderer.entity.forceTeleport(Vec3d(1.0, 20.0 - y * 0.2, 1.0))
            renderer.tick()
        }
        assertTrue(renderer.flap.angle(1.0f) > 0.0f)
        val tip = Vec3f(3.5f, 7.0f, 0.0f)
        assertTrue(renderer.move("left_wing", tip).x > tip.x)
        for (i in 0..4) renderer.tick()
        assertEquals(renderer.flap.angle(1.0f), 0.0f)
        renderer.assertPart("left_wing", tip, tip)
    }

    fun `a creeper swells in place and shrinks again`() {
        val renderer: CreeperRenderer = entities.mob(Creeper)
        renderer.frame()
        val top = Vec3f(4.0f, 18.0f, 0.0f)
        renderer.assertPart("body", top, top)
        renderer.entity.data[Creeper.FUSE_STATE_DATA] = 1
        for (i in 0 until 28) renderer.tick()
        assertTrue(renderer.move("body", top).x > 5.0f)
        assertEquals(renderer.move("body", Vec3f.EMPTY).y, 0.0f, 0.001f)
        renderer.entity.data[Creeper.FUSE_STATE_DATA] = -1
        for (i in 0 until 30) renderer.tick()
        renderer.assertPart("body", top, top)
    }

    fun `a creeper keeps its size until it is ignited`() {
        assertEquals(CreeperRenderer.scale(0.0f), Vec3f(1.0f))
        assertEquals(CreeperRenderer.scale(1.0f).x, 1.4f, 0.02f)
        assertEquals(CreeperRenderer.scale(1.0f).y, 1.1f, 0.02f)
    }

    fun `variants have their own size, texture and layers`() {
        data class Variant(val factory: EntityFactory<out LivingEntity>, val height: Float, val layers: Int)

        val variants = listOf(Variant(Cow, 1.0f, 0), Variant(Mooshroom, 1.0f, 0), Variant(Spider, 1.0f, 1), Variant(CaveSpider, 0.7f, 1), Variant(Skeleton, 1.0f, 0), Variant(Stray, 1.0f, 1), Variant(WitherSkeleton, 1.2f, 0), Variant(WanderingTrader, 0.9375f, 0))
        val meshes = variants.map { (factory, height, layers) ->
            val renderer = entities.anyMob(factory)
            renderer.frame()
            assertEquals(renderer.move("body", Vec3f(0.0f, 10.0f, 0.0f)).y, 10.0f * height, 0.01f)
            assertEquals(renderer.feature.layers.size, layers)
            renderer.feature.instance.model.mesh
        }
        assertEquals(meshes.toSet().size, variants.size)
    }

    fun `spider legs point away from the body`() {
        val renderer: MobRenderer<*> = entities.mob(Spider)
        renderer.frame()
        for (pair in listOf("hind" to -1, "middle_hind" to -1, "middle_front" to 1, "front" to 1)) {
            for ((side, x) in listOf("left" to 1, "right" to -1)) {
                val pivot = renderer.feature.instance.transform["${pair.first}_$side"]!!.pivot * 16.0f
                val foot = renderer.move("${pair.first}_$side", pivot + Vec3f(15.0f * x, 0.0f, 0.0f)) - pivot
                assertTrue(foot.x * x > 4.0f, "$pair $side $foot")
                assertTrue(foot.y < -7.0f, "$pair $side $foot")
                assertTrue(foot.z * pair.second > 3.0f, "$pair $side $foot")
            }
        }
    }

    fun `an aggressive skeleton lifts its arms`() {
        val renderer: SkeletonRenderer<*> = entities.mob(Skeleton)
        renderer.frame()
        assertEquals(renderer.arms, SkeletonRenderer.ArmPose.HANGING)
        val hand = Vec3f(5.0f, 12.0f, 0.0f)
        assertEquals(renderer.move("left_arm", hand).y, 12.0f, 0.5f)
        renderer.entity.data[Mob.FLAGS_DATA] = 0x04
        renderer.tick()
        assertEquals(renderer.arms, SkeletonRenderer.ArmPose.REACHING)
        assertEquals(renderer.move("left_arm", hand).y, 22.0f, 1.0f)
        assertTrue(renderer.move("left_arm", hand).z > 9.0f)
    }

    fun `a villager changes its clothes with the profession`() {
        val renderer: VillagerRenderer<*> = entities.mob(Villager) { data[Villager.VILLAGER_DATA_DATA] = villager("none", 1) }
        renderer.frame()
        assertEquals(renderer.feature.layers.size, 1)
        val feature = renderer.feature
        renderer.entity.data[Villager.VILLAGER_DATA_DATA] = villager("farmer", 3)
        renderer.tick()
        renderer.frame()
        assertNotEquals(renderer.feature, feature)
        assertEquals(renderer.feature.layers.size, 3)
        renderer.entity.data[AgeableMob.BABY] = true
        renderer.tick()
        renderer.frame()
        assertEquals(renderer.feature.layers.size, 1)
        renderer.assertPart("body", Vec3f(0.0f, 16.0f, 0.0f), Vec3f(0.0f, 7.5f, 0.0f))
    }

    companion object {
        private fun villager(profession: String, level: Int) = VillagerData(minecraft("plains"), VillagerProfession(minecraft(profession)), level)

        private val FACTORIES = listOf(
            CowRenderer, CowRenderer.MooshroomFactory, PigRenderer, SheepRenderer, ChickenRenderer, CreeperRenderer, SpiderRenderer, SpiderRenderer.Cave,
            SkeletonRenderer, SkeletonRenderer.StrayFactory, SkeletonRenderer.WitherFactory, VillagerRenderer, VillagerRenderer.TraderFactory,
        )
        private val MODELS = listOf("cow/cow", "pig/pig", "pig/saddled", "sheep/sheep", "sheep/sheep_wool", "sheep/sheep_woolly_preview", "chicken/chicken", "creeper/creeper", "spider/spider", "skeleton/skeleton", "stray/overlay", "villager/villager")
        private val TEXTURES = listOf(
            "cow/cow", "cow/red_mooshroom", "cow/brown_mooshroom", "pig/pig", "pig/pig_saddle", "sheep/sheep", "sheep/sheep_fur", "chicken", "creeper/creeper", "spider/spider", "spider/cave_spider", "spider_eyes",
            "skeleton/skeleton", "skeleton/stray", "skeleton/stray_overlay", "skeleton/wither_skeleton", "wandering_trader",
            "villager/villager", "villager/type/plains", "villager/profession/farmer",
        ) + listOf("stone", "iron", "gold", "emerald", "diamond").map { "villager/profession_level/$it" }

        /** Loading all models takes a while, the tests only add mobs */
        val entities: EntitiesRenderer by lazy {
            MobRendererTestUtil.createEntities(FACTORIES, MODELS.map { minecraft("models/entities/$it.smodel") }, TEXTURES) {
                registries.villagerType.addItem(minecraft("plains"), 2)
                registries.villagerProfession.add(5, VillagerProfession(minecraft("farmer")))
            }
        }
    }
}
