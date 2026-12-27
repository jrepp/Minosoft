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
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.MemoryAssetsManager
import de.bixilon.minosoft.assets.session.SessionDataPackManager
import de.bixilon.minosoft.assets.model.generation.ContentFidelityLoader
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.SkeletalModelTarget
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoLibParser
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.*
import de.bixilon.minosoft.assets.model.skeletal.runtime.CemTransformProperty
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.equipment.EquipmentSlots
import de.bixilon.minosoft.data.entities.entities.animal.Pig
import de.bixilon.minosoft.data.entities.entities.player.Arms
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil
import de.bixilon.minosoft.gui.rendering.entities.EntityRendererTestUtil.create
import de.bixilon.minosoft.gui.rendering.entities.feature.item.ItemFeature
import de.bixilon.minosoft.gui.rendering.camera.arm.HeldItemRenderer
import de.bixilon.minosoft.gui.rendering.camera.arm.FirstPersonItemTransform
import de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.skeletal.GeckoLibBlockEntityRenderer
import de.bixilon.minosoft.data.entities.block.container.storage.ChestBlockEntity
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperties
import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.world.positions.InSectionPosition
import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel
import de.bixilon.minosoft.data.registries.dimension.DimensionProperties
import de.bixilon.minosoft.data.world.biome.source.DummyBiomeSource
import de.bixilon.minosoft.data.world.chunk.chunk.ChunkData
import de.bixilon.minosoft.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates
import de.bixilon.minosoft.protocol.packets.s2c.play.block.BlockS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.modding.loader.fabric.FabricContentBlock
import de.bixilon.minosoft.modding.loader.fabric.FabricContentDefinition
import de.bixilon.minosoft.modding.loader.fabric.FabricGeckoBlockEntity
import de.bixilon.minosoft.modding.loader.fabric.FabricGeckoContentBlock
import de.bixilon.minosoft.modding.loader.fabric.FabricSessionContentBridge
import de.bixilon.minosoft.modding.loader.fabric.FabricWorldContent
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureManager
import de.bixilon.minosoft.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.util.json.Jackson
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds

