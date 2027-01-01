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

package de.bixilon.minosoft.protocol.packets.s2c.configuration

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.s2c.PlayS2CPacket
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions.V_1_21_1
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType

class RegistriesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val registries = if (buffer.versionId >= V_1_21_1) buffer.readSingleRegistry() else buffer.readNBT().nullCast<JsonObject>()

    /**
     * Since 1.20.5 there is one packet per registry. The document has the form of the older, combined one.
     */
    private fun PlayInByteBuffer.readSingleRegistry(): JsonObject {
        val registry = readResourceLocation().toString()
        val count = readVarInt()
        require(count in 0..65_536) { "Invalid registry size: $count" }
        val entries = (0 until count).map { id ->
            val entry: MutableMap<String, Any> = mutableMapOf("name" to readResourceLocation().toString(), "id" to id)
            if (readBoolean()) {
                readNBT()?.let { entry["element"] = it }
            }
            entry
        }
        return mapOf(registry to mapOf("type" to registry, "value" to entries))
    }

    override fun handle(session: PlaySession) {
        registries?.let { data ->
            require(data.size<=256) { "Too many synchronized registry documents" }
            val unclaimed=data.filter { (name,value) ->
                require(name.length<=256)
                !de.bixilon.minosoft.protocol.network.session.play.channel.SyncedRegistryDataHandlers.handle(session,
                    de.bixilon.minosoft.data.registries.identified.ResourceLocation.of(name),value)
            }
            session.registries.updateNbt(session.version,unclaimed)
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Registries (size=${registries?.size})" }
    }
}
