/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.debug

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.structure.BlockStructure
import de.bixilon.minosoft.data.world.structure.BlockStructureCatalog
import kotlin.test.*

class StructureCatalogDebugCaptureTest {
    @Test fun `native template inspection pages immutable descriptions and rejects unbounded or unknown request fields`() {
        val catalog = BlockStructureCatalog()
        catalog.acquire("test:structures").use { contribution ->
            contribution.replace((0..80).associate { ResourceLocation.of("test:structure_" + it.toString().padStart(3, '0')) to BlockStructure(1, 2, 3, emptyList()) })
            val snapshot = catalog.snapshot()
            val page = StructureCatalogDebugCapture.capture(snapshot, DebugJson.MAPPER.readTree("""{"offset":64,"limit":64}"""))
            assertEquals(page["returned"].intValue(),17); assertFalse(page["hasMore"].booleanValue())
            assertEquals(page["structures"][0]["id"].textValue(),"test:structure_064")
            assertEquals(page["structures"][0]["sizeY"].intValue(),2)
            for (request in listOf("[]","{\"offset\":-1}","{\"limit\":65}","{\"limit\":1.5}","{\"raw\":true}")) {
                assertFailsWith<DebugOperationException> { StructureCatalogDebugCapture.capture(snapshot, DebugJson.MAPPER.readTree(request)) }
            }
        }
        assertEquals(StructureCatalogDebugCapture.capture(catalog.snapshot(), DebugJson.MAPPER.createObjectNode())["total"].intValue(),0)
    }
}
