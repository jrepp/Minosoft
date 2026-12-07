/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.binding

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.assets.model.skeletal.*
import de.bixilon.minosoft.assets.model.skeletal.binding.SkeletalPartAliases
import de.bixilon.minosoft.data.Axes
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.element.face.FaceUV
import de.bixilon.minosoft.gui.rendering.models.util.CuboidUtil
import de.bixilon.minosoft.gui.rendering.skeletal.model.SkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.model.elements.SkeletalElement
import de.bixilon.minosoft.gui.rendering.skeletal.model.elements.SkeletalFace
import de.bixilon.minosoft.gui.rendering.skeletal.model.elements.SkeletalRotation
import de.bixilon.minosoft.gui.rendering.skeletal.model.textures.SkeletalTexture
import de.bixilon.minosoft.gui.rendering.skeletal.model.transforms.SkeletalTransform
import de.bixilon.minosoft.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import kotlin.math.floor
import kotlin.math.roundToInt

data class SkeletalModelBinding(
    val model: SkeletalModel,
    val defaultMaterial: ResourceLocation,
    val expressions: List<SkeletalExpressionBinding>,
    val aliases: Map<String, String> = emptyMap(),
    val attachments: Map<String, String> = emptyMap(),
)

/**
 * CPU-side bridge from the shared content IR to Minosoft's retained skeletal
 * renderer model. Texture upload and mesh creation remain render-thread work.
 */
object SkeletalModelBinder {

