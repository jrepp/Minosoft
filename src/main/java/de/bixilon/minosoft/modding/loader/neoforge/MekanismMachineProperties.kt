/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineAccessState
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.processing.ProcessProduct
import de.bixilon.minosoft.protocol.protocol.buffers.NetworkVarLong
import java.math.BigDecimal
import java.math.RoundingMode

internal fun interface MekanismMachineProperties {
    fun update(buffer: PlayInByteBuffer): MachineScreenSnapshot?
    fun refresh(): MachineScreenSnapshot? = null
    fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean = false
    fun trackEjection(definition: MekanismEjectionDefinition): Boolean = false
}

/** Bounded source tracker decoder; a complete candidate validates before replacing accepted state. */
internal class MekanismMachinePropertyState(schema: List<Kind>, infusionRegistry: Map<Int,ResourceLocation> = emptyMap(), fluidRegistry: Map<Int,ResourceLocation> = emptyMap(), gasRegistry: Map<Int,ResourceLocation> = emptyMap(), gasCapacity: Long = 0, infusionCapacity: Long = 1000, pigmentRegistry: Map<Int,ResourceLocation> = emptyMap(), slurryRegistry: Map<Int,ResourceLocation> = emptyMap(), pigmentCapacity: Long = 0, slurryCapacity: Long = 0) {
    private companion object {
        /** 10.7 also sends if the machine is and was powered, after the redstone mode. */
        const val REDSTONE_EXTRA = 2
    }
    private val baseSize = schema.size
    private var schema = schema.toList()
    private var upgrades: MekanismUpgradeDefinition? = null
    private var upgradeStart = 0
    private var ejection: MekanismEjectionDefinition? = null
    private var ejectionStart = 0

    fun trackEjection(definition: MekanismEjectionDefinition): Boolean {
        if (ejection != null) return false
        require(schema.size + definition.domains.size <= 128)
        ejectionStart = schema.size
        schema = schema + List(definition.domains.size) { Kind.FLAG }
        ejection = definition
        return true
    }

    private fun decorate(snapshot: MachineScreenSnapshot, entries: Values): MachineScreenSnapshot {
        val secured = snapshot.properties["security_mode"]?.let { raw ->
            require(raw in 0L..2L)
            snapshot.copy(security = de.bixilon.minosoft.data.container.machine.MachineSecurityState(
                snapshot.access?.owner, snapshot.access?.ownerName.orEmpty(),
                de.bixilon.minosoft.data.container.machine.MachineAccessMode.entries[raw.toInt()]))
        } ?: snapshot
        val upgraded = upgrades?.let { secured.copy(upgrades = it.build(upgradeStart, entries)) } ?: secured
        return ejection?.let { upgraded.copy(ejection = it.build(ejectionStart, entries)) } ?: upgraded
    }

    fun trackUpgrades(definition: MekanismUpgradeDefinition): Boolean {
        if (upgrades != null) return false
        require(schema.size + definition.entries.size + 1 <= 128)
        upgradeStart = schema.size
        schema = schema + List(definition.entries.size + 1) { Kind.INTEGER }
        upgrades = definition
        return true
    }

    /** Rebuild a complete accepted source state after an independent replicated input changes. */
    fun refresh(build: (Long, Values) -> MachineScreenSnapshot): MachineScreenSnapshot? {
        if (values.size != schema.size) return null
        val next = Math.addExact(revision, 1L)
        val result = decorate(build(next, Values(values)), Values(values))
        revision = next
        return result
    }

