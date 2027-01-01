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

/** Saved native frames, distinct from source-geometry and material-packing tests. */
class MekanismDisassemblerCaptureIntegrationTest {
    @Test fun `source body and blade are visible while existing opaque and glass GUI icons retain their pixels`() {
        val root=System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of) ?: throw SkipException("Set saved native capture root")
        val previous=read(root.resolve("neoforge-wind-final-menu.png"))
        val current=read(root.resolve("neoforge-disassembler-menu.png"))
        try {
            for(slot in 0..6) assertEquals(difference(previous,current,644+72*slot,803,708+72*slot,867),0,"Ordinary opaque/glass icon $slot must survive the GUI output convention change")
            assertColors(current,1220,803,1284,867,5)
        } finally { previous.flush(); current.flush() }
        for((name,box,minimum) in listOf(Triple("hand",listOf(1380,640,1928,1118),500),Triple("dropped-settled",listOf(850,480,1100,950),10),Triple("rejoined-menu",listOf(1220,803,1284,867),5))) {
            val image=read(root.resolve("neoforge-disassembler-$name.png"))
            try { assertColors(image,box[0],box[1],box[2],box[3],minimum) } finally { image.flush() }
        }
        val before=read(root.resolve("neoforge-disassembler-before-gui.png"))
        val after=read(root.resolve("neoforge-disassembler-after-gui.png"))
        try {
            var water=0; var lava=0; var unexplained=0
            for(y in 567 until 871) for(x in 640 until 1288) {
                val a=before.getRGB(x,y); val b=after.getRGB(x,y)
                if(a==b) continue
                when {
                    x in 1148 until 1212 && y in 803 until 867 && fluid(a,false) && fluid(b,false) -> water++
                    x in 1220 until 1284 && y in 803 until 867 && fluid(a,true) && fluid(b,true) -> lava++
                    else -> unexplained++
                }
            }
            println("SOLAR_GUI_PIXELS animatedWater=$water animatedLava=$lava unexplained=$unexplained")
            assertEquals(unexplained,0,"All changed inventory pixels must lie inside the two animated fluids and retain their source color in BOTH frames; static items, shells and backgrounds remain exact")
        }
        finally { before.flush(); after.flush() }
    }

    private fun fluid(rgb: Int,lava: Boolean): Boolean {
        val red=rgb ushr 16 and 255; val green=rgb ushr 8 and 255; val blue=rgb and 255
        return if(lava) red>150 && green in 36..189 && blue<90 else blue>red+40 && blue>green+20 && blue>90
    }

    private fun assertColors(image: BufferedImage,l: Int,t: Int,r: Int,b: Int,minimum: Int) {
        var cyan=0; var orange=0
        for(y in t until b) for(x in l until r) {
            val rgb=image.getRGB(x,y); val red=rgb ushr 16 and 255; val green=rgb ushr 8 and 255; val blue=rgb and 255
            if(red<100 && green>140 && blue>140) cyan++
            if(red>150 && green in 35..190 && blue<90) orange++
        }
        println("DISASSEMBLER_COLORS region=$l,$t,$r,$b cyan=$cyan orange=$orange")
        assertTrue(cyan>minimum,"Source cyan blade must be visible")
        assertTrue(orange>minimum,"Source orange body must be visible")
    }
    private fun difference(a: BufferedImage,b: BufferedImage,l: Int,t: Int,r: Int,bottom: Int): Int {
        var changed=0; var maximum=0
        for(y in t until bottom) for(x in l until r) {
            val first=a.getRGB(x,y); val second=b.getRGB(x,y)
            if(first!=second) changed++
            for(shift in listOf(0,8,16)) maximum=maxOf(maximum,kotlin.math.abs((first ushr shift and 255)-(second ushr shift and 255)))
        }
        println("GUI_REGRESSION region=$l,$t,$r,$bottom changed=$changed maximumChannelDelta=$maximum")
        return changed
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
