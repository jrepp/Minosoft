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
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/** Saved native recipe state, authority receipts and ordinary framebuffer evidence. */
class MekanismInfuserCaptureIntegrationTest {
    @Test fun `native infusion gauge processing output and persisted circuits agree with replicated recipe state`() {
        val root=System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of) ?: throw SkipException("Set saved native capture root")
        fun state(name: String)=root.resolve("neoforge-infuser-$name.json").let { path ->
            require(Files.size(path)<1_048_576); ObjectMapper().readTree(path.toFile()).get("machine")
        }
        val stalled=state("stalled"); val processing=state("fueled-live"); val finished=state("finished")
        assertEquals(stalled.path("chemicals")[0].path("chemical").asText(),"mekanism:redstone")
        assertEquals(stalled.path("chemicals")[0].path("amount").asInt(),40)
        assertEquals(stalled.path("energyJoules").asText(),"0.0000")
        assertEquals(stalled.path("progress").asInt(),0)
        assertEquals(stalled.path("properties").path("not_enough_energy").asInt(),1)
        val ticks=processing.path("progress").asInt()
        assertTrue(ticks in 1..199)
        assertEquals(processing.path("energyJoules").asText().toBigDecimal(),(20000-ticks*50).toBigDecimal().setScale(4))
        assertEquals(finished.path("energyJoules").asText(),"0.0000")
        assertTrue(finished.path("chemicals")[0].path("chemical").isNull)
        assertEquals(finished.path("chemicals")[0].path("amount").asInt(),0)
        assertEquals(finished.path("slots").path("4").path("item").asText(),"mekanism:basic_control_circuit")
        assertEquals(finished.path("slots").path("4").path("count").asInt(),2)
        for(name in listOf("stalled","fueled-live","finished","rejoined")) {
            val image=read(root.resolve("neoforge-infuser-$name.png"))
            try {
                val chemical=blue(image,36,322,580)
                val energy=blue(image,676,490,1252)
                val progress=blue(image,916,375,1060)
                println("INFUSER_PIXELS view=$name chemicalWidth=$chemical energyWidth=$energy progressWidth=$progress")
                assertEquals(chemical,if(name=="stalled" || name=="fueled-live") 22 else 0,"Native 40/1000 gauge has a 544-pixel track")
                if(name=="fueled-live") { assertTrue(energy in 1..575); assertTrue(progress in 1..143) }
                else { assertEquals(energy,0); assertEquals(progress,0) }
                if(name=="finished") assertTrue(green(image,1076,335,1140,399)>20,"Two circuit output must be visible")
                if(name=="rejoined") assertTrue(green(image,860,803,924,867)>20,"Collected circuits must remain visible after rejoin")
            } finally { image.flush() }
        }
        fun authority(name: String)=root.resolve("neoforge-infuser-$name.txt").let { require(Files.size(it)<1_048_576); Files.readString(it) }
        val collected=authority("collected-authority")
        val rejoined=authority("final-rejoined-authority")
        assertEquals(rejoined,collected,"Original server inventory and emptied machine NBT persist byte for byte")
        assertTrue(collected.contains("id: \"mekanism:basic_control_circuit\", Count: 2b"))
    }
    private fun blue(image: BufferedImage,left: Int,y: Int,right: Int): Int = (left until right).count { x ->
        val rgb=image.getRGB(x,y); (rgb ushr 16 and 255) in 60..80 && (rgb ushr 8 and 255) in 170..190 && (rgb and 255) in 220..240
    }
    private fun green(image: BufferedImage,left: Int,top: Int,right: Int,bottom: Int): Int {
        var count=0
        for(y in top until bottom) for(x in left until right) { val rgb=image.getRGB(x,y); if((rgb ushr 16 and 255)<130 && (rgb ushr 8 and 255)>120 && (rgb and 255)<160) count++ }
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
