/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.model.skeletal.gecko.runtime

/**
 * Ordered column-major normal-matrix operations. This low-level accumulator
 * accepts already-derived rotation matrices and per-axis normal scale factors;
 * it does not derive those factors or select renderer behavior.
 */
class GeckoNormalMatrix(initial: FloatArray) {
    private var values = initial.copyOf().also { require(it.size == 9) }

    fun rotate(rotation: FloatArray) {
        require(rotation.size == 9)
        val left = values
        values = FloatArray(9) { index ->
            val column = index / 3
            val row = index % 3
            (left[row] * rotation[column * 3] + left[3 + row] * rotation[column * 3 + 1]) +
                left[6 + row] * rotation[column * 3 + 2]
        }
    }

    fun scale(factors: FloatArray) {
        require(factors.size == 3)
        for (column in 0..2) for (row in 0..2) values[column * 3 + row] *= factors[column]
    }

    fun snapshot(): FloatArray = values.copyOf()
}
