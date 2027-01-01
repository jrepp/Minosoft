/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.protocol.buffers

/** Ten-byte network VarLong retaining all 64 bits, including unsigned energy values. */
object NetworkVarLong {
    fun read(buffer: InByteBuffer): Long {
        var result = 0L
        for (index in 0 until 10) {
            val next = buffer.readUnsignedByte()
            require(index < 9 || next and 0xFE == 0) { "Network VarLong exceeds 64 bits." }
            result = result or ((next and 0x7F).toLong() shl (index * 7))
            if (next and 0x80 == 0) return result
        }
        throw IllegalArgumentException("Network VarLong exceeds ten bytes.")
    }
}
