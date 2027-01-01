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

/** Exact-pose native screen acceptance; captures containing a slot-covering tooltip are excluded. */
class MekanismMachineCaptureIntegrationTest {
    @Test
    fun `cube captures retain five tiers and saved side variants after rejoin`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set MINOSOFT_MACHINE_CAPTURE_ROOT to saved native captures")
        val absent = readCapture(root.resolve("neoforge-tank-contents-rejoined-screen.png"))
        try {
            for (name in listOf("screen", "rejoined-restored-screen")) {
                val image = readCapture(root.resolve("neoforge-energy-cube-$name.png"))
                try {
                    for (column in 0..6) {
                        var different = 0
                        var green = 0
                        for (y in 571 until 635) for (x in 644 + column * 72 until 708 + column * 72) {
                            val pixel = image.getRGB(x, y)
                            if (pixel != absent.getRGB(x, y)) different++
                            val r = pixel shr 16 and 255
                            val g = pixel shr 8 and 255
                            val b = pixel and 255
                            if (g > r + 15 && g > b + 10) green++
                        }
                        assertTrue(green > 5, "$name cube LEDs $column")
                        assertTrue(different > 500, "$name cube icon $column must differ from the empty-slot negative control")
                    }
                    fun difference(left: Int, right: Int): Int {
                        var count = 0
                        for (y in 571 until 635) for (x in 0 until 64) {
                            if (image.getRGB(644 + left * 72 + x, y) != image.getRGB(644 + right * 72 + x, y)) count++
                        }
                        return count
                    }
                    assertTrue(difference(0, 5) > 100, "$name inactive ports differ from default")
                    assertTrue(difference(0, 6) > 5, "$name all-output LEDs differ from default")
                } finally { image.flush() }
            }
        } finally { absent.flush() }
    }

    @Test
    fun `filled tank captures contain distinct water and lava after rejoin`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set MINOSOFT_MACHINE_CAPTURE_ROOT to the saved normal-rendering fixture captures")
        for (name in listOf("screen", "rejoined-screen")) {
            val file = root.resolve("neoforge-tank-contents-$name.png")
            require(Files.size(file) <= 16_777_216L)
            val image = readCapture(file)
            try { assertTrue(liquidIconsVisible(image), "$name filled liquid pixels compared with matching empty tier") }
            finally { image.flush() }
        }
        val empty = readCapture(root.resolve("neoforge-solar-native-initial.png"))
        try { assertTrue(!liquidIconsVisible(empty), "Empty inventory must not pass the contents oracle") }
        finally { empty.flush() }
    }

    private fun liquidIconsVisible(image: BufferedImage): Boolean {
        fun ink(column: Int, lava: Boolean): Int {
            var count = 0
            for (y in 803 until 867) for (x in 644 + column * 72 until 708 + column * 72) {
                val pixel = image.getRGB(x, y)
                val red = pixel shr 16 and 255
                val green = pixel shr 8 and 255
                val blue = pixel and 255
                if (if (lava) red > 150 && green in 50..175 && blue < 80 else blue > red + 40 && blue > green + 20 && blue > 90) count++
            }
            return count
        }
        return ink(7, false) > ink(2, false) + 20 && ink(8, true) > ink(3, true) + 20
    }

    @Test
    fun `stationary terrain captures retain both machine columns after cache reload`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set MINOSOFT_MACHINE_CAPTURE_ROOT to the saved normal-rendering fixture captures")
        for (name in listOf("cold", "before-reload", "after-reload", "final")) {
            val file = root.resolve("neoforge-terrain-wakeup-$name.png")
            require(Files.size(file) <= 16_777_216L)
            val image = readCapture(file)
            try {
                assertTrue(machineFacesVisible(image), "$name both machine columns")
            } finally { image.flush() }
        }
        // Same-pose prior failure must fail this oracle even though the HUD and
        // foreground platform still render and the machines remain packet-loaded.
        val absent = readCapture(root.resolve("neoforge-tank-model-control.png"))
        try { assertTrue(!machineFacesVisible(absent), "Missing-column negative control") }
        finally { absent.flush() }
    }

    private fun machineFacesVisible(image: BufferedImage): Boolean = listOf(440 to 640, 880 to 1030).all { (left, right) ->
        var gray = 0
        for (y in 670 until 810) for (x in left until right) {
            val pixel = image.getRGB(x, y)
            val red = pixel shr 16 and 255
            val green = pixel shr 8 and 255
            val blue = pixel and 255
            if (maxOf(red, green, blue) - minOf(red, green, blue) <= 20 && maxOf(red, green, blue) < 160) gray++
        }
        gray >= (right - left) * 140 * 9 / 10
    }

    @Test
    fun `saved solar captures retain the energy slot inventory and rate labels`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set MINOSOFT_MACHINE_CAPTURE_ROOT to the saved normal-rendering fixture captures")
        val names = listOf("initial", "charging", "covered", "uncovered", "returned").map { "neoforge-solar-native-$it" }
        val slots = listOf(10 to 51) + List(36) { index ->
            (8 + index % 9 * 18) to (if (index < 27) 90 + index / 9 * 18 else 148)
        }
        for (name in names) {
            val file = root.resolve("$name.png")
            require(Files.size(file) <= 16_777_216L)
            val image = readCapture(file)
            try {
                for ((index, slot) in slots.withIndex()) {
                    assertEquals(image.getRGB(612 + slot.first * 4 - 3, 211 + slot.second * 4 - 3) and 0xffffff,
                        0x3a404d, "$name slot $index")
                }
                assertTrue(whitePixels(image, 640, 232, 1275, 276) >= 200, "$name title")
                assertTrue(whitePixels(image, 640, 520, 880, 562) >= 200, "$name inventory label")
                assertTrue(whitePixels(image, 672, 326, 1230, 366) >= 200, "$name production label")
                assertTrue(whitePixels(image, 736, 378, 1260, 418) >= 200, "$name output label")
            } finally { image.flush() }
        }
        println("SOLAR_CAPTURE_PIXELS_VERIFIED captures=${names.size} slots=${names.size * slots.size}")
    }

    @Test
    fun `saved processing captures retain every slot and both labels`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set MINOSOFT_MACHINE_CAPTURE_ROOT to the saved normal-rendering fixture captures")
        val names = listOf("neoforge-machine-restart", "neoforge-managed-machine-ready",
            "neoforge-managed-machine-processing", "neoforge-managed-machine-completed",
            "neoforge-crusher-ready", "neoforge-crusher-processing", "neoforge-crusher-completed",
            "neoforge-enrichment-processing", "neoforge-enrichment-completed",
            "neoforge-solar-processing", "neoforge-solar-completed") + mapOf(
            "neoforge-screen-cycle3-" to 3, "neoforge-screen-diag-" to 5,
            "neoforge-screen-fixed-" to 6, "neoforge-gpu-process-" to 4,
            "neoforge-gpu-quads-" to 4, "neoforge-gpu-bindings-" to 4,
        ).flatMap { (prefix, count) -> List(count) { "$prefix$it" } }
        val slots = listOf(50 to 31, 116 to 31, 10 to 51) + List(36) { index ->
            (8 + index % 9 * 18) to (if (index < 27) 90 + index / 9 * 18 else 148)
        }
        for (name in names) {
            val file = root.resolve("$name.png")
            require(Files.size(file) <= 16_777_216L)
            val image = readCapture(file)
            try {
                for ((index, slot) in slots.withIndex()) {
                    val x = 612 + slot.first * 4 - 4
                    val y = 211 + slot.second * 4 - 4
                    assertEquals(image.getRGB(x + 1, y + 1) and 0xffffff, 0x3a404d, "$name slot $index")
                }
                assertTrue(whitePixels(image, 640, 232, 1275, 276) >= 200, "$name machine title")
                assertTrue(whitePixels(image, 640, 520, 880, 562) >= 200, "$name inventory label")
            } finally { image.flush() }
        }
        println("MACHINE_CAPTURE_PIXELS_VERIFIED captures=${names.size} slots=${names.size * slots.size}")
    }

    private fun readCapture(file: Path): BufferedImage = requireNotNull(ImageIO.createImageInputStream(file.toFile())).use { input ->
        val readers = ImageIO.getImageReaders(input)
        require(readers.hasNext())
        val reader = readers.next()
        try {
            reader.input = input
            require(reader.getWidth(0) == 1928 && reader.getHeight(0) == 1118) { "Unexpected fixture extent" }
            reader.read(0)
        } finally { reader.dispose() }
    }

    private fun whitePixels(image: BufferedImage, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var count = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            if (image.getRGB(x, y) and 0xffffff == 0xffffff) count++
        }
        return count
    }
}
