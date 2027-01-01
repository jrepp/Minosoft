/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.protocol.protocol.buffers.NetworkVarLong
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import java.math.BigDecimal

/** Pinned unsigned whole part plus four decimal digits. */
internal object MekanismFloatingLongCodec {
    fun read(buffer: PlayInByteBuffer): BigDecimal {
        val integral = java.lang.Long.toUnsignedString(NetworkVarLong.read(buffer))
        val fraction = buffer.readShort().toInt()
        require(fraction in 0..9999) { "Invalid fixed-point energy fraction." }
        return BigDecimal(integral).add(BigDecimal.valueOf(fraction.toLong(), 4))
    }
}
