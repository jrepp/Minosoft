/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.minosoft.assets.util.InputStreamUtil.readJsonObject
import de.bixilon.minosoft.data.Axes
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement
import de.bixilon.minosoft.gui.rendering.models.block.element.face.FaceUV
import java.io.ByteArrayInputStream

/** Custom source groups end here; item and world paths consume the same normal elements. */
data class MekanismEnergyCubeGeometry(val frame: List<ModelElement>, val variants: List<List<List<ModelElement>>>) {
    companion object {
        fun load(context: RenderContext): MekanismEnergyCubeGeometry {
            val bytes = context.session.assets[ResourceLocation.of("mekanism:models/block/energy_cube/base.json")].use { it.readNBytes(524_289) }
            require(bytes.size <= 524_288) { "Energy cube geometry exceeds byte bound" }
            val data = ByteArrayInputStream(bytes).readJsonObject()
            require(data["loader"] == "mekanism:energy_cube") { "Unsupported energy cube geometry loader" }
            fun elements(key: String): List<ModelElement> {
                val values = data[key] as? List<*> ?: throw IllegalArgumentException("Missing cube geometry group $key")
                require(values.size in 1..128)
                return values.map { raw ->
                    val element = requireNotNull(ModelElement.deserialize(NeoForgeElementLighting.element(requireNotNull(raw.toJsonObject()))))
                    require(Axes.VALUES.all { element.from[it].isFinite() && element.to[it].isFinite() })
                    element.rotation?.let { rotation -> require(rotation.angle.isFinite() && Axes.VALUES.all { rotation.origin[it].isFinite() }) }
                    for (face in element.faces.values) face.uv?.let { uv ->
                        require(uv.start.x.isFinite() && uv.start.y.isFinite() && uv.end.x.isFinite() && uv.end.y.isFinite())
                    }
                    element
                }
            }
            val frame = elements("frame")
            val variants = MekanismEnergyCubeSides.names.map { side ->
                val leds = elements("${side}LEDs")
                val ports = elements("${side}Port")
                val active = leds.map { element -> element.copy(faces = element.faces.mapValues { (_, face) ->
                    val uv = requireNotNull(face.uv)
                    face.copy(uv = FaceUV(uv.start - Vec2f(0.125f, 0f), uv.end - Vec2f(0.125f, 0f)))
                }) }
                listOf(leds, leds + ports, active + ports)
            }
            return MekanismEnergyCubeGeometry(frame, variants)
        }
    }
}
