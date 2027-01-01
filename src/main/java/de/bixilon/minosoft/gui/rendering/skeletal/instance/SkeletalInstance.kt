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
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.shader.Shader
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.SkeletalModelStates
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationState
import de.bixilon.minosoft.gui.rendering.skeletal.shader.BaseSkeletalShader
import de.bixilon.minosoft.gui.rendering.skeletal.shader.LightmapSkeletalShader
import de.bixilon.minosoft.gui.rendering.skeletal.shader.GeckoFaceNormalShader
import de.bixilon.minosoft.gui.rendering.skeletal.shader.SkeletalShader
import de.bixilon.minosoft.gui.rendering.skeletal.SkeletalManager
import de.bixilon.minosoft.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.GeckoMeshFaceNormalSource
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class SkeletalInstance(
    val context: RenderContext,
    val model: BakedSkeletalModel,
    val transform: TransformInstance,
    modelLease: AutoCloseable? = null,
) {
    private var modelLease = modelLease
    val animation = AnimationManager(this)
    val neutralAnimation = NeutralAnimationManager(this)
    val geckoAnimation by lazy(LazyThreadSafetyMode.NONE) { GeckoLibAnimationManager(this) }
    val contentAnimation: SkeletalAnimationRuntime = SkeletalAnimationRuntimeAdapter(
        backend = model.contentIdentity?.let { identity -> model.animationRuntimeFactory?.create(identity, model.neutralAnimations) },
        transforms = transform.index(),
        format = model.contentIdentity?.format,
    )
    val cemExpression = CemExpressionManager(this)
    var matrix = MMat4f()
    var state = SkeletalModelStates.PREPARING
        private set
    var material: ResourceLocation? = null
    @Volatile var geckoLocalPositionDraws: Long = 0
        private set
    @Volatile var geckoLocalPositionFallbacks: Long = 0
        private set
    /** Native base material cutoff. Adapted renderers can override GeckoLib's default. */
    var alphaCutoff: Float = model.contentIdentity?.format?.defaultAlphaCutoff ?: 0f
        set(value) {
            require(value.isFinite() && value in 0f..1f) { "Invalid skeletal alpha cutoff" }
            field = value
        }

    fun load() {
        assert(state == SkeletalModelStates.PREPARING) { "Can not load: $state" }
        state = SkeletalModelStates.LOADED
    }

    fun unload() {
        assert(state == SkeletalModelStates.LOADED) { "Can not unload: $state" }
        state = SkeletalModelStates.UNLOADED
        releaseModel()
    }

    fun drop() {
        assert(state == SkeletalModelStates.PREPARING) { "Can not drop: $state" }
        state = SkeletalModelStates.UNLOADED
        releaseModel()
    }

    private fun releaseModel() {
        val lease = modelLease
        modelLease = null
        var failure: Throwable? = null
        try {
            contentAnimation.close()
        } catch (error: Throwable) {
            failure = error
        }
        try {
            lease?.close()
        } catch (error: Throwable) {
            val first = failure
            if (first == null) failure = error else first.addSuppressed(error)
        }
        failure?.let { throw it }
    }

    fun draw(light: LightLevel, geckoBlockLighting: Boolean = false) {
        context.system.reset(faceCulling = false)
        val shader = context.skeletal.lightmapShader
        shader.use()
        shader.light = light.raw.toInt()
        drawMesh(shader, model.mesh(material), alphaCutoff, geckoBlockLighting = geckoBlockLighting)
    }

    fun draw(tint: RGBColor, geckoBlockLighting: Boolean = false) {
        context.system.reset(faceCulling = false)
        val shader = context.skeletal.shader
        shader.use()
        shader.tint = tint
        drawMesh(shader, model.mesh(material), alphaCutoff, geckoBlockLighting = geckoBlockLighting)
    }

    fun draw(shader: Shader, material: ResourceLocation? = this.material) {
        drawMesh(shader, model.mesh(material), alphaCutoff)
    }

    /** Explicit Gecko block-light draw for a separately baked local-position mesh. */
    fun drawGeckoLocalBlockMesh(shader: LightmapSkeletalShader, mesh: Mesh, sources: List<GeckoMeshFaceNormalSource>) {
        check(state == SkeletalModelStates.LOADED) { "Model not loaded: $state" }
        require(model.contentIdentity?.format?.supportsLocalPositionLighting == true && sources.isNotEmpty() &&
            sources.withIndex().all { (index, face) -> face.firstVertex == index * 4 }) { "Invalid Gecko local-position mesh sources" }
        val matrices = transform.geckoSequentialMeshPositionMatrices(matrix.unsafe, sources)
        val visible = transform.geckoMeshFaceVisibility(sources)
        val normals = transform.geckoReferenceMeshNormals(geckoReferenceInitialNormal(context.camera.matrix.viewMatrix, matrix.unsafe), sources)
        shader.use()
        shader.alphaCutoff = alphaCutoff
        shader.preserveZeroAlpha = false
        shader.unshaded = false
        shader.geckoBlockLighting = true
        shader.geckoViewMatrix = context.camera.matrix.viewMatrix
        shader.eyesFog = false
        shader.linearFog = true
        drawGeckoLocalPositionLitMesh(mesh, context.skeletal.buffer, matrices, visible, normals, context.skeletal.geckoFaceNormals, shader)
    }

    fun drawMesh(shader: Shader, mesh: Mesh, alphaCutoff: Float = 0f, preserveZeroAlpha: Boolean = false, unshaded: Boolean = false, eyesFog: Boolean = false, geckoBlockLighting: Boolean = false) {
        assert(state == SkeletalModelStates.LOADED) { "Model not loaded: $state" }
        if (model.layeredOnly && mesh === model.mesh) return
        shader.use()
        val lightShader = shader as? GeckoFaceNormalShader
        val streamAvailable = lightShader != null && lightShader.uniformTarget().hasUniform("uGeckoFaceNormalBuffer") &&
            lightShader.uniformTarget().hasUniform("uGeckoUseFaceNormals") && lightShader.uniformTarget().hasUniform("uGeckoFaceNormalBase")
        // The tinted entity fallback retains its previous shading when a
        // shader-pack program cannot accept the per-face stream.
        val effectiveGeckoLighting = geckoBlockLighting && (shader !is SkeletalShader || streamAvailable)
        if (shader is BaseSkeletalShader) {
            shader.alphaCutoff = alphaCutoff
            shader.preserveZeroAlpha = preserveZeroAlpha
            shader.unshaded = unshaded
            shader.geckoBlockLighting = effectiveGeckoLighting
            if (effectiveGeckoLighting) {
                val mask = transform.reconstructableScaleMask()
                shader.geckoReconstructableScaleLow = mask.toInt()
                shader.geckoReconstructableScaleHigh = (mask ushr 32).toInt()
                shader.geckoViewMatrix = context.camera.matrix.viewMatrix
            }
            shader.eyesFog = eyesFog
            shader.linearFog = !eyesFog && model.contentIdentity?.format?.usesAlternateLinearFog == true
        }

        if (lightShader != null) lightShader.geckoUseFaceNormals = false
        val local = if (effectiveGeckoLighting && lightShader != null && model.contentIdentity?.format?.supportsLocalPositionLighting == true)
            model.geckoLocalPositionMeshFor(mesh) else null
        val localSources = if (local != null) model.geckoNormalSourcesFor(mesh) else null
        val localPerFace = when (local?.buffer?.primitive) {
            PrimitiveTypes.TRIANGLE -> 6
            PrimitiveTypes.QUAD -> 4
            else -> 0
        }
        if (local != null && localSources != null && localSources.isNotEmpty() && local.buffer.supportsDrawRanges &&
            localPerFace != 0 && local.buffer.vertices.toLong() == localSources.size.toLong() * localPerFace &&
            localSources.withIndex().all { (index, source) -> source.firstVertex == index * 4 } && (unshaded || streamAvailable)) {
            val prepared = try {
                val matrices = transform.geckoSequentialMeshPositionMatrices(matrix.unsafe, localSources)
                val visible = transform.geckoMeshFaceVisibility(localSources)
                val normals = if (unshaded) null else transform.geckoReferenceMeshNormals(
                    geckoReferenceInitialNormal(context.camera.matrix.viewMatrix, matrix.unsafe), localSources)
                Triple(matrices, visible, normals)
            } catch (_: IllegalArgumentException) { null } catch (_: IllegalStateException) { null }
            if (prepared != null) {
                if (unshaded) drawGeckoLocalPositionMesh(local, context.skeletal.buffer, prepared.first, prepared.second)
                else drawGeckoLocalPositionLitMesh(local, context.skeletal.buffer, prepared.first, prepared.second,
                    requireNotNull(prepared.third), context.skeletal.geckoFaceNormals, requireNotNull(lightShader))
                geckoLocalPositionDraws++
                return
            }
        }
        if (geckoBlockLighting && model.contentIdentity?.format?.supportsLocalPositionLighting == true && mesh.buffer.vertices > 0) geckoLocalPositionFallbacks++
        context.skeletal.upload(this)
        val sources = if (effectiveGeckoLighting && !unshaded && lightShader != null &&
            lightShader.uniformTarget().hasUniform("uGeckoFaceNormalBuffer") &&
            lightShader.uniformTarget().hasUniform("uGeckoUseFaceNormals") &&
            lightShader.uniformTarget().hasUniform("uGeckoFaceNormalBase")) model.geckoNormalSourcesFor(mesh) else null
        val perQuad = when (mesh.buffer.primitive) {
            PrimitiveTypes.TRIANGLE -> 6
            PrimitiveTypes.QUAD -> 4
            else -> 0
        }
        val usable = sources != null && sources.isNotEmpty() && mesh.buffer.supportsDrawRanges && perQuad != 0 &&
            mesh.buffer.vertices == sources.size * perQuad && sources.withIndex().all { (index, source) -> source.firstVertex == index * 4 }
        if (!usable) {
            mesh.draw()
            return
        }
        val normalValues = try {
            transform.geckoReferenceMeshNormals(geckoReferenceInitialNormal(context.camera.matrix.viewMatrix, matrix.unsafe), requireNotNull(sources))
        } catch (_: IllegalArgumentException) { null } catch (_: IllegalStateException) { null }
        if (normalValues == null) { mesh.draw(); return }
        val manager = context.skeletal
        val target = requireNotNull(lightShader)
        try {
            target.geckoUseFaceNormals = true
            for (base in normalValues.indices step SkeletalManager.MAX_GECKO_FACE_NORMALS) {
                val count = minOf(SkeletalManager.MAX_GECKO_FACE_NORMALS, normalValues.size - base)
                val data = manager.geckoFaceNormals.data
                for (i in 0 until count) {
                    val normal = normalValues[base + i]
                    for (axis in 0..2) {
                        data.put(i * 4 + axis, packGeckoFaceNormal(normal[axis]))
                    }
                    data.put(i * 4 + 3, 0f)
                }
                manager.geckoFaceNormals.upload(0, count * 4 - 1)
                target.geckoFaceNormalBase = base
                mesh.drawRange(base * perQuad, count * perQuad)
            }
        } finally {
            target.geckoUseFaceNormals = false
        }
    }

    fun update(time: ValueTimeMark = now()) {
        transform.reset()
        animation.draw(time)
        transform.transform(matrix.unsafe)
    }

    fun update(position: Vec3f, rotation: Vec3f, pivot: Vec3f = Vec3f.EMPTY, matrix: Mat4f? = null) {
        this.matrix.apply {
            clearAssign()

            translateAssign(position)
            translateAssign(pivot)
            if (model.contentIdentity?.format?.usesExactQuaternionRotation == true) {
                rotateSkeletalQuaternionExact(rotation)
            } else {
                rotateRadAssign(rotation)
            }
            translateAssign(-pivot)
        }

        if (matrix != null) {
            Mat4Operations.times(matrix, this.matrix.unsafe, this.matrix)
        }
    }

    fun update(rotation: Vec3f, matrix: Mat4f? = null) {
        update(Vec3f.EMPTY, rotation, matrix = matrix)
    }

    fun update(position: BlockPosition, rotation: Vec3f) {
        val position = MVec3f(position - context.camera.offset.offset)
        position.x += 0.5f; position.z += 0.5f // models origin is the center of block origin
        update(position.unsafe, rotation, BLOCK_PIVOT)
    }

    private companion object {
        val BLOCK_PIVOT = Vec3f(0.0f, 0.5f, 0.0f)
    }
}
