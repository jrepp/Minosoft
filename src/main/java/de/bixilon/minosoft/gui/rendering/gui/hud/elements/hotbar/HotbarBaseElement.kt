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

package de.bixilon.minosoft.gui.rendering.gui.hud.elements.hotbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.types.PlayerInventory
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.atlas.Atlas.Companion.get
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.Pollable
import de.bixilon.minosoft.gui.rendering.gui.elements.items.ContainerItemsElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

class HotbarBaseElement(guiRenderer: GUIRenderer) : Element(guiRenderer), Pollable {
    private val atlas = guiRenderer.atlas[ATLAS]
    private val baseAtlasElement = atlas["base"]

    private val containerElement = ContainerItemsElement(guiRenderer, guiRenderer.context.session.player.items.inventory, baseAtlasElement?.slots ?: Int2ObjectOpenHashMap())

    private var selectedSlot = 0

    init {
        size = HOTBAR_BASE_SIZE + Vec2f(HORIZONTAL_MARGIN * 2, 1.0f) // offset left and right; offset for the frame is just on top, not on the bottom
        cacheUpToDate = false // ToDo: Check changes

        containerElement.parent = this
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val start = offset + HORIZONTAL_MARGIN
        val painter = ThemePainter(consumer, options)
        painter.box(start, HOTBAR_BASE_SIZE, GuiTheme.HOTBAR_TOP, GuiTheme.HOTBAR_BOTTOM, GuiTheme.BORDER, 1.0f)
        val slots = baseAtlasElement?.slots
        if (slots != null) {
            for (slot in slots.values) painter.slot(start + slot.start, SLOT_SIZE, GuiTheme.HOTBAR_SLOT)
            slots[selectedSlot + PlayerInventory.HOTBAR_OFFSET]?.let { painter.selected(start + it.start - 3.0f, Vec2f(SELECTED_SIZE)) }
        }

        containerElement.render(offset + HORIZONTAL_MARGIN, consumer, options)
    }

    override fun poll(): Boolean {
        val selectedSlot = guiRenderer.context.session.player.items.hotbar

        if (this.selectedSlot != selectedSlot || containerElement.silentApply()) {
            this.selectedSlot = selectedSlot
            return true
        }

        return false
    }

    override fun forceSilentApply() {
        containerElement.silentApply()
        cacheUpToDate = false
    }

    companion object {
        val ATLAS = minecraft("hud/hotbar/hotbar")

        private val HOTBAR_BASE_SIZE = Vec2f(182, 22)
        private val SLOT_SIZE = Vec2f(17.0f)
        private const val SELECTED_SIZE = 22.0f
        const val HORIZONTAL_MARGIN = 1.0f
    }
}
