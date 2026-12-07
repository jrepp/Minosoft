/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.instance

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4Operations
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.runtime.CemTransformProperty
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoNormalMatrix
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource
import java.nio.FloatBuffer

class TransformInstance(
    val id: Int,
    val pivot: Vec3f,
    val children: Map<String, TransformInstance>,
    val baseRotation: Vec3f = Vec3f.EMPTY,
    val baseScale: Vec3f = Vec3f(1.0f),
    val baseHidden: Boolean = false,
    val geckoRotationOrder: Boolean = false,
) {
    private fun positiveDeterminantScale(value: Vec3f): Boolean {
        if (!value.x.isFinite() || !value.y.isFinite() || !value.z.isFinite() || value.x == 0f || value.y == 0f || value.z == 0f) return false
        return ((if (value.x < 0f) 1 else 0) + (if (value.y < 0f) 1 else 0) + (if (value.z < 0f) 1 else 0)) % 2 == 0
    }

    private val array = children.values.toTypedArray()
    val nPivot = -pivot
    val matrix = MMat4f()
    internal val renderMatrix = MMat4f()
    private val partPivot = MVec3f(pivot * BLOCK_SIZE)
    private val partTranslation = MVec3f()
    private val partRotation = MVec3f(baseRotation)
    private val partScale = MVec3f(baseScale)
    private var reconstructableScaleHistoryLocal = positiveDeterminantScale(baseScale)
    var visible = true
        internal set
    /** Mirrors Mojang ModelPart.hidden, exposed by EMF as visible_boxes. */
    var hidden = baseHidden
        internal set


    fun reset() {
        partPivot.x = pivot.x * BLOCK_SIZE
        partPivot.y = pivot.y * BLOCK_SIZE
        partPivot.z = pivot.z * BLOCK_SIZE
        partTranslation.x = 0f; partTranslation.y = 0f; partTranslation.z = 0f
        partRotation.x = baseRotation.x
        partRotation.y = baseRotation.y
        partRotation.z = baseRotation.z
        partScale.x = baseScale.x
        partScale.y = baseScale.y
        partScale.z = baseScale.z
        reconstructableScaleHistoryLocal = positiveDeterminantScale(baseScale)
        visible = true
        hidden = baseHidden
        this.matrix.apply {
            clearAssign()
            // Mat4 uses column vectors and post-multiplies transforms. A
            // rotation about a model-space joint is T(pivot) R T(-pivot).
            translateAssign(pivot)
            if (geckoRotationOrder) rotateGeckoExact(baseRotation) else rotateSkeletalExact(baseRotation)
            scaleAssign(baseScale)
            translateAssign(nPivot)
        }

        for (child in array) {
            child.reset()
        }
    }

    fun transform(parent: Mat4f, parentVisible: Boolean = true) {
        Mat4Operations.times(parent, matrix.unsafe, matrix)
        val subtreeVisible = parentVisible && visible
        renderMatrix.set(matrix.unsafe)
        if (!subtreeVisible || hidden) renderMatrix.scaleAssign(0.0f)

        for (child in array) {
            child.transform(this.matrix.unsafe, subtreeVisible)
        }
    }

    /** The final-matrix normal formula is valid only when every sampled scale operation has a positive determinant. */
    fun hasReconstructableScaleHistory(): Boolean = reconstructableScaleHistoryLocal && array.all { it.hasReconstructableScaleHistory() }

    /** Bits identify transforms whose own and all ancestor scale operations had finite positive determinants. */
    fun reconstructableScaleMask(): Long {
        fun collect(node: TransformInstance, parentPositive: Boolean): Long {
            require(node.id in 0 until 64) { "Skeletal transform id exceeds the lighting mask" }
            val positive = parentPositive && node.reconstructableScaleHistoryLocal
            var bits = if (positive) 1L shl node.id else 0L
            for (child in node.array) bits = bits or collect(child, positive)
            return bits
        }
        return collect(this, true)
    }

    /**
     * Replays evaluated Gecko bone normal operations in a supplied reference
     * basis. The synthetic root carries the caller's initial matrix unchanged.
     * This is not yet the production normal buffer or a visibility transform.
     */
    fun geckoReferenceNormalMatrices(initial: FloatArray): Map<Int, FloatArray> {
        require(initial.size == 9 && id == 0 && !geckoRotationOrder)
        val result = linkedMapOf<Int, FloatArray>()
        fun collect(node: TransformInstance, parent: FloatArray) {
            require(node.id == 0 || node.geckoRotationOrder) { "Non-Gecko transform in normal replay" }
            val current = GeckoNormalMatrix(parent)
            if (node.geckoRotationOrder) {
                for (axis in geckoReferenceNormalAxes(node.partRotation.unsafe)) current.rotate(axis)
                current.scale(requireNotNull(geckoNormalScaleFactors(node.partScale.unsafe)) { "Non-finite Gecko scale input" })
            }
            val value = current.snapshot()
            require(result.put(node.id, value) == null) { "Duplicate skeletal transform id" }
            for (child in node.array) collect(child, value)
        }
        collect(this, initial)
        return result
    }

    /** Composes evaluated Gecko bone operations directly onto each parent. */
    fun geckoSequentialPositionMatrices(initial: Mat4f): Map<Int, Mat4f> {
        require(id == 0 && !geckoRotationOrder)
        val result = linkedMapOf<Int, Mat4f>()
        fun collect(node: TransformInstance, parent: Mat4f) {
            require(node.id == 0 || node.geckoRotationOrder) { "Non-Gecko transform in position replay" }
            val current = MMat4f().apply {
                set(parent)
                if (node.geckoRotationOrder) {
                    translateAssign(node.partTranslation.unsafe / BLOCK_SIZE)
                    translateAssign(node.pivot)
                    rotateGeckoExact(node.partRotation.unsafe)
                    scaleAssign(node.partScale.unsafe)
                    translateAssign(node.nPivot)
                }
            }
            val matrix = current.unsafe
            require(result.put(node.id, matrix) == null) { "Duplicate skeletal transform id" }
            for (child in node.array) collect(child, matrix)
        }
        collect(this, initial)
        return result
    }

    /** Faces on hidden bones are skipped; invisible parents suppress their entire subtree. */
    fun geckoMeshFaceVisibility(sources: List<GeckoMeshFaceNormalSource>): BooleanArray {
        require(id == 0 && !geckoRotationOrder)
        val visibleBones = mutableMapOf<Int, Boolean>()
        fun collect(node: TransformInstance, parentVisible: Boolean) {
            require(node.id == 0 || node.geckoRotationOrder) { "Non-Gecko transform in visibility tree" }
            val subtreeVisible = parentVisible && node.visible
            require(visibleBones.put(node.id, subtreeVisible && !node.hidden) == null) { "Duplicate skeletal transform id" }
            node.array.forEach { collect(it, subtreeVisible) }
        }
        collect(this, true)
        return BooleanArray(sources.size) { index ->
            requireNotNull(visibleBones[sources[index].transform]) { "Unknown Gecko face transform" }
        }
    }

    fun pack(buffer: FloatBuffer) {
        buffer.position(this.id * Mat4f.LENGTH)
        buffer.put(renderMatrix._0.array, 0, Mat4f.LENGTH)

        for (child in this.array) {
            child.pack(buffer)
        }
    }

    /**
     * Copies an already-evaluated pose by transform name into a compatible
     * retained mesh. Destination IDs remain authoritative, allowing armor and
     * other layer meshes to share a host pose without relying on transform
     * declaration order.
     */
    fun copyRenderedPoseFrom(source: TransformInstance) {
        matrix.set(source.matrix.unsafe)
        renderMatrix.set(source.renderMatrix.unsafe)
        visible = source.visible
        hidden = source.hidden
        reconstructableScaleHistoryLocal = source.reconstructableScaleHistoryLocal
        partPivot.x = source.partPivot.x; partPivot.y = source.partPivot.y; partPivot.z = source.partPivot.z
        partTranslation.x = source.partTranslation.x; partTranslation.y = source.partTranslation.y; partTranslation.z = source.partTranslation.z
        partRotation.x = source.partRotation.x; partRotation.y = source.partRotation.y; partRotation.z = source.partRotation.z
        partScale.x = source.partScale.x; partScale.y = source.partScale.y; partScale.z = source.partScale.z
        for ((name, child) in children) {
            val sourceChild = source.children[name]
                ?: throw IllegalArgumentException("Pose source is missing transform $name.")
            child.copyRenderedPoseFrom(sourceChild)
        }
    }

    operator fun get(name: String): TransformInstance? {
        return this.children[name]
    }

    internal fun recordTranslationPixels(value: Vec3f) {
        partTranslation.x += value.x; partTranslation.y += value.y; partTranslation.z += value.z
        partPivot.x += value.x
        partPivot.y += value.y
        partPivot.z += value.z
    }

    internal fun recordTranslationBlocks(value: Vec3f) = recordTranslationPixels(value * BLOCK_SIZE)

    internal fun recordRotation(value: Vec3f) {
        partRotation.x += value.x
        partRotation.y += value.y
        partRotation.z += value.z
    }

    internal fun recordScale(value: Vec3f) {
        reconstructableScaleHistoryLocal = reconstructableScaleHistoryLocal && positiveDeterminantScale(value)
        partScale.x *= value.x
        partScale.y *= value.y
        partScale.z *= value.z
        reconstructableScaleHistoryLocal = reconstructableScaleHistoryLocal && positiveDeterminantScale(partScale.unsafe)
    }

    internal fun setPartState(
        pivot: Vec3f,
        rotation: Vec3f,
        scale: Vec3f,
        visible: Boolean,
        hidden: Boolean,
    ) {
        partPivot.x = pivot.x
        partPivot.y = pivot.y
        partPivot.z = pivot.z
        partTranslation.x = pivot.x - this.pivot.x * BLOCK_SIZE
        partTranslation.y = pivot.y - this.pivot.y * BLOCK_SIZE
        partTranslation.z = pivot.z - this.pivot.z * BLOCK_SIZE
        partRotation.x = rotation.x
        partRotation.y = rotation.y
        partRotation.z = rotation.z
        partScale.x = scale.x
        partScale.y = scale.y
        partScale.z = scale.z
        reconstructableScaleHistoryLocal = positiveDeterminantScale(scale)
        this.visible = visible
        this.hidden = hidden
    }

    internal fun partProperties(): Map<CemTransformProperty, Float> = mapOf(
        CemTransformProperty.TRANSLATE_X to partPivot.x,
        CemTransformProperty.TRANSLATE_Y to partPivot.y,
        CemTransformProperty.TRANSLATE_Z to partPivot.z,
        CemTransformProperty.ROTATE_X to partRotation.x,
        CemTransformProperty.ROTATE_Y to partRotation.y,
        CemTransformProperty.ROTATE_Z to partRotation.z,
        CemTransformProperty.SCALE_X to partScale.x,
        CemTransformProperty.SCALE_Y to partScale.y,
        CemTransformProperty.SCALE_Z to partScale.z,
        CemTransformProperty.VISIBLE to if (visible) 1.0f else 0.0f,
        CemTransformProperty.VISIBLE_BOXES to if (hidden) 1.0f else 0.0f,
    )
}
