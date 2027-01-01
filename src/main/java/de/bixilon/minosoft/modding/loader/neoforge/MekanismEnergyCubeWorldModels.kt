/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelPrototype
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.state.DirectBlockModel
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.VariantPartsBlockStateApply
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import java.util.IdentityHashMap

/** Normalizes the custom source model and reduced entity tags into shared world rendering. */
object MekanismEnergyCubeWorldModels {
    fun register(owner: String): AutoCloseable {
        val scope = ModRegistrationScope()
        try {
            for (tier in listOf("basic", "advanced", "elite", "ultimate", "creative")) {
                val id = ResourceLocation.of("mekanism:${tier}_energy_cube")
                scope.own(ContentBlockEntities.register(owner, id) { session, position, state -> MekanismEnergyCubeBlockEntity(session, position, state) })
                scope.own(BlockModelContributions.register(owner, id) { context, block, original ->
                    context.textures.static.create(MekanismEnergyCore.texture, mipmaps = false)
                    val geometry by lazy { MekanismEnergyCubeGeometry.load(context) }
                    val available = block.states.take(257).toList()
                    require(available.size <= 256)
                    val cache = IdentityHashMap<BlockStateApply, BlockStateApply>()
                    val states = available.associate { state ->
                        val source = original.choose(state.properties)
                        state.properties to source?.let { cache.getOrPut(it) {
                            if (it !is SingleBlockStateApply || it.model.hasGeometry) it else {
                                fun apply(elements: List<ModelElement>) = it.copy(model = it.model.copy(elements = elements))
                                VariantPartsBlockStateApply(apply(geometry.frame), geometry.variants.map { group -> group.map(::apply) }) { entity ->
                                    (entity as? MekanismEnergyCubeBlockEntity)?.sideStates() ?: IntArray(6)
                                }
                            }
                        } }
                    }
                    object : DirectBlockModel {
                        override fun choose(properties: Map<BlockProperty<*>, Any>, unconditional: Boolean) = states[properties]
                        override fun load(textures: TextureManager): BlockModelPrototype {
                            cache.values.forEach { it.load(textures) }
                            return BlockModelPrototype(this)
                        }
                    }
                })
            }
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
