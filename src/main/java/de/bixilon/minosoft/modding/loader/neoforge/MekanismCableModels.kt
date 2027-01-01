/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelPrototype
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.state.DirectBlockModel
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.QuadBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.VariantPartsBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContribution
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities

/** Original source OBJ and side data normalize before the shared terrain/item pipeline sees them. */
object MekanismCableModels {
    private fun geometry(context: RenderContext) = context.session.assets[MekanismCableGeometry.asset].use {
        MekanismCableGeometry.parse(it.readNBytes(65_537))
    }
    fun register(owner: String): AutoCloseable {
        val scope=ModRegistrationScope()
        try {
            for (tier in MekanismCableGeometry.tiers) {
                val id=ResourceLocation.of("mekanism:${tier}_universal_cable")
                val particle=ResourceLocation.of("mekanism:block/models/multipart/${tier}_universal_cable")
                scope.own(ContentBlockEntities.register(owner,id,MekanismCableShapes.fallback) { session,position,state -> MekanismCableBlockEntity(session,position,state) })
                scope.own(BlockModelContributions.register(owner,id) { context,block,original ->
                    val source=original.choose(block.states.default.properties) as? SingleBlockStateApply ?: return@register original
                    if (source.model.hasGeometry) return@register original
                    val geometry=geometry(context)
                    val base=QuadBlockStateApply(emptyList(),source.model.display,particle)
                    val variants=List(6) { side -> List(6) { mode -> QuadBlockStateApply(geometry.part(side,mode,tier),source.model.display,particle) } }
                    val assembly=VariantPartsBlockStateApply(base,variants) { entity -> (entity as? MekanismCableBlockEntity)?.visuals() ?: IntArray(6) { 3 } }
                    object : DirectBlockModel {
                        override fun choose(properties: Map<BlockProperty<*>,Any>, unconditional: Boolean) = assembly
                        override fun load(textures: TextureManager): BlockModelPrototype { assembly.load(textures);return BlockModelPrototype(this) }
                    }
                })
                scope.own(ItemModelContributions.register(owner,id) { context,item ->
                    if (item.hasGeometry) return@register null
                    val geometry=geometry(context)
                    val apply=QuadBlockStateApply((0..5).flatMap { geometry.part(it,3,tier) },item.display,particle)
                    apply.load(context.textures)
                    val carrier=requireNotNull(ItemModel(display=item.display,textures=emptyMap(),elements=emptyList()).load(context.textures))
                    ItemModelContribution(carrier.decorated { apply.bake() },complete=false)
                })
            }
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
