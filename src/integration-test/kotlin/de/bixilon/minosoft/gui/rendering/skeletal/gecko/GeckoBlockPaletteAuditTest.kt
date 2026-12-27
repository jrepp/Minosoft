/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.minosoft.test.ITUtil.skipWithout
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.state.BlockStateFlags
import de.bixilon.minosoft.data.registries.blocks.light.TransparentProperty
import de.bixilon.minosoft.data.registries.dimension.DimensionProperties
import de.bixilon.minosoft.data.world.biome.source.DummyBiomeSource
import de.bixilon.minosoft.data.world.chunk.chunk.ChunkData
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.loader.fabric.FabricMetadataReader
import de.bixilon.minosoft.modding.loader.fabric.FabricWorldContentReader
import de.bixilon.minosoft.modding.loader.fabric.FabricSessionContentBridge
import de.bixilon.minosoft.modding.loader.fabric.FabricContentBlock
import de.bixilon.minosoft.modding.loader.fabric.FabricContentDefinition
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteBlockStates
import de.bixilon.minosoft.modding.loader.fabric.GeckoLibCompatibilityAdapter
import de.bixilon.minosoft.modding.loader.fabric.FabricModProbe
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteRegistrySync
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteEntityDefinition
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteEntityKind
import de.bixilon.minosoft.data.entities.entities.LivingEntity
import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertPacket
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertNoPacket
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.packets.s2c.play.block.BlockS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.util.json.Jackson
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.jar.JarFile
import java.util.UUID

