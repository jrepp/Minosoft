/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package de.bixilon.minosoft.assets.model.skeletal

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Dynamic entity-to-content routes. A registration owns only its own route. */
object SkeletalEntityRoutes {
    private class Registration(val identity: SkeletalContentIdentity)
    private val registrations = mutableMapOf<ResourceLocation, Registration>()
    @Volatile var revision: Long = 0
        private set

    data class Snapshot(val revision: Long, val identities: Map<ResourceLocation, SkeletalContentIdentity>)

    @Synchronized
    fun snapshot(): Snapshot = Snapshot(revision, registrations.mapValues { it.value.identity })

    @Synchronized
    fun register(entity: ResourceLocation, identity: SkeletalContentIdentity): AutoCloseable {
        require(entity !in registrations) { "A skeletal entity route for $entity is already registered." }
        val registration = Registration(identity)
        registrations[entity] = registration
        revision++
        return AutoCloseable {
            synchronized(this) {
                if (registrations.remove(entity, registration)) revision++
            }
        }
    }

    @Synchronized
    fun identity(entity: ResourceLocation): SkeletalContentIdentity? = registrations[entity]?.identity
}
