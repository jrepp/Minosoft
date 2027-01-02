/*
 * Minosoft
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.protocol.packets.c2s.play.recipe

import de.bixilon.minosoft.protocol.packets.c2s.PlayC2SPacket
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType

class CraftingRecipeC2SP @JvmOverloads constructor(
    val containerId: Int,
    val recipe: Recipe,
    val all: Boolean = false,
    private val identifier: de.bixilon.minosoft.data.registries.identified.ResourceLocation? = null,
) : PlayC2SPacket {

    override fun write(buffer: PlayOutByteBuffer) {
        val recipes = buffer.session.registries.recipes
        buffer.writeByte(containerId)
        if (buffer.versionId < ProtocolVersions.V_17W47A) {
            buffer.writeVarInt(recipes.getId(recipe))
        } else {
            buffer.writeResourceLocation(identifier ?: requireNotNull(recipes.getResourceLocation(recipe)))
        }
        buffer.writeBoolean(all)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Crafting recipe request (containerId=$containerId, recipe=$recipe, all=$all)" }
    }
}
