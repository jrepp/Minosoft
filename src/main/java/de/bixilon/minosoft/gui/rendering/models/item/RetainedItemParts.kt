/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.camera.arm.HeldItemMaterialConsumer
import de.bixilon.minosoft.gui.rendering.entities.feature.block.BlockMeshBuilder
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates

/** Render-thread owned native meshes shared by held and entity item consumers. */
class RetainedItemParts(context: RenderContext, private val model: AnimatedPartsItemRender, stack: ItemStack, tints: RGBArray?, copies: List<Vec3f> = listOf(Vec3f.EMPTY)) {
    private data class Part(val opaque: Mesh?, val translucent: Mesh?)
    private val parts=mutableListOf<Part>()
    private val copies: List<Mat4f>

    private var snapshot: List<Mat4f> = model.snapshot(stack)

    private var loaded=false
    private var closed=false

    init {
        require(copies.size in 1..16)
        this.copies=copies.map { offset ->
            require(listOf(offset.x,offset.y,offset.z).all { it.isFinite() && it in -1f..1f })
            MMat4f().apply { translateAssign(offset) }.unsafe
        }
        try {
            for (render in listOf(model.base)+model.parts) {
                val opaque=BlockMeshBuilder(context); val translucent=BlockMeshBuilder(context)
                try {
                    render.render(Vec3f.EMPTY,HeldItemMaterialConsumer(opaque,translucent),stack,tints)
                    var first: Mesh? = null
                    try {
                        first=opaque.bakePresent()
                        parts += Part(first,translucent.bakePresent())
                    } catch (failure: Throwable) {
                        first?.let { if(it.state==MeshStates.PREPARING) it.drop() }
                        throw failure
                    }
                } finally { opaque.drop(); translucent.drop() }
            }
        } catch (failure: Throwable) {
            try { close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    private fun BlockMeshBuilder.bakePresent(): Mesh? = if (_data?.isEmpty==false) bake() else null

    fun load() {
        check(!closed)
        if(loaded) return
        try { each { if(it.state==MeshStates.PREPARING) it.load() }; loaded=true }
        catch(failure: Throwable) { try { close() } catch(cleanup: Throwable) { failure.addSuppressed(cleanup) }; throw failure }
    }

    fun prepare(stack: ItemStack) { check(!closed); snapshot=model.snapshot(stack) }

    fun draw(matrix: Mat4f, translucent: Boolean, draw: (Mesh,Mat4f)->Unit) = drawMaterials(matrix,translucent) { mesh,pose,_ -> draw(mesh,pose) }

    fun drawMaterials(matrix: Mat4f, translucent: Boolean, draw: (Mesh,Mat4f,ItemPartBlend)->Unit) {
        check(!closed && snapshot.size==model.parts.size)
        for(copy in copies) {
            val root=matrix*copy
            for ((index,part) in parts.withIndex()) {
            val mesh=if(translucent) part.translucent else part.opaque
            mesh ?: continue
            draw(mesh,if(index==0) root else root*snapshot[index-1],if(index==0) ItemPartBlend.STRAIGHT else model.blends[index-1])
            }
        }
    }

    private fun each(action: (Mesh)->Unit) {
        var failure: Throwable?=null
        for(part in parts) for(mesh in listOfNotNull(part.opaque,part.translucent)) {
            try { action(mesh) } catch(error: Throwable) { failure?.addSuppressed(error) ?: run { failure=error } }
        }
        failure?.let { throw it }
    }

    fun close() {
        closed=true
        each {
        when(it.state) { MeshStates.PREPARING -> it.drop(); MeshStates.LOADED -> it.unload(); MeshStates.UNLOADED -> Unit }
        }
    }
}
