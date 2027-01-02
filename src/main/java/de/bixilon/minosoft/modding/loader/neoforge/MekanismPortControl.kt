/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachinePortAction
import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration
import de.bixilon.minosoft.data.container.machine.MachinePortMode
import de.bixilon.minosoft.data.container.machine.MachinePortSide
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayOutByteBuffer
import de.bixilon.minosoft.modding.api.energy.EnergyUnits

/** Exact source RelativeSide, MekClickType and ENERGY transmission identities. */
internal object MekanismPortControl {
    fun configuration(data: IntArray, configurableSides: Set<MachinePortSide> = MachinePortSide.entries.toSet()): MachinePortConfiguration? {
        if (data.size != 6) return null
        val modes = data.map { when (it) {
            0 -> MachinePortMode.DISABLED
            1 -> MachinePortMode.INPUT
            4 -> MachinePortMode.OUTPUT
            7 -> MachinePortMode.BIDIRECTIONAL
            else -> return null
        } }
        return MachinePortConfiguration(EnergyUnits.ELECTRICAL, modes, configurableSides=configurableSides)
    }

    private fun transmission(session: PlaySession, domain: ResourceLocation): Int = when (domain) {
        EnergyUnits.ELECTRICAL -> 0; MekanismItemPorts.DOMAIN -> if (Mekanism21.active(session)) 3 else 6
        else -> requireNotNull(MekanismMaterialPorts.transmission(domain)) { "Unsupported port domain" }
    }

    fun encodeEjection(session: PlaySession, position: BlockPosition, domain: ResourceLocation): ByteArray {
        NeoForgeRelease.requireSupported(session.version.name)
        return PlayOutByteBuffer(session).apply { writeBlockPosition(position);writeVarInt(transmission(session, domain)) }.toArray()
    }

    fun encode(session: PlaySession, position: BlockPosition, side: MachinePortSide, action: MachinePortAction, domain: ResourceLocation = EnergyUnits.ELECTRICAL): ByteArray {
        val transmission = transmission(session, domain)
        NeoForgeRelease.requireSupported(session.version.name)
        return PlayOutByteBuffer(session).apply {
            writeBlockPosition(position)
            writeVarInt(when (action) { MachinePortAction.NEXT -> 0; MachinePortAction.PREVIOUS -> 1; MachinePortAction.DISABLE -> 2 })
            writeVarInt(when (side) { MachinePortSide.FRONT -> 0; MachinePortSide.LEFT -> 1; MachinePortSide.RIGHT -> 2; MachinePortSide.BACK -> 3; MachinePortSide.TOP -> 4; MachinePortSide.BOTTOM -> 5 })
            writeVarInt(transmission)
        }.toArray()
    }
}
