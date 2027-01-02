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

import de.bixilon.minosoft.data.entities.entities.animal.Chicken
import de.bixilon.minosoft.data.registries.identified.Identified
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.factory.RegisteredEntityModelFactory
import de.bixilon.minosoft.gui.rendering.entities.model.mob.ChickenModelFeature
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import kotlin.math.abs
import kotlin.math.sin

class ChickenRenderer(renderer: EntitiesRenderer, entity: Chicken) : AnimalRenderer<Chicken>(renderer, entity) {
    val flap = ChickenFlap()
    private var height = Double.NaN

    override fun getModel() = CHICKEN
    override fun createFeature(model: BakedSkeletalModel, layers: List<MobModelFeature.Layer>) = ChickenModelFeature(this, model)

    override fun updateState() {
        // the server does not tell if a mob is on the ground in every packet, but a falling one moves down
        val height = entity.physics.position.y
        flap.tick(abs(height - this.height) > FALLING)
        this.height = height
    }

    companion object : RegisteredEntityModelFactory<Chicken>, Identified {
        override val identifier get() = Chicken.identifier
        val CHICKEN = minecraft("entities/chicken/chicken").sModel()
        private const val FALLING = 0.03

        override fun create(renderer: EntitiesRenderer, entity: Chicken) = ChickenRenderer(renderer, entity)
        override fun register(loader: ModelLoader) = loader.skeletal.register(CHICKEN)
    }
}

/** A chicken flaps with its wings until it lands */
class ChickenFlap {
    private var phase0 = 0.0f
    private var phase = 0.0f
    private var strength0 = 0.0f
    private var strength = 0.0f
    private var speed = 1.0f

    fun tick(falling: Boolean) {
        phase0 = phase
        strength0 = strength
        strength = (strength + if (falling) 1.2f else -0.3f).coerceIn(0.0f, 1.0f)
        if (falling && speed < 1.0f) speed = 1.0f
        speed *= 0.9f
        phase += speed * 2.0f
    }

    /** How far the wings are lifted, in radians */
    fun angle(partialTick: Float): Float {
        val phase = phase0 + (phase - phase0) * partialTick
        val strength = strength0 + (strength - strength0) * partialTick
        return (sin(phase) + 1.0f) * strength
    }
}
