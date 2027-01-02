/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer

/** Original owner-only tile access-mode commands; the source authority acknowledges every change. */
internal object MekanismSecurityControl {
    fun encode(session: PlaySession, position: BlockPosition, reverse: Boolean): ByteArray {
        NeoForgeRelease.requireSupported(session.version.name)
        return PlayOutByteBuffer(session).apply {
            writeVarInt(2);writeVarInt(if(reverse) 31 else 30)
            writeBlockPosition(position);writeVarInt(0)
        }.toArray()
    }
}
