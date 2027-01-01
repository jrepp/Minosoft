/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import org.testng.Assert.assertTrue
import org.testng.Assert.assertEquals
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/** Actual GUI presence and a rejected RGB-decoder control for the separate native hand shader. */
class MekanismGlassGearCaptureIntegrationTest {
    @Test
    fun `glass gear survives rejoin and held material retains RGBA color`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set saved native capture root")
        for (name in listOf("menu","rejoined-menu")) {
            val image = read(root.resolve("neoforge-glass-$name.png"))
            try {
                for (slot in 0..6) assertTrue(count(image,644+72*slot,803,708+72*slot,867) { it!=0x12161e }>120,"$name item slot $slot is empty")
                assertEquals(count(image,1148,803,1212,867) { it!=0x12161e },0,"Empty slot control")
            } finally { image.flush() }
        }
        val rejected = read(root.resolve("neoforge-glass-hand-mask.png"))
        val accepted = read(root.resolve("neoforge-glass-rgba-hand-mask.png"))
        try {
            fun green(rgb: Int): Boolean { val r=rgb ushr 16; val g=rgb ushr 8 and 255; val b=rgb and 255; return g>r+30 && g>b+30 }
            fun cyan(rgb: Int): Boolean { val r=rgb ushr 16; val g=rgb ushr 8 and 255; val b=rgb and 255; return g>r+30 && b>r+30 && g>100 && b>100 }
            val badGreen = count(rejected,1300,900,1928,1118,::green)
            val goodGreen = count(accepted,1300,900,1928,1118,::green)
            val badCyan = count(rejected,1300,900,1928,1118,::cyan)
            val goodCyan = count(accepted,1300,900,1928,1118,::cyan)
            println("GLASS_HAND_PIXELS rejectedGreen=$badGreen acceptedGreen=$goodGreen rejectedCyan=$badCyan acceptedCyan=$goodCyan")
            assertTrue(badGreen>30000,"Rejected RGB decoding must remain a meaningful negative control")
            assertTrue(goodGreen<badGreen/4,"Native hand shader must decode RGBA instead of shifting alpha into blue")
            assertTrue(goodCyan>badCyan+15000,"Source cyan glass and visible background must replace the incorrect green")
        } finally { rejected.flush(); accepted.flush() }
    }

    private fun count(image: BufferedImage, left: Int, top: Int, right: Int, bottom: Int, matches: (Int) -> Boolean): Int {
        var count=0
        for (y in top until bottom) for (x in left until right) if (matches(image.getRGB(x,y) and 0xffffff)) count++
        return count
    }

    private fun read(path: Path): BufferedImage {
        require(Files.size(path)<=16_777_216L)
        return requireNotNull(ImageIO.createImageInputStream(path.toFile())).use { input ->
            val reader=ImageIO.getImageReaders(input).next()
            try { reader.input=input; require(reader.getWidth(0)==1928 && reader.getHeight(0)==1118); reader.read(0) }
            finally { reader.dispose() }
        }
    }
}
