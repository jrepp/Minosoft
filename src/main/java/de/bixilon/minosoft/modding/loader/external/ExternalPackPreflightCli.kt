/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.external

import de.bixilon.minosoft.modding.loader.fabric.FabricPackPreflightCli
import de.bixilon.minosoft.modding.loader.neoforge.NeoForgePackPreflight
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Inspection selects the source edge, never acquiring activation handles or executing upstream bytecode. */
object ExternalPackPreflightCli {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 2) { "Usage: ExternalPackPreflightCli PACK_VIEW OUTPUT_JSON" }
        val root = Path.of(args[0]).toRealPath()
        if (Files.isRegularFile(root.resolve("metadata/fabric.mod.json"))) {
            require(!Files.exists(root.resolve("metadata/external-modpack.json"))) { "Ambiguous external pack descriptors" }
            FabricPackPreflightCli.main(arrayOf(args[0]))
            return
        }
        val output = Path.of(args[1]).toAbsolutePath().normalize()
        require(!output.startsWith(root)) { "Preflight report must not modify the immutable pack view" }
        val target = NeoForgePackPreflight.inspect(root)
        val report = ExternalModDiscovery.json.createObjectNode().put("schema", 1).put("activation", "not-attempted")
            .put("pack", target.packId).put("format", "neoforge").put("support", "partial")
            .put("minecraft", target.catalog.minecraft).put("loaderVersion", target.catalog.loaderVersion)
            .put("artifactSha256", target.artifact.sha256).put("registrySha256", target.catalog.fingerprint)
            .put("blocks", target.content.blocks.size).put("items", target.content.items.size)
        report.putArray("mods").apply {
            for (mod in target.sources.flatMap { it.artifact.mods }) addObject().put("id", mod.id).put("name", mod.name).put("version", mod.version)
        }
        report.putArray("artifacts").apply {
            for (source in target.sources) addObject().put("mod", source.artifact.mods.single().id).put("sha256", source.artifact.sha256)
        }
        Files.createDirectories(output.parent)
        val candidate = Files.createTempFile(output.parent, ".pack-preflight-", ".json")
        try {
            ExternalModDiscovery.json.writerWithDefaultPrettyPrinter().writeValue(candidate.toFile(), report)
            try { Files.move(candidate, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
            catch (_: AtomicMoveNotSupportedException) { Files.move(candidate, output, StandardCopyOption.REPLACE_EXISTING) }
        } finally { Files.deleteIfExists(candidate) }
    }
}
