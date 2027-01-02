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

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.Container
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasArea
import de.bixilon.minosoft.gui.rendering.gui.atlas.AtlasElement
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.primitive.AtlasImageElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import it.unimi.dsi.fastutil.ints.Int2ObjectMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

abstract class BackgroundedContainerScreen<C : Container>(
    guiRenderer: GUIRenderer,
    container: C,
    protected val atlasElement: AtlasElement?,
    items: Int2ObjectMap<AtlasArea> = atlasElement?.slots ?: Int2ObjectOpenHashMap(),
) : ContainerScreen<C>(guiRenderer, container, items) {
    protected val containerBackground = AtlasImageElement(guiRenderer, atlasElement, tint = GuiTheme.CONTAINER_TINT)
    override val customRenderer: Boolean get() = true

    protected open fun containerOffset(screenSize: Vec2f, backgroundSize: Vec2f): Vec2f {
        return (screenSize - backgroundSize) / 2.0f
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val centerOffset = offset + containerOffset(size, containerBackground.size)
        super.forceRender(centerOffset, consumer, options)
        containerBackground.render(centerOffset, consumer, options)
        val painter = ThemePainter(consumer, options)
        if (container is de.bixilon.minosoft.data.container.types.PlayerInventory) {
            painter.inventoryPanel(centerOffset, containerBackground.size, 4f)
        } else painter.container(centerOffset, containerBackground.size)
        for (slot in containerElement.slots.values) painter.slot(centerOffset + slot.start, slot.size)
        forceRenderContainerScreen(centerOffset, consumer, options)
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val centerOffset = containerOffset(size, containerBackground.size)
        val start = position - centerOffset

        return getContainerAt(start) ?: super.getAt(start)
    }

    protected open fun getContainerAt(position: Vec2f): Pair<Element, Vec2f>? = null
}
