/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.BakedFace
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.BakedModel
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.Shades
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContribution
import de.bixilon.minosoft.gui.rendering.models.item.ItemModelContributions
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import de.bixilon.minosoft.modding.api.ModRegistrationScope

/** Opaque source gear assemblies. Equipped armor, foil and exact entity lighting remain separate. */
object MekanismGearModels {
    internal data class Definition(val texture: String, val textureSize: Vec2f, val boxes: List<MekanismJavaBox>, val runner: Boolean = false)
    internal val definitions = mapOf(
        "scuba_tank" to Definition("scuba_set", Vec2f(128f,64f), MekanismGearParts.scubaTank),
        "free_runners" to Definition("free_runners", Vec2f(64f,32f), MekanismGearParts.freeRunners, true),
        "free_runners_armored" to Definition("free_runners", Vec2f(64f,32f), MekanismGearParts.freeRunners + MekanismGearParts.armoredFreeRunners, true),
        "flamethrower" to Definition("flamethrower", Vec2f(64f,64f), MekanismGearParts.flamethrower),
    )

    internal fun bake(normalized: List<MekanismJavaBox.Face>, texture: de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture, item: ItemModel): BakedModel {
        val faces = normalized.map { face ->
            val uv = face.uv.flatMap { texture.transformUV(it).let { point -> listOf(point.x,point.y) } }.toFloatArray()
            BakedFace(face.positions.flatMap { listOf(it.x,it.y,it.z) }.toFloatArray(), UnpackedUVArray(uv), Shades.NONE, -1, null, texture, ambientOcclusion = false)
        }.toTypedArray()
        return BakedModel(Array(Directions.SIZE) { if (it == 0) faces else emptyArray() }, arrayOfNulls(Directions.SIZE), item.display, texture)
    }

    fun register(owner: String): AutoCloseable {
        val scope = ModRegistrationScope()
        try {
            for ((name, definition) in definitions) {
                require(definition.boxes.size in 1..128)
                val normalized = definition.boxes.flatMap { it.faces(definition.textureSize, definition.runner) }
                scope.own(ItemModelContributions.register(owner, ResourceLocation.of("mekanism:$name")) { context, item ->
                    if (!item.builtinEntity || item.hasGeometry) return@register null
                    val texture = context.textures.static.create(ResourceLocation.of("mekanism:render/${definition.texture}.png"))
                    val prototype = requireNotNull(ItemModel(display = item.display, textures = null, elements = emptyList()).load(context.textures))
                    ItemModelContribution(prototype.decorated {
                        bake(normalized,texture,item)
                    }, complete = false)
                })
            }
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
