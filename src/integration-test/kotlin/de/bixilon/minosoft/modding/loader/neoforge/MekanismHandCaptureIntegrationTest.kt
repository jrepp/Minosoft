/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/** Same-pose framebuffer checks, excluding hotbar pixels and rejecting saved failures. */
class MekanismHandCaptureIntegrationTest {
    @Test
    fun `held liquids are visible in both arms and generated items exclude material planes`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set MINOSOFT_MACHINE_CAPTURE_ROOT to saved native captures")
        fun count(name: String, left: Boolean = false, kind: String): Int {
            val image = read(root.resolve("$name.png"))
            try {
                var result = 0
                for (y in 820 until 1118) for (x in if (left) 20 until 580 else 1348 until 1908) {
                    val pixel = image.getRGB(x, y)
                    val r = pixel shr 16 and 255
                    val g = pixel shr 8 and 255
                    val b = pixel and 255
                    val matches = when (kind) {
                        "water" -> b > r + 40 && b > g + 20 && b in 100..240 && r < 95 && g < 150
                        "lava" -> r > 175 && g in 40..180 && b < 60 && r > g + 50
                        "iron" -> minOf(r, g, b) > 170 && maxOf(r, g, b) - minOf(r, g, b) < 30
                        "normal" -> r in 120..140 && g in 120..140 && b > 240
                        else -> error("Unknown pixel class")
                    }
                    if (matches) result++
                }
                println("HAND_CAPTURE_PIXELS name=$name kind=$kind left=$left pixels=$result")
                return result
            } finally { image.flush() }
        }
        assertTrue(count("neoforge-hand-uv-water", kind = "water") > 1000)
        assertTrue(count("neoforge-hand-uv-offhand-water", left = true, kind = "water") > 1000)
        assertTrue(count("neoforge-hand-uv-lava", kind = "lava") > 1000)
        assertTrue(count("neoforge-hand-transform-before", kind = "water") < 1000, "Cropped prior tank is a negative control")
        assertTrue(count("neoforge-hand-uv-iron", kind = "iron") > 10000)
        assertTrue(count("neoforge-hand-transform-after-iron", kind = "iron") < 1000, "Culled prior ingot is a negative control")
        assertTrue(count("neoforge-hand-uv-iron", kind = "normal") == 0)
        assertTrue(count("neoforge-hand-raster-iron", kind = "normal") > 10000, "Atlas overflow is a negative control")
    }

    private fun read(path: Path): BufferedImage {
        require(Files.size(path) <= 16_777_216L)
        return requireNotNull(ImageIO.createImageInputStream(path.toFile())).use { input ->
            val reader = ImageIO.getImageReaders(input).next()
            try {
                reader.input = input
                require(reader.getWidth(0) == 1928 && reader.getHeight(0) == 1118)
                reader.read(0)
            } finally { reader.dispose() }
        }
    }
}
