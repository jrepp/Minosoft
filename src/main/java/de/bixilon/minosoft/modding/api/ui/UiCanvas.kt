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
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.data.text.formatting.color.ChatColors
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.items.RawItemElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.GuiClipRect
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.gui.rendering.system.base.texture.TexturePart
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import kotlin.math.hypot

/**
 * What a mod draws on. Coordinates are GUI pixels from the top left of the view.
 *
 * Later calls cover earlier ones. Each `clip`, `translate`, `scale` or `rotate` applies to the canvas passed to its
 * block and ends with it, so nothing has to be restored by hand.
 */
class UiCanvas(
    private val gui: GUIRenderer,
    private val output: GuiVertexConsumer,
    private val options: GUIVertexOptions?,
) {
    private val white: TexturePart get() = gui.context.textures.whiteTexture

    fun fill(x: Float, y: Float, width: Float, height: Float, color: RGBAColor) {
        if (width <= 0.0f || height <= 0.0f) return
        output.addQuad(Vec2f(x, y), Vec2f(x + width, y + height), color, options)
    }

    /** Stays inside the given rectangle. */
    fun outline(x: Float, y: Float, width: Float, height: Float, color: RGBAColor, thickness: Float = 1.0f) {
        fill(x, y, width, thickness, color)
        fill(x, y + height - thickness, width, thickness, color)
        fill(x, y + thickness, thickness, height - 2 * thickness, color)
        fill(x + width - thickness, y + thickness, thickness, height - 2 * thickness, color)
    }

    fun line(fromX: Float, fromY: Float, toX: Float, toY: Float, color: RGBAColor, width: Float = 1.0f) {
        val length = hypot(toX - fromX, toY - fromY)
        if (length <= 0.0f || width <= 0.0f) return
        val along = UiTransform(
            xx = (toX - fromX) / length, yx = (toY - fromY) / length,
            xy = -(toY - fromY) / length, yy = (toX - fromX) / length,
            x = fromX, y = fromY,
        )
        transformed(along) { it.fill(0.0f, -width / 2, length, width, color) }
    }

    fun texture(texture: TexturePart, x: Float, y: Float, width: Float, height: Float, tint: RGBAColor = ChatColors.WHITE) {
        if (width <= 0.0f || height <= 0.0f) return
        output.addQuad(Vec2f(x, y), Vec2f(x + width, y + height), texture, tint, options)
    }

    /** For images that are made while the game runs. [u] and [v] are parts of the image, from 0 to 1. */
    fun image(texture: ShaderTexture, x: Float, y: Float, width: Float, height: Float, u: Float = 0.0f, v: Float = 0.0f, uWidth: Float = 1.0f, vHeight: Float = 1.0f, tint: RGBAColor = ChatColors.WHITE) {
        if (width <= 0.0f || height <= 0.0f) return
        output.addQuad(x, y, x + width, y + height, texture, u, v, u + uWidth, v + vHeight, tint, options)
    }

    /** A panel in the style of the menus. */
    fun panel(x: Float, y: Float, width: Float, height: Float) {
        if (width <= 2.0f || height <= 2.0f) return
        ThemePainter(output, options).box(Vec2f(x, y), Vec2f(width, height), GuiTheme.PANEL_TOP, GuiTheme.PANEL_BOTTOM, GuiTheme.BORDER, 1.0f)
    }

    /** A button in the style of the menus. The screen draws what is on it. */
    fun button(x: Float, y: Float, width: Float, height: Float, hovered: Boolean = false, selected: Boolean = false) {
        if (width <= 2.0f || height <= 2.0f) return
        ThemePainter(output, options).box(
            Vec2f(x, y), Vec2f(width, height),
            if (selected) GuiTheme.ACCENT_TOP else GuiTheme.CONTROL_TOP,
            if (selected) GuiTheme.ACCENT_BOTTOM else GuiTheme.CONTROL_BOTTOM,
            if (hovered || selected) GuiTheme.ACCENT else GuiTheme.BORDER,
            2.0f,
        )
    }

    /** The image must be known to [UiImages]. */
    fun sprite(sprite: UiSprite, x: Float, y: Float, width: Float = sprite.width, height: Float = sprite.height, tint: RGBAColor = ChatColors.WHITE) {
        if (width <= 0.0f || height <= 0.0f) return
        val texture = gui.context.textures.static[sprite.image] ?: gui.context.textures.debugTexture
        output.addQuad(
            x, y, x + width, y + height, texture,
            sprite.u / sprite.imageWidth, sprite.v / sprite.imageHeight,
            (sprite.u + sprite.width) / sprite.imageWidth, (sprite.v + sprite.height) / sprite.imageHeight,
            tint, options,
        )
    }

    /** Stretches the middle of a sprite, and its edges in one direction. The corners stay as they are. */
    fun frame(sprite: UiSprite, border: Float, x: Float, y: Float, width: Float, height: Float, tint: RGBAColor = ChatColors.WHITE) {
        require(border >= 0.0f && border * 2 <= minOf(sprite.width, sprite.height)) { "The border does not fit in the sprite." }
        val edge = minOf(border, width / 2, height / 2)
        val columns = listOf(Slice(0.0f, border, 0.0f, edge), Slice(border, sprite.width - border * 2, edge, width - edge * 2), Slice(sprite.width - border, border, width - edge, edge))
        val rows = listOf(Slice(0.0f, border, 0.0f, edge), Slice(border, sprite.height - border * 2, edge, height - edge * 2), Slice(sprite.height - border, border, height - edge, edge))
        for (row in rows) for (column in columns) {
            if (column.from <= 0.0f || row.from <= 0.0f) continue
            sprite(sprite.part(column.source, row.source, column.from, row.from), x + column.target, y + row.target, column.to, row.to, tint)
        }
    }

    private class Slice(val source: Float, val from: Float, val target: Float, val to: Float)

    fun text(text: Any, x: Float, y: Float, color: RGBAColor = ChatColors.WHITE, shadow: Boolean = true) {
        element(text, color, shadow).render(Vec2f(x, y), output, options)
    }

    fun textSize(text: Any): Vec2f = element(text, ChatColors.WHITE, true).size

    fun item(stack: ItemStack, x: Float, y: Float, size: Float = ITEM_SIZE) {
        RawItemElement(gui, Vec2f(size, size), stack, null).render(Vec2f(x, y), output, options)
    }

    fun clip(x: Float, y: Float, width: Float, height: Float, draw: (UiCanvas) -> Unit) {
        if (width <= 0.0f || height <= 0.0f) return
        draw(UiCanvas(gui, ClippedGuiVertexConsumer(output, GuiClipRect(Vec2f(x, y), Vec2f(x + width, y + height))), options))
    }

    fun translate(x: Float, y: Float, draw: (UiCanvas) -> Unit) = transformed(UiTransform.translate(x, y), draw)
    fun scale(factor: Float, draw: (UiCanvas) -> Unit) = transformed(UiTransform.scale(factor), draw)
    fun rotate(angle: Float, draw: (UiCanvas) -> Unit) = transformed(UiTransform.rotate(angle), draw)

    internal fun transformed(transform: UiTransform, draw: (UiCanvas) -> Unit) {
        draw(UiCanvas(gui, TransformedGuiVertexConsumer(output, transform, white), options))
    }

    private fun element(text: Any, color: RGBAColor, shadow: Boolean) = TextElement(
        gui, ChatComponent.of(text), background = null,
        properties = TextRenderProperties(shadow = shadow, fallbackColor = color),
    )

    companion object {
        const val ITEM_SIZE = 16.0f
    }
}
