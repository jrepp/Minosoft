/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.assets.ExternalAssetProviders
import de.bixilon.minosoft.assets.file.ZipAssetsManager
import de.bixilon.minosoft.util.json.Jackson
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.recipe.JeiPlugins
import mezz.jei.api.IModPlugin
import mezz.jei.api.registration.IModInfoRegistration
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.jar.JarFile

/** Fabric runs the game logic on the paired server. The client uses exported raw IDs exclusively. */
internal class ContentForgeCompatibilityAdapter(
    private val module: String,
    private val pairing: () -> Map<String, String> = { launchPairs },
) : FabricCompatibilityAdapter {
    override val id = "minosoft:content-forge-$module-1.20.4"
    private val renderer = module in setOf("ashen_winter", "lantern_road", "seven_kettles")
    private val mixin = when (module) {
        "seven_kettles" -> "seven-kettles.mixins.json"
        "forge_utilities" -> "forge_utilities.mixins.json"
        else -> null
    }
    // These libraries back server-side dispatch only. Never link their classes on the client.
    private val libraries = when (module) {
        "seven_kettles", "lantern_road" -> listOf("META-INF/jars/kit-platform-0.1.0.jar")
        "forge_unification" -> listOf("META-INF/jars/bus-7.2.0.jar", "META-INF/jars/typetools-0.6.3.jar")
        else -> emptyList()
    }
    private val keys = buildSet {
        add("main")
        if (renderer) add("client")
        if (module in setOf("veilstone", "lantern_road", "seven_kettles")) add("fabric-gametest")
    }
    override val handledBlockers = buildSet {
        add(FabricCompatibilityBlocker.ACTIVATION_ADAPTER)
        add(FabricCompatibilityBlocker.ENTRYPOINT_LINKAGE)
        if (libraries.isNotEmpty()) add(FabricCompatibilityBlocker.NESTED_JARS)
        if (mixin != null) add(FabricCompatibilityBlocker.MIXINS)
    }
    override val capabilities = buildSet {
        add(FabricHostCapability.CONTENT_CATALOG)
        add(FabricHostCapability.REMOTE_REGISTRY_SYNC)
        if (renderer) {
            add(FabricHostCapability.SKELETAL_CONTENT)
            add(FabricHostCapability.ENTITY_TEXTURE_CONTENT)
        }
        if (module == "seven_kettles" || module == "forge_utilities") add(FabricHostCapability.CLIENT_PAYLOAD_CHANNELS)
        if (module == "forge_utilities") {
            add(FabricHostCapability.HUD_LAYERS)
            add(FabricHostCapability.KEY_BINDINGS)
        }
    }

    override fun supports(metadata: FabricMetadata): Boolean {
        if (metadata.id != module || metadata.version != "0.1.0" || metadata.environment != "*" ||
            metadata.entrypoints != keys || metadata.accessWidener != null || metadata.parent != null ||
            metadata.nestedJarPaths != libraries || metadata.mixins != (if (mixin == null) 0 else 1)) return false
        val digest = pairing()[module] ?: return false
        val path = Path.of(metadata.source)
        if (!Files.isRegularFile(path) || Files.size(path) !in 1..MAX_BYTES.toLong()) return false
        val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_BYTES + 1) }
        if (bytes.size > MAX_BYTES || HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)) != digest) return false
        return JarFile(path.toFile()).use { jar ->
            val entry = jar.getJarEntry("fabric.mod.json") ?: return false
            if (entry.size !in 1..FabricMetadataReader.MAX_METADATA_BYTES.toLong()) return false
            val root = jar.getInputStream(entry).use { Jackson.MAPPER.readTree(it) }
            val main = if (module.startsWith("forge_")) "forge." + module.substringAfter('_') + ".Forge" +
                module.substringAfter('_').replaceFirstChar { it.uppercase() } + "Mod" else when (module) {
                "ashen_winter" -> "forge.ashenwinter.AshenWinter"
                "lantern_road" -> "forge.lanternroad.LanternRoad"
                "seven_kettles" -> "forge.sevenkettles.SevenKettles"
                else -> "forge.veilstone.Veilstone"
            }
            val points = root.path("entrypoints")
            root.path("id").asText() == module && root.path("version").asText() == metadata.version &&
                root.path("depends").path("minecraft").asText() == "1.20.4" &&
                points.path("main").map { it.asText() } == listOf(main) &&
                (!renderer || points.path("client").map { it.asText() } == listOf(main + "Client")) &&
                root.path("mixins").map { it.asText() } == listOfNotNull(mixin)
        }
    }

    override fun activate(probe: FabricModProbe, scope: FabricRegistrationScope) {
        require(supports(probe.metadata)) { "Content Forge pairing changed for $module" }
        val catalog = FabricContentCatalogReader.read(probe.metadata)
        require(module in catalog.assetNamespaces && catalog.models.isNotEmpty())
        scope.own(FabricContentCatalogs.register(id, catalog))
        scope.own(ExternalAssetProviders.register(id) { ZipAssetsManager(probe.metadata.source) })
        val search = object : IModPlugin {
            override fun registerModInfo(registration: IModInfoRegistration) {
                val title = module.replace('_', ' ')
                registration.addModAliases(module, setOf(title, title.removePrefix("forge ")))
            }
        }
        scope.own(JeiPlugins.registerModInfo(ResourceLocation(module, "search"), search))
        if (renderer) JarFile(probe.metadata.source).use { ContentForgeRenderers.install(module, id, it, scope) }
        if (module == "forge_utilities") ContentForgeJetpack.install(id, scope)
    }

    companion object {
        private const val MAX_BYTES = 8 * 1024 * 1024
        private val modules = setOf("ashen_winter", "lantern_road", "seven_kettles", "veilstone",
            "forge_agrarian", "forge_cybernetics", "forge_logistics", "forge_machinery", "forge_reactors",
            "forge_smeltery", "forge_unification", "forge_utilities")
        val adapters = modules.map { ContentForgeCompatibilityAdapter(it) }

        private val launchPairs by lazy {
            val file = System.getenv("MINOSOFT_LAB_REGISTRY") ?: return@lazy emptyMap()
            val address = System.getenv("MINOSOFT_LAB_ADDRESS") ?: return@lazy emptyMap()
            if (!address.startsWith("127.0.0.1:") || address.substringAfter(':').toIntOrNull() !in 1..65535)
                return@lazy emptyMap()
            pairs(FabricLabRegistry.readExport(file))
        }

        internal fun pairs(root: JsonNode): Map<String, String> {
            if (!root.has("pairedModules")) return emptyMap()
            require(root.path("minecraft").asText() == "1.20.4" && root.path("pairedModules").isObject)
            val namespaces = root.path("items").fieldNames().asSequence().map { it.substringBefore(':') }.toSet()
            return root.path("pairedModules").properties().associate { (name, pair) ->
                require(name in modules && name in namespaces && pair.path("version").asText() == "0.1.0")
                val hash = pair.path("sha256").asText()
                require(hash.matches(Regex("[a-f0-9]{64}")))
                name to hash
            }
        }

        fun verifyActivation(report: FabricPackReport) {
            if (launchPairs.isEmpty()) return
            val active = report.activatableMods.filter { it.adapter is ContentForgeCompatibilityAdapter }
                .map { it.metadata.id }.toSet()
            require(active == launchPairs.keys) { "Missing or mismatched paired modules: ${launchPairs.keys - active}" }
        }

        fun verifySession(root: JsonNode) {
            require(pairs(root) == launchPairs) { "Content Forge module pairing changed since launch" }
        }
    }
}
