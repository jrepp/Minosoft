/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.protocol.packets.s2c.play.recipes

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.s2c.PlayS2CPacket
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions.V_19W03A
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions.V_1_21_1
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.RecipeSerializerIds
import de.bixilon.minosoft.recipes.RecipeTreeBudget
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.RecipeFactories
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType

class RecipesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val recipes: Map<ResourceLocation, Recipe>

    init {
        val recipes: MutableMap<ResourceLocation, Recipe> = mutableMapOf()
        val count = buffer.readVarInt()
        require(count in 0..65_536) { "Invalid synchronized recipe count: $count" }
        var descriptions=0
        val names = buffer.session.registries.remoteRegistryIds?.resources?.get("minecraft:recipe_serializer")
        for (i in 0 until count) {
            val id: ResourceLocation
            val type: ResourceLocation
            if (buffer.versionId >= V_1_21_1) {
                id = buffer.readResourceLocation()
                type = RecipeSerializerIds[buffer.readVarInt(), names]
            } else if (buffer.versionId >= V_19W03A) {
                type = buffer.readResourceLocation()
                id = buffer.readResourceLocation()
            } else {
                id = buffer.readResourceLocation()
                type = buffer.readResourceLocation()
            }
            val factory = RecipeFactories[type]
            val recipe = ExternalRecipeDecoders.registry.decodeNamed(type, id, buffer) ?: factory?.build(buffer)
            requireNotNull(recipe) { "Unsupported recipe serializer $type for $id; its unframed body cannot be skipped." }
            descriptions+=RecipeTreeBudget.count(recipe,65_536-descriptions)
            require(recipes.putIfAbsent(id, recipe) == null) { "Duplicate synchronized recipe: $id" }
        }
        this.recipes = recipes
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipes (count=${recipes.size})" }
        } else {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipes (recipes=$recipes)" }
        }
    }

    override fun handle(session: PlaySession) {
        de.bixilon.minosoft.recipes.ExternalRecipeContributions.registry.merge(session,session.registries.recipes.candidate(recipes))
        for ((identifier, recipe) in recipes) {
            session.registries.recipes.add(null, identifier, recipe)
        }
        session.registries.recipes.bindContributions {de.bixilon.minosoft.recipes.ExternalRecipeContributions.registry.snapshot(session)}
    }
}
