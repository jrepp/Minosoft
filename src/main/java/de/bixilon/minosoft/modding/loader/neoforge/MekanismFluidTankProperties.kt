/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.ContainerTransferMode
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.container.machine.MachineTankState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Four original passive-storage trackers: security, fluid and container mode; no energy or upgrade state. */
internal class MekanismFluidTankProperties(private val capacity: Int, fluids: Map<Int, ResourceLocation>) : MekanismMachineProperties {
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS, Kind.INTEGER, Kind.FLUID, Kind.INTEGER), fluidRegistry = fluids)
    init { require(capacity > 0) }
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision, values ->
        require(values.number(1) in 0..2)
        val mode = when (values.number(3)) {
            0L -> ContainerTransferMode.BOTH
            1L -> ContainerTransferMode.FILL_CONTAINERS
            2L -> ContainerTransferMode.EMPTY_CONTAINERS
            else -> throw IllegalArgumentException("Invalid source container transfer mode.")
        }
        val fluid = values.fluid(2)
        MachineScreenSnapshot(revision, tanks = listOf(MachineTankState("storage", fluid?.id, fluid?.amount ?: 0, capacity.toLong())),
            access = values.access(0), containerTransferMode = mode, properties = mapOf("security_mode" to values.number(1)))
    }
}