    enum class Kind { QIO_FILTERS, QIO_FREQUENCY, QIO_PUBLIC_LIST, QIO_PRIVATE_LIST, QIO_TRUSTED_LIST, ACCESS, INTEGER, REDSTONE, FLAG, ENERGY, FIXED_DECIMAL, INFUSION, REAL, FLUID, GAS, PIGMENT, SLURRY, CHEMICAL }
    private val infusionRegistry = infusionRegistry.toMap()
    private val fluidRegistry = fluidRegistry.toMap()
    private val gasRegistry = gasRegistry.toMap()
    private val chemicalRegistries = mapOf(Kind.GAS to this.gasRegistry, Kind.INFUSION to this.infusionRegistry, Kind.PIGMENT to pigmentRegistry.toMap(), Kind.SLURRY to slurryRegistry.toMap(), Kind.CHEMICAL to this.gasRegistry)
    private val chemicalCapacities = mapOf(Kind.GAS to gasCapacity, Kind.INFUSION to infusionCapacity, Kind.PIGMENT to pigmentCapacity, Kind.SLURRY to slurryCapacity, Kind.CHEMICAL to gasCapacity)
    sealed interface Value {
        data class Filters(val value: List<de.bixilon.minosoft.data.container.machine.MachineItemFilter>) : Value
        data class Frequency(val value: de.bixilon.minosoft.data.container.machine.MachineFrequency?) : Value
        data class FrequencyList(val value: List<de.bixilon.minosoft.data.container.machine.MachineFrequency>) : Value
        data class Fluid(val resource: ProcessProduct.Resource?) : Value
        data class Real(val value: Double) : Value
        data class Chemical(val resource: ProcessProduct.Resource?) : Value
        data class Access(val value: MachineAccessState?) : Value
        data class Flag(val value: Boolean) : Value
        data class Integer(val value: Int) : Value
        data class FixedDecimal(val value: BigDecimal) : Value
    }
    class Values internal constructor(private val entries: Map<Int, Value>) {
        fun filters(index: Int)=(entries.getValue(index) as Value.Filters).value
        fun frequency(index: Int)=(entries.getValue(index) as Value.Frequency).value
        fun frequencyList(index: Int)=(entries.getValue(index) as Value.FrequencyList).value
        fun fluid(index: Int) = (entries.getValue(index) as Value.Fluid).resource
        fun real(index: Int) = (entries.getValue(index) as Value.Real).value
        fun chemical(index: Int) = (entries.getValue(index) as Value.Chemical).resource
        fun access(index: Int) = (entries.getValue(index) as Value.Access).value
        fun flag(index: Int) = (entries.getValue(index) as Value.Flag).value
        fun number(index: Int) = (entries.getValue(index) as Value.Integer).value.toLong()
        fun fixedDecimal(index: Int) = (entries.getValue(index) as Value.FixedDecimal).value.movePointRight(4).toBigIntegerExact()
        fun energyWide(index: Int) = fixedDecimal(index)
        fun energy(index: Int) = energyWide(index).longValueExact()
    }
    private var values: Map<Int, Value> = emptyMap()
    private var revision = 0L

    init {
        require(schema.size in 1..128)
        for ((kind, capacity) in chemicalCapacities) require(kind !in schema || capacity > 0L) { "Invalid chemical tank capacity" }
    }

