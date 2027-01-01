/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.modding.api.ExternalModDescriptor
import de.bixilon.minosoft.modding.api.ExternalModFormat
import de.bixilon.minosoft.modding.api.ModDependency
import de.bixilon.minosoft.modding.api.ModDependencyKind
import de.bixilon.minosoft.modding.api.ModProvenance
import de.bixilon.minosoft.modding.api.ModSide
import de.bixilon.minosoft.modding.api.ModVersionRequirement
import de.bixilon.minosoft.modding.loader.external.AnyModVersionRequirement
import net.fabricmc.loader.api.Version
import net.fabricmc.loader.api.metadata.version.VersionPredicate

class FabricVersionRequirement(predicates: List<String>) : ModVersionRequirement {
    init {
        require(predicates.size in 1..256 && predicates.all { it.length in 1..1024 }) { "Invalid Fabric version predicate bounds." }
    }

    override val expression = predicates.joinToString(" || ")
    private val parsed = predicates.map(VersionPredicate::parse)

    override fun accepts(version: String): Boolean {
        require(version.length in 1..1024) { "Invalid Fabric version length." }
        val candidate = Version.parse(version)
        return parsed.any { it.test(candidate) }
    }
}

object FabricDescriptorAdapter {
    fun normalize(metadata: FabricMetadata, sha256: String): ExternalModDescriptor {
        val dependencies = metadata.dependencies.flatMap { (kind, values) ->
            require(values.size <= 256) { "Too many Fabric dependencies: ${metadata.id}" }
            values.map { dependency ->
                ModDependency(dependency.id, when (kind) {
                    "depends" -> ModDependencyKind.REQUIRED
                    "breaks" -> ModDependencyKind.INCOMPATIBLE
                    "conflicts" -> ModDependencyKind.DISCOURAGED
                    "recommends" -> ModDependencyKind.RECOMMENDED
                    "suggests" -> ModDependencyKind.SUGGESTED
                    else -> throw IllegalArgumentException("Unknown Fabric dependency kind: $kind")
                }, FabricVersionRequirement(dependency.predicates))
            }
        }
        return ExternalModDescriptor(
            metadata.id, metadata.version, metadata.name,
            ModProvenance(ExternalModFormat.FABRIC, metadata.source, sha256), dependencies,
            when (metadata.environment) {
                "*" -> ModSide.BOTH
                "client" -> ModSide.CLIENT
                "server" -> ModSide.SERVER
                else -> throw IllegalArgumentException("Unknown Fabric environment: ${metadata.environment}")
            }, "fabricloader", AnyModVersionRequirement,
            buildSet {
                if (metadata.entrypoints.isNotEmpty()) add("java-entrypoints")
                if (metadata.mixins > 0) add("mixins")
                if (metadata.accessWidener != null) add("access-widener")
                if (metadata.nestedJars > 0) add("nested-jars")
                if (metadata.provides.isNotEmpty()) add("provided-aliases")
            }, metadata.provides.toSet(),
        )
    }
}
