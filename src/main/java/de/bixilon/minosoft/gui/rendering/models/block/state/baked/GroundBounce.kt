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

package de.bixilon.minosoft.gui.rendering.models.block.state.baked

import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.tint.sampler.TerrainTintCache
import kotlin.math.roundToInt

/** Opt-in bark reflectance approximation for the smooth terrain mesh (LANTERN-1).
 * The shader interpolates existing vertex RGB. Keep the packed light and AO data intact.
 */
internal object GroundBounce {
    val enabled = System.getenv("MINOSOFT_GROUND_BOUNCE") == "1"

    fun source(state: BlockState, below: BlockState?, position: BlockPosition, cache: TerrainTintCache?): Int {
        if (below == null || cache == null) return 0
        val id = state.block.identifier
        if (id.namespace != "minecraft" || !id.path.endsWith("_log") || id.path.startsWith("stripped_")) return 0
        val floor = below.block.identifier
        if (floor.namespace != "minecraft") return 0
        return when (floor.path) {
            "grass_block" -> cache.block(below, position.with(y = position.y - 1), 0, RGBColor(0)).rgb
            "moss_block" -> 0x628C39
            else -> 0
        }
    }

    fun apply(base: RGBColor, floor: RGBColor, height: Float): RGBColor {
        if (height >= 1f || floor.rgb == 0) return base
        // Bound the gain using the ground's chroma. Neutral surfaces contribute no cast.
        val green = floor.green - (floor.red + floor.blue) / 2
        if (green <= 0) return base
        val amount = (1f - height.coerceAtLeast(0f)) * green.coerceAtMost(100) / 100f
        return RGBColor(
            (base.red * (1f - 0.045f * amount)).roundToInt(),
            (base.green * (1f + 0.19f * amount)).roundToInt().coerceAtMost(255),
            (base.blue * (1f - 0.075f * amount)).roundToInt(),
        )
    }
}
