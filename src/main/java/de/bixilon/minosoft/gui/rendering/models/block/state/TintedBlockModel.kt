/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.state

import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelPrototype
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.TintedBlockRender
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import java.util.IdentityHashMap

/** Keeps source model choices, texture loading and culling data while supplying a native fixed palette. */
class TintedBlockModel(private val base: DirectBlockModel, tints: RGBArray) : DirectBlockModel {
    private val colors = RGBArray(tints.array.copyOf())
    private val states = IdentityHashMap<BlockStateApply, Apply>()
    init { require(colors.size in 1..256 && colors.array.all { it in 0..0xffffff }) }

    @Synchronized override fun choose(properties: Map<BlockProperty<*>, Any>, unconditional: Boolean): BlockStateApply? {
        val source = base.choose(properties, unconditional) ?: return null
        return states[source] ?: run {
            require(states.size < 4096) { "Too many tinted model choices." }
            Apply(source, colors).also { states[source] = it }
        }
    }
    override fun load(textures: TextureManager): BlockModelPrototype {
        base.load(textures)
        return BlockModelPrototype(this)
    }
    private class Apply(private val source: BlockStateApply, private val colors: RGBArray) : BlockStateApply {
        private var baked: BlockRender? = null
        override fun load(textures: TextureManager) = source.load(textures)
        @Synchronized override fun bake(): BlockRender? = baked ?: source.bake()?.let { TintedBlockRender(it, colors).also { baked = it } }
    }
}
