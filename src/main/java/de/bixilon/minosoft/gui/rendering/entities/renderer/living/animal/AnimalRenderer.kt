/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.minosoft.data.entities.entities.AgeableMob
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.model.animal.AnimalModelFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.LivingEntityRenderer
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.ContentModelReloadable
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.ContentModelInspectable
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationSnapshot
import de.bixilon.minosoft.util.Backports.nextFloatPort
import kotlin.random.Random
import kotlin.random.asJavaRandom
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

abstract class AnimalRenderer<E : AgeableMob>(renderer: EntitiesRenderer, entity: E) : LivingEntityRenderer<E>(renderer, entity), ContentModelReloadable, ContentModelInspectable {
    protected open var model: AnimalModelFeature<*>? = null
    private var pendingAnimation: SkeletalAnimationSnapshot? = null
    override val retainedContentModel get() = model?.instance?.model
    override val retainedContentControllers get() = model?.instance?.contentAnimation?.inspection
    val scale = if (renderer.profile.animal.randomScale) Random.asJavaRandom().nextFloatPort(0.9f, 1.1f) else 1.0f
    protected var unloadModel = false

    init {
        entity.data.observe<Boolean>(AgeableMob.BABY) { unloadModel = true }
    }

    override fun enqueueUnload() {
        super.enqueueUnload()
        if (unloadModel) {
            val model = this.model ?: return
            this.model = null
            features -= model
            renderer.retirementQueue += { model.unload() }
            this.unloadModel = false
        }
    }

    override fun update(time: ValueTimeMark, delta: Duration, auxiliaryVisible: Boolean) {
        if (model == null) {
            // before the features update: a replaced model must not miss a frame
            unloadModel = false // the new model already has the latest state
            this.model = createModel()
            model?.register()?.updateVisibility(visibility)
        }
        super.update(time, delta, auxiliaryVisible)
    }

    protected abstract fun getModel(): ResourceLocation?

    override fun reloadContentModel() {
        pendingAnimation = model?.instance?.contentAnimation?.snapshot()
        unloadModel = true
    }

    protected open fun createModel(): AnimalModelFeature<AnimalRenderer<E>>? {
        val type = renderer.context.models.skeletal.contentModel(entity.type.identifier) ?: getModel() ?: return null
        val skeletal = renderer.context.models.skeletal[type] ?: return null
        return createFeature(skeletal).also { feature ->
            pendingAnimation?.let(feature.instance.contentAnimation::restore)
            pendingAnimation = null
        }
    }

    protected open fun createFeature(model: BakedSkeletalModel): AnimalModelFeature<AnimalRenderer<E>> = AnimalModelFeature(this, model)

    override fun unload() {
        super.unload()
        this.model = null
        pendingAnimation = null
    }
}
