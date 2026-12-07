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

import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationTarget
import de.bixilon.minosoft.assets.model.skeletal.SkeletalVectorValue
import de.bixilon.minosoft.assets.model.skeletal.SkeletalInterpolation
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.util.json.Jackson
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.opentest4j.TestAbortedException
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.math.PI
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GeckoUpstreamAnimationTest {
    @TestFactory
    fun naturalistAnimationCorpus() : List<org.junit.jupiter.api.DynamicTest> {
        val jarName = System.getProperty("gecko.naturalistJar")
        assumeTrue(jarName != null, "Use :geckoNaturalistAnimationCorpusTest")
        val jar = Path.of(requireNotNull(jarName)).toAbsolutePath().normalize()
        assertEquals("de03e454b3f06769c62a981f800952bc2e13d9879532238f657de4b175ff19b46b3b8729ec9be1dd7551dbc8780740ebd089e771b67a030c6f5987c353ca7f9a", digest(jar, "SHA-512"))
        val files = ZipFile(jar.toFile()).use { archive ->
            val prefix = "assets/naturalist/animations/"
            val entries = archive.entries().asSequence().filter { entry ->
                entry.name.startsWith(prefix) && entry.name.endsWith(".rp_anim.json") && '/' !in entry.name.removePrefix(prefix)
            }.toList().sortedBy { it.name }
            require(entries.size == 28 && entries.map { it.name }.toSet().size == 28) { "Unexpected Naturalist animation inventory" }
            entries.map { entry ->
                require(entry.size in 1..16L * 1024 * 1024) { "Invalid Naturalist animation size" }
                val bytes = archive.getInputStream(entry).use { it.readNBytes(16 * 1024 * 1024 + 1) }
                require(bytes.size.toLong() == entry.size) { "Naturalist animation size changed" }
                entry.name.removePrefix(prefix) to bytes
            }
        }
        return files.map { (name, bytes) -> dynamicTest(name) { compareAnimation(bytes, candidate = true, structureOnly = true, verifyConstants = true) } }
    }

    @Test
    fun `Blockbench animation channels agree with GeckoLib 4_4_4 baked keyframes`() {
        val fixture = System.getProperty("gecko.fixtureAnimation")
        assumeTrue(fixture != null, "Reference fixture not configured")
        compareAnimation(Files.readAllBytes(Path.of(requireNotNull(fixture))), candidate = false, structureOnly = false)
    }

    /** Synthetic probes exercise easing placement through both real JSON loaders. */
    @TestFactory
    fun easingKeyframeComparisons() = listOf("easeInQuad", "easeOutQuad", "easeInOutSine", "step", "easeInBack", "easeOutBack").flatMap { easing ->
        listOf("left", "right").map { position -> dynamicTest("$easing on $position keyframe") {
            val left = if (position == "left") "\"easing\":\"$easing\"," else ""
            val right = if (position == "right") "\"easing\":\"$easing\"," else ""
            val bytes = """{"format_version":"1.8.0","animations":{"probe":{"animation_length":1,"bones":{"root":{"position":{"0.0":{$left"vector":[0,0,0]},"1.0":{$right"vector":[10,20,30]}}}}}}}""".toByteArray()
            compareAnimation(bytes, candidate = true, structureOnly = false)
        } }
    }

    @TestFactory
    fun easingArgumentComparisons() = listOf("step", "easeInBack", "easeOutBack").flatMap { easing ->
        listOf(2, 3, 4).flatMap { argument -> listOf("left", "right").map { position -> dynamicTest("$easing argument $argument on $position") {
            val left = if (position == "left") "\"easing\":\"$easing\",\"easingArgs\":[$argument]," else ""
            val right = if (position == "right") "\"easing\":\"$easing\",\"easingArgs\":[$argument]," else ""
            val bytes = """{"format_version":"1.8.0","animations":{"probe":{"animation_length":1,"bones":{"root":{"position":{"0.0":{$left"vector":[0,0,0]},"1.0":{$right"vector":[10,20,30]}}}}}}}""".toByteArray()
            compareAnimation(bytes, candidate = true, structureOnly = false)
        } } }
    }

    @TestFactory
    fun easingBoundaryComparisons() = listOf("linear", "step", "easeInQuad", "easeOutBack").map { easing -> dynamicTest("$easing at internal boundary") {
        val bytes = """{"format_version":"1.8.0","animations":{"probe":{"animation_length":2,"bones":{"root":{"position":{"0.0":[0,0,0],"1.0":{"vector":[10,20,30],"easing":"$easing"},"2.0":[5,10,15]}}}}}}}""".toByteArray()
        compareAnimation(bytes, candidate = true, structureOnly = false)
    } }

    @Test
    fun candidateAnimationStructure() {
        val candidate = System.getProperty("gecko.candidateAnimation")
        assumeTrue(candidate != null, "Use :geckoCandidateAnimationReferenceTest")
        compareAnimation(verifiedCandidateAnimation(Path.of(requireNotNull(candidate))), candidate = true, structureOnly = true)
    }

    @Test
    fun candidateConstantEasedAnimation() {
        val candidate = System.getProperty("gecko.candidateAnimation")
        assumeTrue(candidate != null, "Use :geckoCandidateAnimationReferenceTest")
        compareAnimation(verifiedCandidateAnimation(Path.of(requireNotNull(candidate))), candidate = true, structureOnly = false)
    }

    @Test
    fun candidateAnimationRejectsChangedBytes() {
        val root = Files.createTempDirectory("gecko-candidate-animation-hash-")
        try {
            val original = "fixture".toByteArray()
            val hash = sha256(original)
            Files.writeString(root.resolve("manifest.json"), """{"schema":1,"files":{"fixture.animation.json":"$hash"}}""")
            Files.write(root.resolve("fixture.animation.json"), original)
            assertEquals("fixture", verifiedCandidateAnimation(root).toString(Charsets.UTF_8))
            Files.writeString(root.resolve("fixture.animation.json"), "changed")
            assertFailsWith<IllegalArgumentException> { verifiedCandidateAnimation(root) }
        } finally {
            Files.walk(root).use { it.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
    }

    @Test
    fun candidateUnsupportedAnimationIsNotClaimed() {
        fun audit(channel: String) {
            val bytes = """{"format_version":"1.8.0","animations":{"probe":{"animation_length":1,"bones":{"root":{"position":$channel}}}}}""".toByteArray()
            val clips = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/probe.animation.json"), bytes.inputStream())
            assertFailsWith<TestAbortedException> { requireCandidateSupportedConstants(bytes, clips) }
        }
        audit("""{"0.0":[0,0,0],"1.0":["query.speed",0,0]}""")
        audit("""{"0.0":[0,0,0],"1.0":{"pre":"query.speed","post":[1,0,0]}}""")
        audit("""{"1.0":[1,0,0],"0.0":[0,0,0]}""")
        audit("""{"0.0":[0,0,0],"1.0":{"vector":[1,0,0],"lerp_mode":"unknown"}}""")
        audit("""[0,0,0]""")
        audit("""{"0.0":[0,0,0],"1.0":{"vector":[1,0,0],"easing":"customUnknown"}}""")
        audit("""{"0.0":[0,0,0],"1.0":{"vector":[1,0,0],"easing":"step","easingArgs":[5]}}""")
        audit("""{"0.0":[0,0,0],"1.0":{"vector":[1,0,0],"easing":"step","easingArgs":["bad"]}}""")
        audit("""{"0.0":[0,0,0],"1.0":{"vector":[1,0,0],"easing":"step","easingArgs":[2,3]}}""")
        audit("""{"0.0":[0,0,0],"1.0":{"vector":[1,0,0],"easing":"easeInQuad","easingArgs":[2]}}""")
    }

    private fun compareAnimation(bytes: ByteArray, candidate: Boolean, structureOnly: Boolean, verifyConstants: Boolean = false) {
        val values = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar")
            .map { System.getProperty("gecko.$it") }
        assumeTrue(values.none { it == null }, "Reference artifacts not configured")
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        val expectedHashes = listOf(
            "6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568",
            "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21",
            "6e38e9fc5404be7e45189aa14ca6058bc85df20d6760a212b6d48e666abf0fef",
            "82f528cf718c7a3c2f30fc5bc784e3c6a0a10b17605dadb9e16c82ede11e6064",
        )
        jars.forEachIndexed { index, path -> assertEquals(expectedHashes[index], digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        val local = GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream())
        var comparedConstantComponents = 0
        if (candidate && !structureOnly) requireCandidateSupportedConstants(bytes, local)
        val embedded = Files.createTempFile("gecko-animation-reference-", ".jar")
        try {
            ZipFile(jars.first().toFile()).use { archive ->
                val entry = requireNotNull(archive.getEntry("META-INF/jars/mclib-20.jar"))
                require(entry.size in 1..MAX_NESTED_BYTES)
                archive.getInputStream(entry).use { Files.write(embedded, it.readNBytes(MAX_NESTED_BYTES.toInt() + 1)) }
                require(Files.size(embedded) == entry.size)
            }
            URLClassLoader((jars + listOf(embedded)).map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
                val gson = loader.loadClass("software.bernie.geckolib.util.JsonUtil").getField("GEO_GSON").get(null)
                val bakedType = loader.loadClass("software.bernie.geckolib.loading.object.BakedAnimations")
                val animationJson = Jackson.MAPPER.readTree(bytes)["animations"].toString()
                val baked = gson.javaClass.getMethod("fromJson", String::class.java, Class::class.java).invoke(gson, animationJson, bakedType)
                val reference = bakedType.getMethod("animations").invoke(baked) as Map<*, *>
                assertEquals(reference.keys, local.keys)
                for ((name, clipValue) in reference) {
                    val clip = requireNotNull(clipValue)
                    val ours = local.getValue(name as String)
                    val referenceLength = clip.call("length") as Double
                    if (ours.geckoUnboundedDuration) assertEquals(Double.MAX_VALUE, referenceLength)
                    else assertEquals(ours.lengthSeconds * 20.0, referenceLength, 0.00001)
                    val bones = clip.call("boneAnimations") as Array<*>
                    assertEquals(ours.channels.keys, bones.map { requireNotNull(it).call("boneName") as String }.toSet())
                    for (boneValue in bones) {
                        val bone = requireNotNull(boneValue)
                        val nameOfBone = bone.call("boneName") as String
                        for ((target, method) in CHANNELS) {
                            val oursChannel = ours.channels.getValue(nameOfBone).singleOrNull { it.target == target }
                            val stack = requireNotNull(bone.call(method))
                            for ((axis, axisName) in listOf("xKeyframes", "yKeyframes", "zKeyframes").withIndex()) {
                                val keys = stack.call(axisName) as List<*>
                                assertEquals(oursChannel?.keyframes?.size ?: 0, keys.size)
                                keys.forEachIndexed { index, keyValue ->
                                    val key = requireNotNull(keyValue)
                                    val frame = requireNotNull(oursChannel).keyframes[index]
                                    val component = when (val value = frame.value) {
                                        is SkeletalVectorValue.Constant -> listOf(value.value.x, value.value.y, value.value.z)[axis].toDouble()
                                        is SkeletalVectorValue.Expression -> value.components[axis].toDoubleOrNull()?.takeIf(Double::isFinite)
                                    }
                                    if ((!structureOnly || verifyConstants) && component != null) {
                                        // GeckoLib bakes rotations in radians and flips X/Y.
                                        val expected = if (target == SkeletalAnimationTarget.ROTATION) component * PI / 180.0 * if (axis < 2) -1 else 1 else component
                                        val value = requireNotNull(key.call("endValue"))
                                        assertEquals(expected, value.call("get") as Double, 0.00001, "$name $nameOfBone $target $axisName $index")
                                        comparedConstantComponents++
                                    }
                                    val previous = if (index == 0) 0.0 else oursChannel.keyframes[index - 1].preciseTimeSeconds
                                    assertEquals((frame.preciseTimeSeconds - previous) * 20.0, key.call("length") as Double, 0.00001)
                                }
                                if (keys.isNotEmpty() && !structureOnly) {
                                    val samples = if (candidate) candidateSamples(requireNotNull(oursChannel).keyframes.map { it.timeSeconds }, ours.lengthSeconds)
                                        else listOf(0.25f, 0.5f, 0.75f) + if (ours.lengthSeconds > 1.5f) listOf(1.5f) else emptyList()
                                    for (time in samples) {
                                        val pose = SkeletalAnimationEvaluator.evaluate(ours, time).bones.getValue(nameOfBone)
                                        val vector = when (target) {
                                            SkeletalAnimationTarget.ROTATION -> pose.rotation
                                            SkeletalAnimationTarget.TRANSLATION -> pose.translation
                                            SkeletalAnimationTarget.SCALE -> pose.scale
                                        }
                                        val component = listOf(vector.x, vector.y, vector.z)[axis].toDouble()
                                        val adjusted = if (target == SkeletalAnimationTarget.ROTATION) component * PI / 180.0 * if (axis < 2) -1 else 1 else component
                                        assertEquals(upstreamSample(loader, keys, time), adjusted, 0.00001, "$name $nameOfBone $target $axisName time=$time")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (verifyConstants) check(comparedConstantComponents > 0) { "No constant keyframe components were compared" }
        } finally {
            Files.deleteIfExists(embedded)
        }
    }

    private fun verifiedCandidateAnimation(root: Path): ByteArray {
        fun read(name: String): ByteArray {
            val path = root.resolve(name)
            require(Files.isRegularFile(path) && Files.size(path) in 1..MAX_NESTED_BYTES) { "Invalid candidate $name" }
            return Files.newInputStream(path).use { it.readNBytes(MAX_NESTED_BYTES.toInt() + 1) }.also {
                require(it.size in 1..MAX_NESTED_BYTES.toInt()) { "Candidate $name changed size" }
            }
        }
        val manifest = Jackson.MAPPER.readTree(read("manifest.json"))
        require(manifest["schema"]?.asInt() == 1) { "Unsupported candidate manifest" }
        val bytes = read("fixture.animation.json")
        require(manifest["files"]?.get("fixture.animation.json")?.asText() == sha256(bytes)) { "Candidate animation hash mismatch" }
        return bytes
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    internal fun requireCandidateSupportedConstants(bytes: ByteArray, clips: Map<String, SkeletalAnimationClip>) {
        val queue = java.util.ArrayDeque<JsonNode>()
        queue.add(Jackson.MAPPER.readTree(bytes))
        var visited = 0
        var unsupported = false
        while (queue.isNotEmpty()) {
            require(++visited <= 200_000) { "Candidate animation exceeds reference audit budget" }
            val node = queue.removeFirst()
            if (node.isObject) {
                for (field in listOf("pre", "post")) if (node.has(field)) {
                    val item = node[field]
                    val vector = if (item.isObject) item["vector"] else item
                    if (vector == null || !vector.isArray || vector.size() != 3 || !vector.all { it.isNumber }) unsupported = true
                }
                val times = node.fieldNames().asSequence().mapNotNull { it.toDoubleOrNull() }.toList()
                if (times.zipWithNext().any { (left, right) -> left > right }) unsupported = true
                if (node.has("easingArgs")) {
                    val args = node["easingArgs"]
                    if (!args.isArray || args.size() != 1 || !args[0].isNumber ||
                        args[0].asDouble() !in setOf(2.0, 3.0, 4.0) || node["easing"]?.asText()?.lowercase() !in VERIFIED_ARGUMENT_EASINGS) unsupported = true
                }
                if (node.has("lerp_mode") && (!node["lerp_mode"].isTextual || node["lerp_mode"].asText().lowercase() !in setOf("linear", "catmullrom", "step"))) unsupported = true
                if (node.has("easing") && node["easing"].asText().lowercase() !in VERIFIED_EASINGS) unsupported = true
                node.elements().forEachRemaining(queue::addLast)
            } else if (node.isArray) node.elements().forEachRemaining(queue::addLast)
        }
        val channels = clips.values.flatMap { it.channels.values }.flatten()
        require(channels.sumOf { it.keyframes.size.toLong() } <= 4096) { "Candidate exceeds reference keyframe budget" }
        unsupported = unsupported || channels.any { channel -> channel.keyframes.any { frame ->
            frame.value !is SkeletalVectorValue.Constant || frame.interpolation !in setOf(SkeletalInterpolation.LINEAR, SkeletalInterpolation.CATMULL_ROM, SkeletalInterpolation.STEP) ||
                (frame.easing != null && frame.easing.lowercase() !in VERIFIED_EASINGS) || (frame.easingArguments.isNotEmpty() &&
                    (frame.easingArguments.size != 1 || frame.easingArguments[0] !in setOf(2f, 3f, 4f) || frame.easing?.lowercase() !in VERIFIED_ARGUMENT_EASINGS))
        } }
        assumeTrue(!unsupported, "Candidate uses expressions, unsupported interpolation, pre/post, easing or easing arguments not covered by this lane")
        val sampleCount = clips.values.sumOf { clip -> clip.channels.values.flatten().sumOf { channel -> candidateSamples(channel.keyframes.map { it.timeSeconds }, clip.lengthSeconds).size } }
        assumeTrue(sampleCount > 0, "Candidate has no positive-duration segments to sample")
        assumeTrue(sampleCount <= 4096, "Candidate exceeds the 4096 animation sample budget")
    }

    private fun candidateSamples(times: List<Float>, clipLength: Float): List<Float> {
        var previous = 0f
        val samples = mutableListOf<Float>()
        for ((index, time) in times.withIndex()) {
            val end = minOf(time, clipLength)
            if (end > previous) for (fraction in listOf(0.25f, 0.5f, 0.75f)) samples += previous + (end - previous) * fraction
            val next = times.getOrNull(index + 1)
            if (time > previous && time < clipLength && next != null && next > time) {
                val epsilon = minOf(0.0001f, (time - previous) / 1000f, (next - time) / 1000f)
                if (epsilon > 0f && time - epsilon < time && time + epsilon > time) {
                    samples += time - epsilon; samples += time; samples += time + epsilon
                }
            }
            previous = time
        }
        return samples.distinct().sorted()
    }

    private fun upstreamSample(loader: ClassLoader, keys: List<*>, time: Float): Double {
        var tick = time * 20.0
        for (entry in keys) {
            val key = requireNotNull(entry)
            val length = key.call("length") as Double
            if (length <= 0.0) continue
            if (tick <= length) {
                val start = requireNotNull(key.call("startValue")).call("get") as Double
                val end = requireNotNull(key.call("endValue")).call("get") as Double
                val pointType = loader.loadClass("software.bernie.geckolib.core.keyframe.AnimationPoint")
                val keyType = loader.loadClass("software.bernie.geckolib.core.keyframe.Keyframe")
                val doubleType = Double::class.javaPrimitiveType
                val point = pointType.getConstructor(keyType, doubleType, doubleType, doubleType, doubleType)
                    .newInstance(key, tick, length, start, end)
                val easingType = loader.loadClass("software.bernie.geckolib.core.animation.EasingType")
                return easingType.getMethod("apply", pointType).invoke(key.call("easingType"), point) as Double
            }
            tick -= length
        }
        error("No upstream segment for $time")
    }

    private fun Any.call(name: String): Any? = javaClass.getMethod(name).invoke(this)

    private fun digest(path: Path, algorithm: String): String {
        require(Files.isRegularFile(path) && Files.size(path) in 1..MAX_REFERENCE_BYTES)
        val hash = MessageDigest.getInstance(algorithm)
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                hash.update(buffer, 0, read)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        val VERIFIED_EASINGS = setOf("linear", "easeinquad", "easeoutquad", "easeinoutsine", "step", "easeinback", "easeoutback")
        val VERIFIED_ARGUMENT_EASINGS = setOf("step", "easeinback", "easeoutback")
        const val MAX_REFERENCE_BYTES = 256L * 1024 * 1024
        const val MAX_NESTED_BYTES = 16L * 1024 * 1024
        val CHANNELS = mapOf(
            SkeletalAnimationTarget.ROTATION to "rotationKeyFrames",
            SkeletalAnimationTarget.TRANSLATION to "positionKeyFrames",
            SkeletalAnimationTarget.SCALE to "scaleKeyFrames",
        )
    }
}
