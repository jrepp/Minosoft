/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Writes a retained report; inspection deliberately grants no activation claim. */
object ExternalModInspectCli {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 2) { "Usage: ExternalModInspectCli ARTIFACT_JAR OUTPUT_JSON" }
        val artifactPath = Path.of(args[0]).toAbsolutePath().normalize()
        val output = Path.of(args[1]).toAbsolutePath().normalize()
        require(output != artifactPath && (!Files.exists(output) || !Files.isSameFile(artifactPath, output))) { "Inspection output must differ from input." }
        val artifact = ExternalModDiscovery.inspect(artifactPath)
        val mapper = ExternalModDiscovery.json
        val report = mapper.createObjectNode().put("schema", 1).put("activation", "not-attempted")
        val artifacts = report.putArray("artifacts")
        for (entry in artifact.artifacts()) {
            artifacts.addObject().put("source", entry.source).put("sha256", entry.sha256)
                .put("format", entry.format?.name?.lowercase() ?: "library")
                .putArray("mods").also { mods ->
                    for (descriptor in entry.mods) {
                        val mod = mods.addObject().put("id", descriptor.id).put("version", descriptor.version)
                            .put("name", descriptor.name).put("side", descriptor.side.name.lowercase())
                            .put("loader", descriptor.loader).put("loaderVersion", descriptor.loaderVersions.expression)
                        mod.putArray("declaredFeatures").addAll(descriptor.declaredFeatures.sorted().map(mapper.nodeFactory::textNode))
                        mod.putArray("provides").addAll(descriptor.provides.sorted().map(mapper.nodeFactory::textNode))
                        val dependencies = mod.putArray("dependencies")
                        for (dependency in descriptor.dependencies) {
                            dependencies.addObject().put("id", dependency.id).put("kind", dependency.kind.name.lowercase())
                                .put("versions", dependency.versions.expression).put("side", dependency.side.name.lowercase())
                                .put("ordering", dependency.ordering.lowercase())
                        }
                    }
                }
        }
        Files.createDirectories(output.parent)
        val temporary = Files.createTempFile(output.parent, ".mod-inspection-", ".json")
        try {
            mapper.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), report)
            Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
