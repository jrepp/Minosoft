/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.elements.items

import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.models.item.AnimatedPartsItemRender
import java.util.WeakHashMap

/** Only elements which rendered an animated model participate in frame invalidation. */
class GUIItemAnimations {
    private class Entry(val model: AnimatedPartsItemRender, var revision: Long)
    private val entries = WeakHashMap<Element,Entry>()

    fun track(element: Element, model: AnimatedPartsItemRender?) {
        if (model==null) { synchronized(entries) { entries.remove(element) }; return }
        val revision=model.animationRevision()
        synchronized(entries) {
            if(entries[element]?.model===model) return
            require(entries.size<4096 || element in entries) { "Too many animated item GUI elements" }
            entries[element]=Entry(model,revision)
        }
    }

    fun poll() {
        val snapshot=synchronized(entries) { if(entries.isEmpty()) return else entries.entries.map { it.key to it.value } }
        for((element,entry) in snapshot) {
            val revision=entry.model.animationRevision()
            if(revision==entry.revision) continue
            synchronized(entries) { if(entries[element]===entry) entry.revision=revision }
            element.cacheUpToDate=false
        }
    }
}