    fun bind(
        content: SkeletalContent,
        versionId: Int? = null,
        entity: ResourceLocation? = null,
    ): SkeletalModelBinding {
        require((versionId == null) == (entity == null)) {
            "Skeletal aliases require both a protocol version and entity type."
        }
        val aliases = linkedMapOf<String, String>()
        val attachments = linkedMapOf<String, String>()
        fun runtimeName(bone: SkeletalBone): String {
            val part = bone.target ?: bone.name
            val resolved = if (versionId != null && entity != null) {
                SkeletalPartAliases.resolve(versionId, entity, part)
            } else {
                part
            }
            val runtime = if (bone.attach && bone.target != null) {
                "$resolved\$attach\$${safeName(bone.name)}"
            } else {
                resolved
            }
            aliases[bone.name] = runtime
            bone.target?.let { aliases[it] = resolved }
            if (bone.attach && bone.target != null) attachments[runtime] = resolved
            return runtime
        }
        content.bones.values.forEach(::runtimeName)

        val safeIdentifier = content.identifier.lowercase().replace(Regex("[^a-z0-9/._-]"), "_")
        val default = ResourceLocation(content.source.namespace, "__content/$safeIdentifier")
        val textures = linkedMapOf<ResourceLocation, SkeletalTexture>()
        fun material(raw: String?): ResourceLocation {
            val source = raw?.let { resolveTexture(content.source, it) }
            val key = source?.let { ResourceLocation(it.namespace, it.path.removePrefix("textures/").removeSuffix(".png")) } ?: default
            textures.putIfAbsent(key, SkeletalTexture(content.textureSize, source))
            return key
        }
        val modelMaterial = material(content.texture)

        fun transform(bone: SkeletalBone): SkeletalTransform {
            return SkeletalTransform(
                pivot = facing(content.format, axes(bone.pivot, bone.invertAxes)),
                rotation = rotation(content.format, axes(bone.rotation, bone.invertAxes)),
                scale = bone.scale,
                defaultHidden = bone.defaultHidden,
                geckoRotationOrder = content.format.usesSourceSpaceConvention,
                children = bone.children.associateUnique("transform", content) { runtimeName(it) to transform(it) },
            )
        }

        fun element(bone: SkeletalBone): SkeletalElement {
            val children = linkedMapOf<String, SkeletalElement>()
            bone.cubes.forEachIndexed { index, cube ->
                val cubeMaterial = material(cube.material ?: content.texture)
                val (rawFrom, rawTo) = cubeBounds(cube)
                val (from, to) = if (content.format.usesSourceSpaceConvention) {
                    Vec3f(rawFrom.x, rawFrom.y, -rawTo.z) to Vec3f(rawTo.x, rawTo.y, -rawFrom.z)
                } else rawFrom to rawTo
                val uv = (cube.uv as? SkeletalUv.Box)?.let {
                    Vec2i(it.offset.x.roundToInt(), it.offset.y.roundToInt())
                }
                val boxUvSize = if (uv == null) null else if (content.format.usesSourceSpaceConvention) {
                    Vec3f(
                        floor(cube.size.x),
                        floor(cube.size.y),
                        floor(cube.size.z),
                    )
                } else cube.size
                val geckoFaceOrder = listOf(
                    if (cube.mirror) Directions.WEST else Directions.EAST,
                    if (cube.mirror) Directions.EAST else Directions.WEST,
                    Directions.SOUTH, Directions.NORTH,
                    if (cube.mirror && cube.uv is SkeletalUv.Faces) Directions.DOWN else Directions.UP,
                    if (cube.mirror && cube.uv is SkeletalUv.Faces) Directions.UP else Directions.DOWN,
                )
                val unorderedFaces = when (val sourceUv = cube.uv) {
                    is SkeletalUv.Box -> Directions.entries.associateWith { direction ->
                        val faceUv = if (content.format.usesSourceSpaceConvention) {
                            geckoBoxUv(sourceUv.offset, boxUvSize!!, direction, cube.mirror)
                        } else {
                            null
                        }
                        SkeletalFace(uv = faceUv, texture = cubeMaterial)
                    }
                    is SkeletalUv.Faces -> sourceUv.faces.entries.associate { (direction, face) ->
                        // Gecko's standing-entity convention reverses horizontal face directions.
                        val bakedDirection = if (content.format.usesSourceSpaceConvention) when (direction) {
                            Directions.NORTH -> Directions.SOUTH
                            Directions.SOUTH -> Directions.NORTH
                            Directions.EAST -> if (cube.mirror) Directions.EAST else Directions.WEST
                            Directions.WEST -> if (cube.mirror) Directions.WEST else Directions.EAST
                            Directions.UP -> if (cube.mirror) Directions.DOWN else Directions.UP
                            Directions.DOWN -> if (cube.mirror) Directions.UP else Directions.DOWN
                        } else direction
                        val faceMaterial = material(face.material ?: cube.material ?: content.texture)
                        bakedDirection to SkeletalFace(
                            uv = if (content.format.usesSourceSpaceConvention && cube.mirror) {
                                FaceUV(Vec2f(face.offset.x + face.size.x, face.offset.y), Vec2f(face.offset.x, face.offset.y + face.size.y))
                            } else FaceUV(face.offset, face.offset + face.size),
                            texture = faceMaterial,
                            rotation = face.rotation,
                            // GeckoLib keeps the source top/bottom normal when mirror exchanges their geometry.
                            normal = if (content.format.usesSourceSpaceConvention && cube.mirror &&
                                (direction == Directions.UP || direction == Directions.DOWN)) direction.vectorf else null,
                        )
                    }
                }
                val faces = if (content.format.usesSourceSpaceConvention) geckoFaceOrder.mapNotNull { direction -> unorderedFaces[direction]?.let { direction to it } }.toMap() else unorderedFaces
                children["cube_$index"] = SkeletalElement(
                    from = from,
                    to = to,
                    rotation = cube.pivot?.let { SkeletalRotation(cubeRotation(content.format, cube.rotation), facing(content.format, it)) }
                        ?: cube.rotation.takeUnless { it == Vec3f.EMPTY }?.let { SkeletalRotation(cubeRotation(content.format, it)) },
                    texture = cubeMaterial,
                    uv = uv,
                    boxUvSize = boxUvSize,
                    faces = faces,
                    // GeckoLib corrects transformed normals based on the original,
                    // uninflated cube dimensions, including degenerate cubes.
                    flatNormalMask = if (content.format.usesSourceSpaceConvention) {
                        (if (cube.size.y == 0f || cube.size.z == 0f) 1 else 0) or
                            (if (cube.size.x == 0f || cube.size.z == 0f) 2 else 0) or
                            (if (cube.size.x == 0f || cube.size.y == 0f) 4 else 0)
                    } else 0,
                    geckoFaceDiagonals = content.format.usesSourceSpaceConvention,
                )
            }
            bone.children.forEach {
                val name = runtimeName(it)
                require(children.putIfAbsent(name, element(it)) == null) {
                    "Duplicate bound skeletal element '$name' in ${content.source}."
                }
            }
            return SkeletalElement(
                from = Vec3f.EMPTY,
                to = Vec3f.EMPTY,
                transform = runtimeName(bone),
                faces = emptyMap(),
                children = children,
            )
        }

        val model = SkeletalModel(
            elements = content.roots.associateUnique("element", content) { runtimeName(it) to element(it) },
            textures = textures,
            transforms = content.roots.associateUnique("transform", content) { runtimeName(it) to transform(it) },
            neutralAnimations = content.animations,
            expressions = content.expressions,
            expressionAliases = aliases,
            contentIdentity = SkeletalContentIdentity(content.source, content.format, content.identifier),
        )
        return SkeletalModelBinding(model, modelMaterial, content.expressions, aliases, attachments)
    }

