/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalTransform
import de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMesh
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import de.bixilon.minosoft.modding.api.ModRegistrationScope
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import kotlin.math.PI
import kotlin.math.sqrt

/** Source Java geometry becomes two ordinary native skeletal transforms, without source renderer objects. */
object MekanismWindWorldModels {
    val id = ResourceLocation.of("mekanismgenerators:wind_generator")
    val bounds = de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderBounds(-2.0,0.0,-2.0,3.0,7.0,3.0)
    val texture = ResourceLocation.of("mekanismgenerators:render/wind_generator.png")
    internal val faces = MekanismWindParts.boxes.flatMap { box -> box.faces(Vec2f(128f), false).map { face ->
        (if (box.name.startsWith("blade")) 1 else 0) to face.copy(positions = face.positions.map { it + Vec3f(0f,1f,0f) })
    } }

    fun register(owner: String): AutoCloseable {
        val scope = ModRegistrationScope()
        try {
            scope.own(ContentBlockEntities.register(owner,id) { session,position,state -> MekanismWindBlockEntity(session,position,state) })
            scope.own(BlockModelContributions.register(owner,id) { context,_,original ->
                context.textures.static.create(texture)
                // Upstream's terrain model deliberately inherits mekanism:block/nothing.
                original
            })
            return scope
        } catch (failure: Throwable) {
            try { scope.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    fun facing(direction: String) = MMat4f().apply {
        val angle = when (direction) { "north" -> 0f; "south" -> 180f; "west" -> 90f; "east" -> 270f; else -> error("Invalid wind facing: $direction") }
        translateAssign(.5f,0f,.5f); rotateYAssign(angle*PI.toFloat()/180f); translateAssign(-.5f,0f,-.5f)
    }.unsafe

    fun rotor(angle: Float) = MMat4f().apply {
        require(angle.isFinite())
        translateAssign(.5f,4.5f,.5f); rotateZAssign((angle%360f)*PI.toFloat()/180f); translateAssign(-.5f,-4.5f,-.5f)
    }.unsafe

    fun bake(context: RenderContext): BakedSkeletalModel {
        val loaded = requireNotNull(context.textures.static[texture]) { "Wind texture was not prepared" }
        val mesh = SkeletalMesh(context, faces.size)
        for ((transform,face) in faces) {
            val a = face.positions[0]-face.positions[1]; val b = face.positions[2]-face.positions[1]
            val normal = Vec3f(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x)
            val length = sqrt(normal.x*normal.x+normal.y*normal.y+normal.z*normal.z)
            require(length.isFinite() && length > 0f)
            val uv = face.uv.flatMap { loaded.transformUV(it).let { point -> listOf(point.x,point.y) } }.toFloatArray()
            mesh.addQuad(face.positions.flatMap { listOf(it.x,it.y,it.z) }.toFloatArray(), UnpackedUVArray(uv),transform,normal/length,loaded,"wind")
        }
        return BakedSkeletalModel(mesh.bake(), BakedSkeletalTransform(0,Vec3f.EMPTY,
            mapOf("rotor" to BakedSkeletalTransform(1,Vec3f.EMPTY,emptyMap()))),2,emptyMap())
    }
}
