/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.shader.pipeline

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.registries.blocks.state.BlockState

data class IrisPlayerFrameState(
    val eyeMedium: Int,
    val sneaking: Boolean,
    val sprinting: Boolean,
    val hurt: Boolean,
    val invisible: Boolean,
    val burning: Boolean,
    val onGround: Boolean,
    val rightHanded: Boolean,
    val currentHealth: Float,
    val maxHealth: Float,
    val currentHunger: Float,
    val currentArmor: Float,
    val currentAir: Float,
    val maxAir: Float,
    val firstPersonCamera: Boolean,
    val spectator: Boolean,
) {
    init {
        require(eyeMedium in AIR_EYE_MEDIUM..POWDER_SNOW_EYE_MEDIUM) {
            "Iris eye medium must use the pinned 0..3 ABI"
        }
    }

    companion object {
        const val AIR_EYE_MEDIUM = 0
        const val WATER_EYE_MEDIUM = 1
        const val LAVA_EYE_MEDIUM = 2
        const val POWDER_SNOW_EYE_MEDIUM = 3
        val EMPTY = IrisPlayerFrameState(
            eyeMedium = AIR_EYE_MEDIUM,
            sneaking = false,
            sprinting = false,
            hurt = false,
            invisible = false,
            burning = false,
            onGround = false,
            rightHanded = true,
            currentHealth = -1.0f,
            maxHealth = -1.0f,
            currentHunger = -1.0f,
            currentArmor = -1.0f,
            currentAir = -1.0f,
            maxAir = -1.0f,
            firstPersonCamera = true,
            spectator = false,
        )
    }
}

data class IrisWorldInfoFrameState(
    val bedrockLevel: Int,
    val cloudHeight: Float,
    val heightLimit: Int,
    val logicalHeightLimit: Int,
    val hasCeiling: Boolean,
    val hasSkylight: Boolean,
    val ambientLight: Float,
) {
    init {
        require(heightLimit > 0)
        require(logicalHeightLimit in 1..heightLimit)
        require(ambientLight in 0.0f..1.0f)
    }

    companion object {
        val EMPTY = IrisWorldInfoFrameState(
            bedrockLevel = 0,
            cloudHeight = 192.0f,
            heightLimit = 256,
            logicalHeightLimit = 256,
            hasCeiling = false,
            hasSkylight = true,
            ambientLight = 0.0f,
        )
    }
}

data class IrisSelectedBlockFrameState(
    val state: BlockState?,
    val id: Int,
    val position: Vec3f,
) {
    companion object {
        val EMPTY = IrisSelectedBlockFrameState(
            state = null,
            id = 0,
            position = Vec3f(-256.0f),
        )
    }
}

data class IrisVisionFrameState(
    val blindness: Float,
    val darknessFactor: Float,
    val darknessLightFactor: Float,
    val nightVision: Float,
) {
    init {
        require(blindness in 0.0f..1.0f)
        require(darknessFactor in 0.0f..1.0f)
        require(darknessLightFactor in 0.0f..1.0f)
        require(nightVision in 0.0f..1.0f)
    }

    companion object {
        val EMPTY = IrisVisionFrameState(
            blindness = 0.0f,
            darknessFactor = 0.0f,
            darknessLightFactor = 0.0f,
            nightVision = 0.0f,
        )
    }
}
