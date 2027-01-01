/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import java.util.Collections

/** Native explicit corner geometry. Normals remain available even where terrain lighting uses face directions. */
class ModelQuad(vertices: List<Vertex>,val texture: String,val direction: Directions,val shade: Boolean=true,val cullFace: Directions?=null,val tintIndex: Int=-1,val color: RGBColor=RGBColor(0xffffff)) {
    data class Vertex(val x: Float,val y: Float,val z: Float,val u: Float,val v: Float,val nx: Float,val ny: Float,val nz: Float) {
        init {
            require(listOf(x,y,z,u,v).all { it.isFinite() && it in -16f..16f })
            require(listOf(nx,ny,nz).all { it.isFinite() && it in -1.0001f..1.0001f } && nx*nx+ny*ny+nz*nz>0f)
        }
        fun values()=listOf(x,y,z,u,v,nx,ny,nz)
    }
    val vertices=Collections.unmodifiableList(ArrayList(vertices))
    init {
        require(vertices.size==4 && texture.length in 1..256 && tintIndex in -1..255)
        if(!texture.startsWith('#')) require(ResourceLocation.of(texture).path.split('/').none { it=="." || it==".." })
        require(if(texture.startsWith('#')) texture.substring(1).matches(Regex("[A-Za-z0-9_./-]+")) else texture.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
    }
    fun textureKey(): String=if(texture.startsWith('#')) texture else ResourceLocation.of(texture).texture().toString()
    fun json(): Map<String,Any> = buildMap {
        put("vertices",vertices.map { it.values() });put("texture",texture);put("direction",direction.name.lowercase());put("shade",shade)
        cullFace?.let { put("cullface",it.name.lowercase()) }
        if(tintIndex>=0) put("tintindex",tintIndex)
        if(color.rgb!=0xffffff) put("color",listOf(color.red,color.green,color.blue))
    }
    companion object {
        const val FIELD="minosoft:quads"
        fun read(value: Any): List<ModelQuad> {
            require(value is List<*> && value.size<=4096)
            return Collections.unmodifiableList(value.map { raw ->
                require(raw is Map<*,*> && raw.keys.all { it in setOf("vertices","texture","direction","shade","cullface","tintindex","color") })
                val corners=raw["vertices"];require(corners is List<*> && corners.size==4)
                val vertices=corners.map { row ->
                    require(row is List<*> && row.size==8)
                    val f=row.map { number -> require(number is Number);number.toFloat() }
                    Vertex(f[0],f[1],f[2],f[3],f[4],f[5],f[6],f[7])
                }
                fun direction(value: Any?): Directions { require(value is String && value in Directions.VALUES.map { it.name.lowercase() });return Directions[value] }
                val texture=raw["texture"];require(texture is String)
                val shade=raw["shade"] ?: true;require(shade is Boolean)
                val tint=raw["tintindex"] ?: -1;require(tint is Number && tint.toDouble()==tint.toInt().toDouble())
                val color=raw["color"]?.let { channels ->
                    require(channels is List<*> && channels.size==3)
                    val parsed=channels.map { require(it is Number && it.toDouble()==it.toInt().toDouble() && it.toInt() in 0..255);it.toInt() }
                    RGBColor(parsed[0],parsed[1],parsed[2])
                } ?: RGBColor(0xffffff)
                ModelQuad(vertices,texture,direction(raw["direction"]),shade,raw["cullface"]?.let(::direction),tint.toInt(),color)
            })
        }
    }
}
