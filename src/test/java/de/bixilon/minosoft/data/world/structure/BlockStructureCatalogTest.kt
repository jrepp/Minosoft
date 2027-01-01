/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.world.structure

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class BlockStructureCatalogTest {
    private val id=ResourceLocation.of("test:structure")
    private fun structure(size: Int=1)=BlockStructure(size,1,1,emptyList())
    @Test fun `snapshots stay immutable and conflicting source publication is transactional`() {
        val catalog=BlockStructureCatalog();val first=catalog.acquire("test:first");val other=catalog.acquire("test:other")
        val source=mutableMapOf(id to structure());first.replace(source);source.clear()
        val before=catalog.snapshot();assertEquals(before.structures.size,1)
        assertFails { (before.structures as MutableMap).clear() }
        assertFails { (before.structures.getValue(id).parts as MutableList).clear() }
        assertFails { other.replace(mapOf(id to structure(2))) }
        assertEquals(catalog.snapshot(),before)
        first.replace(emptyMap());other.replace(mapOf(id to structure(2)))
        assertEquals(before.structures.getValue(id).sizeX,1);assertEquals(catalog.snapshot().structures.getValue(id).sizeX,2)
        first.close();assertEquals(catalog.snapshot().structures.size,1)
        other.close();assertTrue(catalog.snapshot().structures.isEmpty())
    }
    @Test fun `old source handles cannot overwrite or clear a newer contribution`() {
        val catalog=BlockStructureCatalog();val old=catalog.acquire("test:source");old.replace(mapOf(id to structure()))
        val current=catalog.acquire("test:source");current.replace(mapOf(id to structure(2)))
        assertFails { old.replace(mapOf(id to structure(3))) }
        old.close();old.close();assertEquals(catalog.snapshot().structures.getValue(id).sizeX,2)
        current.close();assertTrue(catalog.snapshot().structures.isEmpty())
        assertFails { current.replace(mapOf(id to structure())) }
    }
    @Test fun `owner and template budgets release after close and invalid dimensions reject`() {
        val catalog=BlockStructureCatalog();val leases=List(32) { catalog.acquire("test:source$it") }
        assertFails { catalog.acquire("test:overflow") }
        leases.forEach(AutoCloseable::close)
        catalog.acquire("test:new").use { source ->
            assertFails { source.replace((0..256).associate { ResourceLocation.of("test:structure$it") to structure() }) }
            assertTrue(catalog.snapshot().structures.isEmpty())
        }
        for(size in listOf(-1,0,257)) assertFails { structure(size) }
    }
}
