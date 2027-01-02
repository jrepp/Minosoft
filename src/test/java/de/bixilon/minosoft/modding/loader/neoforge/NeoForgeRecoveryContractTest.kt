/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.modding.api.content.RemoteBlockDefinition
import de.bixilon.minosoft.modding.api.content.RemoteBlockStateDefinition
import de.bixilon.minosoft.modding.api.content.RemoteRegistryCatalog
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NeoForgeRecoveryContractTest {
    private fun catalog(mods: Map<String, String>) = RemoteRegistryCatalog(
        "1.20.4", "neoforge", "20.4.253", mods,
        mapOf(
            "minecraft:block" to mapOf("minecraft:air" to 0, "forge_smeltery:seared_bricks" to 1),
            "minecraft:item" to mapOf("minecraft:air" to 0, "forge_smeltery:seared_bricks" to 1),
        ),
        listOf(
            RemoteBlockDefinition("minecraft:air", 0, listOf(RemoteBlockStateDefinition(0, emptyMap()))),
            RemoteBlockDefinition("forge_smeltery:seared_bricks", 1, listOf(RemoteBlockStateDefinition(1, emptyMap()))),
        ),
        "0".repeat(64),
    )

    @Test
    fun `recovery server offers framework channels without upstream mod channels`() {
        val offer = NeoForgeNetworkContract.offer(catalog(mapOf("forge_smeltery" to "0.1.0")))
        assertTrue(offer.configuration.any { it.id.toString() == "neoforge:frozen_registry" })
        assertTrue(offer.configuration.none { it.id.namespace == "mekanism" })
        assertTrue(offer.play.none { it.id.namespace == "mekanism" })
        assertEquals(7, offer.play.size)
    }

    @Test
    fun `unknown upstream mods are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            NeoForgeNetworkContract.offer(catalog(mapOf("forestry" to "5.8")))
        }
    }
}
