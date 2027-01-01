/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class RemoteRegistryCatalogReaderTest {
    @Test
    fun `catalog preserves authoritative state IDs default state and property schema`() {
        val catalog = RemoteRegistryCatalogReader.decode(fixture.toByteArray())
        assertEquals("1.20.4", catalog.minecraft)
        assertEquals(64, catalog.fingerprint.length)
        val content = catalog.externalContent()
        val machine = content.blocks.single()
        assertEquals("test:machine", machine.id)
        assertEquals(mapOf("active" to listOf("true", "false")), machine.blockProperties)
        assertEquals(mapOf("active" to "false"), machine.defaultProperties)
        assertEquals(listOf(1, 2), catalog.blocks[1].states.map { it.networkId })
    }

    @Test
    fun `duplicate identifiers states malformed defaults gaps and unsupported versions reject`() {
        val invalid = listOf(
            fixture.replace("\"schema\":1", "\"schema\":2"),
            fixture.replace("\"test:machine\":1", "\"test:machine\":0"),
            fixture.replace("\"networkId\":2", "\"networkId\":1"),
            fixture.replace("\"networkId\":2", "\"networkId\":3"),
            fixture.replace("\"defaultState\":2", "\"defaultState\":0"),
            fixture.replace("\"defaultState\":2", "\"unknownDefault\":2"),
            fixture.replace("\"active\":\"false\"", "\"active\":\"true\""),
            fixture.replace("\"loader\":\"fixture\"", "\"loader\":\"fixture\",\"loader\":\"duplicate\""),
        )
        for (value in invalid) assertFails { RemoteRegistryCatalogReader.decode(value.toByteArray()) }
        assertFails { RemoteRegistryCatalogReader.decode(ByteArray(RemoteRegistryCatalogReader.MAX_BYTES + 1)) }
    }

    private val fixture = """
        {"schema":1,"minecraft":"1.20.4","loader":"fixture","loaderVersion":"1",
         "mods":{"example":"1"},"registries":{
         "minecraft:block":{"minecraft:air":0,"test:machine":1},
         "minecraft:item":{"minecraft:air":0,"test:machine":1}},
         "blocks":[{"id":"minecraft:air","defaultState":0,"states":[{"networkId":0,"properties":{}}]},
         {"id":"test:machine","defaultState":2,"states":[
         {"networkId":1,"properties":{"active":"true"}},
         {"networkId":2,"properties":{"active":"false"}}]}]}
    """.trimIndent()
}
