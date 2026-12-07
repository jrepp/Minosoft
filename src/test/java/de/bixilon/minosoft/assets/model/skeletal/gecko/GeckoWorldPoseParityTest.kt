/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.assets.model.skeletal.gecko

import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationPredicate
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibAnimationState
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerBindingRegistry
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDecision
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibControllerDefinition
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibRawAnimation
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.gui.rendering.skeletal.instance.SkeletalInstance
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.skeletal.instance.apply
import de.bixilon.minosoft.gui.rendering.skeletal.instance.index
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.util.json.Jackson
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import sun.misc.Unsafe
import kotlin.math.PI
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds
import kotlin.test.assertTrue

/** Compares live game-renderer samples with the local evaluator and retained animation manager. */
class GeckoWorldPoseParityTest {
    @Test
    fun worldWavePoseMatches() {
        val traceName = System.getProperty("gecko.worldTrace")
        assumeTrue(traceName != null, "Use :geckoWorldPoseParityTest with a captured world manifest")
        val trace = Path.of(requireNotNull(traceName))
        val output = Path.of(requireNotNull(System.getProperty("gecko.worldPoseOutput")))
        val fixture = Path.of(requireNotNull(System.getProperty("gecko.worldFixture")))
        val manifest = Jackson.MAPPER.readTree(Files.readAllBytes(trace))
        require(manifest["status"]?.asText() == "exploratory")
        val inputs = manifest["inputsSha256"]
        val root = Path.of(requireNotNull(System.getProperty("gecko.repository")))
        fun verified(name: String): ByteArray {
            val path = fixture.resolve(name)
            val bytes = Files.readAllBytes(path)
            val key = root.relativize(path).toString()
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            require(inputs[key]?.asText() == digest) { "World fixture bytes differ: $name" }
            return bytes
        }
        val parser = GeckoLibParser()
        val geometry = parser.parseGeometry(ResourceLocation("acceptance", "geo/fixture.geo.json"), verified("fixture.geo.json").inputStream()).models.single()
        val animations = parser.parseAnimations(ResourceLocation("acceptance", "animations/fixture.animation.json"), verified("fixture.animation.json").inputStream())
        val clip = animations.getValue("animation.fixture.wave")
        val model = SkeletalModelBinder.bind(parser.attachAnimations(geometry, animations)).model
        val ids = AtomicInteger(1)
        val bakedTree = BakedSkeletalTransform(0, Vec3f.EMPTY, model.transforms.mapValues { it.value.bake(ids) })
        val tree = bakedTree.instance()
        val transforms = tree.index()
        val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").also { it.isAccessible = true }.get(null) as Unsafe
        val baked = BakedSkeletalModel(mesh = unsafe.allocateInstance(Mesh::class.java) as Mesh,
            transform = bakedTree, transformCount = ids.get(), animations = emptyMap(), neutralAnimations = animations,
            contentIdentity = model.contentIdentity)
        val raw = GeckoLibRawAnimation.begin().thenLoop("animation.fixture.wave")
        val registration = GeckoLibControllerBindingRegistry.register("world-pose-acceptance", requireNotNull(model.contentIdentity)) {
            listOf(GeckoLibControllerDefinition("world-wave", transitionSeconds = 0f,
                predicate = GeckoLibAnimationPredicate { _, _ -> GeckoLibControllerDecision.PlayRaw(raw) }))
        }
        val runtime = SkeletalInstance(unsafe.allocateInstance(RenderContext::class.java) as RenderContext, baked, bakedTree.instance())
        require(runtime.geckoAnimation.active)
        val runtimeTransforms = runtime.transform.index()
        val rootRest = geometry.bones.getValue("root").rotation.y.toDouble()
        val armRest = geometry.bones.getValue("arm").rotation.x.toDouble()
        val samples = manifest["lifecycle"]?.get("animation")?.get("poseSamples")
        require(samples?.isArray == true && samples.size() >= 10)
        var compared = 0
        var shiftedFailures = 0
        var maxError = 0.0
        val matrixErrors = linkedMapOf("root" to 0.0, "arm" to 0.0)
        val runtimeMatrixErrors = linkedMapOf("root" to 0.0, "arm" to 0.0)
        val runtimeMismatchSamples = Jackson.MAPPER.createArrayNode()
        val loopBoundarySamples = Jackson.MAPPER.createArrayNode()
        var wrongBasisError = 0.0
        var previousTick: Double? = null
        var previousRunningOffset: Double? = null
        var gameEpochDurationNanos = 0L
        var gameEpochFloatSeconds = 0.0
        var loopResets = 0
        var runtimeControllerMismatches = 0
        fun expected(time: Double): DoubleArray {
            val pose = SkeletalAnimationEvaluator.evaluate(clip, time)
            val rootPose = pose.bones.getValue("root")
            val armPose = pose.bones.getValue("arm")
            return doubleArrayOf(-(rootRest + rootPose.rotation.y) * PI / 180.0,
                -(armRest + armPose.rotation.x) * PI / 180.0,
                armPose.translation.y.toDouble(), armPose.scale.x.toDouble())
        }
        try { for (sample in samples) {
            val tick = sample["animationTick"].asDouble()
            val offset = sample["tickOffset"].asDouble()
            require(tick.isFinite() && offset.isFinite() && tick >= offset)
            val delta = previousTick?.let { (tick - it) / 20.0 } ?: 0.0
            require(delta >= 0.0)
            val frameDuration = delta.seconds
            val advanced = previousTick == null || tick > requireNotNull(previousTick)
            // GeckoLib skips animation processing for another draw of the
            // same instance at the same animation tick. Preserve that pose.
            if (advanced) {
                runtime.transform.reset()
                val entityClock = GeckoLibAnimationState.entityAnimationClockTicks(sample["age"].asInt(), sample["tickDelta"].floatValue())
                assertTrue(entityClock == tick, "Entity age and partial tick do not match the captured animation clock")
                runtime.geckoAnimation.draw(frameDuration, GeckoLibAnimationState((tick / 20.0).toFloat(), animationClockTicks = entityClock))
                runtime.transform.transform(MMat4f().apply { clearAssign() }.unsafe)
            }
            previousTick = tick
            if (sample["state"]?.asText() != "RUNNING") continue
            if (previousRunningOffset == null || offset != previousRunningOffset) {
                gameEpochDurationNanos = 0L
                gameEpochFloatSeconds = 0.0
            } else if (advanced) {
                gameEpochDurationNanos += frameDuration.inWholeNanoseconds
                gameEpochFloatSeconds += (frameDuration.inWholeNanoseconds / 1_000_000_000.0f).toDouble()
            }
            previousRunningOffset?.let { if (offset - it > 10.0) loopResets++ }
            previousRunningOffset = offset
            if (runtime.geckoAnimation.inspection.controllers.singleOrNull()?.currentClip != "animation.fixture.wave") runtimeControllerMismatches++
            val time = (tick - offset) / 20.0
            if (time > 1.95 || time < 0.05) {
                val layer = requireNotNull(runtime.geckoAnimation.snapshot()).controllers.layers.getValue("world-wave")
                loopBoundarySamples.addObject().apply {
                    put("animationTick", tick); put("tickOffset", offset); put("gameElapsedSeconds", time)
                    put("runtimeElapsedSeconds", layer.controller.preciseElapsedSeconds)
                    put("runtimeUnscaledSeconds", layer.unscaledPlaybackSeconds)
                    put("deltaSeconds", delta)
                    put("durationNanoseconds", frameDuration.inWholeNanoseconds)
                    put("managerFloatDeltaSeconds", frameDuration.inWholeNanoseconds / 1_000_000_000.0f)
                    put("gameEpochDurationNanoseconds", gameEpochDurationNanos)
                    put("gameEpochFloatDeltaSeconds", gameEpochFloatSeconds)
                }
            }
            val actual = listOf("rootY", "armX", "armY", "armScaleX").map { sample[it].asDouble() }
            val expected = expected(time)
            val error = actual.indices.maxOf { abs(actual[it] - expected[it]) }
            maxError = maxOf(maxError, error)
            val shifted = expected(time + 0.1)
            if (actual.indices.maxOf { abs(actual[it] - shifted[it]) } > 0.03) shiftedFailures++
            tree.reset()
            SkeletalAnimationEvaluator.evaluate(clip, time).apply(transforms, SkeletalContentFormat.GECKOLIB)
            tree.transform(MMat4f().apply { clearAssign() }.unsafe)
            val sampleRuntimeErrors = linkedMapOf("root" to 0.0, "arm" to 0.0)
            for (bone in listOf("root", "arm")) {
                val retained = transforms.getValue(bone)
                val runtimeRetained = runtimeTransforms.getValue(bone)
                val captured = sample[bone + "Matrix"]
                require(captured?.isArray == true && captured.size() == 16)
                val p = retained.pivot
                for (row in 0..3) for (column in 0..3) {
                    // Gecko's tracked model-space matrix is recorded at the
                    // bone pivot, before translating away from that pivot.
                    // Minosoft's retained matrix includes the inverse pivot.
                    val native = if (column < 3) retained.matrix.unsafe[row, column].toDouble() else
                        retained.matrix.unsafe[row, 3].toDouble() + retained.matrix.unsafe[row, 0] * p.x +
                            retained.matrix.unsafe[row, 1] * p.y + retained.matrix.unsafe[row, 2] * p.z
                    val game = captured[column * 4 + row].asDouble()
                    require(native.isFinite() && game.isFinite())
                    // The retained mesh bakes the standing 180-degree Y turn.
                    val basis = doubleArrayOf(-1.0, 1.0, -1.0, 1.0)
                    val reference = game * basis[row] * basis[column]
                    matrixErrors[bone] = maxOf(matrixErrors.getValue(bone), abs(native - reference))
                    val runtimeValue = if (column < 3) runtimeRetained.matrix.unsafe[row, column].toDouble() else
                        runtimeRetained.matrix.unsafe[row, 3].toDouble() + runtimeRetained.matrix.unsafe[row, 0] * p.x +
                            runtimeRetained.matrix.unsafe[row, 1] * p.y + runtimeRetained.matrix.unsafe[row, 2] * p.z
                    require(runtimeValue.isFinite())
                    runtimeMatrixErrors[bone] = maxOf(runtimeMatrixErrors.getValue(bone), abs(runtimeValue - reference))
                    sampleRuntimeErrors[bone] = maxOf(sampleRuntimeErrors.getValue(bone), abs(runtimeValue - reference))
                    wrongBasisError = maxOf(wrongBasisError, abs(native - game))
                }
            }
            if (sampleRuntimeErrors.values.any { it > 0.0001 }) {
                runtimeMismatchSamples.addObject().apply {
                    put("sampleIndex", compared); put("animationTick", tick); put("tickOffset", offset)
                    put("deltaSeconds", delta)
                    putObject("matrixMaxAbsoluteError").apply { sampleRuntimeErrors.forEach { (name, error) -> put(name, error) } }
                }
            }
            compared++
        } } finally { registration.close() }
        val result = Jackson.MAPPER.createObjectNode().apply {
            put("schema", 1); put("scope", "Minecraft GeoEntityRenderer pose and bone matrices versus Minosoft evaluator and retained animation manager; not a Minosoft world render")
            put("worldManifestSha256", MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(trace)).joinToString("") { "%02x".format(it) })
            put("samples", compared); put("maxAbsoluteError", maxError); put("tolerance", 0.0001)
            put("shiftedTimeSeconds", 0.1); put("shiftedMismatchSamples", shiftedFailures)
            putObject("matrixMaxAbsoluteError").apply { matrixErrors.forEach { (name, error) -> put(name, error) } }
            putObject("runtimeMatrixMaxAbsoluteError").apply { runtimeMatrixErrors.forEach { (name, error) -> put(name, error) } }
            set<com.fasterxml.jackson.databind.JsonNode>("runtimeMismatchSamples", runtimeMismatchSamples)
            set<com.fasterxml.jackson.databind.JsonNode>("loopBoundarySamples", loopBoundarySamples)
            put("matrixTolerance", 0.0001); put("wrongBasisMaxAbsoluteError", wrongBasisError)
            put("observedLoopResets", loopResets); put("runtimeControllerMismatches", runtimeControllerMismatches)
        }
        require(!Files.exists(output))
        Files.writeString(output, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(result) + "\n")
        assertTrue(compared >= 10, "Not enough running controller samples: $compared")
        assertTrue(maxError <= 0.0001, "World pose differs from Minosoft evaluator: $maxError")
        assertTrue(shiftedFailures >= 10, "Shifted-time negative control was not sensitive: $shiftedFailures")
        assertTrue(matrixErrors.values.all { it <= 0.0001 }, "World bone matrix differs from retained Minosoft hierarchy: $matrixErrors")
        assertTrue(runtimeMatrixErrors.values.all { it <= 0.0001 }, "World bone matrix differs from retained Minosoft animation manager: $runtimeMatrixErrors")
        assertTrue(loopResets >= 1, "World trace did not include a loop reset")
        assertTrue(runtimeControllerMismatches == 0, "Retained controller did not report the wave clip: $runtimeControllerMismatches samples")
        assertTrue(wrongBasisError > 0.1, "Wrong-coordinate-basis matrix control was not sensitive: $wrongBasisError")
    }
}
