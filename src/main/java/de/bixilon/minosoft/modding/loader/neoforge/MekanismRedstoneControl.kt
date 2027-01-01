/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineRedstoneMode
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer

/** Pinned PacketGuiInteract INT envelope and GuiInteraction ordinals end at this source edge. */
internal object MekanismRedstoneControl {
    fun mode(value: Long): MachineRedstoneMode = when (value) {
        0L -> MachineRedstoneMode.IGNORED
        1L -> MachineRedstoneMode.HIGH
        2L -> MachineRedstoneMode.LOW
        3L -> MachineRedstoneMode.PULSE
        else -> throw IllegalArgumentException("Invalid Mekanism redstone mode: $value")
    }

    fun encode(session: PlaySession, position: BlockPosition, reverse: Boolean): ByteArray {
        require(session.version.name == "1.20.4") { "Unsupported machine command protocol." }
        return PlayOutByteBuffer(session).apply {
            writeVarInt(2)
            writeVarInt(if (reverse) 36 else 35)
            writeBlockPosition(position)
            writeVarInt(0)
        }.toArray()
    }
}
