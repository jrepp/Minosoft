/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.chunk.visible

import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantLock
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.camera.frustum.FrustumResults
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMesh
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMeshes
import de.bixilon.minosoft.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import de.bixilon.minosoft.util.KUtil.format

class VisibleMeshes(
    val visibility: ChunkVisibilityManager,
    val camera: BlockPosition = BlockPosition.EMPTY,
    previous: VisibleMeshes? = null,
) {
    var revision: Long = previous?.revision?.let(Math::incrementExact) ?: 0L
        private set
    val meshes: Array<ArrayList<ChunkMesh>> = Array(ChunkMeshTypes.VALUES.size) { ordinal ->
        val type = ChunkMeshTypes.VALUES[ordinal]
        val defaultCapacity = if (type == ChunkMeshTypes.OPAQUE) 128 else 16
        ArrayList(previous?.meshes?.getOrNull(ordinal)?.size ?: defaultCapacity)
    }
    val entities: ArrayList<BlockEntityRenderer> = ArrayList(previous?.entities?.size ?: 128)
    val sections: ArrayList<ChunkMeshes> = ArrayList(previous?.sections?.size ?: 128)

    val sizeString: String
        get() = "${meshes.joinToString("|") { it.size.format().legacy }}|${entities.size.format()}"

    val lock = ReentrantLock()


    private fun add(mesh: ChunkMeshes, frustum: FrustumResults, maintainOrder: Boolean) {
        revision = Math.incrementExact(revision)
        mesh.update(camera, frustum)

        if (mesh.regionBacked) {
            sections += mesh
        } else {
            mesh.meshes.forEach { type, mesh ->
                if (mesh.occlusion == ChunkMesh.OcclusionStates.INVISIBLE) return@forEach

                val target = this.meshes[type.ordinal]
                if (maintainOrder) {
                    val found = java.util.Collections.binarySearch(target, mesh)
                    target.add(if (found < 0) -found - 1 else found, mesh)
                } else {
                    target += mesh
                }
            }
        }

        mesh.entities?.let { entities += it }
    }

    fun unsafeAdd(mesh: ChunkMeshes, frustum: FrustumResults) = add(mesh, frustum, maintainOrder = false)

    fun unsafeAddSorted(mesh: ChunkMeshes, frustum: FrustumResults) = add(mesh, frustum, maintainOrder = true)


    fun addIndependent(renderers: List<BlockEntityRenderer>) {
        if (renderers.isEmpty()) return
        val seen = java.util.IdentityHashMap<BlockEntityRenderer, Boolean>()
        entities.forEach { seen[it] = true }
        for (renderer in renderers) if (seen.put(renderer,true) == null) {
            entities += renderer
            revision = Math.incrementExact(revision)
        }
    }

    fun sort() {
        for (mesh in meshes) mesh.sort()
        // TODO: sort entities
    }

    operator fun minusAssign(mesh: ChunkMeshes): Unit = lock.locked {
        revision = Math.incrementExact(revision)
        if (mesh.regionBacked) {
            sections -= mesh
        } else {
            mesh.meshes.forEach { type, mesh ->
                this.meshes[type.ordinal] -= mesh
            }
        }
        mesh.entities?.let { entities -= it }

    }

    fun clear() = lock.locked {
        revision = Math.incrementExact(revision)
        this.meshes.forEach { it.clear() }
        sections.clear()
        entities.clear()

        visibility.invalidate(VisibilityGraphInvalidReason.MESH_UPDATE)
    }

    fun removeInvisibleMeshes() = lock.locked {
        var removed = false
        for (meshes in meshes) {
            removed = meshes.removeIf { it.occlusion == ChunkMesh.OcclusionStates.INVISIBLE } || removed
        }
        if (removed) revision = Math.incrementExact(revision)
    }
}
