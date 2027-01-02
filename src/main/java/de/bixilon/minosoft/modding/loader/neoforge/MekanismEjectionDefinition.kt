/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineEjectionState
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.energy.EnergyUnits

/** Pinned original menu subscription order and supported automatic output, distinct from side access. */
internal class MekanismEjectionDefinition private constructor(val domains: List<ResourceLocation>, private val controllable: Set<ResourceLocation>) {
    fun build(start: Int, values: MekanismMachinePropertyState.Values): MachineEjectionState =
        MachineEjectionState(domains.mapIndexedNotNull { index, domain -> if(domain in controllable) domain to values.flag(start + index) else null }.toMap())

    companion object {
        private val FAMILIES = setOf(MekanismMaterialPorts.GAS, MekanismMaterialPorts.INFUSION, MekanismMaterialPorts.PIGMENT, MekanismMaterialPorts.SLURRY)
        fun forBlock(block: ResourceLocation, merged: Boolean = false): MekanismEjectionDefinition? {
            if(block !in MekanismProcessorBlockEntity.BLOCKS) return null
            val materials = MekanismMaterialPorts.definitions(block, merged).map { it.domain }
            val storage = block in NeoForgeMachineAdapter.CHEMICAL_TANK_BLOCKS
            val domains = if(block == NeoForgeMachineAdapter.SOLAR_ACTIVATOR) listOf(MekanismMaterialPorts.GAS,MekanismItemPorts.DOMAIN) else if(storage) materials + MekanismItemPorts.DOMAIN else if(block == NeoForgeMachineAdapter.SEPARATOR) listOf(MekanismMaterialPorts.FLUID,MekanismMaterialPorts.GAS,MekanismItemPorts.DOMAIN,EnergyUnits.ELECTRICAL)
                else if(block == NeoForgeMachineAdapter.CRYSTALLIZER) listOf(MekanismItemPorts.DOMAIN,EnergyUnits.ELECTRICAL)+materials
                else if(block == NeoForgeMachineAdapter.CENTRIFUGE || block == NeoForgeMachineAdapter.PIGMENT_MIXER || block == NeoForgeMachineAdapter.CHEMICAL_INFUSER || block == NeoForgeMachineAdapter.WASHER || block == NeoForgeMachineAdapter.ROTARY) materials + listOf(MekanismItemPorts.DOMAIN,EnergyUnits.ELECTRICAL)
                else listOf(MekanismItemPorts.DOMAIN) + materials + EnergyUnits.ELECTRICAL
            val controllable = if(block == NeoForgeMachineAdapter.SOLAR_ACTIVATOR) setOf(MekanismMaterialPorts.GAS,MekanismItemPorts.DOMAIN) else if(block==NeoForgeMachineAdapter.LIQUIFIER) setOf(MekanismItemPorts.DOMAIN,MekanismMaterialPorts.FLUID) else if(block==NeoForgeMachineAdapter.PIGMENT_EXTRACTOR || block==NeoForgeMachineAdapter.PIGMENT_MIXER) setOf(MekanismItemPorts.DOMAIN,MekanismMaterialPorts.PIGMENT) else if(block == NeoForgeMachineAdapter.ROTARY) materials.toSet()+MekanismItemPorts.DOMAIN else if(block == NeoForgeMachineAdapter.REACTION) setOf(MekanismItemPorts.DOMAIN,MekanismMaterialPorts.GAS) else if(block == NeoForgeMachineAdapter.DISSOLUTION) materials.toSet()+MekanismItemPorts.DOMAIN else if(block == NeoForgeMachineAdapter.WASHER) setOf(MekanismItemPorts.DOMAIN,MekanismMaterialPorts.SLURRY) else if(storage) materials.toSet() else setOf(MekanismItemPorts.DOMAIN) + if(block == NeoForgeMachineAdapter.SEPARATOR || block == NeoForgeMachineAdapter.CENTRIFUGE || block in NeoForgeMachineAdapter.CHEMICAL_PROCESSORS) setOf(MekanismMaterialPorts.GAS) else emptySet()
            if (merged) { // one switch for all chemicals
                fun merge(domain: ResourceLocation) = if (domain in FAMILIES) Mekanism21.CHEMICAL else domain
                return MekanismEjectionDefinition(domains.map(::merge).distinct(), controllable.mapTo(hashSetOf(), ::merge))
            }
            return MekanismEjectionDefinition(domains,controllable)
        }
    }
}
