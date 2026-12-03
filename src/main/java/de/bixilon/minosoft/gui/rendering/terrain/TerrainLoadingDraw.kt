/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.minosoft.gui.rendering.terrain

import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.terrain.model.coverage.TerrainLoadingTransition

/** Only transient reveal runs split batches; established terrain keeps its ordinary batch. */
internal object TerrainLoadingDraw {
    fun apply(context: RenderContext, step: Int) {
        val native = context.system.shader.shader?.native ?: return
        if (native.hasUniform("minosoftTerrainLoading")) {
            native.setFloat("minosoftTerrainLoading", 1.0f - step.toFloat() / TerrainLoadingTransition.STEPS)
        }
    }

    inline fun <T> runs(pages: List<T>, step: (T) -> Int, draw: (List<T>, Int) -> Unit) {
        if (pages.isEmpty()) return
        var start = 0
        var previous = step(pages[0])
        for (index in 1 until pages.size) {
            val next = step(pages[index])
            if (next == previous) continue
            draw(pages.subList(start, index), previous)
            start = index
            previous = next
        }
        draw(if (start == 0) pages else pages.subList(start, pages.size), previous)
    }
}
