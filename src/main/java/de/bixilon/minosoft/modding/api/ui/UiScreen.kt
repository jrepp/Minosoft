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
import de.bixilon.minosoft.gui.rendering.gui.input.ModifierKeys
import de.bixilon.minosoft.gui.rendering.gui.input.mouse.MouseButtons

/**
 * A screen of a mod that covers the whole window.
 *
 * Positions are in the same units as in [draw], with 0, 0 in the upper left corner. Calls never
 * overlap, but [draw] may come from another thread. Input redraws the screen; anything else that changes it has to say so in [update].
 */
interface UiScreen {
    /** The hotbar, hearts and overlays are not drawn while this is open. */
    val hidesHud: Boolean get() = true

    /** Draws every frame instead of only when something changed. */
    val animated: Boolean get() = false

    /** Escape calls [back] instead of closing the screen, for example while a popup is open in it. */
    val capturesBack: Boolean get() = false

    /** Also called when it comes back after a screen on top of it was closed. */
    fun open(host: UiHost) = Unit

    fun resize(width: Float, height: Float) = Unit

    /** Called every tick. Returns true when the screen has to be drawn again. */
    fun update(): Boolean = false

    fun draw(canvas: UiCanvas)

    fun move(x: Float, y: Float) = Unit

    /** The pointer left the window. */
    fun leave() = Unit

    fun press(x: Float, y: Float, button: MouseButtons) = Unit

    /** Also called for a button that was pressed somewhere else on the screen. */
    fun release(x: Float, y: Float, button: MouseButtons) = Unit

    fun scroll(x: Float, y: Float, amountX: Float, amountY: Float) = Unit

    /** Called again while the key is held. */
    fun key(key: KeyCodes) = Unit

    fun character(codePoint: Int) = Unit

    fun back() = Unit

    fun close() = Unit
}

/** What a [UiScreen] can ask of the client. */
interface UiHost {
    fun held(key: ModifierKeys): Boolean

    /** The text that was copied last, or null. */
    fun clipboard(): String?

    fun copy(text: String)

    /** On top of the current one, which comes back afterwards. */
    fun open(screen: UiScreen)

    fun close()
}
