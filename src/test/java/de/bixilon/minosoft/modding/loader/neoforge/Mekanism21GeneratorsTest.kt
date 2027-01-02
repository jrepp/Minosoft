/*
 * Minosoft
 * Copyright (C) 2027 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Config files and fuels of the generators in 10.7, which has other files than 10.5. */
class Mekanism21GeneratorsTest {
    private val storage = "solarGenerator = 96000\nadvancedSolarGenerator = 200000\n"

    @Test
    fun `energies are whole Joules`() {
        assertEquals(960_000_000L, MekanismGeneratorConfigurations.solarCapacity(storage.toByteArray()))
        assertEquals(2_000_000_000L.toBigInteger(), MekanismGeneratorConfigurations.advancedSolarCapacity(storage.toByteArray()))
        for (value in listOf("\"96000\"", "96000.0", "-1", "0", "9223372036854775807")) {
            assertThrows<Exception>(value) { MekanismGeneratorConfigurations.solarCapacity("solarGenerator = $value".toByteArray()) }
        }
    }

    /** Jackson before 2.23 dropped digits of numbers this long. */
    @Test
    fun `largest capacity`() {
        val config = listOf("basic", "advanced", "elite", "ultimate", "creative").joinToString("\n", "[energy_cubes]\n") { "${it}Capacity = ${Long.MAX_VALUE}\n${it}Output = 1000000000000000000" }
        val tier = MekanismEnergyCubeConfigurations.decode(config.toByteArray()).getValue("creative")
        assertEquals(Long.MAX_VALUE.toBigInteger() * 10_000.toBigInteger(), tier.capacity)
        assertEquals(1_000_000_000_000_000_000L.toBigInteger() * 10_000.toBigInteger(), tier.output)
    }

    @Test
    fun `settings without an outer section`() {
        assertEquals(18_000L, MekanismGasGeneratorConfigurations.fuelCapacity("[gas_generator]\ntankCapacity = 18000\n".toByteArray()))
        assertEquals(emptySet(), MekanismGeneratorConfigurations.windBlacklist("[wind_generator]\ngenerationMin = 60\n".toByteArray()))
        assertNull(MekanismGasGeneratorConfigurations.energyCapacity("[energy_conversion]\nmaxEnergyPerSteam = 10\n".toByteArray()), "it is in the data map")
    }

    private fun fuels(registry: String = "mekanism:chemical", map: String = "mekanism:chemical_attribute_fuel", vararg fuels: Pair<String, String>) = OutByteBuffer().apply {
        writeString(registry); writeVarInt(1); writeString(map); writeVarInt(fuels.size)
        for ((chemical, fuel) in fuels) { writeString(chemical); writeString(fuel) }
    }.toArray()

    @Test
    fun `fuels of the data map`() {
        val decoded = Mekanism21Fuels.decode(fuels(fuels = arrayOf("mekanism:hydrogen" to """{"burn_time":1,"energy":200}""", "mekanism:ethene" to """{"burn_time":40,"energy":705}""")))
        assertEquals(mapOf(Mekanism21Fuels.HYDROGEN to 200.toBigInteger(), ResourceLocation.of("mekanism:ethene") to 28_200.toBigInteger()), decoded)
    }

    @Test
    fun `invalid fuels reject`() {
        val hydrogen = "mekanism:hydrogen" to """{"burn_time":1,"energy":200}"""
        val invalid = mapOf(
            "other registry" to fuels(registry = "minecraft:item"),
            "other map" to fuels(map = "mekanism:chemical_solid_tag"),
            "twice" to fuels(fuels = arrayOf(hydrogen, hydrogen)),
            "no time" to fuels(fuels = arrayOf("mekanism:hydrogen" to """{"energy":200}""")),
            "no energy" to fuels(fuels = arrayOf("mekanism:hydrogen" to """{"burn_time":1,"energy":0}""")),
            "trailing" to fuels(fuels = arrayOf(hydrogen)) + 0,
        )
        for ((name, bytes) in invalid) assertThrows<IllegalArgumentException>(name) { Mekanism21Fuels.decode(bytes) }
    }
}
