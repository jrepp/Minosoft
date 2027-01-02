/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.util.json.Jackson
import de.bixilon.minosoft.modding.api.recipe.RecipeAliases
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContentForgeCompatibilityAdapterTest {
    @Test
    fun pairingNeedsMatchingExport() {
        fun pairs(id: String, version: String = "0.1.0", item: String = id) =
            ContentForgeCompatibilityAdapter.pairs(Jackson.MAPPER.readTree(
                """{"minecraft":"1.20.4","items":{"$item:one":1},"pairedModules":{"$id":{"version":"$version","sha256":"${"a".repeat(64)}"}}}"""
            ))
        assertEquals(12, ContentForgeCompatibilityAdapter.adapters.size)
        assertEquals(setOf("forge_utilities"), pairs("forge_utilities").keys)
        assertFailsWith<IllegalArgumentException> { pairs("forge_unknown") }
        assertFailsWith<IllegalArgumentException> { pairs("forge_utilities", "0.2.0") }
        assertFailsWith<IllegalArgumentException> { pairs("forge_utilities", item = "veilstone") }
    }

    @Test
    fun activationRequiresExactArtifactAndEntrypoints() {
        val file = Files.createTempFile("paired", ".jar")
        try {
            val bytes = """{"schemaVersion":1,"id":"forge_machinery","version":"0.1.0","environment":"*",
                "entrypoints":{"main":["forge.machinery.ForgeMachineryMod"]},"depends":{"minecraft":"1.20.4"}}""".toByteArray()
            JarOutputStream(Files.newOutputStream(file)).use {
                it.putNextEntry(JarEntry("fabric.mod.json"))
                it.write(bytes)
                it.putNextEntry(JarEntry("assets/forge_machinery/models/item/example.json"))
                it.write("{}".toByteArray())
            }
            val metadata = FabricMetadataReader.read(bytes.inputStream(), file.toString())
            val hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)))
            val adapter = ContentForgeCompatibilityAdapter(metadata.id) { mapOf(metadata.id to hash) }
            assertTrue(adapter.supports(metadata))
            assertFalse(ContentForgeCompatibilityAdapter(metadata.id) { emptyMap() }.supports(metadata))
            assertFalse(adapter.supports(metadata.copy(mixins = 1)))
            assertFalse(adapter.supports(metadata.copy(entrypoints = setOf("main", "client"))))
            assertFalse(adapter.supports(metadata.copy(nestedJarPaths = listOf("extra.jar"))))
            repeat(2) {
                FabricRegistrationScope().use { scope ->
                    adapter.activate(FabricModProbe(metadata, emptySet(), adapter), scope)
                    assertTrue(RecipeAliases.searchTokens(metadata.id).contains("@machinery"))
                }
                assertFalse(RecipeAliases.searchTokens(metadata.id).contains("@machinery"))
            }
            Files.write(file, byteArrayOf(1))
            assertFalse(adapter.supports(metadata))
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