    private fun safeName(name: String) = name.lowercase().replace(Regex("[^a-z0-9/._-]"), "_")

    /** Keep authored geometry and inflation intact, including zero-thickness planes. */
    internal fun cubeBounds(cube: SkeletalCube): Pair<Vec3f, Vec3f> =
        (cube.origin - cube.inflate) to (cube.origin + cube.size + cube.inflate)

    /**
     * Use the baked direction directly: swapping north and south here applies
     * a second facing reversal after the standing Gecko entity transform.
     * Mirrored boxes exchange east/west atlas regions before flipping U.
     * Off-center and other geometry cases retain separate reference coverage.
     */
    internal fun geckoBoxUv(
        offset: Vec2f,
        size: Vec3f,
        direction: Directions,
        mirror: Boolean,
    ): FaceUV {
        val face = if (mirror) when (direction) {
            Directions.EAST -> Directions.WEST
            Directions.WEST -> Directions.EAST
            else -> direction
        } else direction
        val base = CuboidUtil.cubeUV(Vec2i(0, 0), size, face)
        val uv = FaceUV(base.start + offset, base.end + offset)
        if (!mirror) return uv
        return FaceUV(Vec2f(uv.end.x, uv.start.y), Vec2f(uv.start.x, uv.end.y))
    }

    private inline fun <T, V> Iterable<T>.associateUnique(
        kind: String,
        content: SkeletalContent,
        transform: (T) -> Pair<String, V>,
    ): Map<String, V> {
        val result = linkedMapOf<String, V>()
        for (entry in this) {
            val (name, value) = transform(entry)
            require(result.putIfAbsent(name, value) == null) {
                "Duplicate bound skeletal $kind '$name' in ${content.source}."
            }
        }
        return result
    }

    private fun axes(value: Vec3f, inverted: Set<Axes>) = Vec3f(
        if (Axes.X in inverted) -value.x else value.x,
        if (Axes.Y in inverted) -value.y else value.y,
        if (Axes.Z in inverted) -value.z else value.z,
    )

    private fun facing(format: SkeletalContentFormat, value: Vec3f) =
        if (format.usesSourceSpaceConvention) Vec3f(value.x, value.y, -value.z) else value

    private fun cubeRotation(format: SkeletalContentFormat, value: Vec3f) =
        if (format.usesSourceSpaceConvention) Vec3f(-value.x, -value.y, value.z) else value

    private fun rotation(format: SkeletalContentFormat, value: Vec3f): Vec3f {
        return if (format.usesSourceSpaceConvention) {
            // Convert source standing-entity basis to retained model space.
            // The matrix Y operation uses Minosoft's opposite Y convention.
            Vec3f(value.x, -value.y, -value.z).rad
        } else if (format == SkeletalContentFormat.OPTIFINE_CEM) {
            value
        } else {
            value.rad
        }
    }

    private fun resolveTexture(owner: ResourceLocation, raw: String): ResourceLocation {
        val parsed = if (':' in raw) ResourceLocation.of(raw) else ResourceLocation(owner.namespace, raw)
        var path = parsed.path
        if (!path.endsWith(".png", ignoreCase = true)) path += ".png"
        if (!path.startsWith("textures/") && !path.startsWith("optifine/")) {
            path = if ('/' in raw) "textures/$path" else owner.path.substringBeforeLast('/', "") + "/" + path
        }
        return ResourceLocation(parsed.namespace, path.removePrefix("/"))
    }

}
