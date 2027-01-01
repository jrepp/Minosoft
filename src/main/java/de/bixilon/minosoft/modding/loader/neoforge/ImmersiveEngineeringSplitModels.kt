/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import de.bixilon.minosoft.gui.rendering.models.block.element.QuadCellSplitter

/** Pinned static split frontend. Dynamic callback geometry must be adapted before it can enter this path. */
object ImmersiveEngineeringSplitModels {
    val FORMAT=ResourceLocation.of("immersiveengineering:basic_split")
    fun register(owner: String): AutoCloseable = BlockModelContributions.registerNormalizer(owner,FORMAT) { version,assets,_,data ->
        require(version=="1.20.4");normalize(assets,data)
    }
    fun normalize(assets: AssetsManager, data: JsonObject): JsonObject {
        require(data["loader"]==FORMAT.toString())
        require(data.keys.all { it in setOf("loader","inner_model","dynamic","split_parts","parent","textures","display","render_type","gui_light","ambientocclusion") })
        require(data["dynamic"]==false) { "Dynamic IE split callbacks are not adapted." }
        val rawParts=data["split_parts"];require(rawParts is List<*> && rawParts.size in 1..512)
        val cells=rawParts.map { row ->
            require(row is List<*> && row.size==3)
            val ints=row.map { require(it is Number && it.toDouble()==it.toInt().toDouble());it.toInt() }
            ModelFragments.Cell(ints[0],ints[1],ints[2])
        }
        require(cells.toSet().size==cells.size)
        val inner=data["inner_model"];require(inner is Map<*,*>)
        val normalized=geometry(assets,inner.asJsonObject(),0)
        val model=BlockModel.deserialize(null,normalized)
        val quads=requireNotNull(model.quads)
        val fragments=QuadCellSplitter.split(quads,cells)
        val innerTextures=normalized["textures"]?.let { require(it is Map<*,*>);it.asJsonObject() } ?: emptyMap()
        val outerTextures=data["textures"]?.let { require(it is Map<*,*>);it.asJsonObject() } ?: emptyMap()
        return normalized.filterKeys { it in setOf("parent","display","render_type","gui_light","ambientocclusion") } +
            data.filterKeys { it !in setOf("loader","inner_model","dynamic","split_parts","textures") } + mapOf(
                "textures" to (innerTextures+outerTextures),ModelQuad.FIELD to quads.map(ModelQuad::json),ModelFragments.FIELD to fragments.json())
    }
    private fun geometry(assets: AssetsManager, data: JsonObject, depth: Int): JsonObject {
        require(depth<8)
        if(data["loader"]=="neoforge:obj") return NeoForgeObjModels.normalize(assets,data)
        require(data["loader"]=="immersiveengineering:mirror" && data.keys==setOf("loader","inner_model")) { "Unsupported IE split inner geometry." }
        val inner=data["inner_model"];require(inner is Map<*,*>)
        val normalized=geometry(assets,inner.asJsonObject(),depth+1)
        val quads=ModelQuad.read(requireNotNull(normalized[ModelQuad.FIELD])).map { quad ->
            fun mirror(side: Directions)=when(side) { Directions.EAST -> Directions.WEST;Directions.WEST -> Directions.EAST;else -> side }
            val vertices=quad.vertices.reversed().map { v -> v.copy(x=1f-v.x,nx=-v.nx) }
            ModelQuad(vertices,quad.texture,mirror(quad.direction),quad.shade,quad.cullFace?.let(::mirror),quad.tintIndex,quad.color)
        }
        return normalized+mapOf(ModelQuad.FIELD to quads.map(ModelQuad::json))
    }
}
