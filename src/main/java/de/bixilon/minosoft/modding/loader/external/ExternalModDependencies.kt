/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import de.bixilon.minosoft.modding.api.ExternalModDescriptor
import de.bixilon.minosoft.modding.api.ModDependency
import de.bixilon.minosoft.modding.api.ModDependencyKind
import de.bixilon.minosoft.modding.api.ModSide

enum class ModIssueSeverity { ERROR, WARNING, INFO }

data class ModDependencyIssue(
    val owner: String,
    val dependency: String,
    val requiredVersions: String,
    val installedVersion: String?,
    val severity: ModIssueSeverity,
)

/** Shared validation consumes predicates, with no loader/brand conditionals. */
object ExternalModDependencies {
    fun validate(mods: List<ExternalModDescriptor>, platform: Map<String, String>, side: ModSide): List<ModDependencyIssue> {
        require(side != ModSide.BOTH) { "Dependency validation requires one concrete runtime side." }
        require(mods.size <= 4096 && platform.size <= 256) { "Too many dependency providers." }
        val active = mods.filter { it.side == ModSide.BOTH || it.side == side }
        val versions = platform.toMutableMap()
        for (mod in active) {
            require(mod.provides.size <= 256 && mod.dependencies.size <= 1280) { "Too many aliases or requirements: ${mod.id}" }
            for (id in listOf(mod.id) + mod.provides) {
                require(versions.putIfAbsent(id, mod.version) == null) { "Duplicate mod/platform provider: $id" }
            }
        }
        return buildList {
            for (mod in active) {
                val loader = versions[mod.loader]
                if (loader == null || !mod.loaderVersions.accepts(loader)) {
                    add(ModDependencyIssue(mod.id, mod.loader, mod.loaderVersions.expression, loader, ModIssueSeverity.ERROR))
                }
                for (dependency in mod.dependencies) {
                    if (dependency.side != ModSide.BOTH && dependency.side != side) continue
                    val installed = versions[dependency.id]
                    issue(dependency, installed)?.let { severity ->
                        add(ModDependencyIssue(mod.id, dependency.id, dependency.versions.expression, installed, severity))
                    }
                }
            }
        }
    }

    private fun issue(dependency: ModDependency, installed: String?): ModIssueSeverity? {
        val matches = installed != null && dependency.versions.accepts(installed)
        return when (dependency.kind) {
            ModDependencyKind.REQUIRED -> if (!matches) ModIssueSeverity.ERROR else null
            ModDependencyKind.OPTIONAL -> if (installed != null && !matches) ModIssueSeverity.ERROR else null
            ModDependencyKind.RECOMMENDED -> if (!matches) ModIssueSeverity.WARNING else null
            ModDependencyKind.SUGGESTED -> if (!matches) ModIssueSeverity.INFO else null
            ModDependencyKind.INCOMPATIBLE -> if (matches) ModIssueSeverity.ERROR else null
            ModDependencyKind.DISCOURAGED -> if (matches) ModIssueSeverity.WARNING else null
        }
    }
}
