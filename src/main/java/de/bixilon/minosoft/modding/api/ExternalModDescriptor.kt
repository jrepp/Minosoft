/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api

/** Source format is provenance. Runtime services consume capabilities instead. */
enum class ExternalModFormat { NATIVE, FABRIC, NEOFORGE }
enum class ModDependencyKind { REQUIRED, OPTIONAL, RECOMMENDED, SUGGESTED, INCOMPATIBLE, DISCOURAGED }
enum class ModSide { BOTH, CLIENT, SERVER }

/** Keep the source grammar at the edge; resolvers ask the normalized predicate. */
interface ModVersionRequirement {
    val expression: String
    fun accepts(version: String): Boolean
}

data class ModDependency(
    val id: String,
    val kind: ModDependencyKind,
    val versions: ModVersionRequirement,
    val side: ModSide = ModSide.BOTH,
    val ordering: String = "NONE",
)

data class ModProvenance(
    val format: ExternalModFormat,
    val source: String,
    val artifactSha256: String,
)

data class ExternalModDescriptor(
    val id: String,
    val version: String,
    val name: String,
    val provenance: ModProvenance,
    val dependencies: List<ModDependency>,
    val side: ModSide = ModSide.BOTH,
    val loader: String,
    val loaderVersions: ModVersionRequirement,
    val declaredFeatures: Set<String> = emptySet(),
    val provides: Set<String> = emptySet(),
)

data class ExternalModArtifact(
    val source: String,
    val sha256: String,
    val format: ExternalModFormat?,
    val mods: List<ExternalModDescriptor>,
    val nested: List<ExternalModArtifact>,
) {
    /** Includes libraries with no mod descriptor, retaining their exact bytes. */
    fun artifacts(): List<ExternalModArtifact> = listOf(this) + nested.flatMap { it.artifacts() }
    fun descriptors(): List<ExternalModDescriptor> = artifacts().flatMap { it.mods }
}
