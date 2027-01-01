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

package de.bixilon.minosoft.gui.rendering.gui.theme

import de.bixilon.minosoft.data.text.formatting.color.RGBAColor.Companion.rgba
/** The look shared by the game's own screens and by mods: dark translucent panels, thin borders, one accent. */
object GuiTheme {
    val PANEL = "#101820C0".rgba()
    val PANEL_TOP = "#1E2C3AD8".rgba()
    val PANEL_BOTTOM = "#0B1117D8".rgba()
    /** Popups cover text, so they let less through than a panel. */
    val POPUP_TOP = "#1E2C3AF8".rgba()
    val POPUP_BOTTOM = "#0B1117F8".rgba()

    val CONTROL_TOP = "#334452F0".rgba()
    val CONTROL_BOTTOM = "#1B2630F0".rgba()
    val TRACK = "#28323CFF".rgba()
    val BORDER = "#405060FF".rgba()

    /** What is active, selected or under the pointer. */
    val ACCENT = "#7CE38BFF".rgba()
    val ACCENT_TOP = "#3A7D55F4".rgba()
    val ACCENT_BOTTOM = "#1F4A33F4".rgba()
    val INFO = "#4FB3FFFF".rgba()
    val DANGER = "#FF6B5EFF".rgba()

    /** Behind an entry of a list. */
    val ROW = "#FFFFFF14".rgba()

    val SHINE = "#FFFFFF22".rgba()
    val SHADE = "#00000048".rgba()
    val GLINT = "#FFFFFF30".rgba()
    val POOL = "#9FD8FF0A".rgba()

    /** On a slot under the pointer. */
    val SLOT_LIGHT = "#FFFFFF70".rgba()

    val TEXT = "#FFFFFFFF".rgba()
    val TEXT_MUTED = "#A8B4C0FF".rgba()
}
