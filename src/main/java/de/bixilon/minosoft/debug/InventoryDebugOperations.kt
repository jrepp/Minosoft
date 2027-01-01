/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.debug

import de.bixilon.minosoft.gui.rendering.RenderContext
import java.util.concurrent.CompletableFuture

/** One owner for live-container and normalized-pack inventory query registration. */
object InventoryDebugOperations {
    fun register(registry: DebugOperationRegistry,
        onRender: ((RenderContext)->DebugOperationResult)->CompletableFuture<DebugOperationResult>,
    ): AutoCloseable {
        val live=registry.register("client","inventory.inspect",DebugInventoryCapture.DESCRIPTOR) { _,body ->
            onRender { DebugOperationResult.json(DebugInventoryCapture.capture(it,body)) }
        }
        try {
            val packs=registry.register("client","mods.inventory",ModInventoryCapture.DESCRIPTOR) { _,body ->
                CompletableFuture.completedFuture(DebugOperationResult.json(ModInventoryCapture.capture(body)))
            }
            return AutoCloseable {
                var failure: Throwable?=null
                for(handle in listOf(packs,live)) {
                    try { handle.close() } catch(error: Throwable) { failure?.addSuppressed(error) ?: run { failure=error } }
                }
                failure?.let { throw it }
            }
        } catch(failure: Throwable) {
            try { live.close() } catch(cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
}
