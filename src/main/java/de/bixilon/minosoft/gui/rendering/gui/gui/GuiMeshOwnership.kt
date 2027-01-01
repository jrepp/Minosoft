/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui

import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import java.util.Collections
import java.util.IdentityHashMap

/** Async candidates may finish after a GUI closes; only the matching epoch may publish. */
internal class GuiMeshOwnership(private val enqueue: (()->Unit)->Unit) {
    @Volatile var current: Mesh?=null
        private set
    @Volatile var revision=0L
    private var epoch=0L
    private var closed=false
    private var active=true
    private val retired: MutableSet<Mesh> = Collections.newSetFromMap(IdentityHashMap())
    @Synchronized fun epoch(): Long? = if(closed || !active) null else epoch

    fun publish(expected: Long, candidate: Mesh?, revision: Long): Boolean {
        var previous: Mesh?=null
        val accepted=synchronized(this) {
            if(closed || !active || expected!=epoch) false else {
                previous=current; current=candidate; this.revision=revision; true
            }
        }
        if(accepted) { if(previous!==candidate) retire(previous) } else retire(candidate)
        return accepted
    }

    fun replace(candidate: Mesh?) {
        val expected=epoch()
        if(expected==null) retire(candidate) else publish(expected,candidate,revision)
    }

    fun invalidate() {
        val previous=synchronized(this) { active=false; epoch++; revision=0; current.also { current=null } }
        retire(previous)
    }

    @Synchronized fun resume() {
        check(!closed)
        if(active) return
        active=true; epoch++; revision=0
    }

    private fun retire(mesh: Mesh?) {
        mesh ?: return
        if(mesh.state==MeshStates.PREPARING) { mesh.drop(); return }
        if(mesh.state==MeshStates.UNLOADED) return
        synchronized(this) { retired+=mesh }
        enqueue {
            if(synchronized(this) { retired.remove(mesh) }) {
                try { release(mesh) } catch(failure: Throwable) { synchronized(this) { retired+=mesh }; throw failure }
            }
        }
    }

    fun close() {
        val owned=synchronized(this) {
            closed=true; epoch++; revision=0
            (retired.toList()+listOfNotNull(current)).also { retired.clear(); current=null }
        }
        var failure: Throwable?=null
        for(mesh in owned) try { release(mesh) } catch(error: Throwable) {
            synchronized(this) { retired+=mesh }; failure?.addSuppressed(error) ?: run { failure=error }
        }
        failure?.let { throw it }
    }

    private fun release(mesh: Mesh) {
        when(mesh.state) { MeshStates.PREPARING -> mesh.drop(); MeshStates.LOADED -> mesh.unload(); MeshStates.UNLOADED -> Unit }
    }
}
