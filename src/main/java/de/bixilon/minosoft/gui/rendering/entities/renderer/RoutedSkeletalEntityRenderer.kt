/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.entities.renderer

import de.bixilon.minosoft.assets.model.skeletal.SkeletalEntityRoutes
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.data.entities.entities.Entity
import de.bixilon.minosoft.gui.rendering.entities.EntitiesRenderer
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.SkeletalFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.ContentModelInspectable
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.ContentModelReloadable
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Retains a routed skeletal model for a non-living entity without a specialized renderer. */
class RoutedSkeletalEntityRenderer(renderer: EntitiesRenderer, entity: Entity, val routeIdentity: SkeletalContentIdentity) : EntityRenderer<Entity>(renderer, entity), ContentModelReloadable, ContentModelInspectable {
    var model: SkeletalFeature? = null
        private set
    private var unloadModel = false
    private var pendingAnimation: ((SkeletalFeature) -> Unit)? = null
    override val retainedContentModel get() = model?.instance?.model
    override val retainedContentControllers get() = model?.instance?.contentAnimation?.inspection

    override fun enqueueUnload() {
        super.enqueueUnload()
        if (!unloadModel) return
        val previous = model
        model = null
        if (previous != null) {
            features -= previous
            renderer.retirementQueue += { previous.unload() }
        }
        unloadModel = false
    }

    override fun reloadContentModel() {
        val snapshot = model?.instance?.contentAnimation?.snapshot()
        pendingAnimation = snapshot?.let { saved -> { feature -> feature.instance.contentAnimation.restore(saved) } }
        unloadModel = true
    }

    override fun update(time: ValueTimeMark, delta: Duration, auxiliaryVisible: Boolean) {
        super.update(time, delta, auxiliaryVisible)
        if (model != null) return
        val identity = SkeletalEntityRoutes.identity(entity.type.identifier) ?: return
        val loader = renderer.context.models.skeletal
        val routed = loader.contentModel(entity.type.identifier)?.let(loader::get) ?: return
        if (identity != routeIdentity || routed.contentIdentity != identity) return
        model = SkeletalFeature(this, routed).also { feature ->
            pendingAnimation?.invoke(feature)
            pendingAnimation = null
            feature.register()
        }
    }

    override fun unload() {
        super.unload()
        model = null
        pendingAnimation = null
    }
}
