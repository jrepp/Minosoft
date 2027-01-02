/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.item.ModelSpriteLayers

/** Pinned fluid declarations become native masked materials; fluid interpretation stays at the format edge. */
object NeoForgeFluidContainerModels {
    data class Fluid(val texture: String,val color: RGBAColor,val light: Int=0,val lighterThanAir: Boolean=false) {
        init { require(light in 0..15) }
    }
    val FORMAT=ResourceLocation.of("neoforge:fluid_container")
    fun register(owner: String, material: (String)->Fluid?): AutoCloseable = BlockModelContributions.registerNormalizer(owner,FORMAT) { version,_,_,data ->
        NeoForgeRelease.requireSupported(version);normalize(data,material)
    }
    fun normalize(data: JsonObject, material: (String)->Fluid?): JsonObject {
        require(data["loader"]==FORMAT.toString())
        require(data.keys.all { it in setOf("loader","fluid","flip_gas","cover_is_mask","apply_fluid_luminosity","parent","textures","display","gui_light","overrides") })
        val fluid=data["fluid"];require(fluid is String && fluid.length in 3..256 && fluid.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
        val visual=requireNotNull(material(fluid)) { "Unsupported fluid-container material: $fluid" }
        fun flag(name: String,default: Boolean): Boolean { val value=data[name] ?: default;require(value is Boolean);return value }
        val flip=flag("flip_gas",false) && visual.lighterThanAir
        val cover=flag("cover_is_mask",true)
        val unlit=flag("apply_fluid_luminosity",true) && visual.light>0
        val layers=listOf(
            mapOf<String,Any>("mask" to "#base","texture" to "#base","optional" to true),
            mapOf<String,Any>("mask" to "#fluid","texture" to visual.texture,"color" to listOf(visual.color.red,visual.color.green,visual.color.blue,visual.color.alpha),"depth" to 1.002f,"unlit" to unlit,"optional" to true),
            mapOf<String,Any>("mask" to "#cover","texture" to if(cover) "#base" else "#cover","depth" to 1.004f,"optional" to true),
        )
        // Base/fluid/cover bindings are inherited by the ordinary item loader. Optional layers are selected after that resolution.
        val native=mapOf("layers" to layers,"particle" to visual.texture,"flip" to flip)
        ModelSpriteLayers.read(native)
        return data.filterKeys { it !in setOf("loader","fluid","flip_gas","cover_is_mask","apply_fluid_luminosity") }+
            mapOf(ModelSpriteLayers.FIELD to native)
    }
}
