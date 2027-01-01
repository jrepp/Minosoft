/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.world.chunk.update.WorldUpdateEvent
import de.bixilon.minosoft.modding.event.listener.CallbackEventListener.Companion.listen
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.util.lifecycle.QuiescentCallback

/** Retires the adapter's world-activity observer before its owned machine decoders. */
internal object MekanismMachineActivity {
    fun register(refresh: (WorldUpdateEvent) -> Unit): AutoCloseable {
        val callback = QuiescentCallback(refresh)
        val listener = GlobalEventMaster.listen<WorldUpdateEvent> { event -> callback.invoke { it(event) } }
        return AutoCloseable {
            GlobalEventMaster.unregister(listener)
            callback.close()
        }
    }
}
