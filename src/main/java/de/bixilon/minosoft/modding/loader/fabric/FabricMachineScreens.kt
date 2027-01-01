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

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer

typealias MachineGaugeState = de.bixilon.minosoft.data.container.machine.MachineGaugeState
typealias MachineTankState = de.bixilon.minosoft.data.container.machine.MachineTankState
typealias MachineScreenSnapshot = de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
typealias SynchronizedMachineScreenState = de.bixilon.minosoft.data.container.machine.SynchronizedMachineScreenState

class FabricMachineControl(
    val channel: ResourceLocation,
    private val payload: () -> ByteArray,
) {
    fun send(renderer: GUIRenderer) {
        val bytes = payload()
        require(bytes.size <= FabricClientPayloadChannels.MAX_PAYLOAD_BYTES) {
            "Machine control payload exceeds ${FabricClientPayloadChannels.MAX_PAYLOAD_BYTES} bytes."
        }
        FabricClientPayloadChannels.send(renderer.session, channel, bytes)
    }
}
