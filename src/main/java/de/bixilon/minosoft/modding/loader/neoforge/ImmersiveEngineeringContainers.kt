/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.types.generic.Generic9x3Container
import de.bixilon.minosoft.data.registries.containers.ContainerFactory
import de.bixilon.minosoft.data.registries.containers.ContainerType
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.ChatComponent
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import de.bixilon.minosoft.modding.runtime.content.ContentContainerFactories
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/** The pinned crate uses 27 ordinary slots followed by the native player inventory. */
object ImmersiveEngineeringContainers {
    val CRATE = ResourceLocation.of("immersiveengineering:woodencrate")
    fun register(owner: String, catalog: RemoteRegistryCatalog): AutoCloseable {
        require(catalog.mods["immersiveengineering"] == "11.7.0-184" && CRATE.toString() in catalog.registries.getValue("minecraft:menu"))
        return ContentContainerFactories.register(owner, CRATE, object : ContainerFactory<Generic9x3Container> {
            override val identifier = CRATE
            override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): Generic9x3Container {
                require(session.version.name == "1.20.4" && session.registries.remoteRegistryIds?.sourceFingerprint == catalog.fingerprint) {
                    "Crate menu requires the matching mapped reference authority."
                }
                return Generic9x3Container.build(session, type, title, slots, id)
            }
        })
    }
}
