/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariants
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad

/** Pinned configurable-side declaration frontend. No source runtime objects reach the renderer. */
object ImmersiveEngineeringSideModels {
    val FORMAT = ResourceLocation.of("immersiveengineering:conf_sides")
    fun register(owner: String): AutoCloseable = BlockModelContributions.registerNormalizer(owner, FORMAT) { version, _, _, data ->
        require(version == "1.20.4")
        normalize(data)
    }
    fun normalize(data: JsonObject): JsonObject {
        require(data["loader"] == FORMAT.toString())
        require(data.keys.all { it in setOf("loader", "type", "base_name", "render_type", "parent", "display", "textures", "gui_light", "ambientocclusion") })
        val type = data["type"]
        require(type in setOf("side_top_bottom", "side_vertical", "vertical", "all_same_texture"))
        val base = data["base_name"]
        require(base is String && base.length in 3..240 && base.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
        require(ResourceLocation.of(base).path.split('/').none { it == "." || it == ".." })
        val textures = linkedMapOf<String, Any>()
        val modes = listOf("none", "in", "out")
        val groups = Directions.VALUES.map { side ->
            modes.map { mode ->
                val vertical = side == Directions.DOWN || side == Directions.UP
                val surface = when(type) {
                    "side_top_bottom" -> if(vertical) side.name.lowercase() else "side"
                    "side_vertical", "vertical" -> if(vertical) "up" else "side"
                    else -> "side"
                }
                val suffix = if(type == "vertical" && !vertical) surface else "${surface}_$mode"
                val key = "${side.name.lowercase()}_$mode"
                textures[key] = "${base}_$suffix"
                listOf(face(side, "#$key"))
            }
        }
        textures["particle"] = "#down_none"
        return data.filterKeys { it !in setOf("loader", "type", "base_name", "textures", "display") } + mapOf(
            "textures" to textures, "display" to display(), "ambientocclusion" to true,
            ModelPartVariants.FIELD to ModelPartVariants(groups, List(6) { 0 }).json(),
        )
    }
    private fun face(side: Directions, texture: String): ModelQuad {
        val corners = when(side) {
            Directions.DOWN -> listOf(listOf(0,0,0),listOf(0,0,1),listOf(1,0,1),listOf(1,0,0))
            Directions.UP -> listOf(listOf(0,1,0),listOf(0,1,1),listOf(1,1,1),listOf(1,1,0))
            Directions.NORTH -> listOf(listOf(1,0,0),listOf(1,1,0),listOf(0,1,0),listOf(0,0,0))
            Directions.SOUTH -> listOf(listOf(1,0,1),listOf(1,1,1),listOf(0,1,1),listOf(0,0,1))
            Directions.WEST -> listOf(listOf(0,0,0),listOf(0,1,0),listOf(0,1,1),listOf(0,0,1))
            Directions.EAST -> listOf(listOf(1,0,0),listOf(1,1,0),listOf(1,1,1),listOf(1,0,1))
        }
        val uv = when(side) {
            Directions.UP -> listOf(0f,0f,1f,1f)
            Directions.SOUTH, Directions.EAST -> listOf(1f,1f,0f,0f)
            else -> listOf(0f,1f,1f,0f)
        }
        // Reconstruct source UV assignment, then reverse its winding for native clockwise corners.
        val sourceOrder = if(side.negative) listOf(3,2,1,0) else listOf(0,1,2,3)
        val normal = when(side) {
            Directions.DOWN -> listOf(0f,-1f,0f); Directions.UP -> listOf(0f,1f,0f)
            Directions.NORTH -> listOf(0f,0f,-1f); Directions.SOUTH -> listOf(0f,0f,1f)
            Directions.WEST -> listOf(-1f,0f,0f); Directions.EAST -> listOf(1f,0f,0f)
        }
        val vertices = sourceOrder.mapIndexed { index, vertex ->
            val p = corners[vertex]
            ModelQuad.Vertex(p[0].toFloat(), p[1].toFloat(), p[2].toFloat(), uv[if(vertex > 1) 2 else 0],
                uv[if(index == 0 || index == 3) 1 else 3], normal[0], normal[1], normal[2])
        }.reversed()
        return ModelQuad(vertices, texture, side, cullFace = side)
    }
    private fun display(): Map<String, Any> {
        fun transform(rotation: List<Int>, translation: List<Double>, scale: Double) = mapOf(
            "rotation" to rotation, "translation" to translation, "scale" to List(3) { scale })
        val zero = listOf(0.0,0.0,0.0)
        return mapOf(
            "thirdperson_lefthand" to transform(listOf(75,45,0),listOf(0.0,4.0,0.0),.375),
            "thirdperson_righthand" to transform(listOf(75,45,0),listOf(0.0,2.5,0.0),.375),
            "firstperson_lefthand" to transform(listOf(0,45,0),zero,.4),
            "firstperson_righthand" to transform(listOf(0,225,0),zero,.4),
            "head" to transform(listOf(0,0,0),zero,1.0), "gui" to transform(listOf(30,225,0),zero,.625),
            "ground" to transform(listOf(0,0,0),listOf(0.0,3.0,0.0),.25),
            "fixed" to transform(listOf(0,0,0),zero,.5),
        )
    }
}
