/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.content

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RemoteRegistryIdsTest {
    private val block=mapOf("minecraft:air" to 0,"minecraft:stone" to 1)
    private val items=mapOf("minecraft:iron_ingot" to 0,"minecraft:gold_ingot" to 1)
    private val catalog=RemoteRegistryCatalog("1.20.4","fixture","1",emptyMap(),mapOf("minecraft:block" to block,"minecraft:item" to items),emptyList(),"fixture")

    @Test fun `session snapshots freeze forward and inverse IDs without replacing logical content`() {
        val changed=items.entries.associate { it.key to 1-it.value }.toMutableMap()
        val candidate=RemoteRegistryIds.prepare(catalog,mapOf("minecraft:item" to changed))
        changed.clear()
        assertEquals(candidate.entries.getValue("minecraft:item")["minecraft:gold_ingot"],0)
        assertEquals(candidate.resources.getValue("minecraft:item")[0],ResourceLocation.of("minecraft:gold_ingot"))
        assertEquals(RemoteRegistryIds.prepare(catalog).entries["minecraft:item"],items)
        assertThrows(UnsupportedOperationException::class.java) { (candidate.entries as MutableMap).clear() }
        assertThrows(UnsupportedOperationException::class.java) { (candidate.entries.getValue("minecraft:item") as MutableMap).clear() }
        assertThrows(UnsupportedOperationException::class.java) { (candidate.resources.getValue("minecraft:item") as MutableMap).clear() }
    }
    @Test fun `unknown identities duplicate IDs and block palette reorder reject before publication`() {
        val invalid=listOf(mapOf("fixture:unknown" to items),mapOf("minecraft:item" to mapOf("minecraft:iron_ingot" to 0)),
            mapOf("minecraft:item" to mapOf("minecraft:iron_ingot" to 0,"minecraft:gold_ingot" to 0)),
            mapOf("minecraft:item" to mapOf("minecraft:iron_ingot" to 0,"minecraft:gold_ingot" to 2)),
            mapOf("minecraft:item" to mapOf("minecraft:iron_ingot" to 0,"minecraft:copper_ingot" to 1)),
            mapOf("minecraft:block" to mapOf("minecraft:air" to 1,"minecraft:stone" to 0)))
        for(values in invalid) assertThrows(IllegalArgumentException::class.java) { RemoteRegistryIds.prepare(catalog,values) }
        assertEquals(RemoteRegistryIds.prepare(catalog).entries["minecraft:item"],items)
    }
}
