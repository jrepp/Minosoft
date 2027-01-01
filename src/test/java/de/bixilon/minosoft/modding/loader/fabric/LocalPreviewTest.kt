/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LocalPreviewTest {
    @Test
    fun multiNamespacePalette() {
        val file = Files.createTempFile("preview", ".json")
        try {
            fun read(vararg ids: String): FabricWorldContent {
                val blocks = ids.joinToString(",") {
                    """{"id":"$it","light":11,"state":{"variants":{"facing=north":{},"facing=east":{}}}}"""
                }
                Files.writeString(file, """{"schema":1,"blocks":[$blocks]}""")
                return FabricWorldContentReader.readLocalPreview(file)
            }
            val content = read("second:lamp", "first:lamp")
            val snapshot = FabricRegistrySnapshot.of(content)
            snapshot.validate(content)
            assertEquals(4, snapshot.states.map { it.paletteId }.distinct().size)
            assertEquals("first:lamp", snapshot.entries.first().identifier)
            assertEquals(11, content.blocks.first().luminance)
            assertFailsWith<IllegalArgumentException> { read("minecraft:stone") }
            assertFailsWith<IllegalArgumentException> { read("test:lamp", "test:lamp") }
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
