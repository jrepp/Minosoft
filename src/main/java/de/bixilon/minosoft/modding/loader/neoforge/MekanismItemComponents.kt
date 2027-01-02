/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.stack.components.ExternalItemComponents
import de.bixilon.minosoft.data.container.stack.components.ItemComponents
import de.bixilon.minosoft.modding.loader.neoforge.Mekanism21.Attachment
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.protocol.protocol.buffers.NetworkVarLong
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer

/** Item data of Mekanism 10.7, which replaced the NBT of 10.5. */
object MekanismItemComponents {
    private const val MAX_ENTRIES = 4096
    private const val STABILIZED_CHUNKS = 25

    data class Stack(val id: ResourceLocation, val amount: Long)

    /** The number of options that a module sends. They are named, but not counted. */
    private val MODULE_OPTIONS = mapOf(
        "energy_unit" to 1, "color_modulation_unit" to 2, "laser_dissipation_unit" to 1, "radiation_shielding_unit" to 1,
        "excavation_escalation_unit" to 4, "attack_amplification_unit" to 3, "farming_unit" to 2, "shearing_unit" to 1,
        "silk_touch_unit" to 1, "fortune_unit" to 1, "blasting_unit" to 4, "vein_mining_unit" to 5, "teleportation_unit" to 2,
        "electrolytic_breathing_unit" to 2, "inhalation_purification_unit" to 4, "vision_enhancement_unit" to 3, "nutritional_injection_unit" to 2,
        "dosimeter_unit" to 2, "geiger_unit" to 2, "jetpack_unit" to 6, "charge_distribution_unit" to 3, "gravitational_modulating_unit" to 4, "elytra_unit" to 2,
        "locomotive_boosting_unit" to 3, "gyroscopic_stabilization_unit" to 1, "hydrostatic_repulsor_unit" to 1, "motorized_servo_unit" to 1,
        "hydraulic_propulsion_unit" to 3, "magnetic_attraction_unit" to 3, "frost_walker_unit" to 1, "soul_surfer_unit" to 1,
        "solar_recharging_unit" to 1, "geothermal_generator_unit" to 1, // of the generators
    )

    fun register(owner: String): AutoCloseable = ExternalItemComponents.registry.register(owner) { type, buffer ->
        when (type.namespace) {
            "mekanism" -> buffer.read(type.path)
            "mekanismgenerators" -> buffer.readGenerators(type.path)
            else -> null
        }
    }

    /** Null for an unknown name */
    private fun PlayInByteBuffer.read(name: String): Any? {
        when (name) {
            "energy" -> return Attachment("mekanism:energy_containers", list { NetworkVarLong.read(this) }.mapIndexed { index, joules -> mapOf("Container" to index, "stored" to joules.toString()) })
            "fluids" -> return Attachment("mekanism:fluid_tanks", list { fluid() }.mapIndexed { index, fluid ->
                if (fluid == null) mapOf("Tank" to index) else mapOf("Tank" to index, "stored" to mapOf("FluidName" to fluid.id.toString(), "Amount" to fluid.amount))
            })
            "disassembler_mode", "configurator_mode", "flamethrower_mode", "free_runner_mode", "jetpack_mode" -> return Attachment("mekanism:$name", readVarInt())
            "scuba_tank_mode", "electric_bow_mode" -> return Attachment("mekanism:$name", readBoolean())
            "robit_skin" -> return Attachment("mekanism:$name", readResourceLocation().toString())
            "side_config" -> return Attachment("mekanism:$name", list { readVarInt() to sides() }.associate { (type, sides) -> Mekanism21.configKey(type) to sides })
            "chemicals" -> list { chemical() }
            "module_container" -> { list { module() }; list { readVarInt(); readVarInt() }; readBoolean() }
            "items", "qio_dashboard" -> list { readItemStack() }
            "heat_data" -> list { optional { readDouble() }; readDouble() }
            "edit_mode", "dump_mode", "secondary_dump_mode",
            "redstone_control", "redstone_output", "color", "security", "radius", "min_y", "max_y", "delay", "replace_stack" -> readVarInt()
            "default_manually_selected", "bucket_mode", "rotary_mode", "auto", "sorting", "eject", "pull", "round_robin",
            "single", "fuzzy", "silk_touch", "inverse", "inverse_replace", "from_recipe", "insert_into_frequency" -> readBoolean()
            "min_threshold", "max_threshold", "energy_usage", "long_amount" -> NetworkVarLong.read(this)
            "overflow" -> list { readItemStack(); readVarInt() }
            "item_target" -> optional { readItemStack() }
            "lock" -> readItemStack()
            "drive_metadata" -> { NetworkVarLong.read(this); readVarInt() }
            "drive_contents" -> list { readUUID(); NetworkVarLong.read(this) }
            "stabilzer_chunks" -> { // the name has this typo
                require(readVarInt() == STABILIZED_CHUNKS) { "Invalid stabilized chunks." }
                readByteArray(STABILIZED_CHUNKS)
            }
            "robit_name", "configuration_data" -> BoundedNetworkNbt.read(this)
            "storage_id", "owner" -> readUUID()
            "formula" -> { list { readItemStack() }; readBoolean() }
            "block_data" -> { readVarInt(); optional { BoundedNetworkNbt.read(this) } }
            "ejector" -> { list { color() }; readBoolean(); color() }
            "upgrades" -> { list { readVarInt(); readVarInt() }; readItemStack(); readItemStack() }
            "filters" -> list { filter() }
            "teleporter_frequency", "inventory_frequency", "qio_frequency" -> optional { readString(); readVarInt(); optional { readUUID() } }
            else -> return null
        }
        return Unit
    }

