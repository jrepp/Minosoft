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

package de.bixilon.minosoft.gui.rendering.util

import de.bixilon.minosoft.gui.rendering.RenderContext

/** Optional debug tap. The render path pays one volatile null check when no debug channel is active. */
internal object ScheduledCaptureBoundaries {
    interface Listener {
        fun wants(context: RenderContext, semantic: ScheduledCaptureSemantic): Boolean
        fun capture(
            context: RenderContext,
            semantic: ScheduledCaptureSemantic,
            factory: ScheduledCaptureTransferFactory,
        )
    }

    @Volatile private var listener: Listener? = null
    val active: Boolean get() = listener != null

    fun wants(context: RenderContext, semantic: ScheduledCaptureSemantic): Boolean =
        listener?.wants(context, semantic) == true

    fun register(value: Listener): AutoCloseable {
        check(listener == null) { "scheduled capture boundary listener is already registered" }
        listener = value
        return AutoCloseable { if (listener === value) listener = null }
    }

    fun emit(
        context: RenderContext,
        semantic: ScheduledCaptureSemantic,
        factory: ScheduledCaptureTransferFactory,
    ) {
        listener?.capture(context, semantic, factory)
    }
}
