/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.menu

import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.input.button.ButtonElement
import de.bixilon.minosoft.gui.rendering.gui.elements.input.cycle.CycleSelectorElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.modding.api.item.ItemModeControls
import de.bixilon.minosoft.modding.api.item.ItemModeHandle
import de.bixilon.minosoft.modding.api.item.ItemModeSnapshot

/** A local choice becomes a request only when Apply is pressed; reopening reads authoritative state. */
class ItemModeMenu private constructor(gui: GUIRenderer, handle: ItemModeHandle, state: ItemModeSnapshot) : Menu(gui,220f) {
    init {
        this += TextElement(gui,state.title,background=null)
        val current=state.choices.single { it.id==state.current }
        this += TextElement(gui,"Current: ${current.label}",background=null)
        val selector=CycleSelectorElement(gui,state.choices,current,label={ it.label }) {}
        this += selector
        val status=TextElement(gui,"",background=null)
        this += ButtonElement(gui,"Apply") {
            if (handle.select(selector.value.id)) gui.gui.pop() else status.text="Item changed; reopen modes"
        }
        this += status
        this += ButtonElement(gui,"Back") { gui.gui.pop() }
    }
    companion object {
        fun open(gui: GUIRenderer): Boolean {
            if (gui.gui.elementOrder.isNotEmpty()) return false
            for (hand in Hands.VALUES) {
                val handle=ItemModeControls.open(gui.context.session,hand) ?: continue
                val state=handle.snapshot() ?: continue
                gui.gui.push(ItemModeMenu(gui,handle,state));return true
            }
            return false
        }
    }
}
