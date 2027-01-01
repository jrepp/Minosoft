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

import de.bixilon.minosoft.config.key.KeyCodes
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.gui.elements.input.TextInputEditing
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme

/** A single line of text that can be edited. Longer text moves along with the cursor. */
class UiTextField(
    value: String = "",
    private val maxLength: Int = 256,
    private val changed: (String) -> Unit = {},
) {
    var value: String = TextInputEditing.initialValue(value, maxLength)
        private set
    var cursor: Int = this.value.length
        private set
    var focused = false
    private var first = 0

    fun set(value: String) {
        this.value = TextInputEditing.initialValue(value, maxLength)
        cursor = this.value.length
        changed(this.value)
    }

    private fun edit(value: String, cursor: Int) {
        this.cursor = cursor
        if (this.value == value) return
        this.value = value
        changed(value)
    }

    fun insert(text: String) {
        val edit = TextInputEditing.insert(value, cursor, null, null, text, maxLength)
        edit(edit.value, edit.pointer)
    }

    fun character(codePoint: Int) {
        if (focused && !Character.isISOControl(codePoint)) insert(String(Character.toChars(codePoint)))
    }

    private val before: Int get() = if (cursor == 0) 0 else value.offsetByCodePoints(cursor, -1)
    private val after: Int get() = if (cursor == value.length) cursor else value.offsetByCodePoints(cursor, 1)

    /** Returns false for keys that are not about text. */
    fun key(key: KeyCodes): Boolean {
        if (!focused) return false
        when (key) {
            KeyCodes.KEY_LEFT -> cursor = before
            KeyCodes.KEY_RIGHT -> cursor = after
            KeyCodes.KEY_HOME -> cursor = 0
            KeyCodes.KEY_END -> cursor = value.length
            KeyCodes.KEY_BACKSPACE -> edit(value.removeRange(before, cursor), before)
            KeyCodes.KEY_DELETE -> edit(value.removeRange(cursor, after), cursor)
            else -> return false
        }
        return true
    }

    /** Where a click at [x], counted from the start of the field, puts the cursor. */
    fun click(x: Float, measure: (String) -> Float) {
        var index = first
        while (index < value.length) {
            val next = value.offsetByCodePoints(index, 1)
            if ((measure(value.substring(first, index)) + measure(value.substring(first, next))) / 2 > x) break
            index = next
        }
        cursor = index
    }

    /** The first character to draw, so that the cursor is in the field. */
    fun scrollTo(width: Float, measure: (String) -> Float): Int {
        first = minOf(first, cursor)
        while (first < cursor && measure(value.substring(first, cursor)) > width) first = value.offsetByCodePoints(first, 1)
        return first
    }

    fun draw(canvas: UiCanvas, x: Float, y: Float, width: Float, color: RGBAColor = GuiTheme.TEXT, hint: String = "") {
        val measure = { text: String -> if (text.isEmpty()) 0.0f else canvas.textSize(text).x }
        val first = scrollTo(width - 1.0f, measure)
        canvas.clip(x, y, width, HEIGHT) {
            if (value.isEmpty()) {
                if (!focused && hint.isNotEmpty()) it.text(hint, x, y, GuiTheme.TEXT_MUTED)
            } else {
                it.text(value.substring(first), x, y, color)
            }
            if (focused) it.fill(x + measure(value.substring(first, cursor)), y, 1.0f, HEIGHT - 1.0f, color)
        }
    }

    companion object {
        const val HEIGHT = 11.0f
    }
}
