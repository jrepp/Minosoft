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
import java.math.BigInteger

/** The original unsigned 64-bit whole plus four decimal digits, confined to this adapter. */
internal object MekanismEnergyDemandControl {
    val MAXIMUM = BigInteger("184467440737095516159999")
    private val SCALE = BigInteger.valueOf(10000)
    fun encode(session: PlaySession, position: BlockPosition, amount: BigInteger): ByteArray {
        NeoForgeRelease.requireSupported(session.version.name)
        require(amount.signum() >= 0 && amount <= MAXIMUM)
        return PlayOutByteBuffer(session).apply {
            writeVarInt(2) // Original GuiEnergyValue.ENERGY_USAGE.
            writeBlockPosition(position)
            var whole = amount.divide(SCALE).toLong()
            do {
                val next = (whole and 127L).toInt()
                whole = whole ushr 7
                writeByte(next or if (whole != 0L) 128 else 0)
            } while (whole != 0L)
            if (!Mekanism21.active(session)) writeShort(amount.remainder(SCALE).toInt()) // 10.7 has whole Joules only
        }.toArray()
    }
}
