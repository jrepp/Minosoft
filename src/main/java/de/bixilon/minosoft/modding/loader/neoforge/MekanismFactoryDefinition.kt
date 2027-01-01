/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineLayout
import de.bixilon.minosoft.data.container.machine.MachineSlot
import de.bixilon.minosoft.data.container.machine.MachineProcessPlacement
import de.bixilon.minosoft.data.registries.identified.ResourceLocation

/** Pinned factory construction: two hidden upgrade slots, interleaved lanes, optional shared input, energy last. */
internal class MekanismFactoryDefinition private constructor(val processes: Int, val type: String) {
    val gas = type in setOf("compressing", "purifying", "injecting")
    val infusion = type == "infusing"
    val chemical = gas || infusion
    val sawmill = type == "sawing"
    val extraInput = chemical || type == "combining"
    val errors = listOf("not_enough_energy", "not_enough_input") +
        (if (extraInput) listOf("not_enough_secondary_input") else emptyList()) +
        "not_enough_output_space" + (if (sawmill) listOf("not_enough_secondary_output_space") else emptyList()) +
        "input_does_not_produce_output"
    val layout: MachineLayout

    init {
        val slots = ArrayList<MachineSlot>()
        val placements = ArrayList<MachineProcessPlacement>()
        val firstX = when (processes) { 3 -> 55; 5 -> 35; 7 -> 29; else -> 27 }
        val step = when (processes) { 3 -> 38; 5 -> 26; else -> 19 }
        repeat(processes) { index ->
            val x = firstX + index * step
            placements += MachineProcessPlacement("process_$index", x, 53)
            slots += MachineSlot(2 + slots.size, x, 31)
            slots += MachineSlot(2 + slots.size, x, 75, insertable = false)
            if (sawmill) slots += MachineSlot(2 + slots.size, x, 95, insertable = false)
        }
        if (extraInput) slots += MachineSlot(2 + slots.size, 7, 75)
        slots += MachineSlot(2 + slots.size, 7, 31)
        // Leave room below outputs for the shared energy gauge and inventory label.
        val inventoryY = if (sawmill) 143 else 123
        layout = MachineLayout(2 + slots.size, slots, panelWidth = if (processes == 9) 212 else 176,
            panelHeight = inventoryY + 84, inventoryX = if (processes == 9) 26 else 8,
            inventoryY = inventoryY, processes = placements)
    }

    companion object {
        val MENU = ResourceLocation.of("mekanism:factory")
        val DEFINITIONS: Map<ResourceLocation, MekanismFactoryDefinition> = buildMap {
            for ((tier, processes) in listOf("basic" to 3, "advanced" to 5, "elite" to 7, "ultimate" to 9)) {
                for (type in listOf("smelting", "enriching", "crushing", "compressing", "combining", "purifying", "injecting", "infusing", "sawing")) {
                    put(ResourceLocation.of("mekanism:${tier}_${type}_factory"), MekanismFactoryDefinition(processes, type))
                }
            }
        }
    }
}
