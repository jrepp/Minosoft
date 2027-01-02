/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.data.colors.DyeColors
import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.minosoft.data.entities.data.EntityData
import de.bixilon.minosoft.data.entities.data.EntityDataField
import de.bixilon.minosoft.data.entities.entities.SynchronizedEntityData
import de.bixilon.minosoft.data.entities.entities.TamableAnimal
import de.bixilon.minosoft.data.registries.entities.EntityFactory
import de.bixilon.minosoft.data.registries.entities.EntityType
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions
import de.bixilon.minosoft.protocol.versions.Version

class Wolf(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : TamableAnimal(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val isBegging: Boolean
        get() = data.getBoolean(IS_BEGGING_DATA, false)

    @get:SynchronizedEntityData
    val collarColor: DyeColors
        get() {
            val id = data.get(COLLAR_COLOR_DATA, -1) // servers do not need to send the default
            return DyeColors.VALUES.getOrNull(if (session.version.hasInvertedCollarColor) DyeColors.VALUES.lastIndex - id else id) ?: DyeColors.RED
        }

    @get:SynchronizedEntityData
    val angerTime: Int
        get() = if (session.version.versionId <= ProtocolVersions.V_1_8_9) {
            0 // only a flag, see isAngry
        } else {
            data.get(ANGER_TIME_DATA, 0)
        }

    @get:SynchronizedEntityData
    val isAngry: Boolean
        get() = angerTime > 0 || getTameableFlag(ANGRY_FLAG)

    @get:SynchronizedEntityData
    override val health: Double
        get() = if (session.version.versionId > ProtocolVersions.V_19W45B) {
            super.health
        } else {
            data.get<Number>(HEALTH_DATA, 0.0f).toDouble()
        }

    @get:SynchronizedEntityData
    val variant: ResourceLocation?
        get() = data.get<ResourceLocation?>(VARIANT, null)

    companion object : EntityFactory<Wolf> {
        override val identifier = minecraft("wolf")
        private val IS_BEGGING_DATA = EntityDataField("WOLF_IS_BEGGING")
        val COLLAR_COLOR_DATA = EntityDataField("WOLF_COLLAR_COLOR")
        val ANGER_TIME_DATA = EntityDataField("WOLF_ANGER_TIME")
        private val HEALTH_DATA = EntityDataField("WOLF_HEALTH")
        private val VARIANT = EntityDataField("WOLF_VARIANT")

        /** How versions before 1.16 tell that a wolf is angry, newer ones never set it */
        private const val ANGRY_FLAG = 0x02

        /** From 1.8 until the flattening, the color was stored like the damage of the dye item, which counts backwards */
        private val Version.hasInvertedCollarColor get() = versionId > ProtocolVersions.V_1_7_10 && versionId < ProtocolVersions.V_17W47A

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Wolf {
            return Wolf(session, entityType, data, position, rotation)
        }
    }
}
