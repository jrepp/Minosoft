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
package de.bixilon.minosoft.assets.model.skeletal.runtime

import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.time.Duration

/** Immutable host values supplied to any skeletal animation format. */
data class SkeletalAnimationState(
    val ageSeconds: Float,
    val moving: Boolean = false,
    val data: Map<String, Double> = emptyMap(),
    val animationClockTicks: Double? = null,
) {
    init {
        require(ageSeconds.isFinite() && ageSeconds >= 0f)
        require(data.size <= MAX_STATE_VALUES && data.values.all(Double::isFinite))
        require(animationClockTicks == null || animationClockTicks.isFinite() && animationClockTicks >= 0.0)
    }


    companion object {
        private const val MAX_STATE_VALUES = 4_096

        fun entityAnimationClockTicks(ageTicks: Int, partialTick: Float): Double {
            require(partialTick.isFinite())
            return ageTicks.coerceAtLeast(0).toDouble() + partialTick.coerceIn(0f, 1f).toDouble()
        }

        fun entityLifetimeSeconds(ageTicks: Int, partialTick: Float): Float =
            (entityAnimationClockTicks(ageTicks, partialTick) / 20.0).toFloat()
    }
}

data class SkeletalTrackedDataInput(val name: String, val index: Int, val defaultValue: Double = 0.0) {
    init {
        require(name.isNotBlank() && name.length <= 256)
        require(index in 0..254)
        require(defaultValue.isFinite())
    }
}

data class SkeletalHostStateInput(val name: String, val query: SkeletalHostStateQuery, val defaultValue: Double = 0.0) {
    init { require(name.isNotBlank() && name.length <= 256 && defaultValue.isFinite()) }
}

sealed interface SkeletalHostStateQuery {
    data class RandomInteger(val bound: Int) : SkeletalHostStateQuery { init { require(bound in 1..1_000_000) } }
    data class EntityType(val identifier: ResourceLocation) : SkeletalHostStateQuery
    data class NearbyPlayer(val range: Double, val horizontalExpansion: Double = range, val verticalExpansion: Double = range) : SkeletalHostStateQuery {
        init { require(listOf(range, horizontalExpansion, verticalExpansion).all { it.isFinite() && it in 0.0..1_024.0 }) }
    }
}

enum class SkeletalRenderLayerBlend { OPAQUE, TRANSLUCENT, ADDITIVE, CUTOUT_NO_CULL, EYES }

data class SkeletalRenderLayer(
    val name: String,
    val texture: ResourceLocation,
    val blend: SkeletalRenderLayerBlend,
    val fullBright: Boolean,
    val alphaCutoff: Float,
    val autoGlowMask: Boolean,
    val registrationId: Long,
)

data class SkeletalControllerInspection(
    val name: String,
    val currentClip: String?,
    val elapsedSeconds: Float,
    val remainingSeconds: Float?,
    val transitionElapsedSeconds: Float,
    val transitionDurationSeconds: Float,
    val triggered: Boolean,
    val queued: Boolean,
    val queueStageIndex: Int?,
    val queueStageCount: Int?,
    val queueCurrentAnimation: String?,
    val queueWaitRemainingSeconds: Float?,
    val completedCycles: Int?,
    val held: Boolean,
    val rawFinished: Boolean,
)

data class SkeletalAnimationInspection(val controllerCount: Int, val controllers: List<SkeletalControllerInspection>) {
    val truncated get() = controllers.size < controllerCount
    companion object { val EMPTY = SkeletalAnimationInspection(0, emptyList()) }
}

/** Opaque adapter-owned immutable payload retained across model reloads. */
interface SkeletalAnimationRuntimeSnapshot

data class SkeletalAnimationSnapshot(val identity: SkeletalContentIdentity, val state: SkeletalAnimationRuntimeSnapshot)

/** GUI independent state machine contract implemented by content adapters. */
interface SkeletalAnimationBackend {
    val active: Boolean
    val inspection: SkeletalAnimationInspection
    val trackedDataInputs: List<SkeletalTrackedDataInput>
    val hostStateInputs: List<SkeletalHostStateInput>
    var eventConsumer: ((String, SkeletalAnimationEvent) -> Unit)?
    fun resolveTrackedData(reader: (Int) -> Any?): Map<String, Double>
    fun resolveHostState(reader: (SkeletalHostStateInput) -> Double?): Map<String, Double>
    fun updateState(state: SkeletalAnimationState)
    fun update(delta: Duration, state: SkeletalAnimationState): SkeletalPose?
    fun snapshot(): SkeletalAnimationSnapshot?
    fun restore(snapshot: SkeletalAnimationSnapshot): Boolean
    fun renderLayer(name: String, registrationId: Long? = null): SkeletalRenderLayer?
    fun triggerEvent(event: ResourceLocation): Int
    fun dispatchEvents()
    fun clearEvents()
    fun close() = clearEvents()
}

/**
 * Provider owned by one parser registration. Retirement closes the provider
 * after in-flight creation calls finish; returned backends own their separate
 * lifecycle and are closed by their skeletal instances.
 */
fun interface SkeletalAnimationRuntimeFactory : AutoCloseable {
    fun create(identity: SkeletalContentIdentity, animations: Map<String, SkeletalAnimationClip>): SkeletalAnimationBackend

    override fun close() = Unit
}
