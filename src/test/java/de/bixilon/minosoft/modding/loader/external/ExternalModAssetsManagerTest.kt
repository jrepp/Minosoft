/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExternalModAssetsManagerTest {
    @Test
    fun `namespaced locales join the common key space without losing original assets`() {
        withArchive(mapOf("assets/minecraft/lang/en_us.json" to "{\"item.minecraft.example\":\"Example\"}",
            "assets/example/lang/en_us.json" to "{\"container.example.machine\":\"Example Machine\"}")) { manager ->
            manager.load()
            val combined = manager[ResourceLocation.of("minecraft:lang/en_us.json")].use { ExternalModDiscovery.json.readTree(it) }
            assertEquals("Example", combined.path("item.minecraft.example").asText())
            assertEquals("Example Machine", combined.path("container.example.machine").asText())
            assertTrue(ResourceLocation.of("example:lang/en_us.json") in manager)
            manager.unload()
            assertFalse(manager.loaded)
            assertTrue(manager.list().isEmpty())
        }
    }

    @Test
    fun `invalid and duplicate locale entries roll back the loaded archive`() {
        for (json in listOf("{\"key\":12}", "{\"key\":\"one\",\"key\":\"two\"}", "{\"key\":{\"nested\":{\"deep\":true}}}")) {
            withArchive(mapOf("assets/example/lang/en_us.json" to json)) { manager ->
                assertFails { manager.load() }
                assertFalse(manager.loaded)
                assertTrue(manager.list().isEmpty())
            }
        }
    }

    private fun withArchive(entries: Map<String, String>, action: (ExternalModAssetsManager) -> Unit) {
        val path = Files.createTempFile("external-language-", ".jar")
        try {
            ZipOutputStream(Files.newOutputStream(path)).use { zip ->
                for ((name, value) in entries) {
                    zip.putNextEntry(ZipEntry(name)); zip.write(value.encodeToByteArray()); zip.closeEntry()
                }
            }
            val manager = ExternalModAssetsManager(path)
            try { action(manager) } finally { manager.unload() }
        } finally { Files.deleteIfExists(path) }
    }
}
