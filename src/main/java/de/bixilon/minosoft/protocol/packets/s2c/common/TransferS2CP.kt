/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package de.bixilon.minosoft.protocol.packets.s2c.common

import de.bixilon.minosoft.data.text.TextComponent
import de.bixilon.minosoft.modding.event.events.KickEvent
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.PlaySessionStates
import de.bixilon.minosoft.protocol.packets.s2c.PlayS2CPacket
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType

class TransferS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val host: String = buffer.readString()
    val port: Int = buffer.readVarInt()

    override fun handle(session: PlaySession) {
        // TODO: connect to the other server, keep the cookies and use the transfer intent in the handshake
        val reason = TextComponent("The server wants to transfer you to $host:$port, that is not supported yet.")
        session.events.fire(KickEvent(session, reason))
        session.terminate()
        session.state = PlaySessionStates.KICKED
        Log.log(LogMessageType.NETWORK, LogLevels.WARN) { reason }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Transfer (host=$host, port=$port)" }
    }
}