    fun update(buffer: PlayInByteBuffer, build: (Long, Values) -> MachineScreenSnapshot): MachineScreenSnapshot? {
        val count = buffer.readVarInt()
        val merged = Mekanism21.active(buffer.session)
        val redstone = schema.indexOf(Kind.REDSTONE)
        require(count in 0..schema.size + (if (merged) REDSTONE_EXTRA else 0)) { "Invalid machine property count." }
        val candidate = values.toMutableMap()
        val seen = HashSet<Int>()
        repeat(count) {
            val type = buffer.readVarInt()
            val sent = buffer.readShort().toInt()
            require(seen.add(sent)) { "Duplicate machine property index." }
            val index = if (merged && redstone >= 0 && sent > redstone) sent - REDSTONE_EXTRA else sent
            if (merged && index <= redstone && sent > redstone) { // if it is and was powered
                require(type == 0 && buffer.readUnsignedByte() in 0..1) { "Expected boolean at $sent." }
                return@repeat
            }
            require(index in schema.indices) { "Invalid machine property index: $sent" }
            candidate[index] = when (schema[index]) {
                Kind.QIO_FILTERS -> {require(type==7);Value.Filters(MekanismQIOFilterCodec.read(buffer))}
                Kind.QIO_FREQUENCY -> {require(type==7);Value.Frequency(MekanismQIOFrequencyCodec.selected(buffer))}
                Kind.QIO_PUBLIC_LIST, Kind.QIO_PRIVATE_LIST, Kind.QIO_TRUSTED_LIST -> {
                    require(type==7)
                    val mode=when(schema[index]) {Kind.QIO_PUBLIC_LIST ->de.bixilon.minosoft.data.container.machine.MachineAccessMode.PUBLIC;Kind.QIO_PRIVATE_LIST ->de.bixilon.minosoft.data.container.machine.MachineAccessMode.PRIVATE;else ->de.bixilon.minosoft.data.container.machine.MachineAccessMode.TRUSTED}
                    Value.FrequencyList(MekanismQIOFrequencyCodec.list(buffer,mode))
                }
                Kind.ACCESS -> {
                    require(type == 7) { "Expected security record at $index." }
                    Value.Access(MekanismSecurityFrequencyCodec.read(buffer))
                }
                Kind.INTEGER, Kind.REDSTONE -> {
                    require(type == 4) { "Expected integer at $index." }
                    Value.Integer(buffer.readVarInt())
                }
                Kind.FLAG -> {
                    require(type == 0) { "Expected boolean at $index." }
                    Value.Flag(buffer.readUnsignedByte().also { require(it in 0..1) } == 1)
                }
                Kind.REAL -> {
                    require(type == 2) { "Expected thermal scalar at $index." }
                    Value.Real(buffer.readDouble().also { require(it.isFinite()) { "Non-finite thermal scalar." } })
                }
                Kind.FLUID -> {
                    val resource = when (type) {
                        9 -> if (merged) with(MekanismItemComponents) { buffer.fluid() }?.let { ProcessProduct.Resource(MekanismMaterialPorts.FLUID, it.id, it.amount) } else {
                            val present = buffer.readUnsignedByte().also { require(it in 0..1) { "Invalid fluid presence byte." } }
                            if (present == 0) null else requireNotNull(MekanismRecipeIngredients(mapOf("minecraft:fluid" to fluidRegistry),buffer).fluidStack())
                        }
                        4 -> {
                            val previous = candidate[index] as? Value.Fluid ?: throw IllegalArgumentException("Fluid amount arrived before its type.")
                            val amount = buffer.readVarInt()
                            require(amount >= 0 && (previous.resource != null || amount == 0)) { "Invalid fluid amount." }
                            if (amount == 0) null else requireNotNull(previous.resource).copy(amount = amount.toLong())
                        }
                        else -> throw IllegalArgumentException("Unsupported fluid property type: $type")
                    }
                    Value.Fluid(resource)
                }
                Kind.INFUSION, Kind.GAS, Kind.PIGMENT, Kind.SLURRY, Kind.CHEMICAL -> {
                    val kind = schema[index]
                    val registryName = when(kind) { Kind.GAS -> "mekanism:gas";Kind.INFUSION -> "mekanism:infuse_type";Kind.PIGMENT -> "mekanism:pigment";Kind.SLURRY -> "mekanism:slurry";Kind.CHEMICAL -> "mekanism:chemical";else -> error("Not chemical") }
                    val registry = chemicalRegistries.getValue(kind)
                    val capacity = chemicalCapacities.getValue(kind)
                    val fullType = when(kind) { Kind.GAS -> 10;Kind.INFUSION -> 11;Kind.PIGMENT -> 12;Kind.SLURRY -> 13;else -> 10 }.let { if (merged) 10 else it }
                    val resource = when(type) {
                        fullType -> if (merged) with(MekanismItemComponents) { buffer.chemical() }?.let { ProcessProduct.Resource(Mekanism21.CHEMICAL, it.id, it.amount) } else {
                            val present=buffer.readUnsignedByte().also { require(it in 0..1) { "Invalid chemical presence byte." } }
                            if(present==0) null else requireNotNull(MekanismRecipeIngredients(mapOf(registryName to registry),buffer).chemicalStack(registryName)) { "Present chemical is empty." }
                        }
                        5 -> {
                            val previous = candidate[index] as? Value.Chemical ?: throw IllegalArgumentException("Chemical amount arrived before its type.")
                            val amount = NetworkVarLong.read(buffer)
                            require(amount in 0L..capacity && (previous.resource!=null || amount==0L)) { "Invalid chemical amount." }
                            if(amount==0L) null else requireNotNull(previous.resource).copy(amount=amount)
                        }
                        else -> throw IllegalArgumentException("Unsupported chemical property type: $type")
                    }
                    require(resource==null || resource.amount in 1L..capacity) { "Chemical exceeds source tank capacity." }
                    Value.Chemical(resource)
                }
                Kind.ENERGY, Kind.FIXED_DECIMAL -> Value.FixedDecimal(when (type) {
                    15 -> { require(!merged) { "Unexpected fraction of energy at $index." }; MekanismFloatingLongCodec.read(buffer) }
                    5 -> { require(merged) { "Unexpected whole energy at $index." }; BigDecimal(NetworkVarLong.read(buffer)) }
                    2 -> { // a multiplier of 10.7
                        require(merged && schema[index] == Kind.FIXED_DECIMAL) { "Unexpected real number at $index." }
                        val value = buffer.readDouble()
                        require(value.isFinite() && value >= 0.0) { "Invalid multiplier at $index." }
                        BigDecimal(value).setScale(4, RoundingMode.HALF_UP)
                    }
                    6 -> {
                        val previous = (candidate[index] as? Value.FixedDecimal)?.value
                            ?: throw IllegalArgumentException("Energy fraction arrived before its whole value.")
                        val fraction = buffer.readShort().toInt()
                        require(fraction in 0..9999) { "Invalid energy fraction." }
                        previous.setScale(0, RoundingMode.DOWN).add(BigDecimal.valueOf(fraction.toLong(), 4))
                    }
                    else -> throw IllegalArgumentException("Unsupported energy property type at $index: $type")
                })
            }
        }
        require(buffer.offset == buffer.size) { "Trailing machine property bytes." }
        upgrades?.validate(upgradeStart, candidate)
        if (candidate.size != schema.size) {
            if ((upgrades != null || ejection != null) && (0 until baseSize).all(candidate::containsKey)) build(revision, Values(candidate))
            values = candidate.toMap()
            return null
        }
        val next = Math.addExact(revision, 1L)
        val snapshot = decorate(build(next, Values(candidate)), Values(candidate))
        values = candidate.toMap()
        revision = next
        return snapshot
    }
}
