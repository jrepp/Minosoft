/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.instance

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoFaceNormalSource
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class TransformInstancePivotTest {
    @Test
    fun `Gecko normal stream packs signed values and nonfinite components like Minecraft`() {
        val cases = listOf(Float.NaN to 0f, Float.POSITIVE_INFINITY to 1f, Float.NEGATIVE_INFINITY to -1f,
            1.2f to 1f, -1.2f to -1f, .5f to 63f / 127f, -.5f to -63f / 127f,
            .001f to 0f, -.001f to 0f)
        for ((input, expected) in cases) assertEquals(expected, packGeckoFaceNormal(input), "input $input")
    }

    @Test
    fun `Gecko face visibility preserves children of hidden bones but prunes invisible subtrees`() {
        fun tree(): TransformInstance {
            val leaf = TransformInstance(2, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
            val parent = TransformInstance(1, Vec3f.EMPTY, mapOf("leaf" to leaf), geckoRotationOrder = true)
            val sibling = TransformInstance(3, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
            return TransformInstance(0, Vec3f.EMPTY, mapOf("parent" to parent, "sibling" to sibling)).apply { reset() }
        }
        val source = GeckoFaceNormalSource(Vec3f.EMPTY, Vec3f(1f, 0f, 0f))
        val faces = listOf(1, 2, 3, 1).mapIndexed { index, id -> GeckoMeshFaceNormalSource(index * 4, id, "face", 0, source) }
        val root = tree(); val parent = root.children.getValue("parent")
        assertContentEquals(booleanArrayOf(true, true, true, true), root.geckoMeshFaceVisibility(faces))
        parent.hidden = true
        assertContentEquals(booleanArrayOf(false, true, true, false), root.geckoMeshFaceVisibility(faces))
        val copy = tree(); copy.copyRenderedPoseFrom(root)
        assertContentEquals(root.geckoMeshFaceVisibility(faces), copy.geckoMeshFaceVisibility(faces))
        parent.visible = false
        assertContentEquals(booleanArrayOf(false, false, true, false), root.geckoMeshFaceVisibility(faces))
        root.visible = false
        assertContentEquals(booleanArrayOf(false, false, false, false), root.geckoMeshFaceVisibility(faces))
        assertFailsWith<IllegalArgumentException> { root.geckoMeshFaceVisibility(listOf(faces[0].copy(transform = 99))) }
    }

    @Test
    fun `face matrices follow their own cube pivots and reject incomplete sources`() {
        val child = TransformInstance(1, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
        val tree = TransformInstance(0, Vec3f.EMPTY, mapOf("child" to child))
        tree.reset(); child.recordTranslationPixels(Vec3f(4f, 0f, 0f))
        val initial = MMat4f().apply { clearAssign() }.unsafe
        val rotation = Vec3f(0f, 0f, (PI / 2).toFloat())
        val pivot = Vec3f(1f, 0f, 0f)
        val source = GeckoFaceNormalSource(rotation, Vec3f(1f, 0f, 0f), cubePivot = pivot)
        val faces = listOf(GeckoMeshFaceNormalSource(0, 1, "a", 0, source),
            GeckoMeshFaceNormalSource(4, 1, "b", 0, source),
            GeckoMeshFaceNormalSource(8, 1, "c", 0, GeckoFaceNormalSource(Vec3f.EMPTY, Vec3f(1f, 0f, 0f))))
        val matrices = tree.geckoSequentialMeshPositionMatrices(initial, faces)
        assertContentEquals(matrices[0]._0.array, matrices[1]._0.array)
        assertContentEquals(geckoSequentialCubePositionMatrix(tree.geckoSequentialPositionMatrices(initial).getValue(1), pivot, rotation)._0.array, matrices[0]._0.array)
        assertContentEquals(tree.geckoSequentialPositionMatrices(initial).getValue(1)._0.array, matrices[2]._0.array)
        assertFailsWith<IllegalArgumentException> { tree.geckoSequentialMeshPositionMatrices(initial, listOf(faces[0].copy(source = source.copy(cubePivot = null)))) }
        assertFailsWith<IllegalArgumentException> { tree.geckoSequentialMeshPositionMatrices(initial, listOf(faces[0].copy(transform = 99))) }
    }
    @Test
    fun `positive scale history rejects zero and separate reflections even if product is positive`() {
        val child = TransformInstance(1, Vec3f.EMPTY, emptyMap())
        val root = TransformInstance(0, Vec3f.EMPTY, mapOf("child" to child))
        root.reset(); assertTrue(root.hasReconstructableScaleHistory())
        child.recordScale(Vec3f(-1f, 1f, 1f)); child.recordScale(Vec3f(-1f, 1f, 1f))
        assertFalse(root.hasReconstructableScaleHistory())
        root.reset(); child.recordScale(Vec3f(0f, 1f, 1f)); assertFalse(root.hasReconstructableScaleHistory())
        root.reset(); child.recordScale(Vec3f(2f, .5f, 1f)); assertTrue(root.hasReconstructableScaleHistory())
        root.reset(); child.recordScale(Vec3f(Float.POSITIVE_INFINITY, 1f, 1f)); assertFalse(root.hasReconstructableScaleHistory())
        root.reset(); child.recordScale(Vec3f(-2f, -.5f, 1f)); assertTrue(root.hasReconstructableScaleHistory())
        root.reset(); child.recordScale(Vec3f(-2f, -.5f, -1f)); assertFalse(root.hasReconstructableScaleHistory())
    }


    @Test
    fun `scale mask follows each branch and supports both mask words`() {
        val grandchild = TransformInstance(63, Vec3f.EMPTY, emptyMap())
        val reflected = TransformInstance(32, Vec3f.EMPTY, mapOf("grandchild" to grandchild))
        val sibling = TransformInstance(31, Vec3f.EMPTY, emptyMap())
        val root = TransformInstance(0, Vec3f.EMPTY, mapOf("reflected" to reflected, "sibling" to sibling))
        root.reset()
        assertEquals((1L shl 63) or (1L shl 32) or (1L shl 31) or 1L, root.reconstructableScaleMask())
        reflected.recordScale(Vec3f(-1f, 1f, 1f))
        assertEquals((1L shl 31) or 1L, root.reconstructableScaleMask())
        root.recordScale(Vec3f(0f, 1f, 1f))
        assertEquals(0L, root.reconstructableScaleMask())
        root.reset()
        val copied = TransformInstance(0, Vec3f.EMPTY, mapOf(
            "reflected" to TransformInstance(32, Vec3f.EMPTY, mapOf("grandchild" to TransformInstance(63, Vec3f.EMPTY, emptyMap()))),
            "sibling" to TransformInstance(31, Vec3f.EMPTY, emptyMap())))
        reflected.recordScale(Vec3f(-1f, 1f, 1f)); copied.copyRenderedPoseFrom(root)
        assertEquals(root.reconstructableScaleMask(), copied.reconstructableScaleMask())
    }

    @Test
    fun `sequential Gecko positions retain translation across branches and copies`() {
        val child = TransformInstance(2, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
        val parent = TransformInstance(1, Vec3f(1f, 0f, 0f), mapOf("child" to child), baseScale = Vec3f(2f, 1f, 1f), geckoRotationOrder = true)
        val sibling = TransformInstance(3, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
        val tree = TransformInstance(0, Vec3f.EMPTY, mapOf("parent" to parent, "sibling" to sibling))
        tree.reset(); parent.recordTranslationPixels(Vec3f(4f, 0f, 0f)); child.recordTranslationPixels(Vec3f(8f, 0f, 0f))
        val initial = MMat4f().apply { clearAssign(); translateAssign(Vec3f(3f, 0f, 0f)) }
        val matrices = tree.geckoSequentialPositionMatrices(initial.unsafe)
        assertEquals(2f, matrices.getValue(1)[0, 0]); assertEquals(2.25f, matrices.getValue(1)[0, 3])
        assertEquals(3.25f, matrices.getValue(2)[0, 3]); assertEquals(3f, matrices.getValue(3)[0, 3])
        val copiedChild = TransformInstance(2, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
        val copiedParent = TransformInstance(1, Vec3f(1f, 0f, 0f), mapOf("child" to copiedChild), baseScale = Vec3f(2f, 1f, 1f), geckoRotationOrder = true)
        val copy = TransformInstance(0, Vec3f.EMPTY, mapOf("parent" to copiedParent, "sibling" to TransformInstance(3, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)))
        copy.reset(); copy.copyRenderedPoseFrom(tree)
        val copiedMatrices = copy.geckoSequentialPositionMatrices(initial.unsafe)
        for (id in matrices.keys) assertContentEquals(matrices.getValue(id)._0.array, copiedMatrices.getValue(id)._0.array)
        tree.reset(); assertEquals(2f, tree.geckoSequentialPositionMatrices(initial.unsafe).getValue(1)[0, 3])
        parent.setPartState(Vec3f(20f, 0f, 0f), Vec3f.EMPTY, Vec3f(2f, 1f, 1f), visible = true, hidden = false)
        assertEquals(2.25f, tree.geckoSequentialPositionMatrices(initial.unsafe).getValue(1)[0, 3])
        val pivot = Vec3f(1f, 2f, 3f)
        val cube = geckoSequentialCubePositionMatrix(MMat4f().apply { clearAssign() }.unsafe, pivot, Vec3f(0f, 0f, (PI / 2).toFloat()))
        val transformedPivot = cube * pivot
        assertEquals(pivot.x, transformedPivot.x, .000001f); assertEquals(pivot.y, transformedPivot.y, .000001f); assertEquals(pivot.z, transformedPivot.z, .000001f)
        assertFailsWith<IllegalArgumentException> { TransformInstance(1, Vec3f.EMPTY, emptyMap()).geckoSequentialPositionMatrices(initial.unsafe) }
    }

    @Test
    fun `normal scale factors cover positive determinants and reject unsupported scales`() {
        val positive = requireNotNull(geckoNormalScaleFactors(Vec3f(2f, 1f, .5f)))
        assertEquals(.5f, positive[0], .000003f); assertEquals(1f, positive[1], .000003f); assertEquals(2f, positive[2], .000003f)
        val reflected = requireNotNull(geckoNormalScaleFactors(Vec3f(-2f, -1f, .5f)))
        assertEquals(-.5f, reflected[0], .000003f); assertEquals(-1f, reflected[1], .000003f); assertEquals(2f, reflected[2], .000003f)
        assertTrue(requireNotNull(geckoNormalScaleFactors(Vec3f(-1f, 1f, 1f)))[0] < -1e20f)
        assertEquals(Float.POSITIVE_INFINITY, requireNotNull(geckoNormalScaleFactors(Vec3f(0f, 1f, 1f)))[0])
        assertEquals(null, geckoNormalScaleFactors(Vec3f(Float.POSITIVE_INFINITY, 1f, 1f)))
    }

    @Test
    fun `evaluated Gecko normal tree preserves branches and copied poses`() {
        val grandchild = TransformInstance(3, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
        val reflected = TransformInstance(1, Vec3f.EMPTY, mapOf("grandchild" to grandchild), geckoRotationOrder = true)
        val sibling = TransformInstance(2, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)
        val root = TransformInstance(0, Vec3f.EMPTY, mapOf("reflected" to reflected, "sibling" to sibling))
        val identity = floatArrayOf(1f,0f,0f, 0f,1f,0f, 0f,0f,1f)
        root.reset(); reflected.recordScale(Vec3f(-1f,1f,1f)); grandchild.recordScale(Vec3f(-1f,1f,1f))
        val matrices = root.geckoReferenceNormalMatrices(identity)
        assertContentEquals(identity, matrices.getValue(2))
        assertTrue(matrices.getValue(1).any { kotlin.math.abs(it) > 1e20f })
        assertTrue(matrices.getValue(3).any { !it.isFinite() })
        val copy = TransformInstance(0, Vec3f.EMPTY, mapOf(
            "reflected" to TransformInstance(1, Vec3f.EMPTY, mapOf("grandchild" to TransformInstance(3, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)), geckoRotationOrder = true),
            "sibling" to TransformInstance(2, Vec3f.EMPTY, emptyMap(), geckoRotationOrder = true)))
        copy.reset(); copy.copyRenderedPoseFrom(root)
        val copied = copy.geckoReferenceNormalMatrices(identity)
        for (id in matrices.keys) assertContentEquals(matrices.getValue(id), copied.getValue(id))
        assertFailsWith<IllegalArgumentException> { root.geckoReferenceNormalMatrices(floatArrayOf(1f)) }
    }

    @Test
    fun `base rotation leaves its joint pivot invariant`() {
        val pivot = Vec3f(1.0f, 2.0f, 3.0f)
        val transform = TransformInstance(
            id = 1,
            pivot = pivot,
            children = emptyMap(),
            baseRotation = Vec3f((PI / 2.0).toFloat(), 0.0f, 0.0f),
        )
        val identity = MMat4f().apply { clearAssign() }

        transform.reset()
        transform.transform(identity.unsafe)
        val result = transform.renderMatrix.unsafe * pivot

        assertEquals(pivot.x, result.x, 0.0001f)
        assertEquals(pivot.y, result.y, 0.0001f)
        assertEquals(pivot.z, result.z, 0.0001f)
    }

    @Test
    fun `skeletal rotations preserve sub-degree and 30 degree precision`() {
        for (angle in listOf((PI / 6).toFloat(), 0.0001f)) {
            val transform = TransformInstance(1, Vec3f.EMPTY, emptyMap(), baseRotation = Vec3f(0f, 0f, angle))
            transform.reset()
            transform.transform(MMat4f().apply { clearAssign() }.unsafe)
            val point = transform.renderMatrix.unsafe * Vec3f(1f, 0f, 0f)
            assertEquals(kotlin.math.cos(angle), point.x, 0.0000001f)
            assertEquals(kotlin.math.sin(angle), point.y, 0.0000001f)
        }
    }

    @Test
    fun `cube face rotation retains small angles`() {
        val point = MVec3f(1f, 0f, 0f)
        point.rotateSkeletalExact(Vec3f(0f, 0f, 0.0001f))
        assertEquals(kotlin.math.cos(0.0001f), point.x, 0.0000001f)
        assertEquals(kotlin.math.sin(0.0001f), point.y, 0.0000001f)
    }

    @Test
    fun `default hidden collapses only its own render matrix and resets`() {
        val child = TransformInstance(2, Vec3f.EMPTY, emptyMap())
        val parent = TransformInstance(1, Vec3f.EMPTY, mapOf("child" to child), baseHidden = true)
        parent.reset()
        parent.transform(MMat4f().apply { clearAssign() }.unsafe)
        assertTrue(parent.hidden)
        assertFalse(child.hidden)
        assertEquals(Vec3f.EMPTY, parent.renderMatrix.unsafe * Vec3f(1f, 2f, 3f))
        assertEquals(Vec3f(1f, 2f, 3f), child.renderMatrix.unsafe * Vec3f(1f, 2f, 3f))
        parent.hidden = false
        parent.reset()
        assertTrue(parent.hidden)
    }

    @Test
    fun `rendered pose copies by transform name rather than buffer id`() {
        val sourceArm = TransformInstance(1, Vec3f.EMPTY, emptyMap())
        val sourceLeg = TransformInstance(2, Vec3f.EMPTY, emptyMap())
        val source = TransformInstance(
            0,
            Vec3f.EMPTY,
            mapOf("arm" to sourceArm, "leg" to sourceLeg),
        )
        sourceArm.matrix.translateAssign(Vec3f(1.0f, 2.0f, 3.0f))
        sourceLeg.matrix.translateAssign(Vec3f(4.0f, 5.0f, 6.0f))
        source.transform(MMat4f().apply { clearAssign() }.unsafe)

        val destinationArm = TransformInstance(8, Vec3f.EMPTY, emptyMap())
        val destinationLeg = TransformInstance(7, Vec3f.EMPTY, emptyMap())
        val destination = TransformInstance(
            6,
            Vec3f.EMPTY,
            mapOf("leg" to destinationLeg, "arm" to destinationArm),
        )

        destination.copyRenderedPoseFrom(source)

        assertContentEquals(sourceArm.renderMatrix._0.array, destinationArm.renderMatrix._0.array)
        assertContentEquals(sourceLeg.renderMatrix._0.array, destinationLeg.renderMatrix._0.array)
    }

    @Test
    fun `pose copy rejects a structurally incompatible mesh`() {
        val source = TransformInstance(0, Vec3f.EMPTY, emptyMap())
        val destination = TransformInstance(
            0,
            Vec3f.EMPTY,
            mapOf("head" to TransformInstance(1, Vec3f.EMPTY, emptyMap())),
        )

        assertFailsWith<IllegalArgumentException> {
            destination.copyRenderedPoseFrom(source)
        }
    }
}
