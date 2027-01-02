/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets

class AssetContributionsTest {

    @Test
    fun `decodes declared normalizers and item views`() {
        val json = """
            {"schema":1,"elementLighting":true,"compositeModels":true,"objModels":false,
             "itemViews":["forge_utilities:models/item/wrench.json","mekanism:models/item/meka_tool.json"]}
        """.trimIndent()
        val parsed = AssetContributions.decode(json.toByteArray(StandardCharsets.UTF_8))
        assertTrue(parsed.elementLighting)
        assertTrue(parsed.compositeModels)
        assertFalse(parsed.objModels)
        assertEquals(
            setOf(ResourceLocation.of("forge_utilities:models/item/wrench.json"), ResourceLocation.of("mekanism:models/item/meka_tool.json")),
            parsed.itemViews,
        )
        assertFalse(parsed.isEmpty)
    }

    @Test
    fun `empty object without schema is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { AssetContributions.decode("{}".toByteArray()) }
    }

    @Test
    fun `minimal manifest has empty contributions`() {
        val parsed = AssetContributions.decode("""{"schema":1}""".toByteArray())
        assertTrue(parsed.isEmpty)
        assertEquals(emptySet<ResourceLocation>(), parsed.itemViews)
    }

    @Test
    fun `rejects unknown schema, non-boolean fields, and malformed identifiers`() {
        assertThrows(IllegalArgumentException::class.java) { AssetContributions.decode("""{"schema":2}""".toByteArray()) }
        assertThrows(IllegalArgumentException::class.java) { AssetContributions.decode("""{"schema":1,"elementLighting":"yes"}""".toByteArray()) }
        assertThrows(IllegalArgumentException::class.java) { AssetContributions.decode("""{"schema":1,"itemViews":["Not A Location"]}""".toByteArray()) }
    }

    @Test
    fun `missing file reads as empty`() {
        assertEquals(AssetContributions.EMPTY, AssetContributions.readFile(java.nio.file.Path.of("/nonexistent/assets-contributions.json")))
    }
}
