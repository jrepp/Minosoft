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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kutil.collections.primitive.ints.HeapIntList
import de.bixilon.minosoft.gui.rendering.util.mesh.builder.quad.IndexUtil
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalBakeContext
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContent
import de.bixilon.minosoft.assets.model.skeletal.SkeletalAnimationClip
import de.bixilon.minosoft.assets.model.skeletal.SkeletalVectorValue
import de.bixilon.minosoft.assets.model.skeletal.SkeletalInterpolation
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalBonePose
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalPose
import de.bixilon.minosoft.gui.rendering.skeletal.instance.apply
import de.bixilon.minosoft.gui.rendering.skeletal.instance.index
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceInitialNormal
import de.bixilon.minosoft.gui.rendering.skeletal.instance.geckoReferenceMeshNormals
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoFaceNormalSource
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource
import de.bixilon.minosoft.gui.rendering.skeletal.instance.rotateGeckoExact
import de.bixilon.minosoft.gui.rendering.skeletal.instance.rotateSkeletalQuaternionExact
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalQuadConsumer
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import de.bixilon.minosoft.gui.rendering.skeletal.model.textures.SkeletalTextureInstance
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureTransparencies
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.PackedUV
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.Test
import de.bixilon.minosoft.util.json.Jackson
import com.fasterxml.jackson.databind.node.ObjectNode
import java.nio.file.StandardOpenOption
import java.net.URLClassLoader
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Compares unanimated cube vertex and UV data before the two renderers' root transforms. */
class GeckoBakedGeometryReferenceTest {
    @Test
    fun placedWorldVertexPairing() {
        val traceName = System.getProperty("gecko.worldTrace")
        assumeTrue(traceName != null, "Use :geckoPlacedWorldVertexTest with a world manifest")
        val manifest = Jackson.MAPPER.readTree(Files.readAllBytes(Path.of(requireNotNull(traceName))))
        val fixture = Path.of(requireNotNull(System.getProperty("gecko.worldFixture")))
        val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
        fun verified(name: String): ByteArray {
            val path = fixture.resolve(name)
            val bytes = Files.readAllBytes(path)
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            require(manifest["inputsSha256"][repository.relativize(path).toString()].asText() == sha)
            return bytes
        }
        val parser = GeckoLibParser()
        val geometry = parser.parseGeometry(ResourceLocation.of("acceptance:geo/fixture.geo.json"), verified("fixture.geo.json").inputStream()).models.single()
        val animations = parser.parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), verified("fixture.animation.json").inputStream())
        val binding = SkeletalModelBinder.bind(parser.attachAnimations(geometry, animations))
        fun pair(reflected: Boolean): Map<String, Any> {
            val ids = AtomicInteger(1)
            val baked = BakedSkeletalTransform(0, Vec3f.EMPTY, binding.model.transforms.mapValues { it.value.bake(ids) })
            val tree = baked.instance(); tree.reset()
            val pose = if (reflected) manifest["reflectedGeckoDraw"]["pose"] else manifest["placedPose"]
            val seconds = (pose["animationTick"].asDouble() - pose["tickOffset"].asDouble()) / 20.0
            val evaluated = SkeletalAnimationEvaluator.evaluate(animations.getValue("animation.fixture.wave"), seconds)
            val drawPose = if (reflected) evaluated.copy(bones = evaluated.bones + mapOf(
                "root" to evaluated.bones.getValue("root").copy(scale = Vec3f(-1f, 1.2f, .8f)),
                "arm" to evaluated.bones.getValue("arm").copy(scale = Vec3f(-.75f, 1.5f, .5f)))) else evaluated
            drawPose.apply(tree.index(), SkeletalContentFormat.GECKOLIB)
            val modelMatrix = MMat4f().apply { clearAssign(); rotateSkeletalQuaternionExact(Vec3f(0f, Math.PI.toFloat(), 0f)) }
            tree.transform(modelMatrix.unsafe)
            val transforms = mutableMapOf<Int, de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance>()
            fun visit(node: de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance) { transforms[node.id] = node; node.children.values.forEach(::visit) }
            visit(tree)
            val local = mutableListOf<List<FloatArray>>()
            val inputs = mutableListOf<Map<String, Any>>()
            val normalSources = mutableListOf<GeckoMeshFaceNormalSource>()
            val texture = SkeletalTextureInstance(binding.model.textures.getValue(binding.defaultMaterial), IdentityTexture)
            val consumer = maskedConsumer(source = { id, path, mask, source ->
                normalSources += GeckoMeshFaceNormalSource(local.size * 4, id, path, mask, source)
            }) { positions, uv, id, normal, _, _, mask ->
                val matrix = transforms.getValue(id).matrix.unsafe
                inputs += mapOf("transformId" to id, "matrix" to matrix._0.array.toList(), "localNormal" to listOf(normal.x, normal.y, normal.z), "normalMask" to mask,
                    "vertices" to (0 until 4).map { i -> listOf(positions[i*3], positions[i*3+1], positions[i*3+2], uv.raw[i*2], uv.raw[i*2+1]) })
                local += (0 until 4).map { i ->
                    val v = matrix * Vec3f(positions[i*3], positions[i*3+1], positions[i*3+2])
                    floatArrayOf(v.x, v.y, v.z, uv.raw[i*2], uv.raw[i*2+1])
                }
            }
            val context = SkeletalBakeContext(geckoNormalSources = true, transform = baked, textures = mapOf(binding.defaultMaterial to texture), consumer = consumer)
            for ((name, element) in binding.model.elements) element.bake(context, name)
            val captured = if (reflected) manifest["reflectedGeckoDraw"]["vertices"] else manifest["placedVertices"]["vertices"]
            val inverse = manifest["drawMatrices"]["columnMajor"]["IViewRotMat"]
            require(captured.size() == 48 && local.size == 12 && inverse.size() == 9 && normalSources.size == 12)
            val view = MMat4f().apply {
                clearAssign()
                for (column in 0..2) for (row in 0..2) this[row, column] = inverse[row * 3 + column].floatValue()
            }
            val normalHistory = tree.geckoReferenceMeshNormals(geckoReferenceInitialNormal(view.unsafe, modelMatrix.unsafe), normalSources)
            fun pack(value: Float) = if (value.isNaN()) 0 else (value.coerceIn(-1f, 1f) * 127f).toInt()
            val reference = (0 until 48).map { index ->
                val row = captured[index]
                FloatArray(5) { axis -> if (axis < 3) (0..2).sumOf { c -> inverse[c*3+axis].asDouble() * row[c].asDouble() }.toFloat() else row[axis].floatValue() }
            }.chunked(4)
            val nativeRows = local.flatten(); val refRows = reference.flatten()
            val offset = FloatArray(3) { axis -> (refRows.sumOf { it[axis].toDouble() } / 48 - nativeRows.sumOf { it[axis].toDouble() } / 48).toFloat() }
            fun distance(a: FloatArray, b: FloatArray): Float {
                val position = (0..2).maxOf { kotlin.math.abs(a[it] + offset[it] - b[it]) }
                val uv = (3..4).maxOf { kotlin.math.abs(a[it] - b[it]) }
                return maxOf(position, uv)
            }
            fun faceDistance(a: List<FloatArray>, b: List<FloatArray>): Float {
                val remaining = b.indices.toMutableSet(); var worst = 0f
                for (v in a) { val best = remaining.minBy { distance(v, b[it]) }; worst = maxOf(worst, distance(v, b[best])); remaining.remove(best) }
                return worst
            }
            val errors = local.map { a -> reference.map { b -> faceDistance(a, b) } }
            val owner = IntArray(12) { -1 }
            fun match(localIndex: Int, seen: BooleanArray): Boolean {
                for (ref in 0 until 12) if (!seen[ref] && errors[localIndex][ref] < .0001f) {
                    seen[ref] = true
                    if (owner[ref] < 0 || match(owner[ref], seen)) { owner[ref] = localIndex; return true }
                }
                return false
            }
            val matched = (0 until 12).count { match(it, BooleanArray(12)) }
            val worst = errors.map { it.min() }.max()
            assertEquals(12, matched, "Captured block face pairing failed; nearest worst error=$worst offset=${offset.toList()} minima=${errors.map { it.min() }}")
            assertTrue(worst < .0001f)
            val pairs = owner.mapIndexed { referenceIndex, nativeIndex ->
                val error = errors[nativeIndex][referenceIndex]
                require(error < .0001f)
                mapOf("referenceQuad" to referenceIndex, "nativeQuad" to nativeIndex, "maxError" to error,
                    "nativeInput" to inputs[nativeIndex], "nativeHistoryPackedNormal" to normalHistory[nativeIndex].map(::pack))
            }
            val wrongUvError = local.indices.minOf { index -> reference.minOf { face ->
                faceDistance(local[index].map { row -> row.copyOf().also { it[3] += .125f } }, face)
            } }
            assertTrue(wrongUvError > .01f, "Changed UV negative control was not detected")
            return mapOf("pairs" to pairs, "offset" to offset.toList(), "maxError" to pairs.maxOf { it["maxError"] as Float }, "wrongUvError" to wrongUvError)
        }
        val ordinary = pair(false)
        val reflected = pair(true)
        System.getProperty("gecko.placedVertexOutput")?.let { output ->
            val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of(traceName))).joinToString("") { "%02x".format(it) }
            Files.writeString(Path.of(output), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(
                ordinary + mapOf("schema" to 1, "worldManifestSha256" to digest, "reflected" to reflected,
                    "scope" to "Captured game vertices paired to baked native quads at the same evaluated animation phase; not a live native vertex capture")))
        }

    }

    @Test
    fun `pinned quaternion composition retains jaw normal rounding`() {
        val configured = System.getProperty("gecko.geckoJomlJar")
        assumeTrue(configured != null, "Pinned JOML reference not configured")
        val jar = Path.of(requireNotNull(configured)).toAbsolutePath().normalize()
        assertEquals(HASHES[5], digest(jar, "SHA-256"))
        URLClassLoader(arrayOf(jar.toUri().toURL()), javaClass.classLoader).use { loader ->
            val quaternion = loader.loadClass("org.joml.Quaternionf")
            val quaternionInterface = loader.loadClass("org.joml.Quaternionfc")
            val matrix = loader.loadClass("org.joml.Matrix3f")
            val reference = matrix.getConstructor().newInstance()
            for (degrees in listOf(-22.5, 67.5)) {
                val q = quaternion.getConstructor().newInstance()
                quaternion.getMethod("rotationX", Float::class.javaPrimitiveType).invoke(q, Math.toRadians(degrees).toFloat())
                matrix.getMethod("rotate", quaternionInterface).invoke(reference, q)
            }
            val cosine = matrix.getMethod("m11").invoke(reference) as Float
            val sine = matrix.getMethod("m12").invoke(reference) as Float
            assertEquals(0.7071067f, cosine)
            assertEquals(cosine, sine)
            val a = Math.toRadians(-22.5).toFloat(); val b = Math.toRadians(67.5).toFloat()
            val ca = kotlin.math.cos(a); val sa = kotlin.math.sin(a)
            val cb = kotlin.math.cos(b); val sb = kotlin.math.sin(b)
            assertEquals(0.7071068f, ca * cb - sa * sb)
            assertEquals(cosine, sa * cb + ca * sb)

            val matrix4 = loader.loadClass("org.joml.Matrix4f")
            val poses = listOf(
                listOf(Vec3f(a, 0f, 0f), Vec3f(b, 0f, 0f)),
                listOf(Vec3f(0.4f, -1.1f, 2.7f), Vec3f(-0.8f, 0.9f, -1.5f)),
                listOf(Vec3f(-7.8f, 4.9f, -3.5f)),
            )
            for (outer in listOf(false, true)) poses.forEachIndexed { index, pose ->
                val native = MMat4f().apply { clearAssign() }
                val upstream = matrix4.getConstructor().newInstance()
                for (rotation in pose) {
                    if (outer) native.rotateSkeletalQuaternionExact(rotation) else native.rotateGeckoExact(rotation)
                    val axes = if (outer) listOf("X" to rotation.x, "Y" to rotation.y, "Z" to rotation.z) else listOf("Z" to rotation.z, "Y" to rotation.y, "X" to rotation.x)
                    for ((axis, angle) in axes) {
                        if (angle == 0f) continue
                        val q = quaternion.getConstructor().newInstance()
                        quaternion.getMethod("rotation$axis", Float::class.javaPrimitiveType).invoke(q, angle)
                        matrix4.getMethod("rotate", quaternionInterface).invoke(upstream, q)
                    }
                }
                for (row in 0..3) for (column in 0..3) {
                    val expected = matrix4.getMethod("m$column$row").invoke(upstream) as Float
                    assertEquals(expected, native[row, column], 0.000001f, "${if (outer) "outer" else "bone"} pose $index matrix [$row,$column]")
                }
                if (index == 0) {
                    assertEquals(cosine, native[1, 1], "jaw rotation cosine")
                    assertEquals(sine, native[2, 1], "jaw rotation sine")
                }
            }
        }
    }

    @TestFactory
    fun `reference cube ladder`() = listOf(
        "Blockbench export" to ("[-2, 0, -2]" to "[4, 8, 4]"),
        "translated X and Y" to ("[1, 2, -2]" to "[4, 8, 4]"),
        "nonuniform dimensions" to ("[-3, 0, -1]" to "[6, 10, 2]"),
        "translated nonuniform dimensions" to ("[1, 2, -1]" to "[6, 10, 2]"),
        "Blockbench off-center Z" to ("[-2, 0, 1]" to "[4, 8, 4]"),
    ).flatMap { (label, geometry) -> listOf(
        dynamicTest("$label baked positions") { compareFixture(label, geometry.first, geometry.second, Comparison.BAKED_POSITION) },
        dynamicTest("$label entity-facing positions") { compareFixture(label, geometry.first, geometry.second, Comparison.FACING_POSITION) },
        dynamicTest("$label entity-facing UVs") { compareFixture(label, geometry.first, geometry.second, Comparison.FACING_UV) },
        dynamicTest("$label upstream renderCube output") { compareFixture(label, geometry.first, geometry.second, Comparison.UPSTREAM_RENDER) },
        dynamicTest("$label upstream bone hierarchy") { compareFixture(label, geometry.first, geometry.second, Comparison.UPSTREAM_HIERARCHY) },
    ) } + listOf(
        "root X translation" to Pose(root = SkeletalBonePose(translation = Vec3f(2, 0, 0))),
        "root Y translation" to Pose(root = SkeletalBonePose(translation = Vec3f(0, 2, 0))),
        "root Z translation" to Pose(root = SkeletalBonePose(translation = Vec3f(0, 0, 2))),
        "root nonuniform scale" to Pose(root = SkeletalBonePose(scale = Vec3f(2f, 0.5f, 1.5f))),
        "root zero X scale" to Pose(root = SkeletalBonePose(scale = Vec3f(0f, 1f, 1f))),
        "root zero Y scale" to Pose(root = SkeletalBonePose(scale = Vec3f(1f, 0f, 1f))),
        "root zero Z scale" to Pose(root = SkeletalBonePose(scale = Vec3f(1f, 1f, 0f))),
        "root zero scale" to Pose(root = SkeletalBonePose(scale = Vec3f(0f, 0f, 0f))),
        "root X rotation" to Pose(root = SkeletalBonePose(rotation = Vec3f(30, 0, 0))),
        "root Y rotation" to Pose(root = SkeletalBonePose(rotation = Vec3f(0, 30, 0))),
        "root Z rotation" to Pose(root = SkeletalBonePose(rotation = Vec3f(0, 0, 30))),
        "root combined rotation" to Pose(root = SkeletalBonePose(rotation = Vec3f(20, 30, 40))),
        "child X translation" to Pose(arm = SkeletalBonePose(translation = Vec3f(2, 0, 0))),
        "child Y translation" to Pose(arm = SkeletalBonePose(translation = Vec3f(0, 2, 0))),
        "child Z translation" to Pose(arm = SkeletalBonePose(translation = Vec3f(0, 0, 2))),
        "child combined rotation" to Pose(arm = SkeletalBonePose(rotation = Vec3f(20, 30, 40))),
        "child nonuniform scale" to Pose(arm = SkeletalBonePose(scale = Vec3f(2f, 0.5f, 1.5f))),
        "child zero scale" to Pose(arm = SkeletalBonePose(scale = Vec3f(0f, 1f, 1f))),
        "root and child translation and scale" to Pose(
            root = SkeletalBonePose(translation = Vec3f(2, 2, 0), scale = Vec3f(1.5f, 0.5f, 1f)),
            arm = SkeletalBonePose(translation = Vec3f(0, 2, 0), scale = Vec3f(0.5f, 1.5f, 1f)),
        ),
    ).map { (label, pose) -> dynamicTest(label) { compareFixture(label, "[-2, 0, -2]", "[4, 8, 4]", Comparison.TRANSFORM, pose) } }

    /** Each isolated cube feature is fed to both production bake paths. */
    @TestFactory
    fun `animated hierarchy with noncentral pivots and rest rotations`() = listOf(
        "offset pivots" to Pose(root = SkeletalBonePose(translation = Vec3f(2, 1, -3), rotation = Vec3f(25, -30, 15)), arm = SkeletalBonePose(translation = Vec3f(-1, 3, 2), rotation = Vec3f(-10, 20, 35))),
        "offset pivots and rest rotations" to Pose(root = SkeletalBonePose(translation = Vec3f(2, 1, -3), rotation = Vec3f(25, -30, 15)), arm = SkeletalBonePose(translation = Vec3f(-1, 3, 2), rotation = Vec3f(-10, 20, 35))),
        "offset pivots and rest rotations" to Pose(root = SkeletalBonePose(scale = Vec3f(1.5f, 0.75f, 1.25f), rotation = Vec3f(15, 20, 10)), arm = SkeletalBonePose(scale = Vec3f(0.75f, 1.5f, 0.5f), rotation = Vec3f(20, -15, 30))),
        "offset pivots and rest rotations" to Pose(root = SkeletalBonePose(scale = Vec3f(-1f, 1.2f, 0.8f), rotation = Vec3f(15, -20, 10)), arm = SkeletalBonePose(scale = Vec3f(0.75f, 1.5f, 0.5f), rotation = Vec3f(-20, 15, 30))),
        "offset pivots and rest rotations" to Pose(root = SkeletalBonePose(scale = Vec3f(0.0001f, 0.0001f, 0.001f), rotation = Vec3f(15, 20, 10)), arm = SkeletalBonePose(scale = Vec3f(0.75f, 1.5f, 0.5f), rotation = Vec3f(20, -15, 30))),
        "offset pivots and rest rotations" to Pose(root = SkeletalBonePose(scale = Vec3f(0.4f, 2.5f, 1.3f), rotation = Vec3f(-135, 70, 225)), arm = SkeletalBonePose(scale = Vec3f(2f, 0.3f, 1.7f), rotation = Vec3f(100, -80, 35))),
        "offset pivots and rest rotations" to Pose(root = SkeletalBonePose(scale = Vec3f(1.2f, 0.8f, 1.4f), rotation = Vec3f(35, -60, 15)), arm = SkeletalBonePose(scale = Vec3f(-0.75f, 1.5f, 0.5f), rotation = Vec3f(-20, 15, 30))),
        "offset pivots and rest rotations" to Pose(root = SkeletalBonePose(scale = Vec3f(1.1f, 0.7f, 1.8f), rotation = Vec3f(-15, 55, -25)), arm = SkeletalBonePose(scale = Vec3f(0.8f, -1.3f, -0.6f), rotation = Vec3f(45, -30, 70))),
    ).flatMapIndexed { index, (feature, pose) -> listOf(
        dynamicTest("$feature pose $index positions") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.POSED_HIERARCHY_POSITION, pose, feature) },
        dynamicTest("$feature pose $index UVs") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.POSED_HIERARCHY_UV, pose, feature) },
        dynamicTest("$feature pose $index ${if (index >= 2) "normal directions" else "normals"}") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", if (index >= 2) Comparison.POSED_HIERARCHY_NORMAL_DIRECTION else Comparison.POSED_HIERARCHY_NORMAL, pose, feature) },
    ) }

    @TestFactory
    fun `raw normal candidate positive scale hierarchy ladder`() = listOf(
        "uniform root scale" to Pose(root = SkeletalBonePose(scale = Vec3f(2f, 2f, 2f), rotation = Vec3f(15, 20, 10))),
        "nonuniform root scale" to Pose(root = SkeletalBonePose(scale = Vec3f(1.5f, .75f, 1.25f), rotation = Vec3f(15, 20, 10))),
        "nested positive scales" to Pose(root = SkeletalBonePose(scale = Vec3f(1.5f, .75f, 1.25f), rotation = Vec3f(15, 20, 10)), arm = SkeletalBonePose(scale = Vec3f(.75f, 1.5f, .5f), rotation = Vec3f(20, -15, 30))),
        "nested large rotations" to Pose(root = SkeletalBonePose(scale = Vec3f(.4f, 2.5f, 1.3f), rotation = Vec3f(-135, 70, 225)), arm = SkeletalBonePose(scale = Vec3f(2f, .3f, 1.7f), rotation = Vec3f(100, -80, 35))),
        "nested tiny scales" to Pose(root = SkeletalBonePose(scale = Vec3f(.0001f, .0001f, .001f), rotation = Vec3f(15, 20, 10)), arm = SkeletalBonePose(scale = Vec3f(.75f, 1.5f, .5f), rotation = Vec3f(20, -15, 30))),
    ).map { (label, pose) -> dynamicTest(label) {
        compareFixture(label, "[-2, 0, -2]", "[4, 8, 4]", Comparison.CANDIDATE_RAW_NORMAL, pose, "offset pivots and rest rotations")
    } }

    @Test
    fun `raw normal candidate rejects reflected root`() {
        assumeReferences()
        val reflected = Pose(root = SkeletalBonePose(scale = Vec3f(-1f, 1.2f, .8f), rotation = Vec3f(15, -20, 10)),
            arm = SkeletalBonePose(scale = Vec3f(-.75f, 1.5f, .5f), rotation = Vec3f(-20, 15, 30)))
        assertFailsWith<IllegalArgumentException> {
            compareFixture("reflected ancestor control", "[-2, 0, -2]", "[4, 8, 4]", Comparison.CANDIDATE_RAW_NORMAL,
                reflected, "offset pivots and rest rotations")
        }
    }

    @Test
    fun `raw normal positive determinant does not prove positive scale history`() {
        val reflected = Pose(root = SkeletalBonePose(scale = Vec3f(-1f, 1.2f, .8f), rotation = Vec3f(15, -20, 10)),
            arm = SkeletalBonePose(scale = Vec3f(-.75f, 1.5f, .5f), rotation = Vec3f(-20, 15, 30)))
        compareFixture("double reflection", "[-2, 0, -2]", "[4, 8, 4]", Comparison.CANDIDATE_REFLECTED_HISTORY,
            reflected, "offset pivots and rest rotations")
    }

    @TestFactory
    fun `reference cube feature ladder`() = listOf(
        "positive inflate", "negative inflate", "bone positive inflate", "bone negative inflate", "bone inflate cube zero",
        "bone inflate cube override", "child bone inflate", "cube mirror", "bone mirror", "cube mirror nonuniform", "cube mirror UV offset",
        "bone mirror cube false", "bone mirror cube true", "decimal texture dimensions", "decimal texture width", "decimal texture height", "cube missing origin", "cube missing size", "cube missing origin and size", "box UV fractional offset", "box UV negative fractional offset", "box UV mirrored fractional offset", "fractional dimensions", "fractional X", "fractional Y", "fractional Z centered", "fractional dimensions centered",
        "zero thickness", "zero thickness hinge offset", "zero thickness inflated hinge", "cube rotation X", "cube rotation Y", "cube rotation Z", "cube rotation Z explicit pivot", "cube rotation X explicit pivot", "per-face UV", "per-face UV mirrored", "per-face UV negative size", "per-face UV sparse", "per-face UV mirrored sparse", "per-face UV mirrored negative size", "per-face UV missing size", "per-face UV missing origin", "per-face UV empty face",
    ).flatMap { feature -> listOf(
        dynamicTest("$feature rendered positions") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.CUBE_RENDER_POSITION, feature = feature) },
        dynamicTest("$feature rendered UVs") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.CUBE_RENDER_UV, feature = feature) },
        dynamicTest("$feature winding and diagonal") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.CUBE_RENDER_WINDING, feature = feature) },
        dynamicTest("$feature face order") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.CUBE_RENDER_ORDER, feature = feature) },
    ) }

    @TestFactory
    fun `reference cube face normals`() = listOf(
        "neutral hierarchy", "cube mirror", "per-face UV", "per-face UV mirrored",
        "per-face UV sparse", "per-face UV mirrored sparse", "zero thickness", "zero thickness Y", "zero thickness Z", "zero thickness inflated hinge",
    ).map { feature ->
        dynamicTest("$feature rendered normals") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.CUBE_RENDER_NORMAL, feature = feature) }
    }

    @Test
    fun `native normal histories match camera and reflected scale matrix stacks`() {
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        val values = names.map { System.getProperty("gecko.$it") }
        assumeTrue(values.none { it == null }, "Reference artifacts not configured")
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        jars.zip(HASHES).forEachIndexed { index, (path, expected) -> assertEquals(expected, digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        val views = listOf(Vec3f(0f), Vec3f(.25f,.4f,-.3f), Vec3f(-.6f,1.2f,.35f), Vec3f(1.1f,2.3f,-.8f))
        val scales = listOf(Vec3f(1f), Vec3f(1.5f,.75f,1.25f), Vec3f(-1f,1.2f,.8f), Vec3f(-.75f,1.5f,.5f), Vec3f(0f,1f,1f), Vec3f(-2f,-.5f,1f))
        URLClassLoader(jars.map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
            val stackType = loader.loadClass("net.minecraft.class_4587")
            val quaternionType = loader.loadClass("org.joml.Quaternionf")
            val matrixType = loader.loadClass("org.joml.Matrix3f")
            val vectorType = loader.loadClass("org.joml.Vector3f")
            val pushRotation = stackType.getMethod("method_22907", quaternionType)
            val scale = stackType.getMethod("method_22905", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            val normalMatrix = stackType.getMethod("method_23760").returnType.getMethod("method_23762")
            val pack = loader.loadClass("net.minecraft.class_4584").getMethod("method_24212", Float::class.javaPrimitiveType)
            val yaw = .6457718f
            val rootRotation = Vec3f(.2f, -.4f, .3f)
            val childRotation = Vec3f(-.35f, .15f, .45f)
            val cubeRotation = Vec3f(.2f, -.1f, .4f)
            for (view in views) for (rootScale in scales) for (childScale in scales) {
                val stack = stackType.getConstructor().newInstance()
                fun rotate(axis: String, angle: Float) {
                    val q = quaternionType.getConstructor().newInstance()
                    quaternionType.getMethod("rotate$axis", Float::class.javaPrimitiveType).invoke(q, angle)
                    pushRotation.invoke(stack, q)
                }
                rotate("Y", view.y); rotate("X", view.x); rotate("Z", view.z); rotate("Y", Math.PI.toFloat() + yaw)
                fun rotateNative(value: Vec3f) { rotate("Z", -value.z); rotate("Y", value.y); rotate("X", -value.x) }
                for ((value, rotation) in listOf(rootScale to rootRotation, childScale to childRotation)) {
                    rotateNative(rotation)
                    scale.invoke(stack, value.x, value.y, value.z)
                }
                rotateNative(cubeRotation)
                val reference = normalMatrix.invoke(stackType.getMethod("method_23760").invoke(stack))
                val nativeView = MMat4f().apply {
                    clearAssign(); rotateGeckoExact(Vec3f(0f, view.y, 0f)); rotateGeckoExact(Vec3f(view.x, 0f, 0f)); rotateGeckoExact(Vec3f(0f, 0f, view.z))
                }
                val nativeModel = MMat4f().apply { clearAssign(); rotateSkeletalQuaternionExact(Vec3f(0f, yaw, 0f)) }
                val child = de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance(2, Vec3f.EMPTY, emptyMap(), baseRotation = childRotation, baseScale = childScale, geckoRotationOrder = true)
                val root = de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance(1, Vec3f.EMPTY, mapOf("child" to child), baseRotation = rootRotation, baseScale = rootScale, geckoRotationOrder = true)
                val tree = de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance(0, Vec3f.EMPTY, mapOf("root" to root)).apply { reset() }
                val sources = (0..2).map { axis ->
                    val face = Vec3f(if (axis == 0) 1f else 0f, if (axis == 1) 1f else 0f, if (axis == 2) 1f else 0f)
                    GeckoMeshFaceNormalSource(axis * 4, 2, "camera-history", 0, GeckoFaceNormalSource(cubeRotation, face))
                }
                val actual = tree.geckoReferenceMeshNormals(geckoReferenceInitialNormal(nativeView.unsafe, nativeModel.unsafe), sources)
                for (axis in 0..2) {
                    val vector = vectorType.getConstructor(Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                        .newInstance(if (axis == 0) 1f else 0f, if (axis == 1) 1f else 0f, if (axis == 2) 1f else 0f)
                    matrixType.getMethod("transform", vectorType).invoke(reference, vector)
                    val expected = listOf("x", "y", "z").map { vectorType.getMethod(it).invoke(vector) as Float }
                    val referenceBytes = expected.map { (pack.invoke(null, it) as Byte).toInt() }
                    val nativeBytes = actual[axis].map { if (it.isNaN()) 0 else (it.coerceIn(-1f, 1f) * 127f).toInt() }
                    assertEquals(referenceBytes, nativeBytes, "view=$view root=$rootScale child=$childScale axis=$axis")
                }
            }
        }
    }

    @TestFactory
    fun `flat cube hierarchy normals match after model yaw`() = listOf(
        "zero thickness", "zero thickness Y", "zero thickness Z", "zero thickness inflated hinge",
    ).flatMap { feature -> listOf(0, 45, 90, 180, 270).map { degrees ->
        dynamicTest("$feature hierarchy normals yaw $degrees") {
            compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.HIERARCHY_NORMAL, feature = feature, yaw = (degrees * Math.PI / 180.0).toFloat())
        }
    } }

    @TestFactory
    fun `reference cube face winding`() = listOf(
        "neutral hierarchy", "cube mirror", "per-face UV", "per-face UV mirrored",
        "per-face UV sparse", "per-face UV mirrored sparse", "zero thickness",
    ).map { feature ->
        dynamicTest("$feature quad winding") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.CUBE_RENDER_WINDING, feature = feature) }
    }

    @TestFactory
    fun `upstream flat-cube correction follows transformed normals`() = listOf(
        "zero thickness", "zero thickness Y", "zero thickness Z", "zero thickness inflated hinge",
    ).map { feature ->
        dynamicTest("$feature reference normals across yaw") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.UPSTREAM_FLAT_NORMAL, feature = feature) }
    }

    @TestFactory
    fun `reference hierarchy normals`() = listOf(
        "neutral hierarchy", "root rest rotation X", "root rest rotation Y", "root rest rotation Z",
        "child rest rotation", "nested rest rotations", "nested cube rotation", "hidden root", "hidden child",
    ).map { feature ->
        dynamicTest("$feature hierarchy normals") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.HIERARCHY_NORMAL, feature = feature) }
    }

    @TestFactory
    fun `reference reflected Z diagnostic`() = listOf(
        "neutral hierarchy", "root rest rotation X", "root rest rotation Y", "root rest rotation Z",
        "child rest rotation", "nested rest rotations", "nested cube rotation", "fractional dimensions",
    ).flatMap { feature ->
        val positionsMatch = feature in setOf("neutral hierarchy", "root rest rotation Z")
        listOf(
            dynamicTest("$feature reflected Z positions ${if (positionsMatch) "match" else "reject"}") {
                val compare = { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.HIERARCHY_REFLECT_Z_POSITION, feature = feature) }
                assumeReferences()
                if (positionsMatch) compare() else assertFailsWith<AssertionError> { compare() }
            },
            dynamicTest("$feature reflected Z UVs reject") {
                assumeReferences()
                assertFailsWith<AssertionError> { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.HIERARCHY_REFLECT_Z_UV, feature = feature) }
            },
        )
    }

    @TestFactory
    fun `reference rejects absent texture dimensions`() = listOf("missing texture width", "missing texture height").map { feature ->
        dynamicTest(feature) {
            assumeReferences()
            val error = assertFailsWith<java.lang.reflect.InvocationTargetException> {
                compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.CUBE_RENDER_UV, feature = feature)
            }
            assertTrue(error.targetException.javaClass.name.contains("JsonSyntaxException"), "Unexpected upstream failure: ${error.targetException}")
            val fixture = Files.readString(Path.of(requireNotNull(System.getProperty("gecko.fixtureGeometry"))))
            val invalid = featureFixture(fixture, feature)
            val local = assertFailsWith<IllegalArgumentException> {
                GeckoLibParser().parseGeometry(ResourceLocation.of("acceptance:geo/missing-texture.geo.json"), invalid.byteInputStream())
            }
            val missing = if (feature.endsWith("width")) "texture_width" else "texture_height"
            assertTrue(local.message.orEmpty().contains(missing), "Local error must identify $missing: ${local.message}")
        }
    }

    private fun featureFixture(text: String, feature: String): String {
        val root = Jackson.MAPPER.readTree(text) as ObjectNode
        val description = root["minecraft:geometry"][0]["description"] as ObjectNode
        val bone = root["minecraft:geometry"][0]["bones"][0] as ObjectNode
        val cube = bone["cubes"][0] as ObjectNode
        val child = root["minecraft:geometry"][0]["bones"][1] as ObjectNode
        fun vector(name: String, x: Double, y: Double, z: Double) {
            cube.putArray(name).add(x).add(y).add(z)
        }
        when (feature) {
            "order parents first", "order children first", "order interleaved" -> {
                val definitions = mutableListOf<Pair<String, String?>>("root_a" to null, "root_b" to null)
                val colliding = (0 until 16).map { bits -> (0 until 4).joinToString("") { bit -> if (bits and (1 shl bit) == 0) "Aa" else "BB" } }
                assertEquals(1, colliding.map(String::hashCode).distinct().size, "fixture must exercise hash collisions")
                colliding.forEachIndexed { index, name ->
                    definitions += name to "root_a"
                    definitions += "child_$index" to name
                }
                val ordered = when (feature) {
                    "order children first" -> definitions.reversed()
                    "order interleaved" -> definitions.shuffled(java.util.Random(104729))
                    else -> definitions
                }
                val bones = root["minecraft:geometry"][0]["bones"] as com.fasterxml.jackson.databind.node.ArrayNode
                bones.removeAll()
                ordered.forEach { (name, parent) ->
                    val index = definitions.indexOfFirst { it.first == name }
                    val item = bones.addObject().put("name", name)
                    if (parent != null) item.put("parent", parent)
                    item.putArray("pivot").add(0).add(0).add(0)
                    val box = item.putArray("cubes").addObject()
                    box.putArray("origin").add(index * 3).add(0).add(0)
                    box.putArray("size").add(2).add(2).add(2)
                    box.putArray("uv").add(0).add(0)
                }
            }
            "neutral hierarchy" -> Unit
            "hidden root" -> bone.put("neverRender", true)
            "hidden child" -> child.put("neverRender", true)
            "hidden both" -> { bone.put("neverRender", true); child.put("neverRender", true) }
            "explicit visible root" -> bone.put("neverRender", false)
            "root rest rotation X" -> bone.putArray("rotation").add(30).add(0).add(0)
            "root rest rotation Y" -> bone.putArray("rotation").add(0).add(30).add(0)
            "root rest rotation Z" -> bone.putArray("rotation").add(0).add(0).add(30)
            "child rest rotation" -> child.putArray("rotation").add(20).add(30).add(40)
            "nested rest rotations" -> { bone.putArray("rotation").add(0).add(30).add(0); child.putArray("rotation").add(15).add(0).add(20) }
            "nested cube rotation" -> (child["cubes"][0] as ObjectNode).putArray("rotation").add(20).add(30).add(40)
            "offset pivots", "offset pivots and rest rotations" -> {
                bone.putArray("pivot").add(3).add(8).add(4)
                child.putArray("pivot").add(-2).add(12).add(-5)
                if (feature == "offset pivots and rest rotations") {
                    bone.putArray("rotation").add(10).add(25).add(-15)
                    child.putArray("rotation").add(-20).add(5).add(35)
                }
            }
            "positive inflate" -> cube.put("inflate", 1.0)
            "negative inflate" -> cube.put("inflate", -0.25)
            "bone positive inflate" -> bone.put("inflate", 1.0)
            "bone negative inflate" -> bone.put("inflate", -0.25)
            "bone inflate cube zero" -> { bone.put("inflate", 1.0); cube.put("inflate", 0.0) }
            "bone inflate cube override" -> { bone.put("inflate", 1.0); cube.put("inflate", -0.25) }
            "child bone inflate" -> child.put("inflate", 0.5)
            "cube mirror" -> cube.put("mirror", true)
            "bone mirror" -> bone.put("mirror", true)
            "cube mirror nonuniform" -> { vector("origin", -3.0, 0.0, -1.0); vector("size", 6.0, 8.0, 2.0); cube.put("mirror", true) }
            "cube mirror UV offset" -> { cube.putArray("uv").add(1).add(2); cube.put("mirror", true) }
            "bone mirror cube false" -> { bone.put("mirror", true); cube.put("mirror", false) }
            "bone mirror cube true" -> { bone.put("mirror", true); cube.put("mirror", true) }
            "decimal texture dimensions" -> { description.put("texture_width", 16.0); description.put("texture_height", 16.0) }
            "decimal texture width" -> description.put("texture_width", 16.0)
            "decimal texture height" -> description.put("texture_height", 16.0)
            "missing texture width" -> description.remove("texture_width")
            "missing texture height" -> description.remove("texture_height")
            "cube missing origin" -> { cube.remove("origin"); vector("size", 4.0, 8.0, 0.0) }
            "cube missing size" -> { cube.remove("size"); vector("origin", 0.0, 0.0, 0.0) }
            "cube missing origin and size" -> { cube.remove("origin"); cube.remove("size") }
            "box UV fractional offset" -> cube.putArray("uv").add(0.25).add(1.75)
            "box UV negative fractional offset" -> cube.putArray("uv").add(-0.75).add(-1.25)
            "box UV mirrored fractional offset" -> { cube.putArray("uv").add(0.25).add(1.75); cube.put("mirror", true) }
            "fractional dimensions" -> vector("size", 4.5, 7.25, 3.75)
            "fractional X" -> vector("size", 4.5, 8.0, 4.0)
            "fractional Y" -> vector("size", 4.0, 7.25, 4.0)
            "fractional Z centered" -> { vector("origin", -2.0, 0.0, -1.875); vector("size", 4.0, 8.0, 3.75) }
            "fractional dimensions centered" -> { vector("origin", -2.0, 0.0, -1.875); vector("size", 4.5, 7.25, 3.75) }
            "zero thickness" -> vector("size", 0.0, 8.0, 4.0)
            "zero thickness Y" -> { vector("origin", -2.0, 0.0, -2.0); vector("size", 4.0, 0.0, 4.0) }
            "zero thickness Z" -> { vector("origin", -2.0, 0.0, 0.0); vector("size", 4.0, 8.0, 0.0) }
            "zero thickness hinge offset" -> { vector("origin", -2.0, 0.25, -2.0); vector("size", 4.0, 0.0, 4.0); vector("pivot", 0.0, 0.0, 0.0) }
            "zero thickness inflated hinge" -> { vector("origin", 0.0, 0.0, -2.0); vector("size", 0.0, 8.0, 4.0); vector("pivot", 0.0, 0.0, 0.0); cube.put("inflate", 0.01) }
            "cube rotation X" -> vector("rotation", 30.0, 0.0, 0.0)
            "cube rotation Y" -> vector("rotation", 0.0, 30.0, 0.0)
            "cube rotation Z" -> vector("rotation", 0.0, 0.0, 30.0)
            "cube rotation Z explicit pivot" -> { vector("rotation", 0.0, 0.0, 30.0); vector("pivot", 2.0, 4.0, 0.0) }
            "cube rotation X explicit pivot" -> { vector("rotation", 30.0, 0.0, 0.0); vector("pivot", 2.0, 4.0, 0.0) }
            "per-face UV", "per-face UV mirrored", "per-face UV negative size", "per-face UV sparse", "per-face UV mirrored sparse", "per-face UV mirrored negative size", "per-face UV missing size", "per-face UV missing origin", "per-face UV empty face" -> {
                val faces = cube.putObject("uv")
                val names = if (feature.contains("sparse")) listOf("north", "east", "up") else listOf("north", "south", "east", "west", "up", "down")
                names.forEachIndexed { index, name ->
                    val face = faces.putObject(name)
                    if (feature != "per-face UV missing origin" && feature != "per-face UV empty face") face.putArray("uv").add(index * 2 + 4).add(index + 4)
                    if (feature != "per-face UV missing size" && feature != "per-face UV empty face") face.putArray("uv_size").add(if (feature.contains("negative size")) -2 else 2).add(if (feature.contains("negative size")) -3 else 3)
                }
                if (feature.contains("mirrored")) cube.put("mirror", true)
            }
            else -> error("Unknown cube feature $feature")
        }
        return Jackson.MAPPER.writeValueAsString(root)
    }

    @Test
    fun candidateRenderedCubePositions() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.CUBE_RENDER_POSITION)
    }

    @Test
    fun candidateRenderedCubeUvs() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.CUBE_RENDER_UV)
    }

    @Test
    fun candidateRenderedCubeNormals() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.CUBE_RENDER_NORMAL)
    }

    @Test
    fun candidateRenderedCubeWinding() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.CUBE_RENDER_WINDING)
    }

    @Test
    fun candidateHierarchyNeutralNormals() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.HIERARCHY_NORMAL)
    }

    @Test
    fun candidateHierarchyNeutralOrder() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.HIERARCHY_ORDER)
    }

    @TestFactory
    fun `reference neutral hierarchy ladder`() = listOf(
        "neutral hierarchy", "root rest rotation X", "root rest rotation Y", "root rest rotation Z",
        "child rest rotation", "nested rest rotations", "nested cube rotation",
        "hidden root", "hidden child", "hidden both", "explicit visible root",
    ).flatMap { feature -> listOf(
        dynamicTest("$feature positions") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.HIERARCHY_POSITION, feature = feature) },
        dynamicTest("$feature UVs") { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.HIERARCHY_UV, feature = feature) },
    ) }

    @TestFactory
    fun `reference hierarchy submission order survives collisions and source permutations`() =
        listOf("order parents first", "order children first", "order interleaved").map { feature ->
            dynamicTest(feature) { compareFixture(feature, "[-2, 0, -2]", "[4, 8, 4]", Comparison.HIERARCHY_ORDER, feature = feature) }
        }

    @Test
    fun candidateHierarchyNeutralPositions() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.HIERARCHY_POSITION)
    }

    @Test
    fun candidateHierarchyNeutralUvs() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.HIERARCHY_UV)
    }

    @Test
    fun candidateAnimatedHierarchyRejectsUnsupportedSyntax() {
        fun audit(frame: String) = requireSupportedHierarchyAnimation(
            """{"animations":{"probe":{"bones":{"root":{"position":{"0.0":[0,0,0],"1.0":$frame}}}}}}""".toByteArray(),
        )
        audit("""{"vector":[1,0,0],"easing":"step","easingArgs":[3]}""")
        audit("""{"vector":[1,0,0],"lerp_mode":"catmullrom"}""")
        audit("""{"vector":[1,0,0],"lerp_mode":"step"}""")
        audit("""{"pre":[0,0,0],"post":[1,0,0]}""")
        for (frame in listOf(
            """{"pre":"query.speed","post":[1,0,0]}""",
            """{"vector":[1,0,0],"lerp_mode":"unknown"}""",
            """{"vector":[1,0,0],"easing":"step","easingArgs":[5]}""",
            """{"vector":[1,0,0],"easing":"step","easingArgs":["bad"]}""",
            """{"vector":[1,0,0],"easing":42}""",
        )) assertFailsWith<org.opentest4j.TestAbortedException> { audit(frame) }
    }

    @Test
    fun candidateAnimatedHierarchyPositions() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.ANIMATED_HIERARCHY_POSITION)
    }

    @Test
    fun captureReferenceVertices() {
        assumeTrue(System.getProperty("gecko.captureOutput") != null, "Use :geckoReferenceCaptureTest")
        compareFixture("Blockbench off-center Z", "[-2, 0, 1]", "[4, 8, 4]", Comparison.CAPTURE)
    }

    @Test
    fun candidateBakedPositions() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.BAKED_POSITION)
    }

    @Test
    fun candidateFacingPositions() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.FACING_POSITION)
    }

    @Test
    fun candidateFacingUvs() {
        assumeTrue(System.getProperty("gecko.candidateGeometry") != null, "Use :geckoCandidateReferenceTest")
        compareFixture("Candidate export", "", "", Comparison.FACING_UV)
    }

    @Test
    fun candidateRejectsChangedGeometry() {
        val root = Files.createTempDirectory("gecko-candidate-hash-")
        try {
            val original = "fixture".toByteArray()
            val hash = MessageDigest.getInstance("SHA-256").digest(original).joinToString("") { "%02x".format(it) }
            Files.write(root.resolve("manifest.json"), """{"schema":1,"files":{"fixture.geo.json":"$hash"}}""".toByteArray())
            Files.write(root.resolve("fixture.geo.json"), original)
            assertEquals("fixture", verifiedCandidateGeometry(root))
            Files.writeString(root.resolve("fixture.geo.json"), "changed")
            assertFailsWith<IllegalArgumentException> { verifiedCandidateGeometry(root) }
        } finally {
            Files.walk(root).use { it.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
    }

    private data class Pose(val root: SkeletalBonePose = SkeletalBonePose(), val arm: SkeletalBonePose = SkeletalBonePose())

    @TestFactory
    fun `singular scale upstream normals are non-finite`() = listOf(
        "zero X" to Vec3f(0f, 1f, 1f), "zero Y" to Vec3f(1f, 0f, 1f),
        "zero Z" to Vec3f(1f, 1f, 0f), "zero XYZ" to Vec3f(0f, 0f, 0f),
    ).map { (label, scale) -> dynamicTest(label) {
        compareFixture(label, "[-2, 0, -2]", "[4, 8, 4]", Comparison.ZERO_NORMAL_PROBE, Pose(root = SkeletalBonePose(scale = scale)))
    } }

    private enum class Comparison { BAKED_POSITION, FACING_POSITION, FACING_UV, UPSTREAM_RENDER, UPSTREAM_HIERARCHY, TRANSFORM, ZERO_NORMAL_PROBE, CAPTURE, CUBE_RENDER_POSITION, CUBE_RENDER_UV, CUBE_RENDER_NORMAL, CUBE_RENDER_WINDING, CUBE_RENDER_ORDER, UPSTREAM_FLAT_NORMAL, HIERARCHY_POSITION, HIERARCHY_UV, HIERARCHY_NORMAL, HIERARCHY_ORDER, HIERARCHY_REFLECT_Z_POSITION, HIERARCHY_REFLECT_Z_UV, ANIMATED_HIERARCHY_POSITION, POSED_HIERARCHY_POSITION, POSED_HIERARCHY_UV, POSED_HIERARCHY_NORMAL, POSED_HIERARCHY_NORMAL_DIRECTION, CANDIDATE_RAW_NORMAL, CANDIDATE_REFLECTED_HISTORY }

    /** Outside of a check for failure, which would take the skip for the wrong failure. */
    private fun assumeReferences(fixtureProperty: String = "gecko.fixtureGeometry"): List<String?> {
        val names = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
        val values = names.map { System.getProperty("gecko.$it") }
        assumeTrue(values.none { it == null } && System.getProperty(fixtureProperty) != null, "Reference artifacts not configured")
        return values
    }

    private fun compareFixture(label: String, origin: String, size: String, comparison: Comparison, pose: Pose? = null, feature: String? = null, yaw: Float = 0f) {
        val fixtureProperty = when (label) {
            "Blockbench off-center Z" -> "gecko.ladderGeometry"
            "Candidate export" -> "gecko.candidateGeometry"
            else -> "gecko.fixtureGeometry"
        }
        val values = assumeReferences(fixtureProperty)
        val fixture = System.getProperty(fixtureProperty)
        val jars = values.map { Path.of(requireNotNull(it)).toAbsolutePath().normalize() }
        jars.zip(HASHES).forEachIndexed { index, (path, expected) -> assertEquals(expected, digest(path, if (index == 0) "SHA-512" else "SHA-256")) }
        val embedded = Files.createTempFile("gecko-baked-reference-", ".jar")
        try {
            ZipFile(jars.first().toFile()).use { archive ->
                val entry = requireNotNull(archive.getEntry("META-INF/jars/mclib-20.jar"))
                require(entry.size in 1..16L * 1024 * 1024)
                archive.getInputStream(entry).use { Files.write(embedded, it.readNBytes(16 * 1024 * 1024 + 1)) }
                require(Files.size(embedded) == entry.size)
            }
            URLClassLoader((jars + listOf(embedded)).map { it.toUri().toURL() }.toTypedArray(), javaClass.classLoader).use { loader ->
                val fixtureText = if (label == "Candidate export") verifiedCandidateGeometry(Path.of(requireNotNull(fixture)))
                    else Files.readString(Path.of(requireNotNull(fixture)))
                val replacement = if (label == "Candidate export") fixtureText else fixtureText.replace("\"origin\": [-2, 0, -2], \"size\": [4, 8, 4]", "\"origin\": $origin, \"size\": $size")
                require(feature != null || comparison in setOf(Comparison.TRANSFORM, Comparison.ZERO_NORMAL_PROBE) || label in setOf("Blockbench export", "Blockbench off-center Z", "Candidate export") || replacement != fixtureText) { "Synthetic fixture did not change" }
                val animations = if (comparison == Comparison.ANIMATED_HIERARCHY_POSITION) {
                    val bytes = verifiedCandidateFile(Path.of(requireNotNull(fixture)), "fixture.animation.json")
                    requireSupportedHierarchyAnimation(bytes)
                    GeckoLibParser().parseAnimations(ResourceLocation.of("acceptance:animations/fixture.animation.json"), bytes.inputStream())
                } else emptyMap()
                compare(loader, feature?.let { featureFixture(replacement, it) } ?: replacement, label, comparison, pose, animations, yaw)
            }
        } finally {
            Files.deleteIfExists(embedded)
        }
    }

    private fun requireSupportedHierarchyAnimation(bytes: ByteArray) {
        val queue = java.util.ArrayDeque<com.fasterxml.jackson.databind.JsonNode>()
        queue.add(Jackson.MAPPER.readTree(bytes))
        var visited = 0
        var unsupported = false
        while (queue.isNotEmpty()) {
            require(++visited <= 200_000) { "Candidate animation exceeds hierarchy audit budget" }
            val node = queue.removeFirst()
            if (node.isObject) {
                for (field in listOf("pre", "post")) if (node.has(field)) {
                    val item = node[field]
                    val vector = if (item.isObject) item["vector"] else item
                    if (vector == null || !vector.isArray || vector.size() != 3 || !vector.all { it.isNumber }) unsupported = true
                }
                val times = node.fieldNames().asSequence().mapNotNull { it.toDoubleOrNull() }.toList()
                if (times.zipWithNext().any { (left, right) -> left > right }) unsupported = true
                if (node.has("easing") && (!node["easing"].isTextual || node["easing"].asText().lowercase() !in setOf("linear", "easeinquad", "easeoutquad", "easeinoutsine", "step", "easeinback", "easeoutback"))) unsupported = true
                if (node.has("lerp_mode") && (!node["lerp_mode"].isTextual || node["lerp_mode"].asText().lowercase() !in setOf("linear", "catmullrom", "step"))) unsupported = true
                if (node.has("easingArgs")) {
                    val args = node["easingArgs"]
                    if (!args.isArray || args.size() != 1 || !args[0].isNumber || args[0].asDouble() !in setOf(2.0, 3.0, 4.0) ||
                        node["easing"]?.asText()?.lowercase() !in setOf("step", "easeinback", "easeoutback")) unsupported = true
                }
                node.elements().forEachRemaining(queue::addLast)
            } else if (node.isArray) node.elements().forEachRemaining(queue::addLast)
        }
        assumeTrue(!unsupported, "Animated hierarchy does not cover pre/post, unsupported interpolation or easing arguments")
    }

    private fun verifiedCandidateGeometry(root: Path): String = verifiedCandidateFile(root, "fixture.geo.json").toString(Charsets.UTF_8)

    internal fun verifiedCandidateFile(root: Path, name: String): ByteArray {
        fun read(file: String): ByteArray {
            val path = root.resolve(file)
            require(!Files.isSymbolicLink(path) && Files.isRegularFile(path) && Files.size(path) in 1..16L * 1024 * 1024) { "Invalid candidate $file" }
            return Files.newInputStream(path).use { it.readNBytes(16 * 1024 * 1024 + 1) }.also {
                require(it.size in 1..16 * 1024 * 1024) { "Candidate $file changed size" }
            }
        }
        val manifest = Jackson.MAPPER.readTree(read("manifest.json"))
        require(manifest["schema"]?.asInt() == 1) { "Unsupported candidate manifest" }
        val bytes = read(name)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        require(manifest["files"]?.get(name)?.asText() == hash) { "Candidate $name hash mismatch" }
        return bytes
    }

    private fun compare(loader: ClassLoader, text: String, label: String, comparison: Comparison, pose: Pose?, animations: Map<String, SkeletalAnimationClip>, yaw: Float) {
        val upstreamType = loader.loadClass("software.bernie.geckolib.loading.json.raw.Model")
        val gson = loader.loadClass("software.bernie.geckolib.util.JsonUtil").getField("GEO_GSON").get(null)
        val parsed = gson.javaClass.getMethod("fromJson", String::class.java, Class::class.java).invoke(gson, text, upstreamType)
        val content = GeckoLibParser().parseGeometry(ResourceLocation.of("acceptance:geo/fixture.geo.json"), text.byteInputStream()).models.single()
        val binding = SkeletalModelBinder.bind(content)
        val treeType = loader.loadClass("software.bernie.geckolib.loading.object.GeometryTree")
        val tree = treeType.getMethod("fromModel", upstreamType).invoke(null, parsed)
        val factoryType = loader.loadClass("software.bernie.geckolib.loading.object.BakedModelFactory")
        val model = factoryType.getMethod("constructGeoModel", treeType).invoke(factoryType.getField("DEFAULT_FACTORY").get(null), tree)
        val texture = SkeletalTextureInstance(binding.model.textures.getValue(binding.defaultMaterial), IdentityTexture)
        if (comparison == Comparison.ZERO_NORMAL_PROBE) {
            val bones = listOf("root", "arm").associateWith { name ->
                (model.javaClass.getMethod("getBone", String::class.java).invoke(model, name) as java.util.Optional<*>).orElseThrow()
            }
            setUpstreamPose(bones, requireNotNull(pose))
            val vertices = upstreamRender(loader, bones.getValue("root"), hierarchy = true)
            assertEquals(48, vertices.size, "$label upstream vertex count")
            assertTrue(vertices.all { it.nx.isNaN() && it.ny.isNaN() && it.nz.isNaN() }, "$label expected NaN upstream normals")
            return
        }
        if (comparison == Comparison.CAPTURE) {
            captureReference(loader, model)
            return
        }
        if (comparison == Comparison.UPSTREAM_HIERARCHY) {
            val roots = content.roots.map { root -> (model.javaClass.getMethod("getBone", String::class.java).invoke(model, root.name) as java.util.Optional<*>).orElseThrow() }
            val actual = roots.flatMap { upstreamRender(loader, it, hierarchy = true) }
            val expected = content.bones.keys.flatMap { name ->
                val bone = (model.javaClass.getMethod("getBone", String::class.java).invoke(model, name) as java.util.Optional<*>).orElseThrow()
                (bone.call("getCubes") as List<*>).flatMap { cube -> upstreamRenderCube(loader, requireNotNull(cube)) }
            }
            assertVertices(expected, actual, true, "$label upstream hierarchy")
            return
        }
        if (comparison == Comparison.TRANSFORM) {
            compareTransforms(loader, model, binding, texture, label, requireNotNull(pose))
            return
        }
        if (comparison == Comparison.HIERARCHY_REFLECT_Z_POSITION || comparison == Comparison.HIERARCHY_REFLECT_Z_UV) {
            compareHierarchy(loader, model, content, binding, texture, "$label reflected Z diagnostic", null, comparison == Comparison.HIERARCHY_REFLECT_Z_UV, reflectZ = true)
            return
        }
        if (comparison in setOf(Comparison.HIERARCHY_POSITION, Comparison.HIERARCHY_UV, Comparison.HIERARCHY_NORMAL, Comparison.HIERARCHY_ORDER)) {
            compareHierarchy(loader, model, content, binding, texture, "$label neutral hierarchy", null, comparison == Comparison.HIERARCHY_UV, comparison == Comparison.HIERARCHY_NORMAL, yaw = yaw, withOrder = comparison == Comparison.HIERARCHY_ORDER)
            return
        }
        if (comparison in setOf(Comparison.POSED_HIERARCHY_POSITION, Comparison.POSED_HIERARCHY_UV, Comparison.POSED_HIERARCHY_NORMAL, Comparison.POSED_HIERARCHY_NORMAL_DIRECTION, Comparison.CANDIDATE_RAW_NORMAL, Comparison.CANDIDATE_REFLECTED_HISTORY)) {
            val supplied = requireNotNull(pose)
            val bones = listOf("root", "arm").associateWith { name ->
                (model.javaClass.getMethod("getBone", String::class.java).invoke(model, name) as java.util.Optional<*>).orElseThrow()
            }
            setUpstreamPose(bones, supplied, additive = true)
            val localPose = SkeletalPose(mapOf("root" to supplied.root, "arm" to supplied.arm))
            compareHierarchy(loader, model, content, binding, texture, "$label mixed rest and animated pose", localPose,
                comparison == Comparison.POSED_HIERARCHY_UV, comparison == Comparison.POSED_HIERARCHY_NORMAL || comparison == Comparison.POSED_HIERARCHY_NORMAL_DIRECTION || comparison == Comparison.CANDIDATE_RAW_NORMAL || comparison == Comparison.CANDIDATE_REFLECTED_HISTORY,
                reconstructRawNormals = comparison == Comparison.CANDIDATE_RAW_NORMAL || comparison == Comparison.CANDIDATE_REFLECTED_HISTORY,
                reflectedHistoryControl = comparison == Comparison.CANDIDATE_REFLECTED_HISTORY,
                normalizeReferenceNormals = comparison == Comparison.POSED_HIERARCHY_NORMAL_DIRECTION,
                expectExtremeReferenceNormals = supplied.root.scale.x < 0f)
            return
        }
        if (comparison == Comparison.ANIMATED_HIERARCHY_POSITION) {
            assumeTrue(animations.isNotEmpty() && animations.size <= 16 && content.bones.size <= 256 && content.bones.values.sumOf { it.cubes.size } <= 128,
                "Animated hierarchy check requires 1..16 clips, at most 256 bones and 128 cubes")
            assumeTrue(animations.values.any { it.channels.isNotEmpty() }, "Animated hierarchy requires at least one bone channel")
            val supported = animations.values.flatMap { it.channels.values }.flatten().flatMap { it.keyframes }.all {
                it.value is SkeletalVectorValue.Constant && it.interpolation in setOf(SkeletalInterpolation.LINEAR, SkeletalInterpolation.CATMULL_ROM, SkeletalInterpolation.STEP) &&
                    (it.easing == null || it.easing.lowercase() in setOf("linear", "easeinquad", "easeoutquad", "easeinoutsine", "step", "easeinback", "easeoutback")) &&
                    (it.easingArguments.isEmpty() || it.easingArguments.size == 1 && it.easingArguments[0] in setOf(2f, 3f, 4f) && it.easing?.lowercase() in setOf("step", "easeinback", "easeoutback"))
            }
            assumeTrue(supported, "Animated hierarchy uses an unverified expression, interpolation or easing")
            val unknown = animations.values.flatMap { it.channels.keys }.filterNot { it in content.bones }.distinct()
            require(unknown.isEmpty()) { "Animation references unknown bones: $unknown" }
            val bones = content.bones.keys.associateWith { name -> (model.javaClass.getMethod("getBone", String::class.java).invoke(model, name) as java.util.Optional<*>).orElseThrow() }
            val fields = listOf("PosX", "PosY", "PosZ", "RotX", "RotY", "RotZ", "ScaleX", "ScaleY", "ScaleZ")
            val original = bones.mapValues { (_, bone) -> fields.associateWith { field -> bone.javaClass.getMethod("get$field").invoke(bone) as Float } }
            for ((name, clip) in animations.toSortedMap()) for (fraction in listOf(0f, 0.25f, 0.5f, 0.75f).distinct()) {
                val time = clip.lengthSeconds * fraction
                val sampled = SkeletalAnimationEvaluator.evaluate(clip, time)
                for ((boneName, bone) in bones) {
                    val sample = sampled.bones[boneName] ?: SkeletalBonePose()
                    val base = original.getValue(boneName)
                    val values = mapOf(
                        "PosX" to (base.getValue("PosX") + sample.translation.x),
                        "PosY" to (base.getValue("PosY") + sample.translation.y),
                        "PosZ" to (base.getValue("PosZ") + sample.translation.z),
                        "RotX" to (base.getValue("RotX") - Math.toRadians(sample.rotation.x.toDouble()).toFloat()),
                        "RotY" to (base.getValue("RotY") - Math.toRadians(sample.rotation.y.toDouble()).toFloat()),
                        "RotZ" to (base.getValue("RotZ") + Math.toRadians(sample.rotation.z.toDouble()).toFloat()),
                        "ScaleX" to (base.getValue("ScaleX") * sample.scale.x),
                        "ScaleY" to (base.getValue("ScaleY") * sample.scale.y),
                        "ScaleZ" to (base.getValue("ScaleZ") * sample.scale.z),
                    )
                    values.forEach { (field, value) -> bone.javaClass.getMethod("set$field", Float::class.javaPrimitiveType).invoke(bone, value) }
                }
                compareHierarchy(loader, model, content, binding, texture, "$label clip $name at $time s (shared local pose)", sampled, false)
            }
            return
        }
        for ((name, bone) in content.bones) {
            val upstreamBone = (model.javaClass.getMethod("getBone", String::class.java).invoke(model, name) as java.util.Optional<*>).orElseThrow()
            val cubes = upstreamBone.call("getCubes") as List<*>
            assertEquals(bone.cubes.size, cubes.size, "$label $name cube count")
            val element = findElement(binding.model.elements.values, name)
            for ((index, referenceCube) in cubes.withIndex()) {
                val cube = element.children.getValue("cube_$index")
                val referenceVertices = mutableListOf<Vertex>()
                val referenceGeometry = mutableListOf<Vertex>()
                val quads = requireNotNull(referenceCube).call("quads") as Array<*>
                for (quad in quads.filterNotNull()) for (vertex in quad.call("vertices") as Array<*>) {
                    val point = requireNotNull(vertex)
                    val position = requireNotNull(point.call("position"))
                    val x = position.javaClass.getMethod("x").invoke(position) as Float
                    val y = position.javaClass.getMethod("y").invoke(position) as Float
                    val z = position.javaClass.getMethod("z").invoke(position) as Float
                    referenceVertices += Vertex(-x, y, -z, point.call("texU") as Float, point.call("texV") as Float)
                    referenceGeometry += Vertex(-x, y, z, 0f, 0f)
                }
                if (comparison == Comparison.UPSTREAM_FLAT_NORMAL) {
                    if (name == "root" && index == 0) verifyUpstreamFlatNormals(loader, referenceCube, bone.cubes[index].size, label)
                    continue
                }
                if (comparison == Comparison.UPSTREAM_RENDER) {
                    val emitted = upstreamRenderCube(loader, referenceCube)
                    assertVertices(referenceVertices, emitted, true, "$label $name cube $index upstream renderer")
                    continue
                }
                val actual = mutableListOf<Vertex>()
                val diagonals = mutableListOf<Boolean>()
                val consumer = maskedConsumer({ diagonals += it }) { positions, uv, _, normal, _, _, mask ->
                    val corrected = correctFlatNormal(normal, mask)
                    for (i in 0 until 4) actual += Vertex(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2], uv.raw[i * 2], uv.raw[i * 2 + 1], corrected.x, corrected.y, corrected.z)
                }
                val context = SkeletalBakeContext(transform = BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), textures = mapOf(binding.defaultMaterial to texture), consumer = consumer)
                if (comparison in setOf(Comparison.CUBE_RENDER_POSITION, Comparison.CUBE_RENDER_UV, Comparison.CUBE_RENDER_NORMAL, Comparison.CUBE_RENDER_WINDING, Comparison.CUBE_RENDER_ORDER)) {
                    // Use SkeletalElement.bake so cube rotation, pivot and inflate reach the face baker.
                    cube.bake(context, name)
                    val emitted = upstreamRenderCube(loader, referenceCube)
                    if (comparison == Comparison.CUBE_RENDER_NORMAL) assertVertexNormals(emitted, actual, "$label $name cube $index rendered")
                    else if (comparison == Comparison.CUBE_RENDER_WINDING) assertQuadWinding(emitted, actual, "$label $name cube $index rendered", diagonals)
                    else if (comparison == Comparison.CUBE_RENDER_ORDER) assertOrderedQuads(emitted, actual, "$label $name cube $index")
                    else assertVertices(emitted, actual, comparison == Comparison.CUBE_RENDER_UV, "$label $name cube $index rendered")
                    continue
                }
                cube.faces.forEach { (direction, face) -> face.bake(context, direction, cube, 0, name) }
                compareCubeStages(comparison, referenceGeometry, referenceVertices, if (comparison == Comparison.BAKED_POSITION) actual.map { it.copy(z = -it.z) } else actual, "$label $name cube $index")
            }
        }
    }

    private fun correctFlatNormal(normal: Vec3f, mask: Int) = Vec3f(
        if (mask and 1 != 0) kotlin.math.abs(normal.x) else normal.x,
        if (mask and 2 != 0) kotlin.math.abs(normal.y) else normal.y,
        if (mask and 4 != 0) kotlin.math.abs(normal.z) else normal.z,
    )

    private fun maskedConsumer(diagonal: (Boolean) -> Unit = {}, source: ((Int, String, Int, GeckoFaceNormalSource) -> Unit)? = null, consume: (FaceVertexData, UnpackedUVArray, Int, Vec3f, ShaderTexture, String, Int) -> Unit) =
        object : SkeletalQuadConsumer {
            private val sourceHandler = source
            override fun addQuad(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String) =
                consume(positions, uv, transform, normal, texture, path, 0)
            override fun addQuadWithNormalMask(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String, normalMask: Int) =
                consume(positions, uv, transform, normal, texture, path, normalMask)
            override fun addQuadWithNormalMaskAndDiagonal(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String, normalMask: Int, flipDiagonal: Boolean) {
                diagonal(flipDiagonal)
                consume(positions, uv, transform, normal, texture, path, normalMask)
            }
            override fun addGeckoQuad(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String, normalMask: Int, flipDiagonal: Boolean, source: GeckoFaceNormalSource) {
                sourceHandler?.invoke(transform, path, normalMask, source)
                addQuadWithNormalMaskAndDiagonal(positions, uv, transform, normal, texture, path, normalMask, flipDiagonal)
            }
        }

    private fun compareCubeStages(comparison: Comparison, raw: List<Vertex>, facing: List<Vertex>, actual: List<Vertex>, label: String) {
        when (comparison) {
            Comparison.BAKED_POSITION -> assertVertices(raw, actual, false, "$label baked positions")
            Comparison.FACING_POSITION -> assertVertices(facing, actual, false, "$label entity-facing positions")
            Comparison.FACING_UV -> assertVertices(facing, actual, true, "$label entity-facing UVs")
            else -> error("Unexpected cube comparison $comparison")
        }
    }

    @Test
    fun `raw bake and facing stages are independent`() {
        val raw = listOf(Vertex(1f, 2f, 3f, 0f, 0f))
        val facing = listOf(Vertex(1f, 2f, -3f, 0.5f, 0.25f))
        compareCubeStages(Comparison.BAKED_POSITION, raw, facing, raw, "control")
        compareCubeStages(Comparison.FACING_POSITION, raw, facing, facing, "control")
        compareCubeStages(Comparison.FACING_UV, raw, facing, facing, "control")
        assertFailsWith<AssertionError> { compareCubeStages(Comparison.BAKED_POSITION, raw, facing, facing, "control") }
        assertFailsWith<AssertionError> { compareCubeStages(Comparison.FACING_POSITION, raw, facing, raw, "control") }
        assertFailsWith<AssertionError> { compareCubeStages(Comparison.FACING_UV, raw, facing, facing.map { it.copy(u = 0f) }, "control") }
    }

    /** Both renderers consume the same supplied pose; this does not compare animation sampling or controllers. */
    private fun compareHierarchy(
        loader: ClassLoader, model: Any, content: SkeletalContent,
        binding: de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinding,
        texture: SkeletalTextureInstance, label: String, pose: SkeletalPose?, withUv: Boolean, withNormals: Boolean = false, reflectZ: Boolean = false, yaw: Float = 0f, normalizeReferenceNormals: Boolean = false, expectExtremeReferenceNormals: Boolean = false, withOrder: Boolean = false, reconstructRawNormals: Boolean = false, reflectedHistoryControl: Boolean = false,
    ) {
        val roots = (model.javaClass.getMethod("topLevelBones").invoke(model) as List<*>).map { requireNotNull(it) }
        val expected = roots.flatMap { upstreamRender(loader, it, hierarchy = true, yaw = yaw) }
        val ids = AtomicInteger(1)
        val baked = BakedSkeletalTransform(0, Vec3f.EMPTY, binding.model.transforms.mapValues { it.value.bake(ids) })
        val instance = baked.instance()
        instance.reset()
        pose?.apply(instance.index(), SkeletalContentFormat.GECKOLIB)
        val instanceModel = MMat4f().apply { clearAssign(); rotateYAssign(yaw) }
        instance.transform(instanceModel.unsafe)
        val transforms = mutableMapOf<Int, de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance>()
        val visibleCubes = mutableMapOf<Int, Boolean>()
        fun collect(node: de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstance, parentVisible: Boolean) {
            val visible = parentVisible && node.visible
            transforms[node.id] = node; visibleCubes[node.id] = visible && !node.hidden
            node.children.values.forEach { collect(it, visible) }
        }
        collect(instance, true)
        val actual = mutableListOf<Vertex>()
        val normalSources = mutableListOf<GeckoMeshFaceNormalSource>()
        val consumer = maskedConsumer(source = { id, path, mask, source ->
            if (visibleCubes[id] == true) normalSources += GeckoMeshFaceNormalSource(actual.size, id, path, mask, source)
        }) { positions, uv, id, normal, _, _, mask ->
            if (visibleCubes[id] == true) {
                val matrix = requireNotNull(transforms[id]).matrix.unsafe
                // Match the native shader's inverse-transpose normal matrix.
                val origin = matrix * Vec3f.EMPTY
                val x = Vec3f(matrix[0, 0], matrix[1, 0], matrix[2, 0])
                val y = Vec3f(matrix[0, 1], matrix[1, 1], matrix[2, 1])
                val z = Vec3f(matrix[0, 2], matrix[1, 2], matrix[2, 2])
                fun cross(a: Vec3f, b: Vec3f) = Vec3f(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
                val yz = cross(y, z); val zx = cross(z, x); val xy = cross(x, y)
                val determinant = x.x * yz.x + x.y * yz.y + x.z * yz.z
                if (reflectedHistoryControl && determinant < 0f) return@maskedConsumer
                val transformed = if (determinant != 0f)
                    (yz * normal.x + zx * normal.y + xy * normal.z) / determinant
                else (matrix * normal) - origin
                val length = kotlin.math.sqrt(transformed.x * transformed.x + transformed.y * transformed.y + transformed.z * transformed.z)
                val unit = if (reconstructRawNormals) {
                    require(determinant > 0f && mask == 0)
                    transformed * Math.cbrt(determinant.toDouble()).toFloat()
                } else correctFlatNormal(if (length > 0f) transformed / length else transformed, mask)
                for (i in 0 until 4) {
                    val point = matrix * Vec3f(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2])
                    actual += Vertex(point.x, point.y, if (reflectZ) -point.z else point.z, uv.raw[i * 2], uv.raw[i * 2 + 1], unit.x, unit.y, unit.z)
                }
            }
        }
        val context = SkeletalBakeContext(geckoNormalSources = true, transform = baked, textures = mapOf(binding.defaultMaterial to texture), consumer = consumer)
        for ((name, element) in binding.model.elements) element.bake(context, name)
        if (withNormals && pose == null && !normalizeReferenceNormals && !reflectZ) {
            val identity = MMat4f().apply { clearAssign() }
            val stream = instance.geckoReferenceMeshNormals(geckoReferenceInitialNormal(identity.unsafe, instanceModel.unsafe), normalSources)
            require(stream.size * 4 == actual.size)
            val streamVertices = actual.mapIndexed { index, vertex ->
                val normal = stream[index / 4]
                vertex.copy(nx = normal[0], ny = normal[1], nz = normal[2])
            }
            assertVertexNormals(expected, streamVertices, "$label native source normal stream")
        }
        if (reflectedHistoryControl) {
            assertEquals(24, actual.size, "Only the twice-reflected child must have a positive determinant")
            var differences = 0
            var nonFiniteReferences = 0
            for (vertex in actual) {
                val matches = expected.filter { it.closeTo(vertex) }
                assertTrue(matches.isNotEmpty(), "No reference vertex for reflected child")
                if (matches.none { it.sameNormal(vertex) }) differences++
                if (matches.any { !it.nx.isFinite() || !it.ny.isFinite() || !it.nz.isFinite() }) nonFiniteReferences++
            }
            assertTrue(differences > 0, "Collapsed positive-determinant reconstruction unexpectedly matched all twice-reflected normals")
            assertEquals(24, differences, "The twice-reflected child must exercise the disagreement")
            assertEquals(24, nonFiniteReferences, "The pinned renderer must emit non-finite child normals in this control")
            println("GECKO_REFLECTED_HISTORY_CONTROL childVertices=${actual.size} mismatched=$differences nonFinite=$nonFiniteReferences")
            return
        }
        if (withNormals) {
            val normals = if (normalizeReferenceNormals) expected.map { vertex ->
                val length = kotlin.math.sqrt(vertex.nx.toDouble() * vertex.nx + vertex.ny.toDouble() * vertex.ny + vertex.nz.toDouble() * vertex.nz)
                if (length > 0.0) vertex.copy(nx = (vertex.nx / length).toFloat(), ny = (vertex.ny / length).toFloat(), nz = (vertex.nz / length).toFloat()) else vertex
            } else expected
            if (normalizeReferenceNormals) {
                if (expectExtremeReferenceNormals) assertTrue(expected.any { maxOf(kotlin.math.abs(it.nx), kotlin.math.abs(it.ny), kotlin.math.abs(it.nz)) > 1e19f }, "Reference did not exercise large finite reflected normals")
                assertTrue(expected.any { vertex -> kotlin.math.abs(vertex.nx * vertex.nx + vertex.ny * vertex.ny + vertex.nz * vertex.nz - 1f) > 0.001f }, "Reference did not exercise non-unit scaled normals")
                assertTrue(expected.none { it.nx == 0f && it.ny == 0f && it.nz == 0f }, "Reference emitted zero normals: ${expected.filter { it.nx == 0f && it.ny == 0f && it.nz == 0f }.take(2)}")
            }
            assertVertexNormals(normals, actual, label)
        } else if (withOrder) assertOrderedQuads(expected, actual, label) else assertVertices(expected, actual, withUv, label)
    }

    private fun compareTransforms(
        loader: ClassLoader,
        upstreamModel: Any,
        binding: de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinding,
        texture: SkeletalTextureInstance,
        label: String,
        pose: Pose,
    ) {
        val upstreamBones = listOf("root", "arm").associateWith { name ->
            (upstreamModel.javaClass.getMethod("getBone", String::class.java).invoke(upstreamModel, name) as java.util.Optional<*>).orElseThrow()
        }
        setUpstreamPose(upstreamBones, pose)
        val expected = upstreamRender(loader, upstreamBones.getValue("root"), hierarchy = true)
        val ids = AtomicInteger(1)
        val transforms = BakedSkeletalTransform(0, Vec3f.EMPTY, binding.model.transforms.mapValues { it.value.bake(ids) }).instance()
        transforms.reset()
        SkeletalPose(mapOf("root" to pose.root, "arm" to pose.arm)).apply(transforms.index(), SkeletalContentFormat.GECKOLIB)
        transforms.transform(MMat4f().apply { clearAssign() }.unsafe)
        val actual = mutableListOf<Vertex>()
        for (name in listOf("root", "arm")) {
            val cube = findElement(binding.model.elements.values, name).children.getValue("cube_0")
            val transform = transforms.index().getValue(name)
            val consumer = SkeletalQuadConsumer { positions, _, _, _, _, _ ->
                for (i in 0 until 4) {
                    val point = transform.matrix.unsafe * Vec3f(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2])
                    actual += Vertex(point.x, point.y, point.z, 0f, 0f)
                }
            }
            val context = SkeletalBakeContext(transform = BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), textures = mapOf(binding.defaultMaterial to texture), consumer = consumer)
            cube.faces.forEach { (direction, face) -> face.bake(context, direction, cube, 0, name) }
        }
        assertEquals(expected.size, actual.size, "$label rendered vertex count")
        for ((index, name) in listOf("root", "arm").withIndex()) {
            assertVertices(expected.subList(index * 24, (index + 1) * 24), actual.subList(index * 24, (index + 1) * 24), false, "$label $name")
        }
    }

    private fun setUpstreamPose(upstreamBones: Map<String, Any>, pose: Pose, additive: Boolean = false) {
        for ((name, state) in mapOf("root" to pose.root, "arm" to pose.arm)) {
            val bone = upstreamBones.getValue(name)
            for ((suffix, value) in listOf(
                "PosX" to state.translation.x, "PosY" to state.translation.y, "PosZ" to state.translation.z,
                "ScaleX" to state.scale.x, "ScaleY" to state.scale.y, "ScaleZ" to state.scale.z,
                "RotX" to (-state.rotation.x * Math.PI / 180.0).toFloat(),
                "RotY" to (-state.rotation.y * Math.PI / 180.0).toFloat(),
                "RotZ" to (state.rotation.z * Math.PI / 180.0).toFloat(),
            )) {
                val original = if (additive) bone.javaClass.getMethod("get$suffix").invoke(bone) as Float else if (suffix.startsWith("Scale")) 1f else 0f
                val combined = if (suffix.startsWith("Scale")) original * value else original + value
                bone.javaClass.getMethod("set$suffix", Float::class.javaPrimitiveType).invoke(bone, combined)
            }
        }
    }

    /** Check the pinned upstream post-transform flat-normal rule over multiple orientations. */
    private fun verifyUpstreamFlatNormals(loader: ClassLoader, cube: Any, size: Vec3f, label: String) {
        require(size.x == 0f || size.y == 0f || size.z == 0f)
        val quaternionType = loader.loadClass("org.joml.Quaternionf")
        val vectorType = loader.loadClass("org.joml.Vector3f")
        val quads = (cube.call("quads") as Array<*>).filterNotNull()
        var corrected = 0
        for (degrees in listOf(0, 45, 90, 180, 270)) {
            val yaw = (degrees * Math.PI / 180.0).toFloat()
            val reference = upstreamRender(loader, cube, hierarchy = false, yaw = yaw).chunked(4)
            assertEquals(quads.size, reference.size, "$label upstream quad count at $degrees")
            val quaternion = quaternionType.getConstructor().newInstance()
            quaternionType.getMethod("rotateY", Float::class.javaPrimitiveType).invoke(quaternion, Math.PI.toFloat() + yaw)
            quads.zip(reference).forEach { (quad, vertices) ->
                val raw = requireNotNull(quad.call("normal"))
                val normal = vectorType.getConstructor(loader.loadClass("org.joml.Vector3fc")).newInstance(raw)
                quaternionType.getMethod("transform", vectorType).invoke(quaternion, normal)
                val x = vectorType.getMethod("x").invoke(normal) as Float
                val y = vectorType.getMethod("y").invoke(normal) as Float
                val z = vectorType.getMethod("z").invoke(normal) as Float
                val expectedX = if (size.y == 0f || size.z == 0f) kotlin.math.abs(x) else x
                val expectedY = if (size.x == 0f || size.z == 0f) kotlin.math.abs(y) else y
                val expectedZ = if (size.x == 0f || size.y == 0f) kotlin.math.abs(z) else z
                if (expectedX != x || expectedY != y || expectedZ != z) corrected++
                for (vertex in vertices) {
                    assertEquals(expectedX, vertex.nx, 0.00001f, "$label normal X at $degrees")
                    assertEquals(expectedY, vertex.ny, 0.00001f, "$label normal Y at $degrees")
                    assertEquals(expectedZ, vertex.nz, 0.00001f, "$label normal Z at $degrees")
                }
            }
        }
        assertTrue(corrected > 0, "$label did not exercise the upstream flat-normal correction")
    }

    /** Execute GeckoLib's default renderCube/createVerticesOfQuad against a real Minecraft matrix stack. */
    private fun upstreamRenderCube(loader: ClassLoader, cube: Any): List<Vertex> = upstreamRender(loader, cube, hierarchy = false)

    internal fun upstreamRender(loader: ClassLoader, target: Any, hierarchy: Boolean, yaw: Float = 0f, quadObserver: ((Any, Any) -> Unit)? = null, cubeObserver: ((Any, Any) -> Unit)? = null, boneObserver: ((Any, Any) -> Unit)? = null): List<Vertex> {
        val stackType = loader.loadClass("net.minecraft.class_4587")
        val stack = stackType.getConstructor().newInstance()
        val quaternionType = loader.loadClass("org.joml.Quaternionf")
        val rotation = quaternionType.getConstructor().newInstance()
        quaternionType.getMethod("rotateY", Float::class.javaPrimitiveType).invoke(rotation, Math.PI.toFloat() + yaw)
        stackType.getMethod("method_22907", quaternionType).invoke(stack, rotation)
        val vertices = mutableListOf<Vertex>()
        val consumerType = loader.loadClass("net.minecraft.class_4588")
        val consumer = Proxy.newProxyInstance(loader, arrayOf(consumerType)) { proxy, method, args ->
            if (method.name == "method_23919") {
                requireNotNull(args)
                vertices += Vertex(args[0] as Float, args[1] as Float, args[2] as Float, args[7] as Float, args[8] as Float, args[11] as Float, args[12] as Float, args[13] as Float)
                null
            } else if (method.isDefault) {
                InvocationHandler.invokeDefault(proxy, method, *(args ?: emptyArray()))
            } else {
                error("Unexpected upstream vertex-consumer call: ${method.name}")
            }
        }
        val rendererType = loader.loadClass("software.bernie.geckolib.renderer.GeoRenderer")
        val renderer = Proxy.newProxyInstance(loader, arrayOf(rendererType)) { proxy, method, args ->
            if (method.isDefault) {
                if (method.name == "renderRecursively" && boneObserver != null) {
                    requireNotNull(args); boneObserver(requireNotNull(args[0]), requireNotNull(args[2]))
                }
                if (method.name == "renderCube" && cubeObserver != null) {
                    requireNotNull(args); cubeObserver(requireNotNull(args[0]), requireNotNull(args[1]))
                }
                if (method.name == "createVerticesOfQuad" && quadObserver != null) {
                    requireNotNull(args); quadObserver(requireNotNull(args[0]), requireNotNull(args[1]))
                }
                InvocationHandler.invokeDefault(proxy, method, *(args ?: emptyArray()))
            }
            else error("Unexpected upstream renderer call: ${method.name}")
        }
        if (hierarchy) {
            val render = rendererType.methods.single { it.name == "renderRecursively" }
            // Re-render flag skips layer callbacks; the real default method still
            // traverses bones and invokes the production cube-rendering code.
            render.invoke(renderer, stack, null, target, null, null, consumer, true, 0f, 0, 0, 1f, 1f, 1f, 1f)
        } else {
            val render = rendererType.methods.single { it.name == "renderCube" }
            render.invoke(renderer, stack, target, consumer, 0, 0, 1f, 1f, 1f, 1f)
        }
        return vertices
    }

    private fun captureReference(loader: ClassLoader, model: Any) {
        val root = (model.javaClass.getMethod("getBone", String::class.java).invoke(model, "root") as java.util.Optional<*>).orElseThrow()
        val geometry = Path.of(requireNotNull(System.getProperty("gecko.ladderGeometry")))
        val manifest = geometry.parent.parent.parent.parent.resolve("manifest.json")
        val document = Jackson.MAPPER.createObjectNode().apply {
            put("schema", 1)
            put("kind", "geckolib-renderer-vertices")
            put("fixtureManifestSha256", digest(manifest, "SHA-256"))
            put("geometrySha256", digest(geometry, "SHA-256"))
            put("geckoSha512", HASHES[0])
            put("minecraftSha256", HASHES[1])
            val repository = Path.of(requireNotNull(System.getProperty("gecko.repository")))
            val source = repository.resolve("src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoBakedGeometryReferenceTest.kt")
            put("captureSourceSha256", digest(source, "SHA-256"))
            val artifacts = putArray("referenceArtifactDigests")
            HASHES.forEach(artifacts::add)
            put("standingEntityYawOffsetDegrees", 180)
            put("description", "GeckoLib 4.4.4 recursive renderer vertices; isolated diagnostic capture, not a Minecraft framebuffer")
            val views = putObject("views")
            for (degrees in listOf(0, 90, 180, 270)) {
                val vertices = upstreamRender(loader, root, hierarchy = true, yaw = (degrees * Math.PI / 180.0).toFloat())
                assertEquals(48, vertices.size, "Unexpected reference vertex count")
                val array = views.putArray(degrees.toString())
                for (vertex in vertices) {
                    val row = array.addArray()
                    listOf(vertex.x, vertex.y, vertex.z, vertex.u, vertex.v).forEach { value ->
                        require(value.isFinite())
                        row.add(value)
                    }
                }
            }
            val features = putObject("cubeFeatures")
            val originalGeometry = Files.readString(geometry)
            val gson = loader.loadClass("software.bernie.geckolib.util.JsonUtil").getField("GEO_GSON").get(null)
            val rawType = loader.loadClass("software.bernie.geckolib.loading.json.raw.Model")
            val treeType = loader.loadClass("software.bernie.geckolib.loading.object.GeometryTree")
            val factoryType = loader.loadClass("software.bernie.geckolib.loading.object.BakedModelFactory")
            for ((slug, feature) in CUBE_FEATURES) {
                val text = featureFixture(originalGeometry, feature)
                val raw = gson.javaClass.getMethod("fromJson", String::class.java, Class::class.java).invoke(gson, text, rawType)
                val tree = treeType.getMethod("fromModel", rawType).invoke(null, raw)
                val baked = factoryType.getMethod("constructGeoModel", treeType).invoke(factoryType.getField("DEFAULT_FACTORY").get(null), tree)
                val featureRoot = (baked.javaClass.getMethod("getBone", String::class.java).invoke(baked, "root") as java.util.Optional<*>).orElseThrow()
                val vertices = upstreamRender(loader, featureRoot, hierarchy = true)
                assertTrue(vertices.size in 4..48 && vertices.size % 4 == 0, "Unexpected cube feature vertex count: $feature: ${vertices.size}")
                val entry = features.putObject(slug)
                entry.put("label", feature); entry.put("geometry", text)
                entry.put("geometrySha256", MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) })
                val rows = entry.putArray("vertices")
                for (vertex in vertices) {
                    val row = rows.addArray()
                    listOf(vertex.x, vertex.y, vertex.z, vertex.u, vertex.v).forEach { value -> require(value.isFinite()); row.add(value) }
                }
            }
            val upstreamBones = listOf("root", "arm").associateWith { name ->
                (model.javaClass.getMethod("getBone", String::class.java).invoke(model, name) as java.util.Optional<*>).orElseThrow()
            }
            val poses = putObject("poses")
            val cases = linkedMapOf(
                "root-x-rotation" to Pose(root = SkeletalBonePose(rotation = Vec3f(30, 0, 0))),
                "root-z-translation" to Pose(root = SkeletalBonePose(translation = Vec3f(0, 0, 2))),
                "root-y-translation" to Pose(root = SkeletalBonePose(translation = Vec3f(0, 2, 0))),
                "child-scale" to Pose(arm = SkeletalBonePose(scale = Vec3f(2f, 0.5f, 1.5f))),
                "child-combined-rotation" to Pose(arm = SkeletalBonePose(rotation = Vec3f(20, 30, 40))),
            )
            for ((name, pose) in cases) {
                setUpstreamPose(upstreamBones, pose)
                val entry = poses.putObject(name)
                val yawDegrees = if (name == "root-z-translation") 90 else 0
                entry.put("yawDegrees", yawDegrees)
                val bones = entry.putObject("bones")
                for ((boneName, state) in mapOf("root" to pose.root, "arm" to pose.arm)) {
                    val bone = bones.putObject(boneName)
                    for ((key, vector) in mapOf("translation" to state.translation, "rotation" to state.rotation, "scale" to state.scale)) {
                        val array = bone.putArray(key)
                        listOf(vector.x, vector.y, vector.z).forEach(array::add)
                    }
                }
                val vertices = upstreamRender(loader, root, hierarchy = true, yaw = (yawDegrees * Math.PI / 180.0).toFloat())
                assertEquals(48, vertices.size, "Unexpected reference pose vertex count")
                val rows = entry.putArray("vertices")
                for (vertex in vertices) {
                    val row = rows.addArray()
                    listOf(vertex.x, vertex.y, vertex.z, vertex.u, vertex.v).forEach { value ->
                        require(value.isFinite())
                        row.add(value)
                    }
                }
            }
        }
        val output = Path.of(requireNotNull(System.getProperty("gecko.captureOutput")))
        Files.writeString(output, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n", StandardOpenOption.CREATE_NEW)
    }

    private fun findElement(elements: Collection<de.bixilon.minosoft.gui.rendering.skeletal.model.elements.SkeletalElement>, name: String): de.bixilon.minosoft.gui.rendering.skeletal.model.elements.SkeletalElement {
        for (element in elements) {
            if (element.transform == name) return element
            val nested = findElementOrNull(element.children.values, name)
            if (nested != null) return nested
        }
        error("Missing bound bone $name")
    }

    private fun findElementOrNull(elements: Collection<de.bixilon.minosoft.gui.rendering.skeletal.model.elements.SkeletalElement>, name: String): de.bixilon.minosoft.gui.rendering.skeletal.model.elements.SkeletalElement? {
        for (element in elements) {
            if (element.transform == name) return element
            findElementOrNull(element.children.values, name)?.let { return it }
        }
        return null
    }

    private fun assertVertices(expected: List<Vertex>, actual: List<Vertex>, withUv: Boolean, label: String) {
        assertEquals(expected.size, actual.size, "$label vertex count")
        val remaining = expected.toMutableList()
        for (vertex in actual) {
            val match = remaining.indexOfFirst { if (withUv) it.closeTo(vertex) else it.samePosition(vertex) }
            if (match < 0) {
                val closest = remaining.minByOrNull { it.distanceSquared(vertex) }
                val delta = closest?.let { kotlin.math.sqrt(it.distanceSquared(vertex)) }
                assertTrue(false, "$label differs from upstream at $vertex; nearest reference: $closest; position distance: $delta; reference vertices at this position: ${remaining.filter { it.samePosition(vertex) }}")
            }
            remaining.removeAt(match)
        }
    }

    private fun assertOrderedQuads(expected: List<Vertex>, actual: List<Vertex>, label: String) {
        assertEquals(expected.size, actual.size, "$label vertex count")
        require(expected.size % 4 == 0)
        expected.chunked(4).zip(actual.chunked(4)).forEachIndexed { index, (reference, native) ->
            assertVertices(reference, native, true, "$label face $index")
        }
    }

    @Test
    fun `ordered face check rejects reversed submission order`() {
        val first = listOf(Vertex(0f, 0f, 0f, 0f, 0f), Vertex(1f, 0f, 0f, 1f, 0f), Vertex(1f, 1f, 0f, 1f, 1f), Vertex(0f, 1f, 0f, 0f, 1f))
        val second = first.map { it.copy(z = 1f) }
        assertOrderedQuads(first + second, first.reversed() + second.reversed(), "ordered control")
        assertFailsWith<AssertionError> { assertOrderedQuads(first + second, second + first, "reordered control") }
    }

    private fun assertVertexNormals(expected: List<Vertex>, actual: List<Vertex>, label: String) {
        assertEquals(expected.size, actual.size, "$label vertex count")
        val remaining = expected.toMutableList()
        for (vertex in actual) {
            val match = remaining.indexOfFirst { it.closeTo(vertex) && it.sameNormal(vertex) }
            assertTrue(match >= 0, "$label normal differs from upstream at $vertex; matching positions and UVs: ${remaining.filter { it.closeTo(vertex) }}")
            remaining.removeAt(match)
        }
    }

    @Test
    fun `quad winding check applies mesh indices and rejects reversed faces`() {
        val reference = listOf(
            Vertex(0f, 0f, 0f, 0f, 0f), Vertex(1f, 0f, 0f, 1f, 0f),
            Vertex(1f, 1f, 0f, 1f, 1f), Vertex(0f, 1f, 0f, 0f, 1f),
        )
        val consumerOrder = listOf(reference[0], reference[3], reference[2], reference[1])
        assertQuadWinding(reference, consumerOrder, "control")
        assertQuadWinding(reference, consumerOrder.drop(1) + consumerOrder.first(), "cyclic control")
        assertQuadWinding(reference, consumerOrder, "matching diagonal", listOf(false))
        assertQuadWinding(reference, consumerOrder.drop(1) + consumerOrder.first(), "rotated matching diagonal", listOf(true))
        assertFailsWith<AssertionError> { assertQuadWinding(reference, consumerOrder, "opposite diagonal", listOf(true)) }
        assertFailsWith<AssertionError> { assertQuadWinding(reference, consumerOrder.drop(1) + consumerOrder.first(), "rotated opposite diagonal", listOf(false)) }
        assertFailsWith<AssertionError> { assertQuadWinding(reference, reference, "reversed control") }
        assertFailsWith<AssertionError> { assertQuadWinding(reference, consumerOrder.map { it.copy(u = 0f) }, "UV control") }
    }

    private fun assertQuadWinding(expected: List<Vertex>, actual: List<Vertex>, label: String, diagonals: List<Boolean>? = null) {
        assertEquals(expected.size, actual.size, "$label vertex count")
        require(expected.size % 4 == 0)
        val remaining = expected.chunked(4).toMutableList()
        // SkeletalMesh writes vertices in consumer order, then uses this index
        // order for both native quads and the equivalent triangle winding.
        val indices = HeapIntList(4)
        IndexUtil.addNativeQuad(indices, 0, true, false)
        if (diagonals != null) assertEquals(actual.size / 4, diagonals.size, "$label diagonal count")
        for ((quadIndex, sourceQuad) in actual.chunked(4).withIndex()) {
            val quad = (0..3).map { sourceQuad[indices[it]] }
            val index = remaining.indexOfFirst { reference ->
                (0..3).any { offset -> (diagonals == null || diagonals[quadIndex] == (offset % 2 == 1)) && (0..3).all { index -> reference[(index + offset) % 4].closeTo(quad[index]) } }
            }
            assertTrue(index >= 0, "$label winding or quad grouping differs from upstream: $quad")
            remaining.removeAt(index)
        }
    }

    internal data class Vertex(val x: Float, val y: Float, val z: Float, val u: Float, val v: Float, val nx: Float = 0f, val ny: Float = 0f, val nz: Float = 0f) {
        fun closeTo(other: Vertex) = listOf(x - other.x, y - other.y, z - other.z, u - other.u, v - other.v).all { kotlin.math.abs(it) < 0.00001f }
        fun distanceSquared(other: Vertex): Float = (x - other.x) * (x - other.x) + (y - other.y) * (y - other.y) + (z - other.z) * (z - other.z)
        fun sameNormal(other: Vertex) = listOf(nx - other.nx, ny - other.ny, nz - other.nz).all { kotlin.math.abs(it) < 0.00001f }
        fun samePosition(other: Vertex) = listOf(x - other.x, y - other.y, z - other.z).all { kotlin.math.abs(it) < 0.00001f }
    }
    private fun Any.call(name: String): Any? = javaClass.getMethod(name).invoke(this)
    private fun digest(path: Path, algorithm: String): String {
        require(Files.isRegularFile(path) && Files.size(path) in 1..256L * 1024 * 1024)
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
    private object IdentityTexture : ShaderTexture {
        override val shaderId = 0
        override val transparency = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }
    private companion object {
        val CUBE_FEATURES = linkedMapOf(
            "positive-inflate" to "positive inflate", "negative-inflate" to "negative inflate",
            "bone-positive-inflate" to "bone positive inflate", "bone-negative-inflate" to "bone negative inflate",
            "bone-inflate-cube-zero" to "bone inflate cube zero", "bone-inflate-cube-override" to "bone inflate cube override",
            "child-bone-inflate" to "child bone inflate",
            "hidden-root" to "hidden root", "hidden-child" to "hidden child",
            "cube-mirror" to "cube mirror", "bone-mirror" to "bone mirror",
            "box-uv-fractional" to "box UV fractional offset", "box-uv-fractional-mirrored" to "box UV mirrored fractional offset",
            "fractional-dimensions" to "fractional dimensions", "fractional-centered" to "fractional dimensions centered", "zero-thickness" to "zero thickness",
            "cube-rotation-x" to "cube rotation X", "cube-rotation-y" to "cube rotation Y",
            "cube-rotation-z" to "cube rotation Z", "cube-rotation-z-pivot" to "cube rotation Z explicit pivot", "per-face-uv" to "per-face UV",
            "per-face-uv-mirrored" to "per-face UV mirrored", "per-face-uv-negative" to "per-face UV negative size",
            "per-face-uv-sparse" to "per-face UV sparse", "per-face-uv-missing-size" to "per-face UV missing size",
            "per-face-uv-missing-origin" to "per-face UV missing origin",
        )
        val HASHES = listOf(
            "6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568",
            "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21",
            "6e38e9fc5404be7e45189aa14ca6058bc85df20d6760a212b6d48e666abf0fef",
            "82f528cf718c7a3c2f30fc5bc784e3c6a0a10b17605dadb9e16c82ede11e6064",
            "6e64f328765bd7dc70eb66341e02f5d84cff978c19bebff38c774b8a22e77538",
            "cac9f22f83a7aa33eebda73c16ff5261e3cb4911b6bafcf4c79ea486099d0c9a",
            "bc65dea7cfd9e4dacf8419d8af0e741655857d27885bb35d943d7187fc3a8fce",
            "b5543ee08d062d551cf0a5c9bc0fb70588b0382079029ba48941fa9c9be8a5d4",
            "c1756eaf0685da94142bacc84309bb7ccddf65e004638c3299ab645710b5938c",
        )
    }
}
