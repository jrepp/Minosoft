/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.minosoft.Minosoft
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityTextureRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawAnimation
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRenderLayerRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibTrackedDataInput
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.fabric.FabricClientPayloadChannels
import de.bixilon.minosoft.modding.loader.fabric.FabricMetadataReader
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteEntityDefinition
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteRegistrySync
import de.bixilon.minosoft.modding.loader.fabric.FabricSessionContentBridge
import de.bixilon.minosoft.modding.loader.fabric.FabricWorldContentReader
import de.bixilon.minosoft.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.jar.JarFile

/** FORGE-4/FORGE-12 opt-in adapter for Content Forge's loopback Seven Kettles Dojo. */
object SevenKettlesDojoBootstrap {
    private const val OWNER = "seven-kettles-dojo"
    private const val NAMESPACE = "seven_kettles"
    private const val ACTION_INDEX = 16
    private val tiers = linkedMapOf(
        "reedwife" to 2.25f, "tallow_aunt" to 2.4f, "briar_midwife" to 2.35f,
        "glass_widow" to 2.2f, "bellweather" to 2.2f, "housewalker" to 2.65f, "mother_midnight" to 7.2f,
    )
    private val clips = listOf("idle", "walk", "drink", "throw", "signature", "break_ward", "hurt", "death",
        "still_bell", "stitch_dawn", "ascend")

    @JvmStatic
    fun main(args: Array<String>) {
        val launchFile = Path.of(requireNotNull(System.getProperty("sevenKettles.native.args")))
        require(Files.size(launchFile) <= 16_384) { "Dojo launch arguments exceed the size limit." }
        val rows = Jackson.MAPPER.readTree(launchFile.toFile())
        require(rows.isArray && rows.size() in 1..32 && rows.all { it.isTextual })
        val launchArgs = rows.map { it.asText() }
        require(setOf("--no-eros", "--connect", "--protocol-version=1.20.4", "--mod-trajectory=seven-kettles-dojo-native")
            .all { it in launchArgs })
        val address = launchArgs.single { it.startsWith("--address=") }
        require(address.matches(Regex("--address=127\\.0\\.0\\.1:[0-9]{1,5}")))
        val artifact = Path.of(requireNotNull(System.getProperty("sevenKettles.native.jar")))
        require(Files.size(artifact) in 1..8_388_608) { "Dojo JAR is missing or oversized." }
        val hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(artifact)))
        require(hash == System.getProperty("sevenKettles.native.sha256")) { "Dojo JAR digest differs from the run lock." }
        val digest = MessageDigest.getInstance("SHA-256")
        lateinit var assetProof: ByteArray
        val metadata = JarFile(artifact.toFile()).use { jar ->
            val manifest = requireNotNull(jar.getJarEntry("seven-kettles-provenance.json"))
            require(manifest.size in 1..65_536)
            val assets = jar.getInputStream(manifest).use { it.readNBytes(65_537) }
            require(assets.size <= 65_536)
            assetProof = byteArrayOf(1, 16, 17, 18, 19, 20, 21) + digest.digest(assets)
            val entry = requireNotNull(jar.getJarEntry("fabric.mod.json"))
            FabricMetadataReader.read(jar.getInputStream(entry), artifact.toString())
        }
        require(metadata.id == NAMESPACE)
        val content = FabricWorldContentReader.read(metadata)
        require(content.items.size == 14 && content.blocks.isEmpty())

        val registrations = mutableListOf<AutoCloseable>()
        try {
            registrations += SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
            registrations += FabricRemoteRegistrySync.install(OWNER)
            registrations += FabricRemoteRegistrySync.register(OWNER, tiers.map { (id, height) ->
                FabricRemoteEntityDefinition(name(id), if (id == "mother_midnight") 2.4f else .75f, height)
            })
            registrations += FabricSessionContentBridge.register(OWNER, content)
            registrations += FabricClientPayloadChannels.register(OWNER, name("dojo_hello")) { message ->
                val synchronized = FabricRemoteRegistrySync.state(message.session)?.materializedEntityTypes.orEmpty()
                if (message.size != assetProof.size || !message.copyPayload().contentEquals(assetProof)
                    || !synchronized.containsAll(tiers.keys.map(::name))) {
                    message.session.terminate()
                    error("Seven Kettles dojo registry, tracked data, or staged resource digest differs.")
                }
                println("SEVEN_KETTLES_DOJO_NATIVE handshake=v1 entities=${synchronized.count { it.namespace == NAMESPACE }}")
            }
            tiers.keys.forEach { installWitch(it, registrations) }
            for (id in listOf("snuffer", "unpicker", "trueglass", "mute_bobbin", "hobble", "dawn_spindle",
                "midnight_crown", "everfull_kettle")) {
                val identity = SkeletalContentIdentity(name("geo/$id.geo.json"), SkeletalContentFormat.GECKOLIB, "geometry.$id")
                val texture = name("textures/gear/$id.png")
                registrations += GeckoLibEntityTextureRegistry.register(OWNER, identity, GeckoLibEntityTextureDefinition(texture, setOf(texture)))
            }
        } catch (error: Throwable) {
            registrations.asReversed().forEach { registration ->
                try { registration.close() } catch (cleanup: Throwable) { error.addSuppressed(cleanup) }
            }
            throw error
        }
        Runtime.getRuntime().addShutdownHook(Thread { registrations.asReversed().forEach { runCatching { it.close() } } })
        println("SEVEN_KETTLES_DOJO_NATIVE entities=${tiers.size} items=${content.items.size} localJarSha256=$hash")
        Minosoft.main(launchArgs.toTypedArray())
    }

    private fun name(path: String) = ResourceLocation(NAMESPACE, path)

    private fun installWitch(id: String, registrations: MutableList<AutoCloseable>) {
        val identity = SkeletalContentIdentity(name("geo/$id.geo.json"), SkeletalContentFormat.GECKOLIB, "geometry.$id")
        val texture = name("textures/entity/$id.png")
        registrations += GeckoLibEntityModelRegistry.register(OWNER, name(id), identity)
        registrations += GeckoLibEntityTextureRegistry.register(OWNER, identity, GeckoLibEntityTextureDefinition(texture, setOf(texture)))
        registrations += GeckoLibRenderLayerRegistry.register(OWNER, identity, listOf(
            GeckoLibRenderLayerDefinition("automatic_glow", texture, fullBright = true, autoGlowMask = true),
        ))
        val motions = clips.take(if (id == "mother_midnight") clips.size else 8).map { suffix ->
            val builder = GeckoLibRawAnimation.begin()
            val animation = "animation.$id.$suffix"
            if (suffix in setOf("idle", "walk")) builder.thenLoop(animation) else builder.thenPlayAndHold(animation)
        }
        registrations += GeckoLibControllerBindingRegistry.register(OWNER, identity) {
            listOf(GeckoLibControllerDefinition(
                "court-pose", transitionSeconds = 0f,
                trackedDataInputs = listOf(GeckoLibTrackedDataInput("court.action", ACTION_INDEX)),
                predicate = GeckoLibAnimationPredicate { state, _ ->
                    val code = state.data.getValue("court.action").toInt()
                    val motion = if (code == 0 && state.moving) motions[1] else motions.getOrNull(code)
                    if (motion == null) GeckoLibControllerDecision.Stop else GeckoLibControllerDecision.PlayRaw(motion)
                },
            ))
        }
    }
}
