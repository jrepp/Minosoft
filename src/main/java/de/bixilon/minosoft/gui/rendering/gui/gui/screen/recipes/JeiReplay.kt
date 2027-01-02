/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.font.renderer.element.TextRenderProperties
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.elements.items.RawItemElement
import de.bixilon.minosoft.gui.rendering.gui.elements.text.TextElement
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.theme.ThemePainter
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureStates
import de.bixilon.minosoft.modding.api.recipe.JeiPresentation
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft
import kotlin.math.ceil

internal fun GUIRenderer.jeiContext() = JeiMinecraft.Context({ key, args ->
    val language = session.language
    val namespace = key.substringBefore(':', key.substringAfter('.', "minecraft").substringBefore('.'))
    val path = key.substringAfter(':')
    val translated = if (namespace.matches(Regex("[a-z0-9_.-]+"))) {
        language.translate(ResourceLocation(namespace, path), null, *args)
    } else null
    translated?.message ?: language.translate(ResourceLocation("minecraft", path), null, *args)?.message ?: key
}, { text ->
    val element = TextElement(this, text, background = null, properties = TextRenderProperties(shadow = false))
    element.forceSilentApply()
    ceil(element.size.x).toInt()
})

/** Resolve every dependency before emitting vertices so a missing texture leaves the native cell intact. */
class JeiReplay(
    private val gui: GUIRenderer,
    private val consumer: GuiVertexConsumer,
    private val options: GUIVertexOptions?,
) {
    private fun JeiMinecraft.Id.location() = ResourceLocation(namespace, path)

    fun paint(frame: JeiPresentation.Frame?, origin: Vec2f, size: Vec2f): Boolean {
        if (frame == null || frame.width !in 1..4096 || frame.height !in 1..4096 || frame.commands.size !in 1..512) return false
        val sx = size.x / frame.width
        val sy = size.y / frame.height
        val textures = gui.context.textures.static
        val prepared = frame.commands.map { draw ->
            val start = origin + Vec2f(draw.x * sx, draw.y * sy)
            val end = origin + Vec2f(draw.right * sx, draw.bottom * sy)
            val color = RGBAColor(Integer.rotateLeft(draw.argb, 8))
            val texture = draw.texture
            val text = draw.text
            val item = draw.stack
            val paint: () -> Unit = when {
                texture != null -> {
                    val id = texture.location()
                    val sprite = textures[id] ?: textures[id.prefix("textures/").suffix(".png")] ?: return false
                    if (sprite.state != TextureStates.LOADED) return false
                    val uv = Vec2f(draw.u, draw.v)
                    val uvEnd = Vec2f(draw.u2, draw.v2)
                    val render: () -> Unit = { consumer.addQuad(start, end, sprite, uv, uvEnd, color, options) }
                    render
                }
                text != null -> {
                    val style = TextRenderProperties(shadow = false, forcedColor = color, scale = minOf(sx, sy), allowNewLine = false)
                    val label = TextElement(gui, text, background = null, properties = style)
                    label.forceSilentApply()
                    if (start.x + label.size.x > origin.x + size.x || start.y + label.size.y > origin.y + size.y) return false
                    { label.render(start, consumer, options) }
                }
                item != null -> {
                    val value = gui.session.registries.item[item.id.location()] ?: return false
                    if (item.count !in 1..9999) return false
                    val icon = RawItemElement(gui, end - start, ItemStack(value, item.count), null)
                    icon.forceSilentApply()
                    val render: () -> Unit = { icon.render(start, consumer, options) }
                    render
                }
                else -> { { ThemePainter(consumer, options).fill(start, end - start, color) } }
            }
            paint
        }
        prepared.forEach { it() }
        return true
    }
}
