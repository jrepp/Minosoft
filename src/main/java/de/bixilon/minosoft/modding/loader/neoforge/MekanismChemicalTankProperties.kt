/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineChemicalState
import de.bixilon.minosoft.data.container.machine.MachineResourceDisposalMode
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.loader.neoforge.MekanismMachinePropertyState.Kind
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Four original chemical families share one physical store; only one can be nonempty. */
internal class MekanismChemicalTankProperties(private val capacity: Long, registries: Map<String,Map<Int,ResourceLocation>>, private val creative: Boolean) : MekanismMachineProperties {
    private val domains = if("mekanism:chemical" in registries) listOf("mekanism:chemical") else listOf("mekanism:gas","mekanism:infuse_type","mekanism:pigment","mekanism:slurry")
    private val kinds = if(domains.size==1) listOf(Kind.CHEMICAL) else listOf(Kind.GAS,Kind.INFUSION,Kind.PIGMENT,Kind.SLURRY)
    private val disposalIndex = 3 + kinds.size
    private val state = MekanismMachinePropertyState(listOf(Kind.ACCESS,Kind.INTEGER,Kind.REDSTONE)+kinds+Kind.INTEGER,
        gasRegistry = registries.getValue(domains[0]),infusionRegistry = registries[domains.getOrNull(1)].orEmpty(),pigmentRegistry = registries[domains.getOrNull(2)].orEmpty(),slurryRegistry = registries[domains.getOrNull(3)].orEmpty(),
        gasCapacity = capacity,infusionCapacity = capacity,pigmentCapacity = capacity,slurryCapacity = capacity)
    init { require(capacity > 0L) }
    override fun trackEjection(definition: MekanismEjectionDefinition): Boolean = state.trackEjection(definition)
    override fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot? = state.update(buffer) { revision,values ->
        require(values.number(1) in 0..2)
        val disposal = when(values.number(disposalIndex)) { 0L -> MachineResourceDisposalMode.RETAIN;1L -> MachineResourceDisposalMode.EXCESS;2L -> MachineResourceDisposalMode.ALL;else -> throw IllegalArgumentException("Invalid chemical disposal policy") }
        val chemicals = domains.mapIndexed { index,domain ->
            val stored = values.chemical(3 + index)
            MachineChemicalState(domain.substringAfter(':'),ResourceLocation.of(domain),stored?.id,stored?.amount ?: 0L,capacity)
        }
        require(chemicals.count { it.amount > 0L } <= 1) { "Merged chemical store contains incompatible families" }
        MachineScreenSnapshot(revision,chemicals = chemicals,access = values.access(0),redstoneMode = MekanismRedstoneControl.mode(values.number(2)),
            resourceDisposalMode = if(creative) null else disposal,properties = mapOf("security_mode" to values.number(1),"redstone_mode" to values.number(2),"disposal_mode" to values.number(disposalIndex)))
    }
}
