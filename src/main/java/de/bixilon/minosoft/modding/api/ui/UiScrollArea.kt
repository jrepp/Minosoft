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

import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.elements.scroll.ScrollViewportState

/** A part of the screen with longer content in it, and a bar on the right when it does not fit. */
class UiScrollArea {
    private val state = ScrollViewportState()
    private var grabbed = Float.NaN
    private var contentHeight = 0.0f

    var x = 0.0f; private set
    var y = 0.0f; private set
    var width = 0.0f; private set
    var height = 0.0f; private set

    val offset: Float get() = state.offset
    val scrolls: Boolean get() = state.maximumOffset > 0.0f
    val dragging: Boolean get() = !grabbed.isNaN()

    /** Without the bar. */
    val contentWidth: Float get() = if (scrolls) maxOf(0.0f, width - BAR_WIDTH - BAR_GAP) else width

    private val barHeight: Float get() = (height * height / contentHeight).coerceIn(minOf(BAR_MINIMUM, height), height)
    private val barStart: Float get() = y + (height - barHeight) * state.offset / state.maximumOffset

    fun place(x: Float, y: Float, width: Float, height: Float) {
        this.x = x
        this.y = y
        this.width = maxOf(width, 0.0f)
        this.height = maxOf(height, 0.0f)
        state.update(contentHeight, this.height)
    }

    fun content(height: Float) {
        contentHeight = maxOf(height, 0.0f)
        state.update(contentHeight, this.height)
    }

    fun contains(x: Float, y: Float) = x >= this.x && y >= this.y && x < this.x + width && y < this.y + height

    /** From the screen to the content. */
    fun toContentY(y: Float) = y - this.y + state.offset

    fun visible(start: Float, end: Float) = state.visible(start, end, height)

    fun scroll(pixels: Float) = state.scrollBy(pixels)

    /** Scrolls just as far as needed. */
    fun reveal(start: Float, end: Float) {
        if (start < state.offset) state.scrollTo(start) else if (end > state.offset + height) state.scrollTo(end - height)
    }

    /** Starts to drag the bar. Returns false when the pointer is not on it. */
    fun grab(x: Float, y: Float): Boolean {
        if (!scrolls || !contains(x, y) || x < this.x + width - BAR_WIDTH - BAR_GAP) return false
        grabbed = if (y in barStart..(barStart + barHeight)) y - barStart else barHeight / 2
        drag(y)
        return true
    }

    fun drag(y: Float) {
        if (!dragging) return
        val way = height - barHeight
        if (way > 0.0f) state.scrollTo((y - grabbed - this.y) / way * state.maximumOffset)
    }

    fun drop() {
        grabbed = Float.NaN
    }

    fun draw(canvas: UiCanvas, track: RGBAColor, bar: RGBAColor, content: (UiCanvas) -> Unit) {
        canvas.clip(x, y, contentWidth, height) { it.translate(x, y - state.offset, content) }
        if (!scrolls) return
        canvas.fill(x + width - BAR_WIDTH, y, BAR_WIDTH, height, track)
        canvas.fill(x + width - BAR_WIDTH, barStart, BAR_WIDTH, barHeight, bar)
    }

    private companion object {
        const val BAR_WIDTH = 3.0f
        const val BAR_GAP = 3.0f
        const val BAR_MINIMUM = 10.0f
    }
}
