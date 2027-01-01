/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/** Frozen pose/time, source-side energy updates, open ports and a normal retained renderer. */
class MekanismEnergyCoreCaptureIntegrationTest {
    @Test
    fun `world core animates changes opacity disappears when empty and survives rejoin`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set saved native core capture root")
        val names = listOf("initial-empty", "open-full-a", "open-full-b", "open-half", "open-empty", "open-restored-full", "open-rejoined-full")
        val images = names.associateWith { read(root.resolve("neoforge-energy-core-rgba-$it.png")) }
        try {
            val empty = images.getValue("open-empty")
            // The original opaque texture texel is RGB 164,163,163. Multiplying
            // by source Basic tint 95,255,184 gives this framebuffer color.
            val opaque = intArrayOf(61,163,118)
            fun pattern(image: BufferedImage, alpha: Double): Int {
                var matches = 0
                for (y in 690 until 810) for (x in 1120 until 1240) {
                    val pixel = image.getRGB(x,y); val background = empty.getRGB(x,y)
                    if (pixel == background) continue
                    if ((0..2).all { component ->
                        val shift = 16-component*8
                        val actual = pixel shr shift and 255
                        val base = background shr shift and 255
                        kotlin.math.abs(actual-(opaque[component]*alpha+base*(1-alpha))) <= 3
                    }) matches++
                }
                return matches
            }
            for (name in listOf("open-full-a","open-full-b","open-restored-full","open-rejoined-full")) {
                val count = pattern(images.getValue(name),1.0)
                println("ENERGY_CORE_OPAQUE name=$name pixels=$count")
                assertTrue(count>100,"Full core must retain the original opaque pattern texels")
            }
            val half = images.getValue("open-half")
            // Upstream scale eases to within .01 of the target rather than snapping at half.
            val blended = pattern(half,.509)
            println("ENERGY_CORE_HALF blended=$blended opaque=${pattern(half,1.0)}")
            assertTrue(blended>100,"Half core must blend original pattern texels with the actual background")
            assertEquals(pattern(half,1.0),0,"Half-energy pattern must not remain opaque")
            val first = images.getValue("open-full-a"); val second = images.getValue("open-full-b")
            var motion = 0; var outside = 0; var emptyDifferences = 0
            val initial = images.getValue("initial-empty")
            for (y in 0 until 1118) for (x in 0 until 1928) {
                if (initial.getRGB(x,y) != empty.getRGB(x,y)) emptyDifferences++
                if (first.getRGB(x,y) != second.getRGB(x,y)) {
                    if (x in 1080 until 1305 && y in 615 until 865) motion++ else outside++
                }
            }
            println("ENERGY_CORE_MOTION changed=$motion outside=$outside emptyDifferences=$emptyDifferences")
            assertTrue(motion>500,"Separated real frames must show core motion")
            assertEquals(outside,0,"Animation must stay inside the fixed cube")
            assertEquals(emptyDifferences,0,"Draining must restore the entire original empty framebuffer")
            val wrongFog = root.resolve("neoforge-energy-core-alpha-open-half.png")
            if (Files.exists(wrongFog)) {
                val image = read(wrongFog)
                try { assertEquals(pattern(image,.509),0,"Rejected opaque-fog capture cannot pass the blend oracle") }
                finally { image.flush() }
            }
        } finally { images.values.forEach(BufferedImage::flush) }
    }

    private fun read(path: Path): BufferedImage {
        require(Files.size(path) <= 16_777_216L)
        return requireNotNull(ImageIO.createImageInputStream(path.toFile())).use { input ->
            val reader = ImageIO.getImageReaders(input).next()
            try {
                reader.input = input
                require(reader.getWidth(0)==1928 && reader.getHeight(0)==1118)
                reader.read(0)
            } finally { reader.dispose() }
        }
    }
}