/** Observational audit of local registry coverage, not a wire-sync implementation. */
class GeckoBlockPaletteAuditTest {
    @Test
    @Suppress("DEPRECATION")
    fun compareMinecraftPalette() {
        skipWithout("gecko.paletteAuditOutput")
        val trace = Path.of(requireNotNull(System.getProperty("gecko.worldTrace")))
        val output = Path.of(requireNotNull(System.getProperty("gecko.paletteAuditOutput")))
        val manifest = Jackson.MAPPER.readTree(Files.readAllBytes(trace))
        val bytes = Files.readAllBytes(trace.resolveSibling("minecraft-block-palette.json"))
        fun sha256(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        require(manifest["blockPalette"]["sha256"].asText() == sha256(bytes))
        val palette = Jackson.MAPPER.readTree(bytes)
        require(palette.isArray && palette.size() == manifest["blockPalette"]["blocks"].asInt())
        val directBytes = Files.readAllBytes(trace.resolveSibling("minecraft-fabric-direct.packet"))
        val registryBytes = Files.readAllBytes(trace.resolveSibling("minecraft-fabric-registries.json"))
        require(sha256(directBytes) == manifest["fabricDirect"]["sha256"].asText() &&
            sha256(registryBytes) == manifest["fabricDirect"]["registriesSha256"].asText())
        // Integration tests are compiled as a separate module; the codec remains internal to production.
        val codecClass = Class.forName("de.bixilon.minosoft.modding.loader.fabric.FabricDirectRegistryCodec")
        @Suppress("UNCHECKED_CAST")
        val decoded = codecClass.getMethod("decode", ByteArray::class.java).invoke(codecClass.getField("INSTANCE").get(null), directBytes)
            as Map<ResourceLocation, Map<ResourceLocation, Int>>
        val actualRegistries = decoded.mapKeys { it.key.toString() }
            .mapValues { (_, entries) -> entries.mapKeys { it.key.toString() } }
        val registryJson = Jackson.MAPPER.readTree(registryBytes)
        val expectedRegistries = registryJson.properties().associate { (key, values) ->
            key to values.properties().associate { (identifier, rawId) -> identifier to rawId.asInt() }
        }
        require(actualRegistries == expectedRegistries && actualRegistries.size == manifest["fabricDirect"]["registryCount"].asInt())
        val truncated = runCatching { codecClass.getMethod("decode", ByteArray::class.java).invoke(codecClass.getField("INSTANCE").get(null), directBytes.copyOf(directBytes.size - 1)) }
        require(truncated.exceptionOrNull()?.cause is IllegalArgumentException) { "Truncated Fabric payload was accepted" }
        IT.VERSION
        val session = createSession(version = "1.20.4")
        val configurationSession = createSession(version = "1.20.4")
        val entityMap = requireNotNull(decoded[FabricRemoteRegistrySync.ENTITY_TYPE])
        val missingEntities = entityMap.keys.filter { configurationSession.registries.entityType[it] == null }
        val definitionBytes = Files.readAllBytes(trace.resolveSibling("minecraft-world-entity-types.json"))
        require(sha256(definitionBytes) == manifest["entityDefinitions"]["sha256"].asText())
        val observedDefinitions = Jackson.MAPPER.readTree(definitionBytes).associate { entry ->
            val id = ResourceLocation.of(entry["id"].asText())
            id to FabricRemoteEntityDefinition(id, entry["width"].floatValue(), entry["height"].floatValue(),
                FabricRemoteEntityKind.valueOf(entry["kind"].asText()))
        }
        require(missingEntities.isNotEmpty() && missingEntities.all { it in observedDefinitions })
        val provider = FabricRemoteRegistrySync.install("captured-direct-acceptance")
        val definitions = FabricRemoteRegistrySync.register("captured-direct-acceptance", missingEntities.map { observedDefinitions.getValue(it) })
        var synchronizedBlocks: Map<ResourceLocation, Int>? = null
        try {
            val split = directBytes.size / 3
            for ((start, end) in listOf(0 to split, split to split * 2, split * 2 to directBytes.size)) {
                require(FabricRemoteRegistrySync.handleConfiguration(configurationSession, FabricRemoteRegistrySync.DIRECT, directBytes.copyOfRange(start, end)))
                require(FabricRemoteRegistrySync.state(configurationSession) == null)
                configurationSession.assertNoPacket()
            }
            require(FabricRemoteRegistrySync.handleConfiguration(configurationSession, FabricRemoteRegistrySync.DIRECT, byteArrayOf()))
            val response = configurationSession.assertPacket(ChannelC2SP::class.java)
            require(response.channel == FabricRemoteRegistrySync.COMPLETE && response.rawData && response.data.isEmpty())
            configurationSession.assertNoPacket()
            val state = requireNotNull(FabricRemoteRegistrySync.state(configurationSession))
            require(state.entityTypes == entityMap && state.registries == decoded.keys && state.materializedEntityTypes == missingEntities.toSet())
            require(state.blocks == decoded[FabricRemoteRegistrySync.BLOCK] && state.blocks.size == palette.size())
            require(!state.blockStatesMapped)
            synchronizedBlocks = state.blocks
            for ((identifier, rawId) in entityMap) require(configurationSession.registries.entityType.getOrNull(rawId)?.identifier == identifier)
            for (identifier in missingEntities) {
                val expected = observedDefinitions.getValue(identifier)
                val type = requireNotNull(configurationSession.registries.entityType[identifier])
                require(type.width == expected.width && type.height == expected.height)
                val entity = requireNotNull(type.build(configurationSession, Vec3d.EMPTY, EntityRotation.EMPTY, null, UUID.randomUUID(), configurationSession.version.versionId))
                require((entity is LivingEntity) == (expected.kind == FabricRemoteEntityKind.LIVING))
            }
            val modState = manifest["facingPackets"]["packets"][0]["stateId"].asInt()
            require(configurationSession.registries.blockState.forceGet(modState) == null) { "Unexpected automatic modded block-state mapping" }
        } finally {
            definitions.close()
            provider.close()
        }
        val jarPath = Path.of(requireNotNull(System.getProperty("gecko.referenceJar")))
        val jarBytes = Files.readAllBytes(jarPath)
        val jarHash = MessageDigest.getInstance("SHA-512").digest(jarBytes).joinToString("") { "%02x".format(it) }
        require(jarHash == manifest["geckoSha512"].asText())
        val metadata = JarFile(jarPath.toFile()).use { jar ->
            FabricMetadataReader.read(jar.getInputStream(requireNotNull(jar.getJarEntry("fabric.mod.json"))), jarPath.toString())
        }
        val content = FabricWorldContentReader.read(metadata)
        val bridge = FabricSessionContentBridge.register("palette-audit", content) { it === session }
        try {
        GlobalEventMaster.fire(PlaySessionCreateEvent(session))
        session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
        val fixtureId = ResourceLocation.of("gecko_reference:clock_block")
        val fixtureBlock = FabricContentBlock(fixtureId, session, FabricContentDefinition(fixtureId.toString(), true, false,
            blockProperties = mapOf("facing" to listOf("north", "east", "south", "west", "up", "down")), nonOpaque = true, luminance = 15))
        require(fixtureBlock.lightProperties === TransparentProperty && fixtureBlock.states.default.luminance == 15 &&
            BlockStateFlags.FULL_OPAQUE !in fixtureBlock.states.default.flags)
        require(runCatching { FabricContentDefinition(fixtureId.toString(), true, false, luminance = 16) }.isFailure)
        session.registries.block.add(null, fixtureBlock)
        val sourceRows = content.blocks.associateBy { it.id }
        val orderDifferences = mutableListOf<Map<String, Any>>()
        var comparedAssetBlocks = 0
        for (row in palette) {
            val source = sourceRows[row["id"].asText()] ?: continue
            comparedAssetBlocks++
            val observed = row["propertyValues"].properties().associate { (key, value) -> key to value.map { it.asText() } }
            require(source.blockProperties.keys == observed.keys && source.blockProperties.all { (key, values) -> values.toSet() == observed.getValue(key).toSet() })
            if (source.blockProperties != observed) orderDifferences += mapOf("block" to source.id,
                "assetInferred" to source.blockProperties, "minecraft" to observed)
        }
        require(comparedAssetBlocks == 2 && orderDifferences.size == 2) { "Pinned GeckoLib facing-order control changed" }
        val counts = linkedMapOf("blocks" to 0, "missingBlocks" to 0, "states" to 0, "missingBlockStates" to 0, "unparseableStates" to 0,
            "missingStates" to 0, "matchingStateIds" to 0, "differentStateIds" to 0, "shiftedIdControls" to 0)
        val capturedModStates = linkedMapOf<Int, BlockState>()
        val allCapturedStates = linkedMapOf<Int, BlockState>()
        val samples = linkedMapOf<String, MutableList<String>>()
        fun increment(key: String, detail: String? = null) {
            counts[key] = counts.getValue(key) + 1
            if (detail != null) samples.getOrPut(key) { mutableListOf() }.let { if (it.size < 10) it.add(detail) }
        }
        for (row in palette) {
            val identifier = ResourceLocation.of(row["id"].asText())
            increment("blocks")
            val block = session.registries.block[identifier]
            if (block == null) increment("missingBlocks", identifier.toString())
            val localStates = block?.states?.toList().orEmpty()
            val localProperties = localStates.flatMap { it.properties.keys }.associateBy { it.name }
            for (reference in row["states"]) {
                increment("states")
                if (block == null) { increment("missingBlockStates"); continue }
                val rawId = reference["rawId"].asInt()
                val fields = reference["properties"].fields()
                val properties = linkedMapOf<de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty<*>, Any>()
                var valid = true
                while (fields.hasNext()) {
                    val (name, value) = fields.next()
                    val property = localProperties[name]
                    val parsed = if (property == null) null else runCatching { property.parse(value.asText()) }.getOrNull()
                    if (property == null || parsed == null) { valid = false; break }
                    properties[property] = parsed
                }
                if (!valid) { increment("unparseableStates", "$identifier id=$rawId"); continue }
                val state = localStates.firstOrNull { it.properties == properties }
                if (state == null) { increment("missingStates", "$identifier id=$rawId"); continue }
                require(allCapturedStates.put(rawId, state) == null)
                if (identifier.namespace == "geckolib") require(capturedModStates.put(rawId, state) == null)
                if (session.registries.blockState.forceGet(rawId) == state) increment("matchingStateIds")
                else increment("differentStateIds", "$identifier id=$rawId")
                if (session.registries.blockState.forceGet(rawId + 1) != state) increment("shiftedIdControls")
            }
        }
        require(counts.getValue("blocks") > 1000 && counts.getValue("states") > 20000)
        require(counts.getValue("matchingStateIds") > 0)
        require(counts.getValue("missingBlockStates") + counts.getValue("unparseableStates") + counts.getValue("missingStates") +
            counts.getValue("matchingStateIds") + counts.getValue("differentStateIds") == counts.getValue("states"))
        require(counts.getValue("shiftedIdControls") > 0)
        // The test supplies independently observed ordering; Fabric's payload does not include these definitions.
        require(capturedModStates.size == 12 && capturedModStates.all { (id, _) -> session.registries.blockState.forceGet(id) == null })
        val orderedStates = palette.associate { row ->
            ResourceLocation.of(row["id"].asText()) to row["states"].map { reference ->
                reference["properties"].properties().associate { (name, value) -> name to value.asText() }
            }
        }
        val remoteBlocks = requireNotNull(synchronizedBlocks)
        val invalidOrder = orderedStates.toMutableMap().apply {
            val key = ResourceLocation.of("geckolib:gecko_habitat")
            this[key] = getValue(key).dropLast(1)
        }
        require(runCatching { FabricRemoteBlockStates.install(session, remoteBlocks, invalidOrder) }.isFailure)
        require(capturedModStates.all { (id, _) -> session.registries.blockState.forceGet(id) == null })
        val modOrders = orderedStates.filterKeys { it.namespace != "minecraft" }
        val autoProvider = FabricRemoteRegistrySync.install("captured-block-sync")
        val autoEntities = FabricRemoteRegistrySync.register("captured-block-sync", missingEntities.map { observedDefinitions.getValue(it) })
        val geckoOrders = GeckoLibCompatibilityAdapter.registerPinnedExampleBlockOrders(FabricModProbe(metadata, emptySet(), GeckoLibCompatibilityAdapter))
        try {
            require(FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.DIRECT, directBytes))
            require(runCatching { FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.DIRECT, byteArrayOf()) }.isFailure)
            require(FabricRemoteRegistrySync.state(session) == null)
            session.assertNoPacket()
            require(capturedModStates.all { (id, _) -> session.registries.blockState.forceGet(id) == null })
            val completeOrders = FabricRemoteBlockStates.register("captured-block-sync", mapOf(fixtureId to modOrders.getValue(fixtureId)))
            try {
                require(FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.DIRECT, directBytes))
                require(FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.DIRECT, byteArrayOf()))
                val complete = session.assertPacket(ChannelC2SP::class.java)
                require(complete.channel == FabricRemoteRegistrySync.COMPLETE && complete.rawData && complete.data.isEmpty())
                require(FabricRemoteRegistrySync.state(session)?.blockStatesMapped == true)
            } finally { completeOrders.close() }
        } finally { geckoOrders.close(); autoEntities.close(); autoProvider.close() }
        val installedStates = session.registries.blockState.size
        require(installedStates == manifest["blockPalette"]["states"].asInt() && allCapturedStates.size == installedStates)
        require(allCapturedStates.all { (id, state) -> session.registries.blockState.forceGet(id) === state })
        require(session.registries.blockState.forceGet(installedStates) == null)
        require(session.registries.blockState.size == installedStates && session.registries.blockState.count() == installedStates)
        require(session.registries.blockState.getOrNull(0) == null)
        require(runCatching { session.registries.blockState[capturedModStates.keys.first()] = capturedModStates.values.first() }.isFailure)
        require(runCatching { FabricRemoteBlockStates.install(session, remoteBlocks, invalidOrder) }.isFailure)
        val duplicateOrder = orderedStates.toMutableMap().apply {
            val key = ResourceLocation.of("geckolib:gecko_habitat")
            this[key] = getValue(key).toMutableList().apply { this[0] = this[1] }
        }
        require(runCatching { FabricRemoteBlockStates.install(session, remoteBlocks, duplicateOrder) }.isFailure)
        val sparseBlocks = remoteBlocks.toMutableMap().apply { this[ResourceLocation.of("geckolib:gecko_habitat")] = remoteBlocks.size + 5 }
        require(runCatching { FabricRemoteBlockStates.install(session, sparseBlocks, orderedStates) }.isFailure)
        require(allCapturedStates.all { (id, state) -> session.registries.blockState.forceGet(id) === state })
        val facingTrace = manifest["facingPackets"]
        val coordinates = facingTrace["position"].map { it.asInt() }
        require(coordinates.size == 3 && facingTrace["packets"].size() == 12)
        val position = BlockPosition(coordinates[0], coordinates[1], coordinates[2])
        val capturedPackets = facingTrace["packets"].mapIndexed { index, info ->
            val data = Files.readAllBytes(trace.resolveSibling("minecraft-facing-$index.packet"))
            require(data.size == info["bytes"].asInt() && sha256(data) == info["sha256"].asText())
            info["stateId"].asInt() to data
        }.toMap()
        require(capturedPackets.size == 12 && capturedPackets.keys == capturedModStates.keys)
        session.world.dimension = DimensionProperties(minY = -64, height = 384, light = false, skyLight = false)
        session.world.chunks[position.chunkPosition] = ChunkData(biomeSource = DummyBiomeSource(null))
        fun packet(id: Int): BlockS2CP {
            val input = PlayInByteBuffer(requireNotNull(capturedPackets[id]), session)
            return BlockS2CP(input).also { require(input.readRemaining().isEmpty() && it.position == position) }
        }
        for ((id, expected) in capturedModStates) {
            val packet = packet(id)
            require(packet.state === expected)
            packet.handle(session)
            require(session.world[position] === expected)
        }
        val result = mapOf("scope" to "Observed local 1.20.4 registry plus GeckoLib asset-inferred content; no Fabric sync was applied",
            "worldManifestSha256" to sha256(Files.readAllBytes(trace)), "paletteSha256" to sha256(bytes), "geckoJarSha512" to jarHash,
            "comparedAssetBlocks" to comparedAssetBlocks, "assetPropertyOrderDifferences" to orderDifferences, "counts" to counts, "samples" to samples,
            "fabricDirectDecode" to mapOf("registries" to actualRegistries.size, "packetSha256" to sha256(directBytes), "truncatedControl" to true,
                "entityTypesApplied" to entityMap.size, "observedEntityDefinitions" to missingEntities.size, "entityDefinitionsSha256" to sha256(definitionBytes), "fragments" to 3,
                "blockRegistryIdsObserved" to requireNotNull(decoded[FabricRemoteRegistrySync.BLOCK]).size,
                "scope" to "Fabric-generated payload fed to the configuration handler with observed entity dimensions and kinds; no network handshake or block-state synchronization"),
            "capturedPalettePacketReplay" to mapOf("states" to capturedModStates.size, "wrongMappingControl" to true, "installedStates" to installedStates,
                "configurationMapped" to true, "incompleteRegistrationControl" to true,
                "scope" to "Reserialized Minecraft block updates after configuration replay; pinned GeckoLib orders from adapter and diagnostic fixture order supplied explicitly"))
        Files.writeString(output, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(result))
        } finally { bridge.close() }
    }
}
