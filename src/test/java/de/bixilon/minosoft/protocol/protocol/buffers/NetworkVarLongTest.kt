/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.protocol.buffers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NetworkVarLongTest {
    @Test
    fun `preserves high bits signed extrema and following bytes`() {
        for (value in listOf(0L, 127L, 128L, 1L shl 40, Long.MAX_VALUE, Long.MIN_VALUE, -1L)) {
            val bytes = OutByteBuffer().apply { writeVarLong(value); writeByte(79) }.toArray()
            val buffer = InByteBuffer(bytes)
            assertEquals(value, NetworkVarLong.read(buffer))
            assertEquals(79, buffer.readUnsignedByte())
        }
    }

    @Test
    fun `rejects overflowing and unterminated tenth byte`() {
        for (last in listOf(2, 127, 128, 255)) {
            val bytes = ByteArray(10) { 0xFF.toByte() }.apply { this[9] = last.toByte() }
            assertFailsWith<IllegalArgumentException> { NetworkVarLong.read(InByteBuffer(bytes)) }
        }
    }
}
