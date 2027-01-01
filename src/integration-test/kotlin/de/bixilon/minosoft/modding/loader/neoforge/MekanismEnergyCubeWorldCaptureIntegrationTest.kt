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

/** Exact-pose original-server side updates, without GUI or hand overlays covering the cube. */
class MekanismEnergyCubeWorldCaptureIntegrationTest {
    @Test
    fun `world cube retains frame while server side updates remove and restore its front port`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set saved native cube capture root")
        fun green(name: String, port: Boolean): Int {
            val image = read(root.resolve("neoforge-energy-cube-world-$name.png"))
            try {
                var count = 0
                for (y in if (port) 710 until 800 else 615 until 865) {
                    for (x in if (port) 1140 until 1230 else 1080 until 1305) {
                        val pixel = image.getRGB(x, y)
                        val r = pixel shr 16 and 255
                        val g = pixel shr 8 and 255
                        val b = pixel and 255
                        if (g > r + 10 && g > b + 5 && g > 30) count++
                    }
                }
                println("CUBE_WORLD_PIXELS name=$name port=$port green=$count")
                return count
            } finally { image.flush() }
        }
        for (name in listOf("active", "inactive", "rejoined-inactive", "restored", "latest")) {
            assertTrue(green(name, false) > 150, "$name frame survives")
        }
        assertTrue(green("empty", false) == 0, "Air negative control cannot pass the frame oracle")
        val active = green("active", true)
        assertTrue(active > 500)
        for (name in listOf("inactive", "rejoined-inactive")) {
            assertTrue(green(name, true) < active / 4, "$name persisted NONE sides must remove front port")
        }
        for (name in listOf("restored", "latest")) {
            assertTrue(green(name, true) > active * 9 / 10, "$name default front output must redraw the port")
        }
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
