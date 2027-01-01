/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import java.util.Collections

/** Source-neutral masked sprite layers. Texture symbols resolve against the inherited item texture map. */
class ModelSpriteLayers(layers: List<Layer>, val particle: String? = null, val flip: Boolean = false) {
    data class Layer(val mask: String, val texture: String, val color: RGBAColor = RGBAColor(255,255,255,255),
        val depth: Float = 1f, val unlit: Boolean = false, val optional: Boolean = false) {
        init { reference(mask);reference(texture);require(depth.isFinite() && depth in 1f..1.1f) }
    }
    val layers: List<Layer> = Collections.unmodifiableList(ArrayList(layers))
    init { require(layers.size in 1..32);particle?.let(::reference) }
    companion object {
        const val FIELD="minosoft:sprite_layers"
        private fun reference(value: String) {
            require(value.length in 1..256)
            if(value.startsWith('#')) require(value.substring(1).matches(Regex("[A-Za-z0-9_./-]+")))
            else {
                require(value.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
                require(ResourceLocation.of(value).path.split('/').none { it=="." || it==".." })
            }
        }
        fun read(value: Any): ModelSpriteLayers {
            require(value is Map<*,*> && value.keys.all { it in setOf("layers","particle","flip") })
            val raw=value["layers"];require(raw is List<*> && raw.size in 1..32)
            val layers=raw.map { entry ->
                require(entry is Map<*,*> && entry.keys.all { it in setOf("mask","texture","color","depth","unlit","optional") })
                val mask=entry["mask"];val texture=entry["texture"];require(mask is String && texture is String)
                val rgba=entry["color"] ?: listOf(255,255,255,255)
                require(rgba is List<*> && rgba.size==4)
                val ints=rgba.map { require(it is Number && it.toDouble()==it.toInt().toDouble() && it.toInt() in 0..255);it.toInt() }
                val depth=entry["depth"] ?: 1f;require(depth is Number)
                val unlit=entry["unlit"] ?: false;require(unlit is Boolean)
                val optional=entry["optional"] ?: false;require(optional is Boolean)
                Layer(mask,texture,RGBAColor(ints[0],ints[1],ints[2],ints[3]),depth.toFloat(),unlit,optional)
            }
            val particle=value["particle"];require(particle==null || particle is String)
            val flip=value["flip"] ?: false;require(flip is Boolean)
            return ModelSpriteLayers(layers,particle,flip)
        }
    }
}
