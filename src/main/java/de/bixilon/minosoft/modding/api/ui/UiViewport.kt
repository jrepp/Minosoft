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

/**
 * A part of the screen that shows a larger area, which can be dragged and zoomed: a map, or a tree of quests.
 *
 * The area does not have to start at 0, 0. Its middle can not be dragged out of sight.
 */
class UiViewport(
    private val minimumZoom: Float = 0.25f,
    private val maximumZoom: Float = 4.0f,
) {
    var x = 0.0f; private set
    var y = 0.0f; private set
    var width = 0.0f; private set
    var height = 0.0f; private set

    private var left = 0.0f
    private var top = 0.0f
    private var right = 0.0f
    private var bottom = 0.0f

    /** What is in the middle of the viewport, in units of the area. */
    var centerX = 0.0f; private set
    var centerY = 0.0f; private set
    var zoom = 1.0f; private set

    private var dragX = Float.NaN
    private var dragY = Float.NaN
    val dragging: Boolean get() = !dragX.isNaN()

    init {
        require(minimumZoom > 0.0f && minimumZoom <= maximumZoom && maximumZoom.isFinite()) { "Invalid zoom range." }
    }

    fun place(x: Float, y: Float, width: Float, height: Float) {
        this.x = x
        this.y = y
        this.width = maxOf(width, 0.0f)
        this.height = maxOf(height, 0.0f)
    }

    /** The extent of the area. Keeps the position where possible. */
    fun area(left: Float, top: Float, right: Float, bottom: Float) {
        require(left <= right && top <= bottom) { "The area must not be turned around." }
        this.left = left
        this.top = top
        this.right = right
        this.bottom = bottom
        look(centerX, centerY)
    }

    fun look(x: Float, y: Float) {
        centerX = x.coerceIn(left, right)
        centerY = y.coerceIn(top, bottom)
    }

    /** Shows the whole area, but does not enlarge it. */
    fun fit(margin: Float = 0.0f) {
        val space = minOf((width - margin * 2) / maxOf(right - left, 1.0f), (height - margin * 2) / maxOf(bottom - top, 1.0f))
        zoom = space.coerceIn(minimumZoom, maxOf(minimumZoom, minOf(1.0f, maximumZoom)))
        look((left + right) / 2, (top + bottom) / 2)
    }

    fun contains(x: Float, y: Float) = x >= this.x && y >= this.y && x < this.x + width && y < this.y + height

    fun toAreaX(x: Float) = (x - this.x - width / 2) / zoom + centerX
    fun toAreaY(y: Float) = (y - this.y - height / 2) / zoom + centerY
    fun toScreenX(x: Float) = (x - centerX) * zoom + this.x + width / 2
    fun toScreenY(y: Float) = (y - centerY) * zoom + this.y + height / 2

    /** What is under the pointer stays there. */
    fun zoom(x: Float, y: Float, factor: Float) {
        if (!factor.isFinite() || factor <= 0.0f) return
        val areaX = toAreaX(x)
        val areaY = toAreaY(y)
        zoom = (zoom * factor).coerceIn(minimumZoom, maximumZoom)
        look(areaX - (x - this.x - width / 2) / zoom, areaY - (y - this.y - height / 2) / zoom)
    }

    /** Starts to drag. Returns false when the pointer is elsewhere. */
    fun grab(x: Float, y: Float): Boolean {
        if (!contains(x, y)) return false
        dragX = toAreaX(x)
        dragY = toAreaY(y)
        return true
    }

    fun drag(x: Float, y: Float) {
        if (!dragging) return
        look(dragX - (x - this.x - width / 2) / zoom, dragY - (y - this.y - height / 2) / zoom)
    }

    fun drop() {
        dragX = Float.NaN
        dragY = Float.NaN
    }

    /** Draws in units of the area, and nothing outside of the viewport. */
    fun draw(canvas: UiCanvas, content: (UiCanvas) -> Unit) = canvas.clip(x, y, width, height) { clipped ->
        clipped.transformed(UiTransform(xx = zoom, yy = zoom, x = toScreenX(0.0f), y = toScreenY(0.0f)), content)
    }
}
