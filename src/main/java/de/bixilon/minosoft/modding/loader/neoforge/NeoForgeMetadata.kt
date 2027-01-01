/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.dataformat.toml.TomlFactory
import com.fasterxml.jackson.dataformat.toml.TomlMapper
import de.bixilon.minosoft.modding.api.ExternalModDescriptor
import de.bixilon.minosoft.modding.api.ExternalModFormat
import de.bixilon.minosoft.modding.api.ModDependency
import de.bixilon.minosoft.modding.api.ModDependencyKind
import de.bixilon.minosoft.modding.api.ModProvenance
import de.bixilon.minosoft.modding.api.ModSide
import de.bixilon.minosoft.modding.api.ModVersionRequirement
import org.apache.maven.artifact.versioning.DefaultArtifactVersion
import org.apache.maven.artifact.versioning.VersionRange

class NeoForgeVersionRequirement(override val expression: String) : ModVersionRequirement {
    private val range: VersionRange

    init {
        require(expression.length in 1..1024) { "Invalid NeoForge version range length." }
        range = VersionRange.createFromVersionSpec(expression)
        require(range.restrictions.isNotEmpty()) { "NeoForge version ranges must use Maven range syntax: $expression" }
    }

    override fun accepts(version: String): Boolean {
        require(version.length in 1..1024) { "Invalid NeoForge version length." }
        return range.containsVersion(DefaultArtifactVersion(version))
    }
}

object NeoForgeMetadataReader {
    private val idPattern = "[a-z][a-z0-9_]{1,63}".toRegex()
    private val mapper = TomlMapper(
        TomlFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).maxStringLength(16_384).maxNumberLength(128).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build(),
    )
    const val MAX_METADATA_BYTES = 1024 * 1024
    private const val MAX_MODS = 64
    private const val MAX_DEPENDENCIES = 256

    fun read(bytes: ByteArray, provenance: ModProvenance, manifestVersion: String? = null, modern: Boolean = false): List<ExternalModDescriptor> {
        require(bytes.size <= MAX_METADATA_BYTES) { "NeoForge metadata exceeds $MAX_METADATA_BYTES bytes: ${provenance.source}" }
        require(provenance.format == ExternalModFormat.NEOFORGE)
        val root = mapper.readTree(bytes)
        val loader = root.text("modLoader")
        val loaderVersions = NeoForgeVersionRequirement(root.text("loaderVersion"))
        val mods = root.path("mods")
        require(mods.isArray && mods.size() in 1..MAX_MODS) { "NeoForge metadata must declare 1..$MAX_MODS mods." }
        val descriptors = mods.map { node ->
            val id = node.text("modId").also { require(idPattern.matches(it)) { "Invalid NeoForge mod id: $it" } }
            val declaredVersion = node.text("version")
            val version = if (declaredVersion == "\${file.jarVersion}") {
                requireNotNull(manifestVersion) { "NeoForge file.jarVersion requires Implementation-Version." }
            } else declaredVersion
            require(!version.contains("\${")) { "Unresolved NeoForge version placeholder for $id: $version" }
            require(version.length in 1..1024) { "Invalid NeoForge version length for $id." }
            val dependencies = root.path("dependencies").path(id)
            require(dependencies.isMissingNode || dependencies.isArray && dependencies.size() <= MAX_DEPENDENCIES) {
                "NeoForge dependencies for $id must be a bounded array."
            }
            ExternalModDescriptor(
                id, version, node.optionalText("displayName") ?: id, provenance,
                dependencies.map(::dependency), loader = loader, loaderVersions = loaderVersions,
                declaredFeatures = buildSet {
                    add("java-entrypoints")
                    if (root.path("mixins").size() > 0) add("mixins")
                    if (root.path("accessTransformers").size() > 0) add("access-transformers")
                },
            )
        }
        require(descriptors.map { it.id }.distinct().size == descriptors.size) { "Duplicate NeoForge mod IDs." }
        val dependencies = descriptors.flatMap { it.dependencies }
        require(dependencies.none { it.id == "forge" }) { "Classic Forge dependencies are unsupported." }
        // NeoForge addons may depend only on another mod (such as Mekanism).
        // Their explicit `type` dependency schema was validated above; classic
        // Forge's `mandatory` schema remains rejected. Empty legacy metadata is
        // still ambiguous and requires the modern filename or a platform edge.
        require(modern || dependencies.isNotEmpty()) {
            "Legacy mods.toml must identify NeoForge through its explicit dependency type schema."
        }
        return descriptors
    }

    private fun dependency(node: JsonNode): ModDependency {
        val id = node.text("modId").also { require(idPattern.matches(it)) { "Invalid NeoForge dependency id: $it" } }
        val type = node.optionalText("type")
        require(type != null && !node.has("mandatory")) { "NeoForge dependencies require an explicit type; legacy mandatory is unsupported." }
        val kind = when (type) {
            "required" -> ModDependencyKind.REQUIRED
            "optional" -> ModDependencyKind.OPTIONAL
            "incompatible" -> ModDependencyKind.INCOMPATIBLE
            "discouraged" -> ModDependencyKind.DISCOURAGED
            else -> throw IllegalArgumentException("Unsupported NeoForge dependency type: $type")
        }
        val ordering = node.optionalText("ordering") ?: "NONE"
        require(ordering in setOf("NONE", "BEFORE", "AFTER")) { "Invalid NeoForge dependency ordering: $ordering" }
        val side = ModSide.valueOf(node.optionalText("side") ?: "BOTH")
        return ModDependency(id, kind, NeoForgeVersionRequirement(node.optionalText("versionRange") ?: "[0,)"), side, ordering)
    }

    private fun JsonNode.text(name: String): String = requireNotNull(optionalText(name)) { "Missing NeoForge field: $name" }

    private fun JsonNode.optionalText(name: String): String? {
        val value = path(name)
        if (value.isMissingNode) return null
        require(value.isTextual && value.textValue().isNotBlank() && value.textValue().length <= 16_384) { "Invalid NeoForge text field: $name" }
        return value.textValue()
    }
}
