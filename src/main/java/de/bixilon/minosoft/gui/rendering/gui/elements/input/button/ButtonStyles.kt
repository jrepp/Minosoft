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

package de.bixilon.minosoft.gui.rendering.gui.elements.input.button

import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.gui.rendering.gui.theme.GuiTheme

enum class ButtonStyles(
    val top: RGBAColor,
    val bottom: RGBAColor,
    val border: RGBAColor,
    val hoveredBorder: RGBAColor,
) {
    NORMAL(GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, GuiTheme.BORDER, GuiTheme.ACCENT),
    PRIMARY(GuiTheme.ACCENT_TOP, GuiTheme.ACCENT_BOTTOM, GuiTheme.ACCENT, GuiTheme.TEXT),
    DANGER(GuiTheme.CONTROL_TOP, GuiTheme.CONTROL_BOTTOM, GuiTheme.BORDER, GuiTheme.DANGER),
}
