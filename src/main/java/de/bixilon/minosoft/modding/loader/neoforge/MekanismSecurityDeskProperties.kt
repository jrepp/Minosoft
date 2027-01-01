/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Owner-frequency policy and component mode only; the desk exposes no machine resources. */
internal class MekanismSecurityDeskProperties : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(MekanismMachinePropertyState.Kind.ACCESS,MekanismMachinePropertyState.Kind.INTEGER))
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision,values ->
        require(values.number(1) in 0L..2L)
        MachineScreenSnapshot(revision,access = values.access(0),properties = mapOf("component_mode" to values.number(1)))
    }
}
