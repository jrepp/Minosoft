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

import de.bixilon.minosoft.util.json.Jackson
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

class FogColorReferenceTest {
    @Test
    fun `rainy fog color matches the retained Minecraft sample`() {
        val path = System.getProperty("gecko.fogReferenceManifest")
        assumeTrue(path != null, "Use :geckoFogColorReferenceTest with a validated reference manifest")
        val root = Jackson.MAPPER.readTree(Files.readAllBytes(Path.of(path!!)))
        val environment = root.path("worldEnvironment")
        val biome = root.path("worldBiome")
        val sky = root.path("fogInputs").path("sky")
        val reference = root.path("fogColor").path("rgba")
        val settings = root.path("loopbackConfiguration")
        require(settings.path("fixedTime").asInt(-1) == 6000 && settings.path("fixedWeather").asText() == "rain")
        require(settings.path("renderDistance").asInt(-1) == 10 && environment.path("timeOfDay").asInt(-1) == 6000)
        require(biome.path("identifier").asText() == "minecraft:plains" && sky.size() == 3 && reference.size() == 4)
        val rain = environment.path("rain").asDouble(Double.NaN)
        val thunder = environment.path("thunder").asDouble(Double.NaN)
        require(rain.isFinite() && rain > 0.0 && rain <= 1.0 && thunder == 0.0)
        val skyValues = (0..2).map { sky[it].asDouble(Double.NaN) }
        val referenceValues = (0..2).map { reference[it].asDouble(Double.NaN) }
        require((skyValues + referenceValues).all { it.isFinite() && it in 0.0..1.0 })
        val result = FogManager.overworldFogColor(RGBColor(biome.path("fogRgb").asInt()),
            RGBColor((skyValues[0] * 255).toInt(), (skyValues[1] * 255).toInt(), (skyValues[2] * 255).toInt()),
            10, 6000, rain.toFloat(), thunder.toFloat())
        for ((actual, expected) in listOf(result.red, result.green, result.blue).zip(referenceValues)) {
            assertEquals(expected, actual / 255.0, 2.0 / 255.0)
        }
    }
}
