/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package de.bixilon.minosoft.data.entities.data.types.registry

import de.bixilon.minosoft.data.container.stack.components.ItemComponentTypes.Companion.skipHolderSet
import de.bixilon.minosoft.data.entities.data.types.EntityDataType
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

object WolfVariantEntityDataType : EntityDataType<ResourceLocation> {

    override fun read(buffer: PlayInByteBuffer): ResourceLocation? {
        val id = buffer.readVarInt()
        if (id > 0) return buffer.session.registries.wolfVariants.getOrNull(id - 1)
        val texture = buffer.readResourceLocation()
        buffer.readResourceLocation() // tame
        buffer.readResourceLocation() // angry
        buffer.skipHolderSet() // biomes
        return texture
    }
}
