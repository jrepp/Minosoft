/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachinePortSide
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertSame

class Mekanism21Test {
    private fun block(name: String) = ResourceLocation.of("mekanism:$name")

    @Test
    fun `sides are numbered as in 10_5`() {
        val energy = IntArray(6) { 1 }; val items = IntArray(6) { 4 }
        val data = Mekanism21.blockData(mapOf("component_config" to mapOf("config0" to energy, "config2" to energy, "config3" to items, "eject3" to 1)))
        assertEquals(mapOf("componentConfig" to mapOf("config0" to energy, "config2" to energy, "config6" to items, "eject3" to 1)), data)
    }

    @Test
    fun `contents of a fluid tank`() {
        fun tank(vararg fluid: Pair<String, Any>) = Mekanism21.blockData(mapOf("scale" to 0.5f, "fluid" to mapOf(*fluid)))
        val water = tank("id" to "minecraft:water", "amount" to 500, "valve" to 1.toByte())
        assertEquals<Any?>(mapOf("FluidName" to "minecraft:water", "Amount" to 500), water["fluid"])
        assertEquals<Any?>(mapOf("FluidName" to "minecraft:water", "Amount" to 1), water["valve"])
        assertEquals<Any?>(emptyMap<String, Any>(), tank("id" to "minecraft:water", "amount" to 500, "valve" to 0.toByte())["valve"])
        assertEquals<Any?>(emptyMap<String, Any>(), Mekanism21.blockData(mapOf("scale" to 0.0f))["fluid"], "nothing is sent for an empty tank")
    }

    @Test
    fun `position of the main block`() {
        assertEquals(mapOf<String, Any>("main" to mapOf("X" to 1, "Y" to -60, "Z" to 3)), Mekanism21.blockData(mapOf("main" to intArrayOf(1, -60, 3))))
        assertThrows<IllegalArgumentException> { Mekanism21.blockData(mapOf("main" to intArrayOf(1))) }
        val other = mapOf<String, Any>("connections" to 3)
        assertSame(other, Mekanism21.blockData(other))
    }

    @Test
    fun `chemicals share their sides`() {
        val cases = mapOf( // allowed modes of the chemicals, number of switches
            "basic_chemical_tank" to setOf(0, 1, 4, 7),
            "chemical_dissolution_chamber" to setOf(0, 1, 4, 7),
            "chemical_crystallizer" to setOf(0, 1),
            "metallurgic_infuser" to setOf(0, 1, 4, 7),
        )
        for ((name, allowed) in cases) {
            val chemical = MekanismMaterialPorts.definitions(block(name), true).single()
            assertEquals(Mekanism21.CHEMICAL, chemical.domain, name)
            assertEquals("config2", chemical.key, name)
            assertEquals(allowed, chemical.allowed, name)
            assertEquals(1, MekanismEjectionDefinition.forBlock(block(name), true)!!.domains.count { it == Mekanism21.CHEMICAL }, name)
        }
        assertEquals(listOf(MekanismMaterialPorts.FLUID), MekanismMaterialPorts.definitions(block("nutritional_liquifier"), true).map { it.domain })
        assertEquals(4, MekanismMaterialPorts.definitions(block("basic_chemical_tank"), false).size)
    }

    @Test
    fun `top of the pigment mixer is fixed`() {
        val ports = MekanismPortControl.configuration(intArrayOf(1, 1, 1, 1, 0, 1))!!
        assertEquals(MachinePortSide.entries.toSet() - MachinePortSide.TOP, Mekanism21.ports(block("pigment_mixer"), ports).configurableSides)
        assertSame(ports, Mekanism21.ports(block("crusher"), ports))
    }

    @Test
    fun `tool modes by release`() {
        fun modes(release: NeoForgeRelease) = MekanismItemModes.of(release).single { it.item == block("configurator") }
        assertSame(MekanismItemModes.CONFIGURATOR, modes(NeoForgeRelease.V20_4))
        assertSame(MekanismItemModes.CONFIGURATOR_21, modes(NeoForgeRelease.V21_1))
        assertEquals(MekanismItemModes.ALL.size, MekanismItemModes.of(NeoForgeRelease.V21_1).size)
    }
}
