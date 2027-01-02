/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariants
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad

/** Pinned transmitter OBJ parts become ordinary native alternatives and indexed materials. */
object MekanismTransmitterModels {
    val FORMAT=ResourceLocation.of("mekanism:transmitter")
    private val types=listOf("NORMAL","PUSH","PULL","NONE")
    fun register(owner: String): AutoCloseable = BlockModelContributions.registerNormalizer(owner,FORMAT) { version,assets,_,data ->
        NeoForgeRelease.requireSupported(version);normalize(assets,data)
    }
    fun normalize(assets: AssetsManager,data: JsonObject): JsonObject {
        require(data["loader"]==FORMAT.toString())
        require(data.keys.all { it in setOf("loader","model","flip_v","glass","parent","textures","display") })
        require(data["flip_v"]==true)
        val path=data["model"];require(path in listOf("mekanism:models/block/transmitter_small.obj.mek","mekanism:models/block/transmitter_large.obj.mek"))
        val solid=parts(assets,ResourceLocation.of(path as String),false)
        val glass=data["glass"]?.let { raw ->
            require(raw is Map<*,*> && raw.keys==setOf("model","mtl_override","flip_v"))
            require(raw["model"]=="mekanism:models/block/transmitter_large.obj.mek" && raw["mtl_override"]=="mekanism:models/block/transmitter_glass_large.mtl" && raw["flip_v"]==true)
            require(path==raw["model"])
            parts(assets,ResourceLocation.of(path),true)
        }
        fun alternatives(source: Map<String,List<ModelQuad>>,side: Directions)=List(6) { mode ->
            val quads=source.getValue(side.name.lowercase()+types[mode.coerceAtMost(3)])
            quads.map { quad ->
                val texture=if(mode>=4 && quad.texture.startsWith("#center")) (if(glass===source) "#side_glass" else "#side") else quad.texture
                val corners=if(mode!=5) quad.vertices else quad.vertices.map { v ->
                    val n=side.vectorf
                    fun rotate(x: Float,y: Float,z: Float): List<Float> {
                        val dot=n.x*x+n.y*y+n.z*z
                        return listOf(n.y*z-n.z*y+n.x*dot,n.z*x-n.x*z+n.y*dot,n.x*y-n.y*x+n.z*dot)
                    }
                    val p=rotate(v.x-.5f,v.y-.5f,v.z-.5f);val normal=rotate(v.nx,v.ny,v.nz)
                    ModelQuad.Vertex(p[0]+.5f,p[1]+.5f,p[2]+.5f,v.u,v.v,normal[0],normal[1],normal[2])
                }
                // Rotation is about this part's normal, so its face direction remains unchanged.
                ModelQuad(corners,texture,quad.direction,quad.shade,null,quad.tintIndex,quad.color)
            }
        }
        val groups=Directions.VALUES.map { alternatives(solid,it) }.toMutableList()
        val defaults=MutableList(6) { 3 }
        if(glass!=null) for(side in Directions.VALUES) {
            groups+=listOf(emptyList<ModelQuad>())+alternatives(glass,side)
            defaults+=0
        }
        val parts=ModelPartVariants(groups,defaults)
        return data.filterKeys { it !in setOf("loader","model","flip_v","glass") }+
            mapOf(ModelQuad.FIELD to emptyList<Any>(),ModelPartVariants.FIELD to parts.json())
    }
    private fun parts(assets: AssetsManager,path: ResourceLocation,glass: Boolean): Map<String,List<ModelQuad>> {
        fun read(id: ResourceLocation,limit: Int)=assets[id].use { stream -> stream.readNBytes(limit+1).also { require(it.size<=limit) } }
        val result=linkedMapOf<String,MutableList<ModelQuad>>()
        val expected=Directions.VALUES.flatMap { side -> types.map { side.name.lowercase()+it } }.toSet()
        val name=if(glass) "transmitter_glass_large.mtl" else path.path.substringAfterLast('/').removeSuffix(".obj.mek")+".mtl"
        val material=linkedMapOf<String,String>();val colors=hashMapOf<String,RGBColor>();var current: String?=null
        val materialPath=ResourceLocation.of("mekanism:models/block/$name")
        for(line in NeoForgeObjGeometry.lines(read(materialPath,65_536),65_536,4096)) {
            val fields=line.split(Regex("\\s+"))
            when(fields[0]) {
                "newmtl" -> { require(fields.size==2 && material.size<32 && !material.containsKey(fields[1]));current=fields[1];material[fields[1]]="minecraft:missingno" }
                "map_Kd" -> { require(fields.size==2 && fields[1].matches(Regex("#[a-z_]+")));material[requireNotNull(current)]=fields[1] }
                "Ka","Kd" -> {
                    require(fields.size==4 && fields.drop(1).all { it.toFloat().isFinite() && it.toFloat() in 0f..1f })
                    if(fields[0]=="Kd") colors[requireNotNull(current)]=RGBColor((fields[1].toFloat()*255).toInt(),(fields[2].toFloat()*255).toInt(),(fields[3].toFloat()*255).toInt())
                    else require(fields.drop(1).all { it.toFloat()==0f })
                }
                "d" -> require(fields==listOf("d","1"))
                "forge_TintIndex" -> require(glass && fields==listOf("forge_TintIndex","1"))
                else -> throw IllegalArgumentException("Unsupported transmitter material declaration")
            }
        }
        val byTexture=material.entries.groupBy { it.value }.mapValues { (_,entries) ->
            val values=entries.map { colors[it.key] ?: RGBColor(0xffffff) }.distinct();require(values.size==1);values.single()
        }
        NeoForgeObjGeometry.parse(read(path,65_536),true,false,true,{ library ->
            require(library==path.path.substringAfterLast('/').removeSuffix(".obj.mek")+".mtl");material
        },onQuad={ part,quad ->
            require(part in expected)
            result.getOrPut(requireNotNull(part)) { arrayListOf() }+=ModelQuad(quad.vertices,quad.texture,quad.direction,quad.shade,null,if(glass) 1 else -1,byTexture.getValue(quad.texture))
        })
        require(result.keys==expected)
        return result.mapValues { it.value.toList() }
    }
}
