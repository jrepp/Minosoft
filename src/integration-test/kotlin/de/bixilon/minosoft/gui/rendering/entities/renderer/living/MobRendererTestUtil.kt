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
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.minosoft.data.entities.entities.LivingEntity
import de.bixilon.minosoft.data.registries.entities.EntityFactory
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil.create
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.entities.visibility.EntityVisibilityLevels
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureManager
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.tick.TickUtil
import org.testng.Assert.assertEquals
import kotlin.math.abs
import org.testng.Assert.assertTrue

object MobRendererTestUtil {
    private const val TEXTURE = "/skins/7af7c07d1ded61b1d3312685b32e4568ffdda762ec8d808895cc329a93d606e0.png" // any image

    private fun resource(path: String) = requireNotNull(MobRendererTestUtil::class.java.getResourceAsStream(path)) { path }.readAll()

    /**
     * @param models files that the factories read
     * @param textures without them loading waits forever
     */
    fun createEntities(factories: List<RegisteredEntityModelFactory<*>>, models: List<ResourceLocation>, textures: List<String>, setup: PlaySession.(MemoryAssetsManager) -> Unit = {}): EntitiesRenderer {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        context::profile.forceSet(context.session.profiles.rendering)
        context::textures.forceSet(DummyTextureManager(context)) // only with the textures of the mobs
        val assets = MemoryAssetsManager()
        for (model in models) assets.push(model, resource("/assets/minecraft/${model.path}"))
        for (texture in textures) assets.push(minecraft("textures/entity/$texture.png"), resource(TEXTURE))
        context.session.assets.add(assets)
        context.session.setup(assets)
        for (factory in factories) factory.register(context.models)
        context.models.skeletal.load(SimpleLatch(0))
        context.textures.static.load(SimpleLatch(0))
        context.textures.static.upload(SimpleLatch(0))
        context.models.skeletal.bake(SimpleLatch(0))
        entities.profile.animal.randomScale = false
        return entities
    }

    @Suppress("UNCHECKED_CAST")
    fun <E : LivingEntity, R : MobRenderer<*>> EntitiesRenderer.mob(factory: EntityFactory<E>, setup: E.() -> Unit = {}): R {
        val renderer = create(factory) as MobRenderer<E>
        renderer.entity.forceRotate(EntityRotation.EMPTY)
        renderer.entity.setup()
        renderer.entity.forceTick()
        return renderer as R
    }

    @Suppress("UNCHECKED_CAST")
    fun EntitiesRenderer.anyMob(factory: EntityFactory<out LivingEntity>, setup: LivingEntity.() -> Unit = {}): MobRenderer<*> = mob(factory as EntityFactory<LivingEntity>, setup)

    fun MobRenderer<*>.frame() {
        updateVisibility(EntityVisibilityLevels.VISIBLE)
        update(entity.lastTickTime + TickUtil.TIME_PER_TICK, false, true)
        enqueueUnload()
    }

    fun MobRenderer<*>.tick() {
        entity.forceTick()
        frame()
    }

    fun MobRenderer<*>.walk() {
        for (x in 1..3) {
            entity.forceTeleport(Vec3d(1.0 + x * 0.2, 1.0, 1.0))
            tick()
        }
    }

    val MobRenderer<*>.feature get() = features.filterIsInstance<MobModelFeature<*>>().first { it.instance.model === retainedContentModel }
    fun MobRenderer<*>.part(name: String) = feature.instance.transform[name]!!

    /** Moves a point (in pixels) with the part, without the position of the mob itself */
    fun MobRenderer<*>.move(name: String, point: Vec3f): Vec3f {
        val instance = feature.instance
        return (part(name).matrix.unsafe * (point / 16.0f) - instance.matrix.unsafe * Vec3f.EMPTY) * 16.0f
    }

    fun MobRenderer<*>.assertPart(part: String, point: Vec3f, expected: Vec3f) {
        val actual = move(part, point)
        for ((a, e) in listOf(actual.x to expected.x, actual.y to expected.y, actual.z to expected.z)) assertEquals(a, e, 0.02f, "$part: $actual")
    }

    /** How far the foot is in front of the hip */
    fun MobRenderer<*>.foot(leg: String): Float {
        val pivot = part(leg).pivot * 16.0f
        return (move(leg, Vec3f(pivot.x, 0.0f, pivot.z)) - pivot).z
    }

    /** The first two move together, the others the opposite way */
    fun MobRenderer<*>.assertSwing(together: List<String>, opposite: List<String>, minimum: Float = 0.5f) {
        val step = foot(together.first())
        assertTrue(abs(step) > minimum, "$step")
        for (leg in together) assertEquals(foot(leg), step, 0.01f, leg)
        for (leg in opposite) assertEquals(foot(leg), -step, 0.01f, leg)
    }
}
