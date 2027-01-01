/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/** Native cursor routing and original-authority charge/transfer/recipe conservation. */
class MekanismTabletCaptureIntegrationTest {
    @Test fun `primed native gestures route to real slots and preserve tablet recipe energy through rejoin`() {
        val root=System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of) ?: throw SkipException("Set native capture root")
        fun text(name: String)=root.resolve("neoforge-tablet-$name").let { require(Files.size(it)<1_048_576); Files.readString(it) }
        fun json(name: String)=ObjectMapper().readTree(text("$name.json"))
        val before=json("inspect-before"); val primed=json("primed")
        assertEquals(before.path("input").path("mouseX").asDouble(),818.0)
        assertEquals(before.path("input").path("guiMouseX").asDouble(),0.0)
        assertEquals(before.path("gui")[0].path("activePath").size(),1)
        assertEquals(primed.path("input").path("guiMouseX").asDouble(),204.5)
        assertEquals(primed.path("input").path("guiMouseY").asDouble(),208.75)
        assertEquals(primed.path("gui")[0].path("activePath").last().path("slot").asInt(),32)
        assertEquals(primed.path("opened").path("hotbar")[2].path("slot").asInt(),32)
        val descriptor=json("capabilities").findParents("name").single { it.path("name").asText()=="inventory.inspect" }.path("descriptor")
        assertEquals(descriptor.path("effect").asText(),"read_only")
        assertEquals(descriptor.path("ownerThread").asText(),"client_render")
        assertTrue(text("stopped-inspect.txt").contains("No live debug endpoint matched"))
        fun tabletEnergy(receipt: String)=Regex("stored: \"([0-9.]+)\"").find(receipt)!!.groupValues[1].toBigDecimal()
        val charged=tabletEnergy(text("native-charged.txt"))
        val filled=tabletEnergy(text("infuser-filled-ledger.txt"))
        val final=tabletEnergy(text("recipe-ledger.txt"))
        assertEquals(charged,BigDecimal("115168.7250"))
        assertEquals(filled,BigDecimal("95168.7250")); assertEquals(final,filled)
        assertEquals(charged-filled,BigDecimal("20000.0000"))
        val start=json("before-recipe").path("machine")
        assertEquals(start.path("energyJoules").asText(),"20000.0000")
        assertEquals(start.path("chemicals")[0].path("amount").asInt(),40)
        assertTrue(start.path("slots").path("5").isNull,"Tablet is removed before recipe work")
        val running=json("recipe-running").path("machine")
        val ticks=running.path("progress").asInt()
        assertTrue(ticks in 1..199)
        assertEquals(running.path("energyJoules").asText().toBigDecimal(),(20000-50*ticks).toBigDecimal().setScale(4))
        val finish=json("recipe-finished").path("machine")
        assertEquals(finish.path("energyJoules").asText(),"0.0000")
        assertEquals(finish.path("chemicals")[0].path("amount").asInt(),0)
        assertEquals(finish.path("slots").path("4").path("count").asInt(),2)
        assertEquals(finish.path("slots").path("4").path("item").asText(),"mekanism:basic_control_circuit")
        assertEquals(text("rejoined-ledger.txt").lineSequence().first(),text("recipe-ledger.txt").lineSequence().first())
        val rejoined=json("rejoined-menu").path("machine")
        assertEquals(rejoined.path("energyJoules").asText(),"0.0000")
        assertEquals(rejoined.path("chemicals")[0].path("amount").asInt(),0)
        for((name,box) in listOf("charging" to listOf(652,415,716,479),"recipe-finished" to listOf(1076,335,1140,399),"rejoined" to listOf(932,803,996,867))) {
            val path=root.resolve("neoforge-tablet-$name.png")
            require(Files.size(path)<16_777_216)
            ImageIO.createImageInputStream(path.toFile()).use { input ->
                val reader=ImageIO.getImageReaders(input).next()
                try {
                    reader.input=input; assertEquals(reader.getWidth(0),1928); assertEquals(reader.getHeight(0),1118)
                    val image=reader.read(0)
                    try {
                        var green=0
                        for(y in box[1] until box[3]) for(x in box[0] until box[2]) { val rgb=image.getRGB(x,y); if((rgb ushr 16 and 255)<130 && (rgb ushr 8 and 255)>120 && (rgb and 255)<170) green++ }
                        println("TABLET_NATIVE_PIXELS view=$name green=$green")
                        assertTrue(green>20,"$name must retain native tablet/circuit pixels")
                    } finally { image.flush() }
                } finally { reader.dispose() }
            }
        }
    }
}
