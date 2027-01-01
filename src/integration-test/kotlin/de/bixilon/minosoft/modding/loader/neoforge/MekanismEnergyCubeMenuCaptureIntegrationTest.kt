/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/** Saved normal-framebuffer evidence; tracker and inventory semantics have separate tests. */
class MekanismEnergyCubeMenuCaptureIntegrationTest {
    @Test
    fun `cube menu retains forty three slots and distinguishes charged empty and full wide energy`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set saved native machine capture root")
        for (name in listOf("charged", "returned", "creative")) {
            val image = read(root.resolve("neoforge-energy-cube-menu-$name.png"))
            try {
                val slots = mutableListOf(10 to 18, 148 to 18)
                repeat(36) { index -> slots += (8 + index % 9 * 18) to (if (index < 27) 90 + index / 9 * 18 else 148) }
                repeat(5) { slots += 180 to (41 + it * 18) }
                assertEquals(slots.size, 43)
                for ((x, y) in slots) {
                    assertEquals(image.getRGB(612 + x * 4 - 3, 211 + y * 4 - 3) and 0xffffff, 0x3a404d, "$name slot $x,$y")
                }
                val blue = pixels(image, 676, 483, 1252, 503) { it == 0x46b4e6 }
                println("CUBE_MENU_PIXELS name=$name slots=${slots.size} energy=$blue")
                when (name) {
                    "charged" -> assertTrue(blue in 200..400, "Saved 107631.49 / 4000000 J must yield a small fill")
                    "returned" -> assertEquals(blue, 0, "Native return charge must leave the cube empty")
                    "creative" -> assertEquals(blue, 576 * 20, "Unsigned-wide creative energy must fill the bar")
                }
                for ((top, bottom) in listOf(239 to 272, 331 to 364, 383 to 416, 435 to 468, 527 to 560)) {
                    assertTrue(pixels(image, 644, top, 1252, bottom) { it == 0xffffff } > 100, "$name title/rate/quantity/inventory row $top")
                }
                // Moving the input label away from the discharge slot must leave its interior clear.
                assertEquals(pixels(image, 652, 331, 716, 347) { it == 0xffffff }, 0, "$name rate label overlaps discharge slot")
            } finally { image.flush() }
        }
    }

    private fun pixels(image: BufferedImage, left: Int, top: Int, right: Int, bottom: Int, matches: (Int) -> Boolean): Int {
        var count = 0
        for (y in top until bottom) for (x in left until right) if (matches(image.getRGB(x, y) and 0xffffff)) count++
        return count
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
