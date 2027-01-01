/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.databind.json.JsonMapper
import de.bixilon.minosoft.modding.api.ExternalModArtifact
import de.bixilon.minosoft.modding.api.ExternalModDescriptor
import de.bixilon.minosoft.modding.api.ExternalModFormat
import de.bixilon.minosoft.modding.api.ModProvenance
import de.bixilon.minosoft.modding.api.ModSide
import de.bixilon.minosoft.modding.loader.fabric.FabricDescriptorAdapter
import de.bixilon.minosoft.modding.loader.fabric.FabricMetadataReader
import de.bixilon.minosoft.modding.loader.mod.manifest.ModManifest
import de.bixilon.minosoft.modding.loader.neoforge.NeoForgeMetadataReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.jar.Manifest
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/** Metadata inspection only: no classloader, entrypoint execution or activation. */
object ExternalModDiscovery {
    const val MAX_ARTIFACT_BYTES = 256L * 1024 * 1024
    const val MAX_METADATA_BYTES = 1024 * 1024
    const val MAX_NESTED_BYTES = 32 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 128L * 1024 * 1024
    const val MAX_DEPTH = 8
    const val MAX_ARTIFACTS = 256
    const val MAX_ENTRIES = 50_000

    internal val json = JsonMapper.builder().build().apply {
        factory.setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).maxStringLength(16_384).maxNumberLength(128).build())
    }
    private val metadataNames = setOf("manifest.json", "fabric.mod.json", "META-INF/mods.toml", "META-INF/neoforge.mods.toml", "META-INF/jarjar/metadata.json", "META-INF/MANIFEST.MF")

    fun inspect(path: Path): ExternalModArtifact {
        require(Files.isRegularFile(path)) { "Mod artifact is not a file: $path" }
        require(Files.size(path) <= MAX_ARTIFACT_BYTES) { "Mod artifact exceeds $MAX_ARTIFACT_BYTES bytes: $path" }
        val source = path.toAbsolutePath().normalize().toString()
        val sha256 = Files.newInputStream(path).use { digest(it) }
        val budget = Budget()
        val artifact = ZipFile(path.toFile()).use { zip ->
            val names = linkedSetOf<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                require(names.size < MAX_ENTRIES) { "Mod artifact exceeds $MAX_ENTRIES ZIP entries: $source" }
                require(names.add(entry.name)) { "Duplicate ZIP entry: $source!/${entry.name}" }
            }
            archive(source, sha256, names, 0, budget) { name, limit ->
                zip.getEntry(name)?.let { entry -> zip.getInputStream(entry).use { if (name == "META-INF/MANIFEST.MF") JarManifestMetadata.mainSection(it, limit) else bounded(it, limit, "$source!/$name") } }
            }
        }
        require(artifact.mods.isNotEmpty()) { "No supported mod metadata in $source" }
        val ids = artifact.descriptors().map { it.id }
        require(ids.distinct().size == ids.size) { "Duplicate mod IDs across artifact tree: $source" }
        return artifact
    }

    private fun archive(source: String, sha256: String, names: Set<String>, depth: Int, budget: Budget, read: (String, Int) -> ByteArray?): ExternalModArtifact {
        budget.enter(depth)
        fun metadata(name: String): ByteArray? = read(name, minOf(MAX_METADATA_BYTES.toLong(), budget.remaining).toInt())?.also { budget.consume(it.size) }
        val formats = buildList {
            if ("manifest.json" in names) add(ExternalModFormat.NATIVE)
            if ("fabric.mod.json" in names) add(ExternalModFormat.FABRIC)
            if ("META-INF/mods.toml" in names || "META-INF/neoforge.mods.toml" in names) add(ExternalModFormat.NEOFORGE)
        }
        require(formats.size <= 1) { "Ambiguous mod formats in $source: $formats" }
        val format = formats.singleOrNull()
        val nestedPaths = mutableListOf<String>()
        val mods = when (format) {
            ExternalModFormat.FABRIC -> {
                val bytes = requireNotNull(metadata("fabric.mod.json"))
                json.readTree(bytes) // Apply the shared structural bounds before the existing reader.
                val fabric = FabricMetadataReader.read(ByteArrayInputStream(bytes), source)
                nestedPaths.addAll(fabric.nestedJarPaths)
                listOf(FabricDescriptorAdapter.normalize(fabric, sha256))
            }
            ExternalModFormat.NEOFORGE -> {
                val modern = "META-INF/neoforge.mods.toml" in names
                require(!modern || "META-INF/mods.toml" !in names) { "Ambiguous NeoForge metadata in $source" }
                val manifestVersion = metadata("META-INF/MANIFEST.MF")?.let { Manifest(ByteArrayInputStream(it)).mainAttributes.getValue("Implementation-Version") }
                NeoForgeMetadataReader.read(
                    requireNotNull(metadata(if (modern) "META-INF/neoforge.mods.toml" else "META-INF/mods.toml")),
                    ModProvenance(format, source, sha256), manifestVersion, modern,
                ).map { descriptor ->
                    descriptor.copy(declaredFeatures = descriptor.declaredFeatures + buildSet {
                        if ("META-INF/accesstransformer.cfg" in names) add("access-transformers")
                        if (names.any { it.endsWith(".mixins.json") }) add("mixins")
                        if (names.any { it.startsWith("META-INF/services/") }) add("services")
                    })
                }
            }
            ExternalModFormat.NATIVE -> listOf(native(requireNotNull(metadata("manifest.json")), ModProvenance(format, source, sha256)))
            null -> emptyList() // Jar-in-jar dependencies can be ordinary libraries.
        }
        metadata("META-INF/jarjar/metadata.json")?.let { bytes ->
            val jars = json.readTree(bytes).path("jars")
            require(jars.isArray && jars.size() <= MAX_ARTIFACTS) { "Invalid jar-in-jar inventory: $source" }
            for (entry in jars) {
                val path = entry.path("path")
                require(path.isTextual) { "Jar-in-jar entry requires a path: $source" }
                nestedPaths.add(path.textValue())
            }
        }
        require(nestedPaths.size <= MAX_ARTIFACTS && nestedPaths.distinct().size == nestedPaths.size) { "Too many or duplicate nested JAR paths: $source" }
        require(nestedPaths.isEmpty() || depth < MAX_DEPTH) { "Mod artifact depth exceeds $MAX_DEPTH: $source" }
        require(nestedPaths.size <= budget.availableArtifacts) { "Mod artifact count exceeds $MAX_ARTIFACTS: $source" }
        val children = nestedPaths.map { path ->
            safeNestedPath(path)
            val childSource = "$source!/$path"
            val limit = minOf(MAX_NESTED_BYTES.toLong(), budget.remaining).toInt()
            val bytes = requireNotNull(read(path, limit)) { "Missing nested JAR: $childSource" }
            budget.consume(bytes.size)
            nested(bytes, childSource, depth + 1, budget)
        }
        return ExternalModArtifact(source, sha256, format, mods, children)
    }

    private fun native(bytes: ByteArray, provenance: ModProvenance): ExternalModDescriptor {
        val root = json.readTree(bytes)
        val id = root.path("name")
        val version = root.path("version")
        require(id.isTextual && ModManifest.NAME_REGEX.matches(id.textValue())) { "Invalid native mod name." }
        require(version.isTextual && version.textValue().length in 1..1024) { "Invalid native mod version." }
        require(root.path("main").isTextual && root.path("main").textValue().isNotBlank()) { "Missing native entrypoint." }
        return ExternalModDescriptor(
            id.textValue(), version.textValue(), id.textValue(), provenance, emptyList(), ModSide.BOTH,
            "minosoft", AnyModVersionRequirement,
            setOf("native-entrypoints") + if (root.has("load")) setOf("native-load-rules") else emptySet(),
        )
    }

    private fun nested(bytes: ByteArray, source: String, depth: Int, budget: Budget): ExternalModArtifact {
        require(bytes.size >= 22 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            ((bytes[2] == 3.toByte() && bytes[3] == 4.toByte()) || (bytes[2] == 5.toByte() && bytes[3] == 6.toByte()))) {
            "Nested artifact is not a ZIP archive: $source"
        }
        val names = linkedSetOf<String>()
        val relevant = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(names.size < MAX_ENTRIES && names.add(entry.name)) { "Too many or duplicate nested ZIP entries: $source" }
                if (!entry.isDirectory && (entry.name in metadataNames || entry.name.endsWith(".jar"))) {
                    val limit = if (entry.name.endsWith(".jar")) MAX_NESTED_BYTES else MAX_METADATA_BYTES
                    // These bytes are already included in the parent's bounded compressed artifact;
                    // bound decompression separately before holding relevant entries in memory.
                    val bound = minOf(limit.toLong(), budget.remaining).toInt()
                    val value = if (entry.name == "META-INF/MANIFEST.MF") JarManifestMetadata.mainSection(zip, bound) else bounded(zip, bound, source)
                    budget.consume(value.size)
                    relevant[entry.name] = value
                    if (entry.name == "META-INF/MANIFEST.MF") drain(zip, budget)
                } else {
                    drain(zip, budget)
                }
            }
        }
        return archive(source, digest(ByteArrayInputStream(bytes)), names, depth, budget) { name, limit ->
            relevant[name]?.also { require(it.size <= limit) { "Nested entry exceeds remaining budget: $source!/$name" } }
        }
    }

    private fun drain(input: InputStream, budget: Budget) {
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), budget.remaining + 1L).toInt())
            if (count < 0) return
            budget.consume(count)
        }
    }

    private fun safeNestedPath(path: String) {
        require(path.length in 1..1024 && path.endsWith(".jar") && !path.startsWith('/') && '\\' !in path && ':' !in path && '\u0000' !in path) { "Unsafe nested JAR path: $path" }
        require(path.split('/').none { it.isEmpty() || it == "." || it == ".." }) { "Unsafe nested JAR path: $path" }
    }

    private fun bounded(input: InputStream, limit: Int, source: String): ByteArray {
        val bytes = input.readNBytes(limit + 1)
        require(bytes.size <= limit) { "Mod entry exceeds $limit bytes: $source" }
        return bytes
    }

    private fun digest(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var size = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            size += count
            require(size <= MAX_ARTIFACT_BYTES) { "Mod artifact exceeds $MAX_ARTIFACT_BYTES bytes while reading." }
            digest.update(buffer, 0, count)
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    private class Budget {
        var remaining = MAX_TOTAL_BYTES
            private set
        var availableArtifacts = MAX_ARTIFACTS
            private set

        fun enter(depth: Int) {
            require(depth <= MAX_DEPTH && availableArtifacts > 0) { "Mod artifact tree exceeds depth/count limits." }
            availableArtifacts--
        }

        fun consume(bytes: Int) {
            require(bytes.toLong() <= remaining) { "Mod artifact tree exceeds $MAX_TOTAL_BYTES aggregate bytes." }
            remaining -= bytes
        }
    }
}
