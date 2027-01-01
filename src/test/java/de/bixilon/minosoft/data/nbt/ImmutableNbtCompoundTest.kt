/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.nbt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImmutableNbtCompoundTest {
    @Test fun `producer and exported arrays cannot mutate retained typed compound`() {
        val bytes=byteArrayOf(1,2);val ints=intArrayOf(3,4);val longs=longArrayOf(5,6)
        val nested=mutableMapOf<String,Any>("bytes" to bytes,"ints" to ints,"longs" to longs)
        val raw=mutableMapOf<String,Any>("child" to nested)
        val compound=ImmutableNbtCompound(raw)
        bytes[0]=9;ints[0]=9;longs[0]=9;raw.clear();nested.clear()
        val expected=mapOf("child" to mapOf("bytes" to byteArrayOf(1,2),"ints" to intArrayOf(3,4),"longs" to longArrayOf(5,6)))
        assertTrue(compound.matches(expected));assertEquals(compound,ImmutableNbtCompound(expected))
        assertEquals(compound.hashCode(),ImmutableNbtCompound(expected).hashCode())
        val exported=compound.snapshot()["child"] as Map<*,*>
        (exported["bytes"] as ByteArray)[0]=7;(exported["ints"] as IntArray)[0]=7;(exported["longs"] as LongArray)[0]=7
        assertTrue(compound.matches(expected));assertFalse(compound.matches(mapOf("child" to exported)))
        assertFalse(ImmutableNbtCompound(mapOf("value" to byteArrayOf(1))).matches(mapOf("value" to listOf<Byte>(1))))
        assertFalse(ImmutableNbtCompound(mapOf("value" to 1)).matches(mapOf("value" to 1L)))
    }
    @Test fun `cyclic deep excessive and unsupported compounds reject before publication`() {
        val cyclic=mutableMapOf<String,Any>();cyclic["self"]=cyclic
        for(raw in listOf(cyclic,mapOf("bad" to Double.NaN),mapOf("bad" to Any()),mapOf("large" to "x".repeat(32_769)),mapOf("many" to IntArray(65_537)))) {
            assertFails { ImmutableNbtCompound(raw) }
        }
    }
}
