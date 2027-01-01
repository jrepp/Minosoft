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

package de.bixilon.minosoft.data.registries.particle.data

import de.bixilon.minosoft.data.registries.particle.ParticleType
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

class ColorParticleData(val color: RGBAColor, type: ParticleType) : ParticleData(type) {

    override fun toString(): String {
        return "$type: $color"
    }

    companion object : ParticleDataFactory<ColorParticleData> {

        override fun read(buffer: PlayInByteBuffer, type: ParticleType): ColorParticleData {
            val argb = buffer.readInt()
            return ColorParticleData(RGBAColor(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF, argb ushr 24), type)
        }
    }
}
