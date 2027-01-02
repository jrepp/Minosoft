/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.modding.api.ExternalModArtifact
import de.bixilon.minosoft.modding.api.ModSide
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.modding.api.content.WorldContent
import de.bixilon.minosoft.modding.loader.external.ExternalModDependencies
import de.bixilon.minosoft.modding.loader.external.ExternalModDiscovery
import de.bixilon.minosoft.modding.loader.external.ModIssueSeverity
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import java.nio.file.Files
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.extension

/** Pure artifact/catalog validation shared by inspection and activation; owns no runtime registrations. */
object NeoForgePackPreflight {
    const val ARTIFACT_SHA256 = "f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32"
    const val GENERATORS_SHA256 = "5c6fd7349fde737544a3db6b1ed2ac1e9b768e5c849ac60b75655cf823cfbf30"
    const val IMMERSIVE_SHA256 = "7eda369d291b36b38e06879216ebf886d4313b2d2c0c06514716714660045795"
    data class ArtifactSource(val path: Path, val artifact: ExternalModArtifact)
    data class Target(val packId: String, val sources: List<ArtifactSource>,
                      val catalog: RemoteRegistryCatalog, val content: WorldContent, val loaderAssets: Path? = null,
                      val recovery: Boolean = false, val release: NeoForgeRelease = NeoForgeRelease.V20_4,
                      val channels: NeoForgeNetworkOffer? = null) {
        val artifact: ExternalModArtifact get() = sources.firstOrNull { it.artifact.mods.single().id == "mekanism" }?.artifact ?: sources.first().artifact
        val artifactPath: Path get() = sources.firstOrNull { it.artifact.mods.single().id == "mekanism" }?.path ?: sources.first().path
    }

    fun inspect(root: Path): Target {
        require(!Files.exists(root.resolve("metadata/fabric.mod.json"))) { "Ambiguous external pack descriptors" }
        val metadata = root.resolve("metadata/external-modpack.json")
        val bytes = Files.newInputStream(metadata).use { it.readNBytes(65_537) }
        require(bytes.size <= 65_536) { "External pack descriptor exceeds 64 KiB." }
        val manifest = ExternalModDiscovery.json.readTree(bytes)
        require(manifest.path("schema").isIntegralNumber && manifest.path("schema").canConvertToInt() && manifest.path("schema").intValue() == 1 && manifest.path("format").asText() == "neoforge") { "Unsupported external pack descriptor." }
        val packId = manifest.path("id").asText()
        require(packId.matches("[a-z][a-z0-9_-]{1,63}".toRegex())) { "Invalid external pack identity." }
        val loaderPin=manifest.get("loaderAssetsSha256")
        require(loaderPin==null || loaderPin.isTextual) { "Invalid loader asset declaration." }
        val loaderAssets=NeoForgeLoaderAssets.resolve(root,loaderPin?.textValue())
        val catalog = RemoteRegistryCatalogReader.read(root.resolve("metadata/registry-snapshot.json"))
        require(catalog.fingerprint == manifest.path("registrySha256").asText()) { "Authoritative registry catalog hash mismatch." }
        require(catalog.loader == "neoforge") { "The registry catalog is not from a NeoForge server." }
        val release = NeoForgeRelease.of(catalog.minecraft, catalog.loaderVersion)
        require(loaderPin == null || loaderPin.textValue() == release.assets.sha256) { "The loader assets are from another release." }
        // 20.4 servers do not expose their channels, so those contracts are part of the client.
        val channels = if (release == NeoForgeRelease.V20_4) null else
            NeoForgeChannelReader.read(root.resolve("metadata/network-channels.json"), release, manifest.path("channelsSha256").asText())
        val paths = Files.list(root.resolve("mods")).use { files ->
            files.filter { Files.isRegularFile(it) && it.extension == "jar" }.limit(65).sorted().toList()
        }
        val inspected = arrayOfNulls<ArtifactSource>(paths.size)
        val failure = AtomicReference<Throwable>()
        val remaining = AtomicInteger(paths.size)
        val done = java.util.concurrent.CountDownLatch(paths.size)
        for ((index, path) in paths.withIndex()) {
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
                try {
                    inspected[index] = ArtifactSource(path, ExternalModDiscovery.inspect(path))
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                } finally {
                    remaining.decrementAndGet()
                    done.countDown()
                }
            }
        }
        done.await()
        failure.get()?.let { throw it }
        val sources = inspected.map { requireNotNull(it) }
        val byId = linkedMapOf<String, ArtifactSource>()
        for (source in sources) {
            val mod = source.artifact.mods.single()
            require(byId.put(mod.id, source) == null) { "Duplicate NeoForge artifact ${mod.id}." }
            require(mod.version == catalog.mods[mod.id]) { "Artifact ${mod.id} version ${mod.version} does not match catalog ${catalog.mods[mod.id]}." }
        }
        val recovery = "mekanism" !in catalog.mods
        if (recovery) {
            // Recovery servers host our own GPL recovery packs: version-checked
            // against the exported registry snapshot; no upstream bytecode runs.
            require(byId.isNotEmpty() && byId.keys.all { it.startsWith("forge_") }) {
                "Unsupported NeoForge pack contents (expect our forge_* recovery packs): ${byId.keys}"
            }
        } else {
            val expected = release.artifacts.filterKeys { it in catalog.mods }
            for ((id, pin) in expected) require(catalog.mods[id] == pin.version) { "Unsupported version of $id: ${catalog.mods[id]}" }
            require(byId.keys == expected.keys) { "This NeoForge target requires the exact catalog's pinned artifacts." }
            for ((id, pin) in expected) require(byId.getValue(id).artifact.sha256 == pin.sha256) {
                "Unsupported or duplicate NeoForge artifact; exact release bytes are required."
            }
        }
        val issues = ExternalModDependencies.validate(sources.flatMap { it.artifact.descriptors() }, mapOf("minecraft" to release.minecraft, "neoforge" to release.loader, "javafml" to release.languageLoader, "java" to "25"), ModSide.CLIENT)
        require(issues.none { it.severity == ModIssueSeverity.ERROR }) { "NeoForge pack dependency preflight failed: $issues" }
        val imported = catalog.externalContent()
        val content = if (recovery) imported else imported.copy(content = imported.content.map { definition ->
            definition.copy(consumesInteraction = de.bixilon.minosoft.data.registries.identified.ResourceLocation.of(definition.id) in NeoForgeMachineAdapter.INTERACTIVE_MACHINES,
                mining = MekanismBlockMining.properties(de.bixilon.minosoft.data.registries.identified.ResourceLocation.of(definition.id)))
        })
        require(content.content.all { it.id.substringBefore(':') in byId.keys }) { "The reference server contains unsupported additional content mods." }
        return Target(packId, sources, catalog, content, loaderAssets, recovery, release, channels)
    }
}
