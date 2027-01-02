/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.json.JsonObject
import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.PlaySession

/**
 * Differences of Mekanism 10.7 (Minecraft 1.21.1). It tracks and stores the same things as 10.5, with other names and numbers.
 * Data is brought into the form of 10.5 here, so there is one implementation of every model and machine.
 */
internal object Mekanism21 {
    const val ATTACHMENTS = "neoforge:attachments"

    /** Gases, infusions, pigments and slurries are one registry since 10.7. */
    val CHEMICAL = ResourceLocation.of("mekanism:chemical")

    fun active(session: PlaySession) = session.version.name == NeoForgeRelease.V21_1.minecraft

    /** Item data under the name and in the form that 10.5 uses */
    data class Attachment(val name: String, val value: Any)

    fun itemData(stack: ItemStack): Map<String, Any> {
        val external = stack.components.external
        if (external.isEmpty()) return stack.nbt.nbt
        return mapOf(ATTACHMENTS to external.values.mapNotNull { it.value as? Attachment }.associate { it.name to it.value })
    }

    /** Data of a block */
    fun blockData(nbt: JsonObject): JsonObject {
        val config = nbt["component_config"]
        val fluid = nbt["fluid"] as? Map<*, *>
        val main = nbt["main"]
        if (config == null && main !is IntArray && (nbt["scale"] == null || fluid?.containsKey("FluidName") == true)) return nbt
        val result = nbt.toMutableMap()
        if (config is Map<*, *>) {
            result -= "component_config"
            result["componentConfig"] = config.entries.associate { (key, sides) -> (CONFIGS[key] ?: key.toString()) to sides }
        }
        if (main is IntArray) {
            require(main.size == 3) { "Invalid block position." }
            result["main"] = mapOf("X" to main[0], "Y" to main[1], "Z" to main[2])
        }
        if (nbt["scale"] != null && fluid?.containsKey("FluidName") != true) {
            // No fluid is sent if it is empty. The one in the valve is always the same as the one in the tank.
            val id = fluid?.get("id")
            result["fluid"] = if (id == null) emptyMap<String, Any>() else mapOf("FluidName" to id, "Amount" to (fluid["amount"] ?: 0))
            result["valve"] = if (id == null || fluid["valve"] != 1.toByte()) emptyMap<String, Any>() else mapOf("FluidName" to id, "Amount" to 1)
        }
        return result
    }

    /** The upper half of the pigment mixer takes nothing since 10.7. */
    fun ports(block: ResourceLocation, ports: MachinePortConfiguration): MachinePortConfiguration {
        if (block != NeoForgeMachineAdapter.PIGMENT_MIXER) return ports
        return MachinePortConfiguration(ports.domain, ports.modes, ports.kind, ports.roles, MekanismItemPorts.NON_TOP_SIDES)
    }

    /** By the numbers of the transmission types. Chemicals keep their 2, which were gases. */
    private val CONFIGS = mapOf("config3" to "config6", "config4" to "config7")

    fun configKey(transmission: Int) = "config$transmission".let { CONFIGS[it] ?: it }
}
