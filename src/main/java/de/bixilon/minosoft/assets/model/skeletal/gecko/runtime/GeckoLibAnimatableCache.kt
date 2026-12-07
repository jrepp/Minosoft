/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.model.skeletal.gecko.runtime

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEventType
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationTarget
import de.bixilon.minosoft.assets.model.skeletal.expression.SkeletalExpressionContext
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationController
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationControllerSnapshot
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalBonePose
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalPose
import de.bixilon.minosoft.data.entities.EntityAnimations
import de.bixilon.minosoft.data.registries.identified.ResourceLocation


/**
 * Generation-owned instance cache. A content generation closes this cache
 * before releasing controller predicates or animation documents.
 */
class GeckoLibAnimatableCache<K : Any> : AutoCloseable {
    private val entries = linkedMapOf<K, GeckoLibControllerSet>()
    private var closed = false

    @Synchronized
    fun getOrPut(key: K, factory: () -> GeckoLibControllerSet): GeckoLibControllerSet {
        check(!closed) { "GeckoLib animatable cache is closed." }
        return entries.getOrPut(key, factory)
    }

    @Synchronized
    fun remove(key: K): GeckoLibControllerSet? = entries.remove(key)

    @get:Synchronized
    val size get() = entries.size

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        entries.clear()
    }
}
