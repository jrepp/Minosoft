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

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import org.testng.Assert.assertEquals
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

class GeckoCandidateAuthoredKeysTest {
    @Test
    fun `authored time union preserves precision and includes each endpoint`() {
        val times = GeckoCandidateAuthoredKeys.times(
            """{"animations":[{"name":"walk","length":2.5,"animators":{
                "a":{"keyframes":[{"time":0.6},{"time":-0.0},{"time":0.3123456789}]},
                "b":{"keyframes":[{"time":0.6},{"time":2.5}]}
            } }]}""".toByteArray(),
            setOf("walk"),
        )
        assertEquals(times.getValue("walk"), listOf(0.0, 0.3123456789, 0.6, 2.5))
    }

    @Test
    fun `distinct authored time limit includes endpoints`() {
        fun times(interiorCount: Int): List<Double> {
            val keyframes = (1..interiorCount).joinToString { """{"time":$it}""" }
            val source = """{"animations":[{"name":"walk","length":32,"animators":{
                "a":{"keyframes":[$keyframes]}
            }}]}"""
            return GeckoCandidateAuthoredKeys.times(source.toByteArray(), setOf("walk")).getValue("walk")
        }
        assertEquals(times(30).size, 32)
        expectThrows(IllegalArgumentException::class.java) { times(31) }
    }
}
