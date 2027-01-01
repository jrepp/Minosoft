/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration
import de.bixilon.minosoft.data.container.machine.MachinePortKind
import de.bixilon.minosoft.data.container.machine.MachinePortMode
import de.bixilon.minosoft.data.container.machine.MachinePortRole
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Source ITEM DataType ends here, preserving route purpose independently of slot access permission. */
internal object MekanismItemPorts {
    val NON_TOP_SIDES = java.util.Set.copyOf(de.bixilon.minosoft.data.container.machine.MachinePortSide.entries.filter { it != de.bixilon.minosoft.data.container.machine.MachinePortSide.TOP })
    val DOMAIN = ResourceLocation.of("minecraft:item")
    fun configuration(block: ResourceLocation, data: IntArray): MachinePortConfiguration? {
        require(data.size <= 6)
        val storage = block in NeoForgeMachineAdapter.CHEMICAL_TANK_BLOCKS
        val mixing = block == NeoForgeMachineAdapter.CHEMICAL_INFUSER || block == NeoForgeMachineAdapter.PIGMENT_MIXER
        val separator = block == NeoForgeMachineAdapter.SEPARATOR
        val extra = block == NeoForgeMachineAdapter.COMBINER || block == NeoForgeMachineAdapter.PAINTING || block == NeoForgeMachineAdapter.DISSOLUTION || block == NeoForgeMachineAdapter.INFUSER || block in NeoForgeMachineAdapter.GAS_MACHINES ||
            MekanismFactoryDefinition.DEFINITIONS[block]?.extraInput == true
        val allowed = if(block == NeoForgeMachineAdapter.SOLAR_ACTIVATOR) setOf(0,1,4,7) else if(mixing) setOf(0,2,3,4,7,8) else if(storage) setOf(0,1,4,7) else if(separator) setOf(0,1,5,6,7,8) else if(extra) setOf(0,1,4,7,8,9) else setOf(0,1,4,7,8)
        require(data.all { it in allowed }) { "Unsupported item route for this processor" }
        if(data.size != 6) return null
        val modes = data.map { when {
            it == 0 -> MachinePortMode.DISABLED
            mixing || block == NeoForgeMachineAdapter.ROTARY || block == NeoForgeMachineAdapter.WASHER || separator || storage || it in 7..9 -> MachinePortMode.BIDIRECTIONAL
            it == 1 -> MachinePortMode.INPUT
            else -> MachinePortMode.OUTPUT
        } }
        val roles = data.map { when(it) {
            0 -> MachinePortRole.GENERAL;1 -> MachinePortRole.INPUT;2 -> MachinePortRole.PRIMARY_INPUT;3 -> MachinePortRole.SECONDARY_INPUT;4 -> MachinePortRole.OUTPUT
            5 -> MachinePortRole.PRIMARY_OUTPUT;6 -> MachinePortRole.SECONDARY_OUTPUT
            7 -> MachinePortRole.COMBINED;8 -> MachinePortRole.POWER_ITEM;9 -> MachinePortRole.AUXILIARY
            else -> error("Unsupported item route")
        } }
        return MachinePortConfiguration(DOMAIN,modes,MachinePortKind.ITEM,roles,if(block == NeoForgeMachineAdapter.SOLAR_ACTIVATOR || block == NeoForgeMachineAdapter.CENTRIFUGE) NON_TOP_SIDES else de.bixilon.minosoft.data.container.machine.MachinePortSide.entries.toSet())
    }
    fun encode(config: MachinePortConfiguration): IntArray = config.roles.mapIndexed { index,role ->
        if(config.modes[index] == MachinePortMode.DISABLED) 0 else when(role) {
            MachinePortRole.INPUT -> 1;MachinePortRole.PRIMARY_INPUT -> 2;MachinePortRole.SECONDARY_INPUT -> 3;MachinePortRole.OUTPUT -> 4
            MachinePortRole.PRIMARY_OUTPUT -> 5;MachinePortRole.SECONDARY_OUTPUT -> 6
            MachinePortRole.COMBINED -> 7;MachinePortRole.POWER_ITEM -> 8;MachinePortRole.AUXILIARY -> 9
            else -> error("Unsupported native item route")
        }
    }.toIntArray()
}
