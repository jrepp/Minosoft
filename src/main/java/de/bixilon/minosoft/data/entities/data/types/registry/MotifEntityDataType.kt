/*
 * Minosoft
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.data.entities.data.types.registry

import de.bixilon.minosoft.data.registries.Motif
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions.V_1_21_1
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

object MotifEntityDataType : RegistryEntityDataType<Motif> {

    override fun read(buffer: PlayInByteBuffer): Motif? {
        if (buffer.versionId < V_1_21_1) {
            return read(buffer, buffer.session.registries.motif)
        }
        val id = buffer.readVarInt()
        if (id > 0) return buffer.session.registries.motif.getOrNull(id - 1)
        val width = buffer.readVarInt() * Motif.DEFAULT_SIZE
        val height = buffer.readVarInt() * Motif.DEFAULT_SIZE
        return Motif(buffer.readResourceLocation(), width, height)
    }
}
