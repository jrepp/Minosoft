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

package de.bixilon.minosoft.assets.model.skeletal.gecko

import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerSet
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationSpeedHandler
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawLoopType
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawAnimation
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEvent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationEventType
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.assets.model.skeletal.runtime.CemTransformProperty
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalBonePose
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationController
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.skeletal.instance.apply
import de.bixilon.minosoft.gui.rendering.skeletal.instance.index
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoNormalScaleFactors
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceCubeNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoSequentialCubePositionMatrix
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceInitialNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.rotateGeckoExact
import de.bixilon.minosoft.gui.rendering.skeletal.instance.rotateSkeletalQuaternionExact
import de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance
import de.bixilon.minosoft.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.util.json.Jackson
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.DynamicTest.dynamicTest
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Pinned upstream controller and source-native controller consume the same exported clips. */
class GeckoUpstreamControllerTest : GeckoUpstreamControllerTestBase() {
    @TestFactory
    fun naturalistFlyingExpressions(): List<org.junit.jupiter.api.DynamicTest> {
        val jarName = System.getProperty("gecko.naturalistJar")
        assumeTrue(jarName != null, "Use :geckoNaturalistExpressionsReferenceTest")
        val jar = Path.of(requireNotNull(jarName))
        assertEquals("de03e454b3f06769c62a981f800952bc2e13d9879532238f657de4b175ff19b46b3b8729ec9be1dd7551dbc8780740ebd089e771b67a030c6f5987c353ca7f9a", digest(jar, "SHA-512"))
        val expressions = ZipFile(jar.toFile()).use { archive ->
            val prefix = "assets/naturalist/animations/"
            val entries = archive.entries().asSequence().filter { it.name.startsWith(prefix) && it.name.endsWith(".rp_anim.json") && '/' !in it.name.removePrefix(prefix) }.toList()
            require(entries.size == 28 && entries.map { it.name }.toSet().size == 28) { "Unexpected Naturalist animation inventory" }
            val otherVariables = Regex("\\b(?:v\\.|variable\\.|(?:query|q)\\.(?!anim_time\\b))", RegexOption.IGNORE_CASE)
            val animationTime = Regex("\\b(?:query|q)\\.anim_time\\b")
            val stateQuery = Regex("\\b(?:q\\.target_y_rotation|query\\.(?:vertical_speed|life_time))\\b")
            val found = sortedSetOf<String>()
            for (entry in entries) {
                require(entry.size in 1..16L * 1024 * 1024)
                val bytes = archive.getInputStream(entry).use { it.readNBytes(16 * 1024 * 1024 + 1) }
                require(bytes.size.toLong() == entry.size)
                val queue = java.util.ArrayDeque<com.fasterxml.jackson.databind.JsonNode>()
                queue.add(Jackson.MAPPER.readTree(bytes))
                while (queue.isNotEmpty()) {
                    val node = queue.removeFirst()
                    if (node.isTextual && (animationTime.containsMatchIn(node.textValue()) && !otherVariables.containsMatchIn(node.textValue()) || stateQuery.containsMatchIn(node.textValue()))) found += node.textValue()
                    if (node.isContainerNode) node.elements().forEachRemaining(queue::addLast)
                }
            }
            require(found.size == 354) { "Unexpected Naturalist controlled expression inventory: ${found.size}" }
            found.toList()
        }
        val variants = expressions.map { it to false } + expressions.filter { Regex("\\bthis\\b").containsMatchIn(it) }.map { it to true }
        require(variants.size == 356) { "Unexpected default-this expression inventory" }
        return variants.map { (expression, unsetThis) -> dynamicTest(if (unsetThis) "unset this: $expression" else expression) {
            lateinit var clip: SkeletalAnimationClip
            val edit: (ByteArray) -> ByteArray = { input ->
                val root = Jackson.MAPPER.readTree(input) as ObjectNode
                val bones = root["animations"][UPSTREAM_WAVE]["bones"]
                for ((bone, channel) in listOf("root" to "rotation", "arm" to "position", "arm" to "scale")) {
                    (bones[bone][channel] as ObjectNode).putArray("1.0").add(expression).add(expression).add(expression)
                }
                Jackson.MAPPER.writeValueAsBytes(root).also { bytes ->
                    clip = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream()).getValue(UPSTREAM_WAVE)
                }
            }
            withControllers(editFixture = edit) { upstream, _, _ ->
                val differences = mutableListOf<String>()
                for (tick in listOf(0.0, 1.0, 6.0, 11.0, 16.0, 21.0, 26.0, 31.0, 40.0)) {
                    val time = ((tick - 1.0) / 20.0).coerceAtLeast(0.0)
                    val lifetime = tick / 10.0
                    val targetYaw = if (tick < 16.0) 60.0 else -20.0
                    val verticalSpeed = if (tick < 16.0) -0.4 else 0.6
                    val self = 2.0
                    upstream.setMolang("query.anim_time", time)
                    upstream.setMolang("query.life_time", lifetime)
                    upstream.setMolang("q.target_y_rotation", targetYaw)
                    upstream.setMolang("query.vertical_speed", verticalSpeed)
                    if (!unsetThis) upstream.setMolang("this", self)
                    upstream.process(tick)
                    val stateData = mutableMapOf("q.target_y_rotation" to targetYaw, "query.vertical_speed" to verticalSpeed)
                    if (!unsetThis) stateData["this"] = self
                    val state = GeckoLibAnimationState(lifetime.toFloat(), data = stateData)
                    val pose = SkeletalAnimationEvaluator.evaluate(clip, time, state.expressionContext(animationTime = { time }))
                    val rotation = pose.bones.getValue("root").rotation
                    val position = pose.bones.getValue("arm").translation
                    val scale = pose.bones.getValue("arm").scale
                    val values = listOf(
                        "rotation.x" to (upstream.boneValue("root", "getRotX") to (-rotation.x * Math.PI / 180.0).toFloat()),
                        "rotation.y" to (upstream.boneValue("root", "getRotY") to (-rotation.y * Math.PI / 180.0).toFloat()),
                        "rotation.z" to (upstream.boneValue("root", "getRotZ") to (rotation.z * Math.PI / 180.0).toFloat()),
                        "position.x" to (upstream.boneValue("arm", "getPosX") to position.x),
                        "position.y" to (upstream.boneValue("arm", "getPosY") to position.y),
                        "position.z" to (upstream.boneValue("arm", "getPosZ") to position.z),
                        "scale.x" to (upstream.boneValue("arm", "getScaleX") to scale.x),
                        "scale.y" to (upstream.boneValue("arm", "getScaleY") to scale.y),
                        "scale.z" to (upstream.boneValue("arm", "getScaleZ") to scale.z),
                    )
                    for ((channel, pair) in values) if (kotlin.math.abs(pair.first - pair.second) > 0.0001f)
                        differences += "$channel tick $tick: upstream=${pair.first} local=${pair.second}"
                }
                assertTrue(differences.isEmpty(), differences.joinToString("; "))
            }
        } }
    }

    @Test
    fun candidateUpstreamProcessorPoses() {
        compareCandidateProcessorPoses(allowExpressions = false)
    }

    @Test
    fun naturalistFireflyProcessorPoses() {
        compareCandidateProcessorPoses(allowExpressions = true)
    }

    @Test
    fun naturalistAlligatorProcessorPoses() {
        compareCandidateProcessorPoses(allowExpressions = true, alligator = true)
    }

    @Test
    fun naturalistAlligatorGlowMaskReference() {
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        assumeTrue(names.all { System.getProperty("gecko.$it") != null }
            && System.getProperty("gecko.candidateGeometry") != null && System.getProperty("gecko.glowReferenceOutput") != null,
            "Use :geckoNaturalistAlligatorGlowReferenceTest with configured reference artifacts")
        val root = Path.of(requireNotNull(System.getProperty("gecko.candidateGeometry")))
        val output = Path.of(requireNotNull(System.getProperty("gecko.glowReferenceOutput")))
        val verifier = GeckoBakedGeometryReferenceTest()
        val baseBytes = verifier.verifiedCandidateFile(root, "textures/texture-01.png")
        val maskBytes = verifier.verifiedCandidateFile(root, "glowmask.png")
        val directory = Files.createTempDirectory("gecko-glow-loader-")
        val assets = de.bixilon.minosoft.assets.directory.DirectoryAssetsManager(directory)
        val local = try {
            val target = directory.resolve("assets/acceptance/textures/entity")
            Files.createDirectories(target)
            Files.write(target.resolve("alligator.png"), baseBytes)
            Files.write(target.resolve("alligator_glowmask.png"), maskBytes)
            Files.writeString(target.resolve("alligator.png.mcmeta"), """{"texture":{"blur":true,"clamp":true}}""")
            assets.load()
            val source = ResourceLocation.of("acceptance:textures/entity/alligator.png")
            val baseLoader = de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader(source, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component.BASE)
            val glowLoader = de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader(source, de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.Component.GLOW)
            assertEquals(ResourceLocation.of("acceptance:textures/entity/alligator_glowmask.png"), baseLoader.mask)
            val baseResult = baseLoader.load(assets)
            val glowResult = glowLoader.load(assets)
            assertTrue(requireNotNull(baseResult.properties).texture.blur && requireNotNull(glowResult.properties).texture.clamp)
            assertFailsWith<IllegalArgumentException> {
                de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowTextureLoader.maskLocation(ResourceLocation.of("acceptance:textures/entity/alligator.jpg"))
            }
            baseResult.buffer to glowResult.buffer
        } finally {
            assets.unload()
            Files.walk(directory).use { it.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
        val jars = names.map { Path.of(requireNotNull(System.getProperty("gecko.$it"))).toAbsolutePath().normalize() }
        jars.forEachIndexed { index, path -> assertEquals(UPSTREAM_HASHES[index], digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
            val imageType = loader.loadClass("net.minecraft.class_1011")
            val read = imageType.getMethod("method_4309", java.io.InputStream::class.java)
            val base = read.invoke(null, baseBytes.inputStream())
            val mask = read.invoke(null, maskBytes.inputStream())
            try {
                val width = imageType.getMethod("method_4307").invoke(base) as Int
                val height = imageType.getMethod("method_4323").invoke(base) as Int
                assertEquals(width, imageType.getMethod("method_4307").invoke(mask))
                assertEquals(height, imageType.getMethod("method_4323").invoke(mask))
                require(width in 1..2048 && height in 1..2048)
                val pixel = imageType.getMethod("method_4315", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                val originalBase = IntArray(width * height) { i -> pixel.invoke(base, i % width, i / width) as Int }
                val originalMask = IntArray(width * height) { i -> pixel.invoke(mask, i % width, i / width) as Int }
                val metaType = loader.loadClass("software.bernie.geckolib.resource.GeoGlowingTextureMeta")
                val meta = metaType.getMethod("fromExistingImage", imageType).invoke(null, mask)
                metaType.getMethod("createImageMask", imageType, imageType).invoke(meta, base, mask)
                var selected = 0
                for (i in originalBase.indices) {
                    val selectedPixel = originalMask[i] != 0
                    if (selectedPixel) selected++
                    val alpha = originalMask[i] ushr 24
                    val expectedGlow = if (!selectedPixel) originalMask[i] else if (alpha > 0) (originalBase[i] and 0x00ffffff) or (alpha shl 24) else originalBase[i]
                    assertEquals(if (selectedPixel) 0 else originalBase[i], pixel.invoke(base, i % width, i / width), "base pixel $i")
                    assertEquals(expectedGlow, pixel.invoke(mask, i % width, i / width), "glow pixel $i")
                    fun abgr(buffer: de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer): Int {
                        val x = i % width; val y = i / width
                        return (buffer.getA(x, y) shl 24) or (buffer.getB(x, y) shl 16) or (buffer.getG(x, y) shl 8) or buffer.getR(x, y)
                    }
                    assertEquals(pixel.invoke(base, i % width, i / width), abgr(local.first), "Minosoft base pixel $i")
                    assertEquals(pixel.invoke(mask, i % width, i / width), abgr(local.second), "Minosoft glow pixel $i")
                }
                assertTrue(selected in 1 until originalBase.size, "Glow mask must select a nonempty proper subset")
                // Exercise edge cases absent from the real five-pixel mask.
                val syntheticBase = de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer(de.bixilon.kmath.vec.vec2.i.Vec2i(4, 1))
                val syntheticMask = de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer(de.bixilon.kmath.vec.vec2.i.Vec2i(4, 1))
                val referenceBase = imageType.getConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).newInstance(4, 1, true)
                val referenceMask = imageType.getConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).newInstance(4, 1, true)
                try {
                    val set = imageType.getMethod("method_4305", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                    val maskValues = listOf(0x00000000, 0x80010203.toInt(), 0x00000001, 0xff000000.toInt())
                    for (x in 0..3) {
                        val baseValue = 0x7f563412
                        val maskValue = maskValues[x]
                        set.invoke(referenceBase, x, 0, baseValue); set.invoke(referenceMask, x, 0, maskValue)
                        syntheticBase.setRGBA(x, 0, baseValue and 255, (baseValue ushr 8) and 255, (baseValue ushr 16) and 255, baseValue ushr 24)
                        syntheticMask.setRGBA(x, 0, maskValue and 255, (maskValue ushr 8) and 255, (maskValue ushr 16) and 255, maskValue ushr 24)
                    }
                    val result = de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowMask.split(syntheticBase, syntheticMask)
                    val syntheticMeta = metaType.getMethod("fromExistingImage", imageType).invoke(null, referenceMask)
                    metaType.getMethod("createImageMask", imageType, imageType).invoke(syntheticMeta, referenceBase, referenceMask)
                    for (x in 0..3) {
                        fun packed(buffer: de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer) =
                            (buffer.getA(x, 0) shl 24) or (buffer.getB(x, 0) shl 16) or (buffer.getG(x, 0) shl 8) or buffer.getR(x, 0)
                        assertEquals(pixel.invoke(referenceBase, x, 0), packed(result.base), "synthetic base $x")
                        assertEquals(pixel.invoke(referenceMask, x, 0), packed(result.glow), "synthetic glow $x")
                        assertEquals(0x7f563412, packed(syntheticBase), "source base remains unchanged")
                        assertEquals(maskValues[x], packed(syntheticMask), "source mask remains unchanged")
                    }
                    assertEquals(3, result.selectedPixels)
                    val empty = de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer(de.bixilon.kmath.vec.vec2.i.Vec2i(4, 1))
                    assertFailsWith<IllegalArgumentException> { de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowMask.split(syntheticBase, empty) }
                    val wrongSize = de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer(de.bixilon.kmath.vec.vec2.i.Vec2i(1, 1))
                    assertFailsWith<IllegalArgumentException> { de.bixilon.minosoft.gui.rendering.system.base.texture.loader.file.GeckoGlowMask.split(syntheticBase, wrongSize) }
                } finally {
                    imageType.getMethod("close").invoke(referenceBase); imageType.getMethod("close").invoke(referenceMask)
                }
                Files.createDirectory(output)
                val png = imageType.getMethod("method_24036")
                val baseResult = png.invoke(base) as ByteArray
                val glowResult = png.invoke(mask) as ByteArray
                Files.write(output.resolve("upstream-base.png"), baseResult)
                Files.write(output.resolve("upstream-glow.png"), glowResult)
                fun writeLocal(name: String, texture: de.bixilon.minosoft.gui.rendering.system.base.texture.data.buffer.TextureBuffer) {
                    val image = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                    for (y in 0 until height) for (x in 0 until width) {
                        image.setRGB(x, y, (texture.getA(x, y) shl 24) or (texture.getR(x, y) shl 16) or (texture.getG(x, y) shl 8) or texture.getB(x, y))
                    }
                    check(javax.imageio.ImageIO.write(image, "png", output.resolve(name).toFile()))
                }
                writeLocal("minosoft-base.png", local.first); writeLocal("minosoft-glow.png", local.second)
                val metadata = Jackson.MAPPER.createObjectNode().put("schema", 1).put("width", width).put("height", height).put("selectedPixels", selected)
                metadata.put("baseSha256", digest(root.resolve("textures/texture-01.png"), "SHA-256"))
                metadata.put("maskSha256", digest(root.resolve("glowmask.png"), "SHA-256"))
                metadata.put("upstreamBaseSha256", digest(output.resolve("upstream-base.png"), "SHA-256"))
                metadata.put("upstreamGlowSha256", digest(output.resolve("upstream-glow.png"), "SHA-256"))
                metadata.put("minosoftBaseSha256", digest(output.resolve("minosoft-base.png"), "SHA-256"))
                metadata.put("minosoftGlowSha256", digest(output.resolve("minosoft-glow.png"), "SHA-256"))
                Files.writeString(output.resolve("manifest.json"), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(metadata) + "\n")
                Files.writeString(output.resolve("index.html"), """<!doctype html><meta charset="utf-8"><title>Alligator glow-mask comparison</title><h1>Alligator glow-mask comparison</h1><p>GeckoLib and Minosoft split the same $selected selected pixels. These images are texture inputs, not rendered layer parity.</p><figure><img src="upstream-base.png" alt="GeckoLib base"><figcaption>GeckoLib base</figcaption></figure><figure><img src="minosoft-base.png" alt="Minosoft base"><figcaption>Minosoft base</figcaption></figure><figure><img src="upstream-glow.png" alt="GeckoLib glow"><figcaption>GeckoLib glow</figcaption></figure><figure><img src="minosoft-glow.png" alt="Minosoft glow"><figcaption>Minosoft glow</figcaption></figure><p><a href="manifest.json">Manifest</a></p>""")
            } finally {
                imageType.getMethod("close").invoke(base)
                imageType.getMethod("close").invoke(mask)
            }
        }
    }

    @Test
    fun candidateReferenceVertices() {
        captureCandidateReferenceVertices(allowNaturalistExpressions = false)
    }

    /** Preserve non-finite and extreme normals for the retained scale fixture. */
    @Test
    fun scaleLadderReferenceVertices() {
        captureCandidateReferenceVertices(allowNaturalistExpressions = false, scaleLadder = true)
    }

    @Test
    fun naturalistFireflyReferenceVertices() {
        captureCandidateReferenceVertices(allowNaturalistExpressions = true)
    }

    @Test
    fun naturalistAlligatorReferenceVertices() {
        captureCandidateReferenceVertices(allowNaturalistExpressions = true, alligator = true)
    }

    @TestFactory
    fun worldTimingTraces(): List<org.junit.jupiter.api.DynamicTest> = worldTimingTraceCases(true)

    @TestFactory
    fun worldTimingDeltaClockControls(): List<org.junit.jupiter.api.DynamicTest> = worldTimingTraceCases(false)

    @Test
    fun itemClockTrace() {
        val bytes = requireNotNull(javaClass.classLoader.getResourceAsStream("geckolib/item-clock-timing-trace.json")).use { it.readBytes() }
        val trace = Jackson.MAPPER.readTree(bytes)
        require(trace["schema"].asInt() == 1 && trace["samples"].size() >= 100)
        assertEquals(UPSTREAM_HASHES[0], trace["geckoSha512"].asText(), "captured GeckoLib artifact")
        assertTrue(trace["captureLogSha256"].asText().matches(Regex("[0-9a-f]{64}")), "capture log provenance")
        assertTrue(trace["captureInputsSha256"].size() >= 30, "capture input provenance")
        assertEquals((-25.0 * Math.PI / 180.0).toFloat(), trace["samples"][0]["rootY"].floatValue(), 0.000001f)
        assertEquals((-10.0 * Math.PI / 180.0).toFloat(), trace["samples"][0]["armX"].floatValue(), 0.000001f)
        withControllers { upstream, local, _ ->
            var previous: Double? = null
            val differences = mutableListOf<String>()
            for ((index, sample) in trace["samples"].withIndex()) {
                val tick = sample["tick"].asDouble()
                val delta = previous?.let { (tick - it) / 20.0 } ?: 0.0
                require(delta >= 0.0)
                upstream.process(sample["animationTick"].asDouble())
                val pose = local.update(delta.toFloat(), GeckoLibAnimationState(0f, animationClockTicks = tick))
                // GeckoLib's bone carries the static geometry rotation; the
                // local controller pose contains only the animation offset.
                val expected = listOf(sample["rootY"].floatValue() - trace["samples"][0]["rootY"].floatValue(),
                    sample["armX"].floatValue() - trace["samples"][0]["armX"].floatValue(),
                    sample["armY"].floatValue(), sample["armScaleX"].floatValue())
                val actual = listOf(
                    (-pose.bones.getValue("root").rotation.y * Math.PI / 180.0).toFloat(),
                    (-pose.bones.getValue("arm").rotation.x * Math.PI / 180.0).toFloat(),
                    pose.bones.getValue("arm").translation.y,
                    pose.bones.getValue("arm").scale.x,
                )
                if (expected.zip(actual).any { (a, b) -> kotlin.math.abs(a - b) > 0.0001f } && differences.size < 5) {
                    differences += "sample $index tick=$tick: game=$expected local=$actual"
                }
                if (index == 50) assertEquals(1, local.restore(local.snapshot()), "restore item clock")
                previous = tick
            }
            assertTrue(differences.isEmpty(), differences.joinToString("; "))
        }
    }


}
