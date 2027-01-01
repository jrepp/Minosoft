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

class BoundedNetworkNbtTest {
    @Test
    fun `compound values preserve numbers and consume exactly their body`() {
        val bytes = OutByteBuffer().apply {
            writeByte(10)
            writeByte(3); writeShort(1); writeByte(120); writeInt(7)
            writeByte(0); writeByte(79)
        }.toArray()
        val buffer = InByteBuffer(bytes)
        assertEquals(mapOf("x" to 7), BoundedNetworkNbt.read(buffer))
        assertEquals(79, buffer.readUnsignedByte())
    }

    @Test
    fun `rejects duplicate keys deep recursion oversized arrays and nonfinite values`() {
        val duplicate = OutByteBuffer().apply {
            writeByte(10)
            repeat(2) { writeByte(3); writeShort(1); writeByte(120); writeInt(it) }
            writeByte(0)
        }.toArray()
        val deep = OutByteBuffer().apply {
            writeByte(10)
            repeat(40) { writeByte(10); writeShort(1); writeByte(120) }
            repeat(41) { writeByte(0) }
        }.toArray()
        val oversized = OutByteBuffer().apply { writeByte(12); writeInt(Int.MAX_VALUE) }.toArray()
        val negative = OutByteBuffer().apply { writeByte(7); writeInt(-1) }.toArray()
        val nonfinite = OutByteBuffer().apply { writeByte(6); writeDouble(Double.NaN) }.toArray()
        for (bytes in listOf(duplicate, deep, oversized, negative, nonfinite)) {
            assertFailsWith<IllegalArgumentException> { BoundedNetworkNbt.read(InByteBuffer(bytes)) }
        }
    }
}
