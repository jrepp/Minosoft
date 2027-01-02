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

/** Exact fluid/gas/infusion config families, normalized before host presentation or command dispatch. */
internal object MekanismMaterialPorts {
    val FLUID = ResourceLocation.of("minecraft:fluid")
    val GAS = ResourceLocation.of("mekanism:gas")
    val PIGMENT = ResourceLocation.of("mekanism:pigment")
    val SLURRY = ResourceLocation.of("mekanism:slurry")
    val INFUSION = ResourceLocation.of("mekanism:infuse_type")
    data class Definition(val domain: ResourceLocation,val transmission: Int,val kind: MachinePortKind,val allowed: Set<Int>,private val bidirectional: Set<Int> = emptySet(), private val configurableSides: Set<de.bixilon.minosoft.data.container.machine.MachinePortSide> = de.bixilon.minosoft.data.container.machine.MachinePortSide.entries.toSet()) {
        init {require(bidirectional.all {it!=0 && it in allowed})}
        val key = "config$transmission"
        fun decode(data: IntArray): MachinePortConfiguration? {
            require(data.size <= 6 && data.all { it in allowed }) { "Unsupported material port policy" }
            if(data.size != 6) return null
            val modes = data.map { if(it in bidirectional) MachinePortMode.BIDIRECTIONAL else when(it) { 0 -> MachinePortMode.DISABLED;1,2,3 -> MachinePortMode.INPUT;4,5,6 -> MachinePortMode.OUTPUT;7 -> MachinePortMode.BIDIRECTIONAL;else -> error("Unsupported material route") } }
            val roles = data.map { when(it) { 0 -> MachinePortRole.GENERAL;1 -> MachinePortRole.INPUT;2 -> MachinePortRole.PRIMARY_INPUT;3 -> MachinePortRole.SECONDARY_INPUT;4 -> MachinePortRole.OUTPUT;5 -> MachinePortRole.PRIMARY_OUTPUT;6 -> MachinePortRole.SECONDARY_OUTPUT;7 -> MachinePortRole.COMBINED;else -> error("Unsupported material route") } }
            return MachinePortConfiguration(domain,modes,kind,roles,configurableSides)
        }
    }
    private val fluidInput = Definition(FLUID,1,MachinePortKind.FLUID,setOf(0,1))
    private val gasOutput = Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,4))
    private val gasMixing = Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,2,3,4,7))
    private val gasInput = Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,1))
    private val gasBidirectional = Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,1,4,7))
    private val gasOutputs = Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,5,6))
    private val infusion = Definition(INFUSION,3,MachinePortKind.CHEMICAL,setOf(0,1,4,7))
    /** @param merged if all chemicals are configured together, as since 10.7 */
    fun definitions(block: ResourceLocation, merged: Boolean): List<Definition> {
        val definitions = definitions(block)
        val chemicals = definitions.filter { it.kind == MachinePortKind.CHEMICAL }
        if (!merged || chemicals.isEmpty()) return definitions
        val chemical = chemicals.first().copy(domain = Mekanism21.CHEMICAL, transmission = GAS_TRANSMISSION, allowed = chemicals.flatMapTo(hashSetOf()) { it.allowed })
        return definitions.mapNotNull { if (it == chemicals.first()) chemical else it.takeIf { it.kind != MachinePortKind.CHEMICAL } }
    }

    fun definitions(block: ResourceLocation): List<Definition> {
        val factory = MekanismFactoryDefinition.DEFINITIONS[block]
        return when {
            block in NeoForgeMachineAdapter.CHEMICAL_TANK_BLOCKS -> listOf(gasBidirectional,infusion,
                Definition(PIGMENT,4,MachinePortKind.CHEMICAL,setOf(0,1,4,7)),Definition(SLURRY,5,MachinePortKind.CHEMICAL,setOf(0,1,4,7)))
            block == NeoForgeMachineAdapter.CENTRIFUGE -> listOf(Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,1,4,7),setOf(1),MekanismItemPorts.NON_TOP_SIDES))
            block == NeoForgeMachineAdapter.SOLAR_ACTIVATOR -> listOf(Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,1,4,7),setOf(1),MekanismItemPorts.NON_TOP_SIDES))
            block == NeoForgeMachineAdapter.LIQUIFIER -> listOf(Definition(FLUID,1,MachinePortKind.FLUID,setOf(0,4)))
            block == NeoForgeMachineAdapter.PIGMENT_EXTRACTOR -> listOf(Definition(PIGMENT,4,MachinePortKind.CHEMICAL,setOf(0,4)))
            block == NeoForgeMachineAdapter.PIGMENT_MIXER -> listOf(Definition(PIGMENT,4,MachinePortKind.CHEMICAL,setOf(0,2,3,4,7)))
            block == NeoForgeMachineAdapter.PAINTING -> listOf(Definition(PIGMENT,4,MachinePortKind.CHEMICAL,setOf(0,1)))
            block == NeoForgeMachineAdapter.ROTARY -> listOf(Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,1,4,7),setOf(1,4,7)),Definition(FLUID,1,MachinePortKind.FLUID,setOf(0,1,4,7),setOf(1,4,7)))
            block == NeoForgeMachineAdapter.REACTION -> listOf(Definition(GAS,2,MachinePortKind.CHEMICAL,setOf(0,1,4,7),setOf(1)),fluidInput)
            block == NeoForgeMachineAdapter.DISSOLUTION -> listOf(gasBidirectional,Definition(INFUSION,3,MachinePortKind.CHEMICAL,setOf(0,4)),Definition(PIGMENT,4,MachinePortKind.CHEMICAL,setOf(0,4)),Definition(SLURRY,5,MachinePortKind.CHEMICAL,setOf(0,4)))
            block == NeoForgeMachineAdapter.WASHER -> listOf(Definition(SLURRY,5,MachinePortKind.CHEMICAL,setOf(0,1,4,7)),fluidInput)
            block == NeoForgeMachineAdapter.CRYSTALLIZER -> listOf(gasInput,Definition(INFUSION,3,MachinePortKind.CHEMICAL,setOf(0,1)),Definition(PIGMENT,4,MachinePortKind.CHEMICAL,setOf(0,1)),Definition(SLURRY,5,MachinePortKind.CHEMICAL,setOf(0,1)))
            block == NeoForgeMachineAdapter.OXIDIZER -> listOf(gasOutput)
            block == NeoForgeMachineAdapter.CHEMICAL_INFUSER -> listOf(gasMixing)
            block == NeoForgeMachineAdapter.SEPARATOR -> listOf(fluidInput,gasOutputs)
            block == NeoForgeMachineAdapter.INFUSER || factory?.infusion == true -> listOf(infusion)
            block.path == "osmium_compressor" && block.namespace == "mekanism" || factory?.type == "compressing" -> listOf(gasBidirectional)
            block in NeoForgeMachineAdapter.GAS_MACHINES || factory?.gas == true -> listOf(gasInput)
            else -> emptyList()
        }
    }
    private const val GAS_TRANSMISSION = 2
    fun transmission(domain: ResourceLocation): Int? = when(domain) { Mekanism21.CHEMICAL -> GAS_TRANSMISSION; FLUID -> 1;GAS -> 2;INFUSION -> 3;PIGMENT -> 4;SLURRY -> 5;else -> null }
    fun encode(config: MachinePortConfiguration): IntArray = config.roles.mapIndexed { index,role ->
        if(config.modes[index] == MachinePortMode.DISABLED) 0 else when(role) {
            MachinePortRole.INPUT -> 1;MachinePortRole.PRIMARY_INPUT -> 2;MachinePortRole.SECONDARY_INPUT -> 3;MachinePortRole.OUTPUT -> 4
            MachinePortRole.PRIMARY_OUTPUT -> 5;MachinePortRole.SECONDARY_OUTPUT -> 6;MachinePortRole.COMBINED -> 7
            else -> error("Unsupported native material route")
        }
    }.toIntArray()
}
