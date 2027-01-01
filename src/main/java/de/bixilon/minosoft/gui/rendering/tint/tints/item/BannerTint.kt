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

package de.bixilon.minosoft.gui.rendering.tint.tints.item

import de.bixilon.minosoft.data.colors.DyeColors
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBColor.Companion.rgb

object BannerTint {

    /** The color of the cloth of a banner */
    val DyeColors.cloth: RGBColor
        get() = when (this) {
            DyeColors.WHITE -> 0xF9FFFE
            DyeColors.ORANGE -> 0xF9801D
            DyeColors.MAGENTA -> 0xC74EBD
            DyeColors.LIGHT_BLUE -> 0x3AB3DA
            DyeColors.YELLOW -> 0xFED83D
            DyeColors.LIME -> 0x80C71F
            DyeColors.PINK -> 0xF38BAA
            DyeColors.GRAY -> 0x474F52
            DyeColors.LIGHT_GRAY -> 0x9D9D97
            DyeColors.CYAN -> 0x169C9C
            DyeColors.PURPLE -> 0x8932B8
            DyeColors.BLUE -> 0x3C44AA
            DyeColors.BROWN -> 0x835432
            DyeColors.GREEN -> 0x5E7C16
            DyeColors.RED -> 0xB02E26
            DyeColors.BLACK -> 0x1D1D21
        }.rgb()
}
