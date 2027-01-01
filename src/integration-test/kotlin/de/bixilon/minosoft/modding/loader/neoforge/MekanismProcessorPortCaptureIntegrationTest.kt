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

/** Saved native PNG pixels are authoritative; rendered preview impressions are not a pixel oracle. */
class MekanismProcessorPortCaptureIntegrationTest {
    @Test fun `native resource and energy port pages retain every slot and the inventory label`() {
        val root = Path.of(System.getenv("MINOSOFT_PROCESSOR_PORT_CAPTURE_ROOT") ?: throw SkipException("Set retained processor-port capture root"))
        for (page in listOf("resources", "ports", "resources-restored")) {
            val image = read(root.resolve("neoforge-processor-ports-infuser-$page.png"))
            try { assertTrue(completeInventory(image), "$page must retain all forty slots and inventory label") }
            finally { image.flush() }
        }
        val negative = read(root.resolve("neoforge-processor-ports-off-v2.png"))
        try { assertFalse(completeInventory(negative), "A same-pose world-only capture must fail the GUI oracle") }
        finally { negative.flush() }
        println("PROCESSOR_PORT_PIXELS_VERIFIED captures=3 slotBorders=120 inventoryLabels=3 negativeControl=true")
    }

    @Test fun `native item domain pages retain all slots during gated hopper automation`() {
        val root = Path.of(System.getenv("MINOSOFT_ITEM_PORT_CAPTURE_ROOT") ?: throw SkipException("Set retained item-port capture root"))
        val slots = listOf(50 to 31,116 to 31,10 to 51)
        for (page in listOf("energy-menu","item-off-menu","output-held-menu","item-output-menu","reopened-item-menu")) {
            val image = read(root.resolve("neoforge-item-ports-$page.png"))
            try { assertTrue(completeInventory(image,slots), "$page must retain all thirty nine slots and inventory label") }
            finally { image.flush() }
        }
        val negative = read(root.resolve("neoforge-processor-ports-off-v2.png"))
        try { assertFalse(completeInventory(negative,slots)) } finally { negative.flush() }
        println("ITEM_PORT_PIXELS_VERIFIED captures=5 slotBorders=195 inventoryLabels=5 negativeControl=true")
    }

    private fun read(path: Path): BufferedImage {
        require(Files.size(path) <= 16_777_216L)
        return requireNotNull(ImageIO.createImageInputStream(path.toFile())).use { input ->
            val readers = ImageIO.getImageReaders(input);require(readers.hasNext())
            val reader = readers.next()
            try {
                reader.input = input
                require(reader.getWidth(0) == 1928 && reader.getHeight(0) == 1118) { "Unexpected native fixture extent" }
                reader.read(0)
            } finally { reader.dispose() }
        }
    }

    private fun completeInventory(image: BufferedImage, visibleSlots: List<Pair<Int,Int>> = listOf(10 to 31,50 to 31,116 to 31,10 to 51)): Boolean {
        val slots = visibleSlots + List(36) { index ->
            (8 + index % 9 * 18) to if(index < 27) 90 + index / 9 * 18 else 148
        }
        if (slots.any { (x,y) -> image.getRGB(612 + x * 4 - 3,211 + y * 4 - 3) and 0xffffff != 0x3a404d }) return false
        var white = 0
        for (y in 520 until 562) for (x in 640 until 880) if(image.getRGB(x,y) and 0xffffff == 0xffffff) white++
        return white >= 200
    }
}
