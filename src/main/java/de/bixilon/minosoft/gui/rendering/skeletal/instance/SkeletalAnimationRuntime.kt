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
package de.bixilon.minosoft.gui.rendering.skeletal.instance

import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationInspection
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationSnapshot
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationState
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalHostStateInput
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalRenderLayer
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalTrackedDataInput
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationBackend
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalPose
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.time.Duration

/** Format-neutral animation controls consumed by skeletal render features. */
interface SkeletalAnimationRuntime : AutoCloseable {
    val active: Boolean
    val inspection: SkeletalAnimationInspection
    val trackedDataInputs: List<SkeletalTrackedDataInput>
    val hostStateInputs: List<SkeletalHostStateInput>
    var eventConsumer: ((String, SkeletalAnimationEvent) -> Unit)?

    fun resolveTrackedData(reader: (Int) -> Any?): Map<String, Double>
    fun resolveHostState(reader: (SkeletalHostStateInput) -> Double?): Map<String, Double>
    fun updateState(state: SkeletalAnimationState)
    fun draw(delta: Duration, state: SkeletalAnimationState)
    fun snapshot(): SkeletalAnimationSnapshot?
    fun restore(snapshot: SkeletalAnimationSnapshot): Boolean
    fun renderLayer(name: String, registrationId: Long? = null): SkeletalRenderLayer?
    fun triggerEvent(event: ResourceLocation): Int
    fun dispatchEvents()
    fun clearEvents()
    override fun close()
}

/** Applies backend poses to one instance while keeping the backend headless. */
class SkeletalAnimationRuntimeAdapter(
    private val backend: SkeletalAnimationBackend?,
    private val transforms: Map<String, TransformInstance>,
    private val format: SkeletalContentFormat?,
) : SkeletalAnimationRuntime {
    override val active get() = backend?.active == true
    override val inspection get() = backend?.inspection ?: SkeletalAnimationInspection.EMPTY
    override val trackedDataInputs get() = backend?.trackedDataInputs.orEmpty()
    override val hostStateInputs get() = backend?.hostStateInputs.orEmpty()
    override var eventConsumer
        get() = backend?.eventConsumer
        set(value) { backend?.eventConsumer = value }

    override fun resolveTrackedData(reader: (Int) -> Any?) = backend?.resolveTrackedData(reader).orEmpty()
    override fun resolveHostState(reader: (SkeletalHostStateInput) -> Double?) = backend?.resolveHostState(reader).orEmpty()
    override fun updateState(state: SkeletalAnimationState) = backend?.updateState(state) ?: Unit
    override fun draw(delta: Duration, state: SkeletalAnimationState) {
        backend?.update(delta, state)?.apply(transforms, format)
    }
    override fun snapshot() = backend?.snapshot()
    override fun restore(snapshot: SkeletalAnimationSnapshot) = backend?.restore(snapshot) ?: false
    override fun renderLayer(name: String, registrationId: Long?) = backend?.renderLayer(name, registrationId)
    override fun triggerEvent(event: ResourceLocation) = backend?.triggerEvent(event) ?: 0
    override fun dispatchEvents() = backend?.dispatchEvents() ?: Unit
    override fun clearEvents() = backend?.clearEvents() ?: Unit
    override fun close() = backend?.close() ?: Unit
}
