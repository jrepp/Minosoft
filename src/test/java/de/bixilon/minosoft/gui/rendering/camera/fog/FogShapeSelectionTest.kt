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

package de.bixilon.minosoft.gui.rendering.camera.fog

import de.bixilon.minosoft.protocol.protocol.ProtocolVersions
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.weather.WorldWeather
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class FogShapeSelectionTest {
    @Test
    fun `ordinary reference conditions select cylinder and other conditions retain sphere`() {
        val version = ProtocolVersions.V_1_20_4
        assertEquals(FogShape.CYLINDRICAL, FogManager.ordinaryFogShape(version, true, true, false))
        assertEquals(FogShape.SPHERICAL, FogManager.ordinaryFogShape(version - 1, true, true, false))
        assertEquals(FogShape.SPHERICAL, FogManager.ordinaryFogShape(version + 1, true, true, false))
        assertEquals(FogShape.SPHERICAL, FogManager.ordinaryFogShape(version, false, true, false))
        assertEquals(FogShape.SPHERICAL, FogManager.ordinaryFogShape(version, true, false, false))
        assertEquals(FogShape.SPHERICAL, FogManager.ordinaryFogShape(version, true, true, true))
        assertNotEquals(FogOptions(shape = FogShape.CYLINDRICAL), FogOptions(shape = FogShape.SPHERICAL))
    }

    @Test
    fun `shape transitions invalidate retained uniforms only on change`() {
        val state = FogState()
        val initial = state.revision
        state.shape = FogShape.CYLINDRICAL
        assertEquals(initial + 1, state.revision)
        state.shape = FogShape.CYLINDRICAL
        assertEquals(initial + 1, state.revision)
        state.shape = FogShape.SPHERICAL
        assertEquals(initial + 2, state.revision)
    }

    @Test
    fun `ordinary fog distance matches pinned terrain fog samples`() {
        for ((end, expected) in listOf(32f to 28f, 64f to 57.6f, 192f to 172.8f, 1024f to 960f)) {
            assertEquals(expected, FogManager.ordinaryFogStart(end, 1f, FogShape.CYLINDRICAL), 0.0001f)
        }
        assertEquals(168f, FogManager.ordinaryFogStart(192f, 1f, FogShape.SPHERICAL), 0.0001f)
    }

    @Test
    fun `clear noon fog blends observed plains biome and sky`() {
        val color = FogManager.overworldFogColor(RGBColor(0xc0d8ff), RGBColor(0x78a7ff), 10, 6000, 0f, 0f)
        assertEquals(180, color.red)
        assertEquals(207, color.green)
        assertEquals(255, color.blue)
        val farther = FogManager.overworldFogColor(RGBColor(0xc0d8ff), RGBColor(0x78a7ff), 32, 6000, 0f, 0f)
        assertEquals(RGBColor(0xc0d8ff), farther)
        val rainy = FogManager.overworldFogColor(RGBColor(0xc0d8ff), RGBColor(0x78a7ff), 10, 6000, 1f, 0f)
        assertEquals(90, rainy.red)
        assertEquals(103, rainy.green)
        assertEquals(153, rainy.blue)
    }

    @Test
    fun `clear midnight fog matches pinned reference when given its sampled sky`() {
        val color = FogManager.overworldFogColor(RGBColor(0xc0d8ff), RGBColor(0x000000), 10, 18000, 0f, 0f)
        val expected = listOf(0.0376884, 0.04239945, 0.07508237)
        for ((actual, reference) in listOf(color.red, color.green, color.blue).zip(expected)) {
            assertEquals(reference, actual / 255.0, 2.0 / 255.0)
        }
    }

    @Test
    fun `rainy noon fog matches pinned reference when given its sampled sky`() {
        // The reference records a 0.21 rain gradient and floating-point sky;
        // the host represents sky colors with eight-bit channels.
        val color = FogManager.overworldFogColor(RGBColor(0xc0d8ff), RGBColor(116, 156, 230), 10, 6000, 0.21000002f, 0f)
        val expected = listOf(0.6299388, 0.723248, 0.90123475)
        for ((actual, reference) in listOf(color.red, color.green, color.blue).zip(expected)) {
            assertEquals(reference, actual / 255.0, 2.0 / 255.0)
        }
    }

    @Test
    fun `thunder fog matches pinned reference when given sampled sky and gradients`() {
        val weather = WorldWeather(rain = 0.21000002f, thunder = 0.21000002f)
        assertEquals(0.04410001f, weather.effectiveThunder, 0.000001f)
        assertEquals(0f, WorldWeather(rain = 0f, thunder = 1f).effectiveThunder)
        val color = FogManager.overworldFogColor(RGBColor(0xc0d8ff), RGBColor(113, 151, 223), 10, 6000, weather.rain, weather.effectiveThunder)
        val expected = listOf(0.6144304, 0.704937, 0.87751585)
        for ((actual, reference) in listOf(color.red, color.green, color.blue).zip(expected)) {
            assertEquals(reference, actual / 255.0, 2.0 / 255.0)
        }
    }
}
