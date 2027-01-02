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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationSnapshot
import de.bixilon.minosoft.data.entities.entities.AgeableMob
import de.bixilon.minosoft.data.entities.entities.LivingEntity
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.CemLimbSample
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.CemLimbState
import de.bixilon.minosoft.gui.rendering.entities.model.mob.MobModelFeature
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Draws a mob with its own model. How the parts of it move is up to the [MobModelFeature]. */
abstract class MobRenderer<E : LivingEntity>(renderer: EntitiesRenderer, entity: E) : LivingEntityRenderer<E>(renderer, entity), ContentModelReloadable, ContentModelInspectable {
    protected var model: MobModelFeature<*>? = null
        private set
    private var unloadModel = false
    private var pendingAnimation: SkeletalAnimationSnapshot? = null
    private val limbs = CemLimbState()
    private var stateAge = Int.MIN_VALUE
    private var currentModel: ResourceLocation? = null
    private var currentLayers: List<MobModelLayer> = emptyList()

    override val retainedContentModel get() = model?.instance?.model
    override val retainedContentControllers get() = model?.instance?.contentAnimation?.inspection

    /** How far and how fast it walked */
    var limb = CemLimbSample.ZERO
        private set
    open val isBaby: Boolean get() = (entity as? AgeableMob)?.isBaby == true

    /** Size of the whole model */
    open val modelScale: Vec3f get() = NORMAL_SCALE

    protected abstract fun getModel(): ResourceLocation?

    /** Textures that are drawn on top, in that order. Their parts must be the ones of the model. */
    protected open fun getLayers(): List<MobModelLayer> = emptyList()
    open fun layerTint(layer: MobModelLayer, light: RGBColor): RGBColor = light

    protected abstract fun createFeature(model: BakedSkeletalModel, layers: List<MobModelFeature.Layer>): MobModelFeature<*>

    /** Called once per tick, the state of a mob does not change in between */
    protected open fun updateState() = Unit

    private fun tickState() {
        if (entity.age == stateAge) return
        stateAge = entity.age
        updateState()

        val model = getModel()
        val layers = getLayers()
        if (model == currentModel && layers == currentLayers) return
        currentModel = model
        currentLayers = layers
        if (this.model != null) unloadModel = true
    }

    override fun enqueueUnload() {
        super.enqueueUnload()
        if (!unloadModel) return
        val model = this.model ?: return
        this.model = null
        features -= model
        renderer.retirementQueue += { model.unload() }
        unloadModel = false
    }

    override fun reloadContentModel() {
        pendingAnimation = model?.instance?.contentAnimation?.snapshot()
        unloadModel = true
    }

    override fun updateRenderInfo(time: ValueTimeMark) {
        super.updateRenderInfo(time)
        limb = limbs.sample(entity.age, entity.physics.position, info.partialTick, entity.attachment.vehicle == null, isBaby)
    }

    override fun update(time: ValueTimeMark, delta: Duration, auxiliaryVisible: Boolean) {
        tickState()
        if (model == null) {
            // before the features update: a replaced model must not miss a frame
            unloadModel = false // the new model already has the latest state
            model = createModel()
            model?.register()?.updateVisibility(visibility)
        }
        super.update(time, delta, auxiliaryVisible)
    }

    private fun createModel(): MobModelFeature<*>? {
        val skeletal = renderer.context.models.skeletal
        val baked = skeletal[skeletal.contentModel(entity.type.identifier) ?: currentModel ?: return null] ?: return null
        val feature = if (baked.contentIdentity != null) {
            MobModelFeature(this, baked) // brings its own animations
        } else {
            createFeature(baked, currentLayers.mapNotNull { layer -> skeletal[layer.model]?.let { MobModelFeature.Layer(layer, it.createInstance(renderer.context)) } })
        }
        pendingAnimation?.let(feature.instance.contentAnimation::restore)
        pendingAnimation = null
        return feature
    }

    override fun unload() {
        super.unload()
        model = null
        pendingAnimation = null
    }

    companion object {
        val NORMAL_SCALE = Vec3f(1.0f)
    }
}
