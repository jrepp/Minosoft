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

package de.bixilon.minosoft.modding.api.ui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.Element
import de.bixilon.minosoft.gui.rendering.gui.elements.HorizontalAlignments
import de.bixilon.minosoft.gui.rendering.gui.elements.LayoutedElement
import de.bixilon.minosoft.gui.rendering.gui.elements.VerticalAlignments
import de.bixilon.minosoft.gui.rendering.gui.hud.Skippable
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.renderer.drawable.AsyncDrawable
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType

/** Puts a mod's view on the screen. A view that throws is switched off; the game goes on. */
class UiViewElement(
    gui: GUIRenderer,
    private val owner: String,
    private val id: ResourceLocation,
    private val view: UiView,
    private val placement: UiPlacement,
) : Element(gui), LayoutedElement, Skippable, AsyncDrawable {
    @Volatile
    private var failed = false

    override val skip: Boolean get() = failed

    override val layoutOffset: Vec2f
        get() = place(guiRenderer.scaledSize, size, placement)

    init {
        _size = guarded { view.size } ?: Vec2f.EMPTY
    }

    override fun tick() {
        if (guarded(view::update) == true) forceSilentApply()
    }

    override fun drawAsync() {
        if (!failed && view.animated) forceSilentApply()
    }

    override fun forceSilentApply() {
        _size = guarded { view.size } ?: Vec2f.EMPTY
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        guarded { UiCanvas(guiRenderer, consumer, options).translate(offset.x, offset.y, view::draw) }
    }

    private fun <T> guarded(action: () -> T): T? {
        if (failed) return null
        try {
            return action()
        } catch (error: Exception) {
            failed = true
            Log.log(LogMessageType.MOD_LOADING, LogLevels.WARN) {
                "MOD_UI_FAILED owner=$owner view=$id error=${error::class.java.simpleName}: ${error.message}"
            }
            return null
        }
    }

    companion object {
        fun place(screen: Vec2f, size: Vec2f, placement: UiPlacement): Vec2f {
            val margin = placement.margin
            val x = when (placement.horizontal) {
                HorizontalAlignments.LEFT -> margin.x
                HorizontalAlignments.CENTER -> (screen.x - size.x) / 2 + margin.x
                HorizontalAlignments.RIGHT -> screen.x - size.x - margin.x
            }
            val y = when (placement.vertical) {
                VerticalAlignments.TOP -> margin.y
                VerticalAlignments.CENTER -> (screen.y - size.y) / 2 + margin.y
                VerticalAlignments.BOTTOM -> screen.y - size.y - margin.y
            }
            return Vec2f(x, y)
        }
    }
}
