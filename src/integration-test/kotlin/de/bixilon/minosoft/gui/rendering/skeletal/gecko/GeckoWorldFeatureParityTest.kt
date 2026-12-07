/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureManager
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.session.SessionDataPackManager
import de.bixilon.minosoft.assets.model.generation.ContentFidelityLoader
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoLibParser
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawAnimation
import de.bixilon.minosoft.data.entities.entities.LivingEntity
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil
import de.bixilon.minosoft.gui.rendering.entities.feature.skeletal.SkeletalFeature
import de.bixilon.minosoft.gui.rendering.entities.renderer.RoutedSkeletalEntityRenderer
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteEntityDefinition
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteEntityKind
import de.bixilon.minosoft.modding.loader.fabric.FabricRemoteRegistrySync
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertPacket
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.packets.s2c.play.entity.spawn.EntityObjectSpawnS2CP
import de.bixilon.minosoft.protocol.packets.s2c.play.entity.spawn.EntityDestroyS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.util.json.Jackson
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.nio.charset.StandardCharsets
import java.util.UUID
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibEntityModelRegistry
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentIdentity
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds

/** Replays a game spawn payload through the routed nonliving entity renderer. */
class GeckoWorldFeatureParityTest {
    @Test
    fun featureUpdatesMatchWorldTrace() {
        val trace = Path.of(System.getProperty("gecko.worldTrace") ?: throw SkipException("No world trace supplied"))
        val output = Path.of(requireNotNull(System.getProperty("gecko.worldFeatureOutput")))
        val fixture = Path.of(requireNotNull(System.getProperty("gecko.worldFixture")))
        val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
        val traceBytes = Files.readAllBytes(trace)
        val manifest = Jackson.MAPPER.readTree(traceBytes)
        require(manifest["status"]?.asText() == "exploratory")
        fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        fun verified(name: String): ByteArray {
            val path = fixture.resolve(name)
            val bytes = Files.readAllBytes(path)
            require(manifest["inputsSha256"]?.get(repository.relativize(path).toString())?.asText() == hash(bytes)) { "Fixture changed: $name" }
            return bytes
        }
        val parser = GeckoLibParser()
        val geometry = parser.parseGeometry(ResourceLocation("acceptance", "geo/fixture.geo.json"), verified("fixture.geo.json").inputStream()).models.single()
        val animations = parser.parseAnimations(ResourceLocation("acceptance", "animations/fixture.animation.json"), verified("fixture.animation.json").inputStream())
        val model = SkeletalModelBinder.bind(parser.attachAnimations(geometry, animations)).model
        val raw = GeckoLibRawAnimation.begin().thenLoop("animation.fixture.wave")
        GeckoLibControllerBindingRegistry.register("world-feature-acceptance", requireNotNull(model.contentIdentity)) {
            listOf(GeckoLibControllerDefinition("world-wave", transitionSeconds = 0f,
                predicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.PlayRaw(raw) }))
        }.use { registration ->
            IT.VERSION // Initialize the integration-test version registry.
            val entities = EntityRendererTestUtil.create(version = "1.20.4")
            val session = entities.session
            val identifier = ResourceLocation("gecko_reference", "fixture")
            entities.context::profile.forceSet(session.profiles.rendering)
            entities.context::textures.forceSet(DummyTextureManager(entities.context))
            val loader = entities.context.models.skeletal
            val parserRegistration = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
            val dataPacks = SessionDataPackManager()
            session::dataPacks.forceSet(dataPacks)
            val assets = MemoryAssetsManager()
            assets.push(ResourceLocation("acceptance", "geo/fixture.geo.json"), verified("fixture.geo.json"))
            assets.push(ResourceLocation("acceptance", "animations/fixture.animation.json"), verified("fixture.animation.json"))
            assets.push(ResourceLocation("acceptance", "textures/__content/geometry.unknown.png"), verified("textures/texture-01.png"))
            session.assets.add(assets)
            session.contentFidelity.reload { ContentFidelityLoader(session.assets, dataPacks).prepare() }
            loader.registerContentFidelity()
            loader.load(SimpleLatch(0))
            entities.context.textures.static.load(SimpleLatch(0))
            entities.context.textures.static.upload(SimpleLatch(0))
            loader.bake(SimpleLatch(0))
            loader.upload()
            val route = GeckoLibEntityModelRegistry.register("world-packet-acceptance", identifier, requireNotNull(model.contentIdentity))
            val modelName = requireNotNull(loader.contentModel(identifier))
            val baked = requireNotNull(loader[modelName])
            require(baked.contentIdentity == model.contentIdentity && "animation.fixture.wave" in baked.neutralAnimations)
            @Suppress("UNCHECKED_CAST")
            val models = loader.javaClass.getDeclaredField("baked").apply { isAccessible = true }
                .get(loader) as MutableMap<ResourceLocation, BakedSkeletalModel>
            val wrongIdentity = SkeletalContentIdentity(ResourceLocation("acceptance", "geo/wrong.geo.json"), SkeletalContentFormat.GECKOLIB, "geometry.wrong")
            models[modelName] = baked.copy(contentIdentity = wrongIdentity)
            val provider = FabricRemoteRegistrySync.install("world-packet-acceptance")
            val definition = FabricRemoteRegistrySync.register("world-packet-acceptance", listOf(
                FabricRemoteEntityDefinition(identifier, 1f, 2f, FabricRemoteEntityKind.ENTITY)))
            try {
            val packetInfo = requireNotNull(manifest["lifecycle"]?.get("spawnPacket"))
            val rawType = packetInfo["rawType"].asInt()
            val entityId = manifest["lifecycle"]["entityId"].asInt()
            val uuid = UUID.fromString(manifest["lifecycle"]["uuid"].asText())
            val advertised = FabricRemoteRegistrySync.COMPLETE.toString().toByteArray(StandardCharsets.US_ASCII)
            require(FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.REGISTER, advertised))
            session.assertPacket(ChannelC2SP::class.java)
            val direct = OutByteBuffer().apply {
                writeVarInt(1); writeString(""); writeVarInt(1); writeString("entity_type")
                writeVarInt(1); writeString(identifier.namespace); writeVarInt(1); writeVarInt(rawType)
                writeVarInt(1); writeString(identifier.path)
            }.toArray()
            require(FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.DIRECT, direct))
            require(FabricRemoteRegistrySync.handleConfiguration(session, FabricRemoteRegistrySync.DIRECT, byteArrayOf()))
            session.assertPacket(ChannelC2SP::class.java)
            require(FabricRemoteRegistrySync.state(session)?.entityTypes?.get(identifier) == rawType)
            val packetBytes = Files.readAllBytes(trace.resolveSibling("minecraft-world-spawn.packet"))
            require(packetBytes.size == packetInfo["bytes"].asInt() && hash(packetBytes) == packetInfo["sha256"].asText())
            val input = PlayInByteBuffer(packetBytes, session)
            val spawn = EntityObjectSpawnS2CP(input)
            require(input.readRemaining().isEmpty() && spawn.entityId == entityId && spawn.entityUUID == uuid)
            entities.renderers.init()
            spawn.handle(session)
            val proxy = requireNotNull(session.world.entities[entityId])
            require(proxy === spawn.entity && proxy.type.identifier == identifier && proxy !is LivingEntity)
            entities.queue.work()
            val renderer = proxy.renderer as? RoutedSkeletalEntityRenderer ?: error("Routed nonliving entity did not select RoutedSkeletalEntityRenderer")
            renderer.update(now(), 0.0.seconds, false)
            require(renderer.model == null) { "Routed entity accepted a different model identity" }
            models[modelName] = baked
            renderer.update(now(), 0.0.seconds, false)
            var feature = requireNotNull(renderer.model) { "Routed entity did not acquire its skeletal feature" }
            feature.prepare()
            renderer.matrix.clearAssign()
            var instance = feature.instance
            try {
                instance.update(Vec3f.EMPTY, renderer.matrix.unsafe)
                fun transforms() = instance.transform.children.getValue("root").let { root ->
                    mapOf("root" to root, "arm" to root.children.getValue("arm"))
                }
                val samples = manifest["lifecycle"]?.get("animation")?.get("poseSamples")
                require(samples?.isArray == true && samples.size() >= 10)
                val errors = linkedMapOf("root" to 0.0, "arm" to 0.0)
                var previousTick: Double? = null
                var previousOffset: Double? = null
                var loopResets = 0
                var compared = 0
                var controllerMismatches = 0
                var reloaded = false
                var lastReference = emptyMap<String, List<Double>>()
                val basis = doubleArrayOf(-1.0, 1.0, -1.0, 1.0)
                fun compare(reference: Map<String, List<Double>>, destination: MutableMap<String, Double>) {
                    val outer = instance.matrix.unsafe
                    // Minecraft's tracked bone matrices are model-space; remove
                    // the spawned entity's outer yaw from Minosoft's matrices.
                    require((0..2).all { abs(outer[it, 3]) < 0.00001f && abs(outer[3, it]) < 0.00001f })
                    for (a in 0..2) for (b in 0..2) {
                        val dot = (0..2).sumOf { k -> (outer[k, a] * outer[k, b]).toDouble() }
                        require(abs(dot - if (a == b) 1.0 else 0.0) < 0.00001)
                    }
                    for (name in listOf("root", "arm")) {
                        val bone = transforms().getValue(name)
                        val pivot = bone.pivot
                        val matrix = reference.getValue(name)
                        fun local(row: Int, column: Int): Double = if (row == 3) bone.matrix.unsafe[row, column].toDouble()
                            else (0..2).sumOf { k -> (outer[k, row] * bone.matrix.unsafe[k, column]).toDouble() }
                        for (row in 0..3) for (column in 0..3) {
                            val actual = if (column < 3) local(row, column) else
                                local(row, 3) + local(row, 0) * pivot.x + local(row, 1) * pivot.y + local(row, 2) * pivot.z
                            val expected = matrix[column * 4 + row] * basis[row] * basis[column]
                            require(actual.isFinite() && expected.isFinite())
                            destination[name] = maxOf(destination.getValue(name), abs(actual - expected))
                        }
                    }
                }
                for (sample in samples) {
                    if (compared >= 100 && !reloaded) {
                        val before = instance.geckoAnimation.inspection.controllers.single()
                        renderer.reloadContentModel()
                        renderer.enqueueUnload()
                        require(renderer.model == null)
                        entities.retirementQueue.work()
                        renderer.update(now(), 0.0.seconds, false)
                        feature = requireNotNull(renderer.model) { "Routed renderer did not reacquire its model" }
                        feature.prepare()
                        renderer.matrix.clearAssign()
                        instance = feature.instance
                        val after = instance.geckoAnimation.inspection.controllers.single()
                        require(after.currentClip == before.currentClip && abs(after.elapsedSeconds - before.elapsedSeconds) < 0.00001f) {
                            "Controller state was not retained across content reload"
                        }
                        reloaded = true
                    }
                    val tick = sample["animationTick"].asDouble()
                    val offset = sample["tickOffset"].asDouble()
                    val delta = previousTick?.let { (tick - it) / 20.0 } ?: 0.0
                    require(tick.isFinite() && offset.isFinite() && delta >= 0.0)
                    if (previousTick == null || tick > requireNotNull(previousTick)) {
                        proxy::age.forceSet(sample["age"].asInt())
                        proxy.renderInfo::partialTick.forceSet(sample["tickDelta"].floatValue())
                        feature.update(delta.seconds)
                    }
                    previousTick = tick
                    if (sample["state"]?.asText() != "RUNNING") continue
                    previousOffset?.let { if (offset - it > 10.0) loopResets++ }
                    previousOffset = offset
                    if (instance.geckoAnimation.inspection.controllers.singleOrNull()?.currentClip != "animation.fixture.wave") controllerMismatches++
                    lastReference = listOf("root", "arm").associateWith { name ->
                        val matrix = sample[name + "Matrix"]
                        require(matrix?.isArray == true && matrix.size() == 16)
                        matrix.map { it.asDouble() }
                    }
                    compare(lastReference, errors)
                    compared++
                }
                registration.close()
                require(!instance.geckoAnimation.active)
                feature.update(0.0.seconds)
                val closedErrors = linkedMapOf("root" to 0.0, "arm" to 0.0)
                compare(lastReference, closedErrors)
                val destroyBytes = OutByteBuffer().apply { writeVarInt(1); writeVarInt(entityId) }.toArray()
                val destroyInput = PlayInByteBuffer(destroyBytes, session)
                EntityDestroyS2CP(destroyInput).handle(session)
                require(destroyInput.readRemaining().isEmpty() && session.world.entities[entityId] == null)
                entities.queue.work()
                require(proxy.renderer == null) { "Renderer remained attached after entity removal" }
                entities.retirementQueue.work()
                val result = Jackson.MAPPER.createObjectNode().apply {
                    put("schema", 1); put("scope", "Minecraft server spawn payload decoded and routed to Minosoft nonliving Gecko entity renderer; normal content-fidelity discovery and baking with in-memory fixture assets, outer entity rotation removed, no live connection or world framebuffer")
                    put("worldManifestSha256", hash(traceBytes)); put("samples", compared); put("tolerance", 0.0001)
                    put("spawnPacketSha256", hash(packetBytes)); put("rawType", rawType); put("entityId", entityId); put("entityUuid", uuid.toString())
                    put("syntheticDestroyApplied", true)
                    put("productionContentLoaderUsed", true)
                    put("routedRendererSelected", true)
                    put("mismatchedModelRejected", true)
                    put("reloadStatePreserved", reloaded)
                    putObject("featureMatrixMaxAbsoluteError").apply { errors.forEach { (name, error) -> put(name, error) } }
                    put("observedLoopResets", loopResets); put("controllerMismatches", controllerMismatches)
                    put("closedRegistrationMaxError", closedErrors.values.max())
                }
                require(!Files.exists(output))
                Files.writeString(output, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(result) + "\n")
                assertTrue(compared >= 100 && reloaded && loopResets >= 1 && controllerMismatches == 0, "Incomplete feature replay")
                assertTrue(errors.values.all { it <= 0.0001 }, "SkeletalFeature differs from Minecraft: $errors")
                assertTrue(closedErrors.values.max() > 0.1, "Closed registration control did not change the pose: $closedErrors")
            } finally {
                if (proxy.renderer != null) entities.renderers.remove(proxy)
                entities.retirementQueue.work()
            }
            } finally { definition.close(); provider.close(); route.close(); loader.unload(); session.contentFidelity.close(); parserRegistration.close() }
        }
    }
}
