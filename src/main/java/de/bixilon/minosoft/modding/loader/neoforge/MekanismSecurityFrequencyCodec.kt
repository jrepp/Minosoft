/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineAccessMode
import de.bixilon.minosoft.data.container.machine.MachineAccessState
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Security-frequency tracker precedes the tile's security mode, redstone and energy trackers. */
internal object MekanismSecurityFrequencyCodec {
    fun read(buffer: PlayInByteBuffer): MachineAccessState? {
        val length = buffer.readVarInt()
        require(length in 1..65_536 && length <= buffer.size - buffer.offset) { "Invalid security record length." }
        val reader = NeoForgePayloadReader(buffer.readByteArray(length))
        if (!reader.boolean()) { reader.finish(); return null }
        if (!Mekanism21.active(buffer.session)) require(reader.string(64) == "Security") { "Unexpected security frequency name." }
        val owner = if (reader.boolean()) reader.uuid() else null
        val name = reader.string(152)
        require(name.length <= 38) { "Owner name exceeds upstream limit." }
        val mode = MachineAccessMode.entries[reader.count(2)]
        val override = reader.boolean()
        val trusted = List(reader.count(1024)) { reader.string(152).also { require(it.length <= 38) } }
        reader.finish()
        return MachineAccessState(owner, name, mode, override, trusted)
    }
}
