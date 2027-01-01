/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import kotlin.test.*

class MekanismCableConnectionsTest {
    @Test fun `actual masks select raw acceptors but force transmitter links normal`() {
        val empty=MekanismCableConnections()
        assertContentEquals(empty.modes(),IntArray(6) { 3 })
        val raw=intArrayOf(1,2,3,0,1,2)
        val state=empty.update(mapOf("connections" to 12.toByte(),"acceptors" to 63.toByte(),"connection" to raw))
        raw[0]=3
        assertContentEquals(state.modes(),intArrayOf(1,2,0,0,1,2))
        assertContentEquals(empty.modes(),IntArray(6) { 3 })
        val changed=state.update(mapOf("acceptors" to 0))
        assertContentEquals(changed.modes(),intArrayOf(3,3,0,0,3,3))
        assertContentEquals(changed.visuals(),intArrayOf(4,4,0,0,5,5))
        val written=changed.write();(written["connection"] as IntArray)[2]=0
        assertEquals(changed.update(mapOf("connections" to 0,"acceptors" to 4)).modes()[2],3)
        assertEquals(state.update(mapOf("connection" to intArrayOf(-1))).modes()[0],3)
    }
    @Test fun `invalid candidate preserves accepted state and partial arrays preserve tail`() {
        val state=MekanismCableConnections().update(mapOf("acceptors" to 63,"connection" to intArrayOf(0,1,2,3,0,1)))
        val before=state.modes()
        for (tag in listOf(mapOf("connections" to 64),mapOf("connections" to -1),mapOf("connections" to .5),
            mapOf("acceptors" to Long.MAX_VALUE),mapOf("connection" to IntArray(7)),mapOf("connection" to listOf(0)))) {
            assertFailsWith<IllegalArgumentException> { state.update(tag) }
            assertContentEquals(state.modes(),before)
        }
        assertContentEquals(state.update(mapOf("connection" to intArrayOf(2))).modes(),intArrayOf(2,1,2,3,0,1))
    }
}
