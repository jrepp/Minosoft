/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.item

/** Ownership survives deferred renderer retirement and terminal teardown racing the queued task. */
class RetainedItemPartsOwner(private val enqueue: (()->Unit)->Unit) {
    @Volatile var current: RetainedItemParts?=null
        private set
    private val retired=mutableSetOf<RetainedItemParts>()
    @Synchronized fun install(parts: RetainedItemParts) { check(current==null); current=parts }
    fun retire() {
        val old=synchronized(this) {
            val old=current ?: return
            current=null; retired+=old; old
        }
        enqueue {
            if(synchronized(this) { retired.remove(old) }) {
                try { old.close() } catch(failure: Throwable) { synchronized(this) { retired+=old }; throw failure }
            }
        }
    }
    fun close() {
        val owned=synchronized(this) { (retired.toList()+listOfNotNull(current)).also { retired.clear(); current=null } }
        var failure: Throwable?=null
        for(parts in owned) try { parts.close() } catch(error: Throwable) { synchronized(this) { retired+=parts }; failure?.addSuppressed(error) ?: run { failure=error } }
        failure?.let { throw it }
    }
}
