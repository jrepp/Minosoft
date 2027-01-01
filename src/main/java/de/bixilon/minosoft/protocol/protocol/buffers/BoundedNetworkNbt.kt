/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.protocol.protocol.buffers

/** Bounded unnamed network NBT for adapter codecs. All lengths are checked before allocation. */
object BoundedNetworkNbt {
    fun read(buffer: InByteBuffer): Any? = Reader(buffer).readRoot()

    private class Reader(val buffer: InByteBuffer) {
        private var elements = 0
        private val start = buffer.offset

        private fun budget(depth: Int) {
            require(depth <= 32 && ++elements <= 65_536 && buffer.offset - start <= 1_048_576) { "Network NBT exceeds its budget." }
        }

        private fun length(elementBytes: Int): Int {
            val count = buffer.readInt()
            require(count in 0..65_536 && count.toLong() * elementBytes <= buffer.size - buffer.offset) { "Invalid network NBT collection length." }
            require(elements.toLong() + count <= 65_536) { "Network NBT element budget exceeded." }
            elements += count
            return count
        }

        private fun string(): String {
            val bytes = buffer.readUnsignedShort()
            require(bytes <= 32_768 && bytes <= buffer.size - buffer.offset) { "Network NBT string exceeds its budget." }
            return buffer.readString(bytes)
        }

        fun readRoot(): Any? {
            val result = value(buffer.readUnsignedByte(), 0)
            require(buffer.offset - start <= 1_048_576) { "Network NBT exceeds one MiB." }
            return result
        }

        private fun value(type: Int, depth: Int): Any? {
            budget(depth)
            return when (type) {
                0 -> null
                1 -> buffer.readByte()
                2 -> buffer.readShort()
                3 -> buffer.readInt()
                4 -> buffer.readLong()
                5 -> buffer.readFloat().also { require(it.isFinite()) }
                6 -> buffer.readDouble().also { require(it.isFinite()) }
                7 -> buffer.readByteArray(length(1))
                8 -> string()
                9 -> {
                    val child = buffer.readUnsignedByte()
                    val count = length(1)
                    require(child in 1..12 || count == 0 && child == 0) { "Invalid NBT list type." }
                    List(count) { requireNotNull(value(child, depth + 1)) }
                }
                10 -> {
                    val result = linkedMapOf<String, Any>()
                    while (true) {
                        val child = buffer.readUnsignedByte()
                        if (child == 0) break
                        val name = string()
                        val item = requireNotNull(value(child, depth + 1))
                        require(result.putIfAbsent(name, item) == null) { "Duplicate NBT compound key." }
                    }
                    result.toMap()
                }
                11 -> IntArray(length(4)) { buffer.readInt() }
                12 -> LongArray(length(8)) { buffer.readLong() }
                else -> throw IllegalArgumentException("Unknown network NBT type: $type")
            }
        }
    }
}