/** Retained Minecraft GeoItem clock replay through the actual routed item feature. */
class GeckoItemFeatureParityTest {
    @Test
    fun itemFeatureMatchesCapturedClock() {
        skipWithout("gecko.repository")
        val root = Path.of(requireNotNull(System.getProperty("gecko.repository")))
        val fixture = root.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror")
        val trace = Jackson.MAPPER.readTree(Files.readAllBytes(root.resolve("src/test/resources/geckolib/item-clock-timing-trace.json")))
        val samples = trace["samples"]
        require(samples.isArray && samples.size() >= 100)
        fun bytes(name: String): ByteArray {
            val path = fixture.resolve(name)
            val data = Files.readAllBytes(path)
            val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
            require(trace["captureInputsSha256"][root.relativize(path).toString()]?.asText() == digest) { "Captured fixture differs: $name" }
            if (name == "fixture.animation.json") {
                val captured = "src/integration-test/resources/content_fidelity/blockbench-gecko-inherited-mirror/fixture.animation.json"
                require(trace["captureInputsSha256"][captured]?.asText() == digest) { "Captured animation differs" }
            }
            return data
        }
        val parser = GeckoLibParser()
        val geometry = parser.parseGeometry(ResourceLocation("acceptance", "geo/fixture.geo.json"), bytes("fixture.geo.json").inputStream()).models.single()
        val animations = parser.parseAnimations(ResourceLocation("acceptance", "animations/fixture.animation.json"), bytes("fixture.animation.json").inputStream())
        val model = SkeletalModelBinder.bind(parser.attachAnimations(geometry, animations)).model
        val identity = requireNotNull(model.contentIdentity)
        val raw = GeckoLibRawAnimation.begin().thenLoop("animation.fixture.wave")
        val binding = GeckoLibControllerBindingRegistry.register("item-feature-acceptance", identity) {
            listOf(GeckoLibControllerDefinition("item-clock", transitionSeconds = 0f,
                predicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.PlayRaw(raw) }))
        }
        val itemId = ResourceLocation.of("minecraft:stick")
        val route = GeckoLibItemModelRegistry.register("item-feature-acceptance", itemId, identity)
        val fallbackTexture = ResourceLocation.of("acceptance:textures/entity/fixture.png")
        val entityTexture = GeckoLibEntityTextureRegistry.register("item-feature-acceptance", identity,
            GeckoLibEntityTextureDefinition(fallbackTexture, setOf(fallbackTexture)))
        val parserRegistration = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        try {
            IT.VERSION
            val entities = EntityRendererTestUtil.create(version = "1.20.4")
            val session = entities.session
            entities.context::profile.forceSet(session.profiles.rendering)
            entities.context::textures.forceSet(DummyTextureManager(entities.context))
            val dataPacks = SessionDataPackManager()
            session::dataPacks.forceSet(dataPacks)
            val assets = MemoryAssetsManager()
            assets.push(ResourceLocation("acceptance", "geo/fixture.geo.json"), bytes("fixture.geo.json"))
            assets.push(ResourceLocation("acceptance", "animations/fixture.animation.json"), bytes("fixture.animation.json"))
            assets.push(ResourceLocation("acceptance", "textures/__content/geometry.unknown.png"), bytes("textures/texture-01.png"))
            assets.push(fallbackTexture, bytes("textures/texture-01.png"))
            session.assets.add(assets)
            session.contentFidelity.reload { ContentFidelityLoader(session.assets, dataPacks).prepare() }
            val loader = entities.context.models.skeletal
            loader.registerContentFidelity(); loader.load(SimpleLatch(0))
            entities.context.textures.static.load(SimpleLatch(0)); entities.context.textures.static.upload(SimpleLatch(0))
            loader.bake(SimpleLatch(0)); loader.upload()
            val renderer = entities.create(Pig)
            renderer.distance2 = 0.0
            val item = requireNotNull(session.registries.item[itemId])
            var clock = samples[0]["tick"].asDouble()
            val feature = ItemFeature(renderer, ItemStack(item), DisplayPositions.GROUND, many = false, geckoClockTicks = { clock })
            val field = ItemFeature::class.java.getDeclaredField("skeletal").apply { isAccessible = true }
            fun instance() = field.get(feature) as? SkeletalInstance ?: error("Item route did not create a skeletal instance")
            val properties = TransformInstance::class.java.declaredMethods.single { it.name.startsWith("partProperties") }.apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            fun part(bone: TransformInstance): Map<CemTransformProperty, Float> = properties.invoke(bone) as Map<CemTransformProperty, Float>
            var baseline: List<Float>? = null
            var previous: Double? = null
            var reloaded = false
            var shiftedMismatches = 0
            val errors = mutableListOf<String>()
            try {
                for ((index, sample) in samples.withIndex()) {
                    clock = sample["tick"].asDouble()
                    val delta = previous?.let { (clock - it) / 20.0 } ?: 0.0
                    require(delta >= 0.0)
                    if (index == 100) {
                        feature.reloadContentModel(); feature.enqueueUnload(); entities.retirementQueue.work()
                        reloaded = true
                    }
                    feature.update(delta.seconds)
                    feature.prepare()
                    val inst = instance()
                    require(inst.model.contentIdentity == identity && inst.geckoAnimation.active)
                    val rootBone = inst.transform.children.getValue("root")
                    val arm = rootBone.children.getValue("arm")
                    val rootPart = part(rootBone); val armPart = part(arm)
                    val values = listOf(rootPart.getValue(CemTransformProperty.ROTATE_Y), armPart.getValue(CemTransformProperty.ROTATE_X),
                        armPart.getValue(CemTransformProperty.TRANSLATE_Y), armPart.getValue(CemTransformProperty.SCALE_X))
                    if (baseline == null) baseline = values
                    val base = requireNotNull(baseline)
                    val first = samples[0]
                    val expected = listOf(sample["rootY"].floatValue() - first["rootY"].floatValue(),
                        -(sample["armX"].floatValue() - first["armX"].floatValue()),
                        sample["armY"].floatValue() - first["armY"].floatValue(),
                        sample["armScaleX"].floatValue())
                    val actual = listOf(values[0] - base[0], values[1] - base[1], values[2] - base[2], values[3])
                    if (expected.zip(actual).any { (a, b) -> abs(a - b) > 0.0001f } && errors.size < 5)
                        errors += "frame $index: game=$expected feature=$actual"
                    val shifted = samples[minOf(index + 10, samples.size() - 1)]
                    val wrong = listOf(shifted["rootY"].floatValue() - first["rootY"].floatValue(),
                        -(shifted["armX"].floatValue() - first["armX"].floatValue()),
                        shifted["armY"].floatValue() - first["armY"].floatValue(), shifted["armScaleX"].floatValue())
                    if (wrong.zip(actual).any { (a, b) -> abs(a - b) > 0.0001f }) shiftedMismatches++
                    previous = clock
                }
                check(reloaded && errors.isEmpty() && shiftedMismatches >= 20) {
                    "shifted mismatches=$shiftedMismatches; " + errors.joinToString("; ")
                }
            } finally {
                feature.unload()
                entities.retirementQueue.work()
            }
            val player = session.player
            entities.context::thread.forceSet(Thread.currentThread())
            de.bixilon.minosoft.data.entities.entities.Entity::class.java.getDeclaredField("physics").apply { isAccessible = true }.set(player, player.createPhysics())
            val previousModel = item.model
            item.model = null
            player.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(item)
            entities.context.skeletal.init()
            entities.context.skeletal.postInit()
            try {
                for (hand in listOf(Arms.RIGHT, Arms.LEFT)) {
                    clock = samples[0]["tick"].asDouble()
                    val held = HeldItemRenderer(entities.context) { clock }
                    held.postInit()
                    val heldField = HeldItemRenderer::class.java.getDeclaredField("skeletal").apply { isAccessible = true }
                    var initial: List<Float>? = null
                    var compared = 0
                    try {
                        for ((index, sample) in samples.withIndex()) {
                            clock = sample["tick"].asDouble()
                            held.draw(player, EquipmentSlots.MAIN_HAND, hand, Mat4f())
                            val inst = heldField.get(held) as? SkeletalInstance ?: error("Held item did not select the skeletal route")
                            require(inst.model.contentIdentity == identity && inst.geckoAnimation.active)
                            val rootBone = inst.transform.children.getValue("root")
                            val armBone = rootBone.children.getValue("arm")
                            val rootPart = part(rootBone); val armPart = part(armBone)
                            val values = listOf(rootPart.getValue(CemTransformProperty.ROTATE_Y), armPart.getValue(CemTransformProperty.ROTATE_X),
                                armPart.getValue(CemTransformProperty.TRANSLATE_Y), armPart.getValue(CemTransformProperty.SCALE_X))
                            if (initial == null) initial = values
                            val base = requireNotNull(initial); val first = samples[0]
                            val expected = listOf(sample["rootY"].floatValue() - first["rootY"].floatValue(),
                                -(sample["armX"].floatValue() - first["armX"].floatValue()),
                                sample["armY"].floatValue() - first["armY"].floatValue(), sample["armScaleX"].floatValue())
                            val actual = listOf(values[0] - base[0], values[1] - base[1], values[2] - base[2], values[3])
                            check(expected.zip(actual).all { (a, b) -> abs(a - b) <= 0.0001f }) {
                                "$hand frame $index: game=$expected held=$actual"
                            }
                            val matrix = FirstPersonItemTransform.create(hand, Mat4f(), false, player.armSwing.progress(hand))
                            check((0..3).all { row -> (0..3).all { column -> abs(inst.matrix[row, column] - matrix[row, column]) < 0.00001f } })
                            if (index == 150) {
                                val before = inst.geckoAnimation.inspection
                                clock += 5.0
                                held.draw(player, EquipmentSlots.MAIN_HAND, hand, Mat4f(), translucent = true)
                                check(inst.geckoAnimation.inspection == before) { "Translucent pass advanced held animation" }
                            }
                            compared++
                        }
                        check(compared == samples.size())
                    } finally { held.unload() }
                }
                val blockTrace = Jackson.MAPPER.readTree(Files.readAllBytes(root.resolve("src/test/resources/geckolib/block-clock-timing-trace.json")))
                val blockSamples = blockTrace["samples"]
                require(blockSamples.isArray && blockSamples.size() >= 100)
                require(blockTrace["geckoSha512"].asText() == trace["geckoSha512"].asText())
                require(blockTrace["captureLogSha256"].asText().matches(Regex("[0-9a-f]{64}")))
                for (path in listOf("blockbench-gecko-explicit-mirror/fixture.geo.json", "blockbench-gecko-explicit-mirror/fixture.animation.json",
                    "blockbench-gecko-explicit-mirror/textures/texture-01.png", "blockbench-gecko-inherited-mirror/fixture.geo.json",
                    "blockbench-gecko-inherited-mirror/fixture.animation.json")) {
                    val input = "src/integration-test/resources/content_fidelity/$path"
                    val captured = requireNotNull(blockTrace["captureInputsSha256"][input]?.asText())
                    require(captured.matches(Regex("[0-9a-f]{64}")) && captured == trace["captureInputsSha256"][input]?.asText()) { "Block capture input differs: $input" }
                }
                val blockId = ResourceLocation.of("minecraft:chest")
                val blockState = requireNotNull(session.registries.block[blockId]).states.default
                val blockRoute = GeckoLibBlockEntityModelRegistry.register("block-clock-acceptance", blockId, identity, fullBright = true)
                try {
                    val modelName = requireNotNull(loader.contentModel(SkeletalModelTarget.BLOCK_ENTITY, blockId))
                    val baked = requireNotNull(loader[modelName])
                    val block = ChestBlockEntity(session, BlockPosition(0, 0, 0), blockState)
                    clock = blockSamples[0]["tick"].asDouble()
                    val blockRenderer = GeckoLibBlockEntityRenderer(block, entities.context, baked) { clock }
                    val fallbackBuffer = requireNotNull(baked.entityTextureLayers[fallbackTexture]?.meshes?.get(fallbackTexture)?.buffer as? DummyVertexBuffer)
                    require(fallbackBuffer.vertices > 0 && baked.mesh.buffer.vertices == 0) { "Fixture did not isolate the fallback texture mesh" }
                    val drawsBefore = fallbackBuffer.drawCount
                    val blockField = GeckoLibBlockEntityRenderer::class.java.getDeclaredField("skeletal").apply { isAccessible = true }
                    blockRenderer.load()
                    blockRenderer.update(LightLevel.EMPTY)
                    var initial: List<Float>? = null
                    var wrongSamples = 0
                    try {
                        for ((index, sample) in blockSamples.withIndex()) {
                            clock = sample["tick"].asDouble()
                            blockRenderer.draw()
                            if (index == 0) require(fallbackBuffer.drawCount == drawsBefore + 1) { "Block renderer skipped the registered fallback texture mesh" }
                            if (index == 0) require(entities.context.skeletal.lightmapShader.light == LightLevel.MAX.raw.toInt()) { "Full-bright block route did not override sampled light" }
                            val inst = blockField.get(blockRenderer) as SkeletalInstance
                            require(inst.geckoAnimation.active && inst.model.contentIdentity == identity)
                            if (index == 0) {
                                // North-facing blocks undo the standing-entity
                                // basis baked into the shared Gecko mesh.
                                check(abs(inst.matrix[0, 0] + 1f) < 0.00001f && abs(inst.matrix[2, 2] + 1f) < 0.00001f &&
                                    abs(inst.matrix[0, 2]) < 0.00001f && abs(inst.matrix[2, 0]) < 0.00001f)
                            }
                            val rootBone = inst.transform.children.getValue("root")
                            val armBone = rootBone.children.getValue("arm")
                            val sceneCapture = Class.forName("de.bixilon.minosoft.debug.SceneReviewCapture")
                            val snapshot = sceneCapture.methods.single { it.name.startsWith("capturePose") }
                                .invoke(sceneCapture.getField("INSTANCE").get(null), inst.transform) as com.fasterxml.jackson.databind.JsonNode
                            require(!snapshot["truncated"].asBoolean() && snapshot["bones"].map { it["path"].asText() }.toSet() == setOf("root", "root/arm"))
                            val uploaded = entities.context.skeletal.buffer.data
                            for (bone in snapshot["bones"]) {
                                val id = bone["transformId"].asInt(); val matrix = bone["renderMatrixColumnMajor"]
                                require(matrix.size() == 16)
                                for (component in 0 until 16) {
                                    check(matrix[component].floatValue() == uploaded.get(id * 16 + component)) {
                                        "Block frame $index transform $id component $component differs from the packed upload buffer"
                                    }
                                }
                            }
                            val rootPart = part(rootBone); val armPart = part(armBone)
                            val values = listOf(rootPart.getValue(CemTransformProperty.ROTATE_Y), armPart.getValue(CemTransformProperty.ROTATE_X),
                                armPart.getValue(CemTransformProperty.TRANSLATE_Y), armPart.getValue(CemTransformProperty.SCALE_X))
                            if (initial == null) initial = values
                            val base = requireNotNull(initial); val first = blockSamples[0]
                            val expected = listOf(sample["rootY"].floatValue() - first["rootY"].floatValue(),
                                -(sample["armX"].floatValue() - first["armX"].floatValue()),
                                sample["armY"].floatValue() - first["armY"].floatValue(), sample["armScaleX"].floatValue())
                            val actual = listOf(values[0] - base[0], values[1] - base[1], values[2] - base[2], values[3])
                            check(expected.zip(actual).all { (a, b) -> abs(a - b) <= 0.0001f }) {
                                "block frame $index: game=$expected block=$actual"
                            }
                            val shifted = blockSamples[minOf(index + 10, blockSamples.size() - 1)]
                            if (abs((shifted["armY"].floatValue() - first["armY"].floatValue()) - actual[2]) > 0.0001f) wrongSamples++
                            if (index == 50) {
                                val before = inst.geckoAnimation.inspection
                                clock += 5.0
                                blockRenderer.drawTranslucent()
                                check(inst.geckoAnimation.inspection == before) { "Block translucent pass advanced animation" }
                            }
                        }
                        check(wrongSamples >= 20) { "Block shifted-time control did not differ" }
                        (System.getProperty("gecko.blockFacingTrace") ?: System.getenv("GECKO_BLOCK_FACING_TRACE"))?.let { path ->
                            val manifest = Jackson.MAPPER.readTree(Files.readAllBytes(Path.of(path)))
                            val matrices = manifest["blockFacingMatrices"]
                            require(matrices.isArray && matrices.size() == 6)
                            val byDirection = matrices.associateBy { it["direction"].asText() }
                            require(byDirection.keys == Directions.entries.map { it.name.lowercase() }.toSet())
                            val stringProperty = object : BlockProperty<String>("facing") {
                                override fun parse(value: Any) = value.toString()
                                override fun iterator() = Directions.entries.map { it.name.lowercase() }.iterator()
                            }
                            var comparisons = 0
                            var maxError = 0f
                            var normalBasisMaxError = 0f
                            var wrongDirectionError = 0f
                            fun compare(direction: Directions, properties: Map<BlockProperty<*>, Any>, label: String) {
                                block.update(BlockState(blockState.block, properties, blockState.flags))
                                blockRenderer.draw()
                                val instance = blockField.get(blockRenderer) as SkeletalInstance
                                val reference = byDirection.getValue(direction.name.lowercase())["matrixRowMajor"]
                                require(reference.isArray && reference.size() == 16)
                                val offset = entities.context.camera.offset.offset
                                for (row in 0..3) for (column in 0..3) {
                                    var expected = reference[row * 4 + column].floatValue()
                                    if (column == 0 || column == 2) expected = -expected // Undo the retained standing basis.
                                    if (column == 3 && row < 3) expected -= when (row) { 0 -> offset.x.toFloat(); 1 -> offset.y.toFloat(); else -> offset.z.toFloat() }
                                    val error = abs(instance.matrix[row, column] - expected)
                                    maxError = maxOf(maxError, error)
                                    check(error < 0.00001f) {
                                        "$label $direction matrix [$row,$column]: upstream=$expected native=${instance.matrix[row, column]}"
                                    }
                                    if (direction == Directions.WEST && row == 0 && column == 2) {
                                        val wrong = -byDirection.getValue("east")["matrixRowMajor"][row * 4 + column].floatValue()
                                        wrongDirectionError = maxOf(wrongDirectionError, abs(instance.matrix[row, column] - wrong))
                                    }
                                }
                                val identity = de.bixilon.kmath.mat.mat4.f.MMat4f().apply { clearAssign() }
                                val normalBasis = de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceInitialNormal(identity.unsafe, instance.matrix.unsafe)
                                for (row in 0..2) for (column in 0..2) {
                                    val error = abs(normalBasis[column * 3 + row] - reference[row * 4 + column].floatValue())
                                    normalBasisMaxError = maxOf(normalBasisMaxError, error)
                                    check(error < .00001f) { "$label $direction normal basis differs at [$row,$column]" }
                                }
                                comparisons++
                            }
                            compare(Directions.NORTH, emptyMap(), "default")
                            for (direction in Directions.entries) {
                                compare(direction, mapOf(BlockProperties.FACING to direction), "native six-way")
                                compare(direction, mapOf(stringProperty to direction.name.lowercase()), "Fabric string")
                                if (direction !in setOf(Directions.UP, Directions.DOWN))
                                    compare(direction, mapOf(BlockProperties.FACING_HORIZONTAL to direction), "native horizontal")
                            }
                            check(comparisons == 17 && wrongDirectionError > 1f)
                            System.getProperty("gecko.blockFacingOutput")?.let { output ->
                                val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(path))).joinToString("") { "%02x".format(it) }
                                Files.writeString(Path.of(output), Jackson.MAPPER.createObjectNode().apply {
                                    put("schema", 1); put("worldManifestSha256", digest)
                                    put("comparisons", comparisons); put("maxMatrixError", maxError); put("normalBasisMaxError", normalBasisMaxError)
                                    put("wrongDirectionError", wrongDirectionError)
                                }.toPrettyString())
                            }
                        }
                    } finally { blockRenderer.unload() }
                    val lifecycle = Jackson.MAPPER.readTree(Files.readAllBytes(root.resolve("src/test/resources/geckolib/block-world-lifecycle.json")))
                    val recorded = lifecycle["placedBlock"]
                    require(lifecycle["schema"].asInt() == 1 && lifecycle["geckoSha512"].asText() == trace["geckoSha512"].asText())
                    require(lifecycle["worldManifestSha256"].asText().matches(Regex("[0-9a-f]{64}")))
                    require(recorded["drawsAtRemoval"].asInt() >= 10 && recorded["quietTicks"].asInt() >= 10)
                    require(recorded["diagnosticPixels"].asInt() >= 100 && recorded["removedDiagnosticPixels"].asInt() <= recorded["diagnosticPixels"].asInt() / 20)
                    require(listOf("imageSha256", "removedImageSha256").all { recorded[it].asText().matches(Regex("[0-9a-f]{64}")) })
                    val coordinates = recorded["position"].map { it.asInt() }
                    require(coordinates.size == 3)
                    val position = BlockPosition(coordinates[0], coordinates[1], coordinates[2])
                    val local = InSectionPosition(Math.floorMod(coordinates[0], 16), Math.floorMod(coordinates[1], 16), Math.floorMod(coordinates[2], 16))
                    entities.context::queue.forceSet(Queue())
                    val cache = ChunkMeshCache(entities.context, loader)
                    val firstBlock = ChestBlockEntity(session, position, blockState)
                    val firstRenderer = cache.createEntity(local, firstBlock) as? GeckoLibBlockEntityRenderer
                        ?: error("Chunk cache did not select the Gecko block route")
                    val firstInstance = blockField.get(firstRenderer) as SkeletalInstance
                    firstRenderer.load()
                    require(firstRenderer.contentModel === baked && firstInstance.state == SkeletalModelStates.LOADED)
                    cache.unmark()
                    require(cache.createEntity(local, firstBlock) === firstRenderer) { "Chunk cache recreated a retained block renderer" }
                    cache.cleanup(); entities.context.queue.work()
                    require(firstInstance.state == SkeletalModelStates.LOADED)
                    val replacementBlock = ChestBlockEntity(session, position, blockState)
                    val replacement = cache.createEntity(local, replacementBlock) as? GeckoLibBlockEntityRenderer
                        ?: error("Chunk cache did not select Gecko for a replacement block")
                    require(replacement !== firstRenderer)
                    val replacementInstance = blockField.get(replacement) as SkeletalInstance
                    replacement.load()
                    entities.context.queue.work()
                    require(firstInstance.state == SkeletalModelStates.UNLOADED && replacementInstance.state == SkeletalModelStates.LOADED)
                    // Simulate the reference's client removal: the next section pass does not mark the position.
                    cache.unmark(); cache.cleanup(); entities.context.queue.work()
                    require(cache.isEmpty && replacementInstance.state == SkeletalModelStates.UNLOADED) { "Removed block renderer remained cached" }
                    val packetTrace = Jackson.MAPPER.readTree(Files.readAllBytes(root.resolve("src/test/resources/geckolib/block-packet-trace.json")))
                    require(packetTrace["schema"].asInt() == 1 && packetTrace["geckoSha512"].asText() == trace["geckoSha512"].asText())
                    val packetCoords = packetTrace["position"].map { it.asInt() }
                    require(packetCoords.size == 3)
                    val packetPosition = BlockPosition(packetCoords[0], packetCoords[1], packetCoords[2])
                    val packetLocal = InSectionPosition(Math.floorMod(packetCoords[0], 16), Math.floorMod(packetCoords[1], 16), Math.floorMod(packetCoords[2], 16))
                    val placementId = packetTrace["packets"]["placed"]["stateId"].asInt()
                    require(placementId > 0 && packetTrace["packets"]["removed"]["stateId"].asInt() == 0)
                    val fixtureId = ResourceLocation.of("gecko_reference:clock_block")
                    val fixtureRoute = GeckoLibBlockEntityModelRegistry.register("packet-block-acceptance", fixtureId, identity)
                    val content = FabricWorldContent("gecko_reference", listOf(
                        FabricContentDefinition(fixtureId.toString(), true, false),
                        FabricContentDefinition("gecko_reference:ordinary", true, false),
                    ), emptyList(), "gecko-acceptance-fixture")
                    val bridge = FabricSessionContentBridge.register("packet-block-acceptance", content) { it === session }
                    try {
                    GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                    session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
                    val contentSession = requireNotNull(FabricSessionContentBridge.session(session))
                    val customBlock = contentSession.blocks[fixtureId.toString()] as? FabricGeckoContentBlock
                        ?: error("Fabric content bridge did not install the Gecko block-entity host")
                    require(contentSession.blocks["gecko_reference:ordinary"] is FabricContentBlock &&
                        contentSession.blocks["gecko_reference:ordinary"] !is FabricGeckoContentBlock)
                    val customState = customBlock.states.default
                    // The captured wire state ID is explicit; Fabric state-registry synchronization remains unimplemented.
                    session.registries.blockState[placementId] = customState
                    session.world.dimension = DimensionProperties(minY = -64, height = 384, light = false, skyLight = false)
                    session.world.chunks[packetPosition.chunkPosition] = ChunkData(biomeSource = DummyBiomeSource(null))
                    fun packet(kind: String): BlockS2CP {
                        val data = Files.readAllBytes(root.resolve("src/test/resources/geckolib/block-$kind.packet"))
                        val info = packetTrace["packets"][kind]
                        val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
                        require(data.size == info["bytes"].asInt() && digest == info["sha256"].asText())
                        val buffer = PlayInByteBuffer(data, session)
                        val decoded = BlockS2CP(buffer)
                        require(buffer.readRemaining().isEmpty() && decoded.position == packetPosition)
                        return decoded
                    }
                    val placed = packet("placed")
                    require(placed.state === customState)
                    placed.handle(session)
                    require(session.world[packetPosition] === customState)
                    val packetBlock = session.world.getBlockEntity(packetPosition) as? FabricGeckoBlockEntity
                        ?: error("Placement packet did not create the Fabric Gecko block entity")
                    require(packetBlock.state.block.identifier == fixtureId)
                    val packetCache = ChunkMeshCache(entities.context, loader)
                    val packetRenderer = packetCache.createEntity(packetLocal, packetBlock) as? GeckoLibBlockEntityRenderer
                        ?: error("Packet-created block did not select the Gecko renderer")
                    val packetInstance = blockField.get(packetRenderer) as SkeletalInstance
                    packetRenderer.load()
                    val removed = packet("removed")
                    require(removed.state == null)
                    removed.handle(session)
                    require(session.world[packetPosition] == null && session.world.getBlockEntity(packetPosition) == null)
                    packetCache.unmark(); packetCache.cleanup(); entities.context.queue.work()
                    require(packetCache.isEmpty && packetInstance.state == SkeletalModelStates.UNLOADED) { "Packet removal did not retire the block renderer" }
                    fixtureRoute.close()
                    require(customBlock.createBlockEntity(session, packetPosition, customState) == null) { "Closed route created a new block entity" }
                    } finally { bridge.close(); fixtureRoute.close() }
                    val routed = cache.createEntity(local, firstBlock) as? GeckoLibBlockEntityRenderer ?: error("Block route could not be reacquired")
                    val routedInstance = blockField.get(routed) as SkeletalInstance
                    routed.load()
                    blockRoute.close()
                    require(cache.createEntity(local, firstBlock) == null) { "Closed Gecko route continued selecting its renderer" }
                    entities.context.queue.work()
                    cache.cleanup(); entities.context.queue.work()
                    require(routedInstance.state == SkeletalModelStates.UNLOADED && cache.isEmpty) { "Closed route did not retire its renderer" }
                } finally { blockRoute.close() }
            } finally {
                item.model = previousModel
                player.equipment[EquipmentSlots.MAIN_HAND] = null
                entities.context.skeletal.unload()
            }
        } finally {
            parserRegistration.close(); entityTexture.close(); route.close(); binding.close()
        }
    }
}
