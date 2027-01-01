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

/** Native animation/presence gate. Source timing and mesh reuse have separate focused tests. */
class MekanismWindCaptureIntegrationTest {
    @Test fun `native wind icon moves while neighboring items and tower foot remain fixed`() {
        val root=System.getenv("MINOSOFT_MACHINE_CAPTURE_ROOT")?.let(Path::of) ?: throw SkipException("Set saved native capture root")
        val a=read(root.resolve("neoforge-wind-menu-a.png")); val b=read(root.resolve("neoforge-wind-menu-b.png"))
        try {
            for(slot in 0..6) assertEquals(difference(a,b,644+72*slot,803,708+72*slot,867),0,"Nonanimated slot $slot must retain its original image")
            val changed=difference(a,b,1148,803,1212,867)
            val foot=difference(a,b,1148,842,1212,867)
            println("WIND_ICON_PIXELS changed=$changed foot=$foot")
            assertTrue(changed>20,"Cached native icon must animate")
            assertEquals(foot,0,"Fixed projection must retain the tower foot")
            assertTrue(white(a,1148,842,1212,867)>10,"The stationary control must contain tower geometry")
        } finally { a.flush(); b.flush() }
        for(name in listOf("rejoined-menu","final-menu")) {
            val image=read(root.resolve("neoforge-wind-$name.png"))
            try { assertTrue(white(image,1148,803,1212,867)>100,"$name must retain the source white tower/rotor") }
            finally { image.flush() }
        }
        for((name,box) in listOf("hand" to listOf(1400,700,1928,1118),"dropped" to listOf(870,170,1050,360))) {
            val first=read(root.resolve("neoforge-wind-$name-a.png")); val second=read(root.resolve("neoforge-wind-$name-b.png"))
            try {
                val changed=difference(first,second,box[0],box[1],box[2],box[3])
                println("WIND_WORLD_PIXELS view=$name changed=$changed")
                assertTrue(changed>100,"$name must show native motion")
                assertTrue(white(first,box[0],box[1],box[2],box[3])>100,"$name must contain the source model")
            } finally { first.flush(); second.flush() }
        }
    }
    private fun white(image: BufferedImage,l: Int,t: Int,r: Int,b: Int): Int {
        var count=0
        for(y in t until b) for(x in l until r) {
            val rgb=image.getRGB(x,y)
            if((rgb ushr 16 and 255)>170 && (rgb ushr 8 and 255)>170 && (rgb and 255)>170) count++
        }
        return count
    }
    private fun difference(a: BufferedImage,b: BufferedImage,l: Int,t: Int,r: Int,bottom: Int): Int {
        var changed=0
        for(y in t until bottom) for(x in l until r) if(a.getRGB(x,y)!=b.getRGB(x,y)) changed++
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
