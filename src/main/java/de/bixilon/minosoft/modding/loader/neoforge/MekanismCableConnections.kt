/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject

/** Source order DOWN, UP, NORTH, SOUTH, WEST, EAST; NORMAL/PUSH/PULL/NONE = 0/1/2/3. */
internal class MekanismCableConnections private constructor(private val transmitters: Int, private val acceptors: Int, private val raw: IntArray) {
    constructor() : this(0,0,IntArray(6))
    fun modes() = IntArray(6) { side ->
        val bit = 1 shl side
        if ((transmitters or acceptors) and bit == 0) 3 else if (transmitters and bit != 0) 0 else raw[side]
    }
    fun visuals(): IntArray {
        val modes = modes()
        return IntArray(6) { side ->
            if (modes[side] != 3) modes[side] else {
                val pairs = when (side) { 0,1 -> intArrayOf(2,3,5,4); 2,3 -> intArrayOf(1,0,5,4); else -> intArrayOf(1,0,2,3) }
                val a=modes[pairs[0]]!=3;val b=modes[pairs[1]]!=3;val c=modes[pairs[2]]!=3;val d=modes[pairs[3]]!=3
                if ((a||b)==(c||d)) 3 else if (a&&b) 4 else if (c&&d) 5 else 3
            }
        }
    }
    fun update(nbt: JsonObject): MekanismCableConnections {
        require(nbt.size <= 64)
        fun mask(name: String, previous: Int): Int = nbt[name]?.let {
            require(it is Byte || it is Short || it is Int || it is Long)
            (it as Number).toLong().also { value -> require(value in 0..63) }.toInt()
        } ?: previous
        val raw = nbt["connection"]?.let {
            require(it is IntArray && it.size <= 6)
            this.raw.copyOf().also { copy -> for (i in it.indices) copy[i] = Math.floorMod(it[i],4) }
        } ?: raw.copyOf()
        return MekanismCableConnections(mask("connections",transmitters),mask("acceptors",acceptors),raw)
    }
    fun write(): Map<String,Any> = mapOf("connections" to transmitters.toByte(),"acceptors" to acceptors.toByte(),"connection" to raw.copyOf())
}