    private fun PlayInByteBuffer.readGenerators(name: String): Any? {
        when (name) {
            "fission_logic", "fusion_logic" -> readVarInt()
            "active_cooled" -> readBoolean()
            else -> return null
        }
        return Unit
    }

    private fun PlayInByteBuffer.sides(): IntArray {
        val sides = IntArray(6)
        for ((side, type) in list { readVarInt() to readVarInt() }) sides[side] = type
        readBoolean() // ejecting
        return sides
    }

    private fun PlayInByteBuffer.module() {
        val id = readVarInt()
        val name = requireNotNull(session.registries.remoteRegistryIds?.resources?.get("mekanism:module")?.get(id)) { "Unknown Mekanism module: $id" }
        val installed = readVarInt()
        var options = requireNotNull(MODULE_OPTIONS[name.path]) { "Unsupported Mekanism module: $name" }
        if (name.path == "hydrostatic_repulsor_unit" && installed >= 4) options++
        for (index in 0 until options) {
            readResourceLocation()
            if (name.path == "color_modulation_unit" && index == 1) readInt() else readVarInt() // a flag or the number of a choice
        }
    }

    private fun PlayInByteBuffer.filter() {
        val type = readVarInt()
        readBoolean() // enabled
        when (type) {
            0, 1, 2 -> { // digital miner: stack, mod, tag
                readVarInt(); readBoolean()
                if (type == 0) readItemStack() else readString()
            }
            3, 4, 5 -> { // logistical sorter
                readBoolean(); readBoolean(); readVarInt(); readVarInt(); color()
                if (type == 3) { readItemStack(); readBoolean() } else readString()
            }
            6 -> { optional { readResourceLocation() }; readVarInt(); readBoolean() } // oredictionificator
            7 -> { readItemStack(); readBoolean() } // QIO
            8, 9 -> readString()
            else -> throw IllegalArgumentException("Unknown Mekanism filter: $type")
        }
    }

    private fun PlayInByteBuffer.color() = optional { readVarInt() }

    /** Null if it is empty */
    fun PlayInByteBuffer.chemical(): Stack? {
        val amount = NetworkVarLong.read(this)
        return if (amount <= 0) null else Stack(name("mekanism:chemical", readVarInt()), amount)
    }

    /** Null if it is empty. Data of the fluid is read, but not kept. */
    fun PlayInByteBuffer.fluid(): Stack? {
        val amount = readVarInt()
        if (amount <= 0) return null
        val id = name("minecraft:fluid", readVarInt())
        // The item does not matter, fluids have the same components.
        ItemComponents.read(this, session.registries.item[ResourceLocation.of("minecraft:stone")]!!, 1, readVarInt(), readVarInt())
        return Stack(id, amount.toLong())
    }

    fun PlayInByteBuffer.name(registry: String, id: Int): ResourceLocation =
        requireNotNull(session.registries.remoteRegistryIds?.resources?.get(registry)?.get(id)) { "Unknown id in $registry: $id" }

    fun <T> PlayInByteBuffer.list(read: () -> T): List<T> {
        val count = readVarInt()
        require(count in 0..MAX_ENTRIES) { "Invalid list size: $count" }
        return List(count) { read() }
    }

    private inline fun PlayInByteBuffer.optional(read: () -> Unit) {
        if (readBoolean()) read()
    }
}
