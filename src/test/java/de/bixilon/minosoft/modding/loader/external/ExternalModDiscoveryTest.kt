/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import de.bixilon.minosoft.modding.api.ExternalModFormat
import de.bixilon.minosoft.modding.api.ModSide
import de.bixilon.minosoft.modding.loader.neoforge.NeoForgeMetadataReader
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExternalModDiscoveryTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `large signed manifests retain bounded main version metadata for root and nested mods`() {
        val main = "Manifest-Version: 1.0\r\nImplementation-Version: 10.5.\r\n 20\r\n\r\n"
        val signatures = "Name: ignored-resource\r\nSHA-256-Digest: " + "x".repeat(ExternalModDiscovery.MAX_METADATA_BYTES + 1) + "\r\n\r\n"
        val metadata = neoforge().replace("10.5.20", "\${file.jarVersion}").toByteArray()
        val path = jar(mapOf("META-INF/mods.toml" to metadata, "META-INF/MANIFEST.MF" to (main + signatures).toByteArray()))
        assertEquals("10.5.20", ExternalModDiscovery.inspect(path).mods.single().version)
        val parent = jar(mapOf("fabric.mod.json" to """{"schemaVersion":1,"id":"parent","version":"1","jars":[{"file":"nested.jar"}]}""".toByteArray(), "nested.jar" to Files.readAllBytes(path)))
        assertEquals("10.5.20", ExternalModDiscovery.inspect(parent).nested.single().mods.single().version)
        val oversized = jar(mapOf("META-INF/mods.toml" to metadata, "META-INF/MANIFEST.MF" to ("Manifest-Version: 1.0\nLong: " + "x".repeat(ExternalModDiscovery.MAX_METADATA_BYTES)).toByteArray()))
        assertFailsWith<IllegalArgumentException> { ExternalModDiscovery.inspect(oversized) }
    }

    @Test
    fun `Mekanism metadata preserves embedded version and NeoForge requirements`() {
        val path = jar(mapOf("META-INF/mods.toml" to neoforge().toByteArray()))
        val artifact = ExternalModDiscovery.inspect(path)
        assertEquals(ExternalModFormat.NEOFORGE, artifact.format)
        assertEquals(sha256(Files.readAllBytes(path)), artifact.sha256)
        val mod = artifact.mods.single()
        assertEquals("mekanism", mod.id)
        assertEquals("10.5.20", mod.version)
        assertEquals("javafml", mod.loader)
        assertTrue(mod.loaderVersions.accepts("2"))
        assertFalse(mod.loaderVersions.accepts("1"))
        assertEquals(emptyList(), ExternalModDependencies.validate(artifact.descriptors(), platform, ModSide.CLIENT))
        val issues = ExternalModDependencies.validate(artifact.descriptors(), platform + ("neoforge" to "20.4.222"), ModSide.CLIENT)
        assertEquals("neoforge", issues.single().dependency)
        assertEquals(ModIssueSeverity.ERROR, issues.single().severity)
    }

    @Test
    fun `NeoForge addon can declare its loader transitively using typed required dependency`() {
        val metadata = """
            modLoader="javafml"
            loaderVersion="[2,)"
            [[mods]]
            modId="mekanismgenerators"
            version="10.5.20"
            [[dependencies.mekanismgenerators]]
            modId="mekanism"
            type="required"
            versionRange="[10.5.20]"
            ordering="AFTER"
            side="BOTH"
        """.trimIndent()
        val addon = ExternalModDiscovery.inspect(jar(mapOf("META-INF/mods.toml" to metadata.toByteArray())))
        val core = ExternalModDiscovery.inspect(jar(mapOf("META-INF/mods.toml" to neoforge().toByteArray())))
        assertEquals(ExternalModFormat.NEOFORGE, addon.format)
        assertTrue(ExternalModDependencies.validate(core.descriptors() + addon.descriptors(), platform, ModSide.CLIENT).isEmpty())
        assertTrue(ExternalModDependencies.validate(addon.descriptors(), platform, ModSide.CLIENT).any { it.dependency == "mekanism" })
        assertFails { ExternalModDiscovery.inspect(jar(mapOf("META-INF/mods.toml" to metadata.replace("type=\"required\"", "mandatory=true").toByteArray()))) }
    }

    @Test
    fun `Fabric and native artifacts enter the same descriptor inventory`() {
        val fabric = ExternalModDiscovery.inspect(jar(mapOf("fabric.mod.json" to """
            {"schemaVersion":1,"id":"sample_mod","version":"1.2.3","environment":"client",
             "depends":{"minecraft":["~1.20.4","~1.21"]},"provides":["sample_alias"]}
        """.toByteArray())))
        val mod = fabric.mods.single()
        assertEquals(ExternalModFormat.FABRIC, mod.provenance.format)
        assertEquals(ModSide.CLIENT, mod.side)
        assertTrue(mod.dependencies.single().versions.accepts("1.20.4"))
        assertTrue(mod.dependencies.single().versions.accepts("1.21.2"))
        assertFalse(mod.dependencies.single().versions.accepts("1.19.4"))
        assertEquals(setOf("sample_alias"), mod.provides)
        assertTrue(ExternalModDependencies.validate(fabric.descriptors(), mapOf("minecraft" to "1.20.4", "fabricloader" to "0.19.3"), ModSide.CLIENT).isEmpty())
        assertTrue(ExternalModDependencies.validate(fabric.descriptors(), emptyMap(), ModSide.SERVER).isEmpty())

        val native = ExternalModDiscovery.inspect(jar(mapOf("manifest.json" to
            """{"name":"bug_gun","version":"1.0.0","main":"example.BugGun"}""".toByteArray())))
        assertEquals(ExternalModFormat.NATIVE, native.format)
        assertEquals("bug_gun", native.mods.single().id)
        assertEquals("minosoft", native.mods.single().loader)
    }

    @Test
    fun `nested mod and library hashes are retained independently`() {
        val child = zip(mapOf("fabric.mod.json" to """{"schemaVersion":1,"id":"child_mod","version":"2"}""".toByteArray()))
        val library = zip(mapOf("library.txt" to "library".toByteArray()))
        val artifact = ExternalModDiscovery.inspect(jar(mapOf(
            "META-INF/mods.toml" to neoforge().toByteArray(),
            "META-INF/jarjar/metadata.json" to """{"jars":[{"path":"META-INF/jarjar/child.jar"},{"path":"META-INF/jarjar/library.jar"}]}""".toByteArray(),
            "META-INF/jarjar/child.jar" to child, "META-INF/jarjar/library.jar" to library,
        )))
        assertEquals(3, artifact.artifacts().size)
        assertEquals(listOf("mekanism", "child_mod"), artifact.descriptors().map { it.id })
        assertEquals(sha256(child), artifact.nested[0].sha256)
        assertEquals(sha256(library), artifact.nested[1].sha256)
        assertEquals(null, artifact.nested[1].format)
    }

    @Test
    fun `NeoForge manifest version expansion is explicit and requires manifest`() {
        val metadata = neoforge().replace("version=\"10.5.20\"", "version=\"\${file.jarVersion}\"")
        assertFailsWith<IllegalArgumentException> { ExternalModDiscovery.inspect(jar(mapOf("META-INF/mods.toml" to metadata.toByteArray()))) }
        val artifact = ExternalModDiscovery.inspect(jar(mapOf(
            "META-INF/mods.toml" to metadata.toByteArray(),
            "META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\r\nImplementation-Version: 10.5.20.41\r\n\r\n".toByteArray(),
        )))
        assertEquals("10.5.20.41", artifact.mods.single().version)
    }

    @Test
    fun `classic Forge ambiguous formats and duplicate IDs are rejected`() {
        assertFails { ExternalModDiscovery.inspect(jar(mapOf("META-INF/mods.toml" to neoforge().replace("modId=\"neoforge\"", "modId=\"forge\"").toByteArray()))) }
        assertFails { ExternalModDiscovery.inspect(jar(mapOf("META-INF/mods.toml" to neoforge().toByteArray(), "fabric.mod.json" to "{}".toByteArray()))) }
        val child = zip(mapOf("META-INF/mods.toml" to neoforge().toByteArray()))
        assertFails { ExternalModDiscovery.inspect(jar(mapOf(
            "META-INF/mods.toml" to neoforge().toByteArray(),
            "META-INF/jarjar/metadata.json" to """{"jars":[{"path":"child.jar"}]}""".toByteArray(), "child.jar" to child,
        ))) }
    }

    @Test
    fun `unsafe missing and malformed nested artifacts fail before activation`() {
        for ((path, contents) in listOf("../child.jar" to zip(emptyMap()), "child.jar" to "not a zip".toByteArray(), "empty.jar" to byteArrayOf(0x50, 0x4B, 5, 6))) {
            assertFails { ExternalModDiscovery.inspect(jar(mapOf(
                "fabric.mod.json" to """{"schemaVersion":1,"id":"test_mod","version":"1","jars":[{"file":"$path"}]}""".toByteArray(), path to contents,
            ))) }
        }
        assertFails { ExternalModDiscovery.inspect(jar(mapOf(
            "META-INF/mods.toml" to neoforge().toByteArray(),
            "META-INF/jarjar/metadata.json" to """{"jars":[{"path":"missing.jar"}]}""".toByteArray(),
        ))) }
    }

    @Test
    fun `oversized deeply nested duplicate and malformed metadata are rejected`() {
        val invalid = listOf(
            ByteArray(NeoForgeMetadataReader.MAX_METADATA_BYTES + 1),
            (neoforge() + "\nnoise=" + "[".repeat(40) + "0" + "]".repeat(40)).toByteArray(),
            neoforge().replace("modLoader=\"javafml\"", "modLoader=\"javafml\"\nmodLoader=\"other\"").toByteArray(),
            neoforge().replace("type=\"required\"", "type=\"unknown\"").toByteArray(),
            neoforge().replace("side=\"BOTH\"", "side=\"ALIEN\"").toByteArray(),
            neoforge().replace("[20.4.223,)", "[broken").toByteArray(),
        )
        for (bytes in invalid) {
            assertFails { ExternalModDiscovery.inspect(jar(mapOf("META-INF/mods.toml" to bytes))) }
        }
    }

    @Test
    fun `nested recursion is bounded`() {
        var bytes = zip(mapOf("fabric.mod.json" to """{"schemaVersion":1,"id":"leaf_mod","version":"1"}""".toByteArray()))
        repeat(ExternalModDiscovery.MAX_DEPTH + 1) { depth ->
            bytes = zip(mapOf(
                "fabric.mod.json" to """{"schemaVersion":1,"id":"nested_$depth","version":"1","jars":[{"file":"child.jar"}]}""".toByteArray(),
                "child.jar" to bytes,
            ))
        }
        val path = Files.createTempFile(directory, "deep-", ".jar")
        Files.write(path, bytes)
        assertFails { ExternalModDiscovery.inspect(path) }
    }

    @Test
    fun `optional NeoForge and recommended Fabric dependencies retain different severity`() {
        val neo = ExternalModDiscovery.inspect(jar(mapOf("META-INF/mods.toml" to (neoforge() + """

            [[dependencies.mekanism]]
            modId="emi"
            type="optional"
            versionRange="[1.1.4,)"
            side="CLIENT"
        """).toByteArray()))).descriptors()
        assertTrue(ExternalModDependencies.validate(neo, platform, ModSide.CLIENT).isEmpty())
        assertEquals(ModIssueSeverity.ERROR, ExternalModDependencies.validate(neo, platform + ("emi" to "1.0"), ModSide.CLIENT).single().severity)
        assertTrue(ExternalModDependencies.validate(neo, platform + ("emi" to "1.0"), ModSide.SERVER).isEmpty())
        val fabric = ExternalModDiscovery.inspect(jar(mapOf("fabric.mod.json" to """
            {"schemaVersion":1,"id":"test_mod","version":"1","recommends":{"emi":">=1.1.4"}}
        """.toByteArray()))).descriptors()
        assertEquals(ModIssueSeverity.WARNING, ExternalModDependencies.validate(fabric, mapOf("fabricloader" to "0.19.3"), ModSide.CLIENT).single().severity)
        assertFailsWith<IllegalArgumentException> { ExternalModDependencies.validate(neo, platform + ("mekanism" to "10.5.20"), ModSide.CLIENT) }
    }

    @Test
    fun `inspection publishes a report atomically and does not overwrite it on invalid input`() {
        val path = jar(mapOf("META-INF/mods.toml" to neoforge().toByteArray()))
        val output = directory.resolve("inspection.json")
        ExternalModInspectCli.main(arrayOf(path.toString(), output.toString()))
        val before = Files.readString(output)
        assertEquals("not-attempted", ExternalModDiscovery.json.readTree(before).path("activation").textValue())
        assertFails { ExternalModInspectCli.main(arrayOf(jar(emptyMap()).toString(), output.toString())) }
        assertEquals(before, Files.readString(output))
        assertFails { ExternalModInspectCli.main(arrayOf(path.toString(), path.toString())) }
    }

    private fun jar(entries: Map<String, ByteArray>): Path = Files.createTempFile(directory, "mod-", ".jar").also { Files.write(it, zip(entries)) }

    private fun zip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().use { bytes ->
        JarOutputStream(bytes).use { jar ->
            for ((name, contents) in entries) {
                jar.putNextEntry(JarEntry(name))
                jar.write(contents)
                jar.closeEntry()
            }
        }
        bytes.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun neoforge(): String = """
        modLoader="javafml"
        loaderVersion="[2,)"
        license="MIT"
        [[mods]]
        modId="mekanism"
        version="10.5.20"
        displayName="Mekanism"
        [[dependencies.mekanism]]
        modId="minecraft"
        type="required"
        versionRange="[1.20.4]"
        side="BOTH"
        [[dependencies.mekanism]]
        modId="neoforge"
        type="required"
        versionRange="[20.4.223,)"
        side="BOTH"
    """.trimIndent()

    private val platform = mapOf("javafml" to "2", "neoforge" to "20.4.253", "minecraft" to "1.20.4")
}
