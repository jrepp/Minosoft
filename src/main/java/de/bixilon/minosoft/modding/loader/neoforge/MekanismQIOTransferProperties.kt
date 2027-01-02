/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Nine/ten original trackers; speed-only upgrades append their existing owned extension. */
internal class MekanismQIOTransferProperties(private val exporter: Boolean) : MekanismMachineProperties {
    private val state=MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.QIO_FREQUENCY,Kind.QIO_PUBLIC_LIST,Kind.QIO_PRIVATE_LIST,Kind.QIO_TRUSTED_LIST,
        Kind.INTEGER,Kind.REDSTONE,Kind.QIO_FILTERS,Kind.FLAG)+(if(exporter)listOf(Kind.FLAG) else emptyList()))
    override fun trackUpgrades(definition: MekanismUpgradeDefinition)=state.trackUpgrades(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) {revision,values ->
        require(values.number(5) in 0L..2L && values.number(6) in 0L..3L)
        MachineScreenSnapshot(revision,access=values.access(0),redstoneMode=MekanismRedstoneControl.mode(values.number(6)),
            properties=mapOf("security_mode" to values.number(5),"redstone_mode" to values.number(6)),
            frequency=MachineFrequencyState(values.frequency(1),values.frequencyList(2),values.frequencyList(3),values.frequencyList(4)),
            itemRouting=MachineItemRoutingState(values.filters(7),values.flag(8),if(exporter)values.flag(9) else null))
    }
}
