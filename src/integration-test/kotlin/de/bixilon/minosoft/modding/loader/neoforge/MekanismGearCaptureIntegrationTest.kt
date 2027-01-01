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

/** Native framebuffer presence and variant checks, not matched upstream visual parity. */
class MekanismGearCaptureIntegrationTest {
    @Test
    fun `opaque gear icons survive rejoin and armored runners retain distinct lights`() {
        val root = System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of)
            ?: throw SkipException("Set saved native machine capture root")
        for (name in listOf("menu","rejoined-menu")) {
            val image = read(root.resolve("neoforge-gear-$name.png"))
            try {
                for (slot in 0..3) {
                    val content = pixels(image,slot) { it != 0x12161e }
                    assertTrue(content>120,"$name slot $slot has no rendered item")
                }
                assertEquals(pixels(image,4) { it!=0x12161e },0,"Empty slot supplies the control")
                val yellow = pixels(image,0) { rgb -> rgb ushr 16>180 && (rgb ushr 8 and 255)>150 && (rgb and 255)<90 }
                val orange = (1..3).map { slot -> pixels(image,slot) { rgb -> rgb ushr 16>150 && (rgb ushr 8 and 255) in 31..169 && (rgb and 255)<75 } }
                val cyan = (1..2).map { slot -> pixels(image,slot) { rgb -> rgb ushr 16<130 && (rgb ushr 8 and 255)>130 && (rgb and 255)>130 } }
                println("GEAR_ICON_PIXELS capture=$name yellow=$yellow orange=$orange cyan=$cyan")
                assertTrue(yellow>100,"Original scuba tank texture must appear")
                assertTrue(orange.all { it>50 },"Both runners and flamethrower retain original orange details")
                assertEquals(cyan[0],0,"Plain runners have no armored battery lights")
                assertTrue(cyan[1]>40,"Armored runners must differ visibly")
            } finally { image.flush() }
        }
    }

    private fun pixels(image: BufferedImage, slot: Int, matches: (Int) -> Boolean): Int {
        var count = 0
        for (y in 803 until 867) for (x in 644+72*slot until 708+72*slot) {
            if (matches(image.getRGB(x,y) and 0xffffff)) count++
        }
        return count
    }

    private fun read(path: Path): BufferedImage {
        require(Files.size(path)<=16_777_216L)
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
