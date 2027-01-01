/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.*
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Main-container frequency selection and all three caches precede local block security. */
internal class MekanismQIODriveProperties : MekanismMachineProperties {
    private val state=MekanismMachinePropertyState(listOf(MekanismMachinePropertyState.Kind.ACCESS,
        MekanismMachinePropertyState.Kind.QIO_FREQUENCY,MekanismMachinePropertyState.Kind.QIO_PUBLIC_LIST,
        MekanismMachinePropertyState.Kind.QIO_PRIVATE_LIST,MekanismMachinePropertyState.Kind.QIO_TRUSTED_LIST,MekanismMachinePropertyState.Kind.INTEGER))
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) {revision,values ->
        require(values.number(5) in 0L..2L)
        MachineScreenSnapshot(revision,access=values.access(0),properties=mapOf("security_mode" to values.number(5)),
            frequency=MachineFrequencyState(values.frequency(1),values.frequencyList(2),values.frequencyList(3),values.frequencyList(4)))
    }
}
