/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.nbt

/** Immutable bounded NBT compound; arrays retain their tag kinds and snapshots are detached. */
class ImmutableNbtCompound(nbt: Map<String,Any>) {
    private data class ArrayValue(val kind: String,val elements: List<Any>)
    private val value=Freeze().copy(nbt,0)
    fun matches(nbt: Map<String,Any>?): Boolean = nbt!=null && value==Freeze().copy(nbt,0)
    override fun equals(other: Any?) = other is ImmutableNbtCompound && value==other.value
    override fun hashCode() = value.hashCode()
    fun snapshot(): Map<String,Any> {
        fun thaw(value: Any): Any = when(value) {
            is ArrayValue -> when(value.kind) {
                "byte" -> value.elements.map { it as Byte }.toByteArray()
                "int" -> value.elements.map { it as Int }.toIntArray()
                "long" -> value.elements.map { it as Long }.toLongArray()
                else -> error("Unknown frozen NBT array kind")
            }
            is Map<*,*> -> value.entries.associate { (key,child) -> key as String to thaw(requireNotNull(child)) }
            is List<*> -> value.map { thaw(requireNotNull(it)) }
            else -> value
        }
        val compound=value as Map<*,*>
        return compound.entries.associate { (key,child) -> key as String to thaw(requireNotNull(child)) }
    }
    private class Freeze {
        private var nodes=0
        private var bytes=0L
        private fun charge(count: Int) { bytes+=count;require(bytes<=1_048_576) { "NBT compound exceeds one MiB." } }
        fun copy(value: Any,depth: Int): Any {
            require(depth<=32 && ++nodes<=65_536) { "NBT compound complexity exceeds its budget." };charge(8)
            return when(value) {
                is String -> { require(value.length<=32_768);charge(value.length*3);value }
                is Byte,is Short,is Int,is Long -> value
                is Float -> value.also { require(it.isFinite()) }
                is Double -> value.also { require(it.isFinite()) }
                is Map<*,*> -> {
                    require(value.size<=65_536-nodes)
                    value.entries.associate { (key,child) ->
                        require(key is String && key.length<=32_768 && child!=null);charge(key.length*3)
                        key to copy(child,depth+1)
                    }
                }
                is List<*> -> { require(value.size<=65_536-nodes);value.map { requireNotNull(it);copy(it,depth+1) } }
                is ByteArray -> { require(value.size<=65_536-nodes);ArrayValue("byte",value.map { copy(it,depth+1) }) }
                is IntArray -> { require(value.size<=65_536-nodes);ArrayValue("int",value.map { copy(it,depth+1) }) }
                is LongArray -> { require(value.size<=65_536-nodes);ArrayValue("long",value.map { copy(it,depth+1) }) }
                else -> throw IllegalArgumentException("Unsupported NBT compound value.")
            }
        }
    }
}
