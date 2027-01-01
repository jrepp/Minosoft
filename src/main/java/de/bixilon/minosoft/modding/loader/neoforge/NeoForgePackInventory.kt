/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.modding.api.ExternalModDescriptor
import de.bixilon.minosoft.modding.api.ModAvailability
import de.bixilon.minosoft.modding.api.ModInventoryEntry

/** Explicit per-module capabilities for the pinned reference lane, without promoting partial adaptation to full support. */
internal object NeoForgePackInventory {
    fun entry(mod: ExternalModDescriptor): ModInventoryEntry {
        val version = if (mod.id == "immersiveengineering") mod.version else "10.5.20.41"
        val notes = when (mod.id) {
            "immersiveengineering" -> listOf(
                "Pinned static OBJ, configurable-side, composite and static split geometry are adapted; dynamic models and formed multiblocks remain incomplete.",
                "Original recipes, session energy conversion and structure templates normalize into shared descriptions through the matching reference authority.",
                "Ordinary wooden and reinforced crate storage uses native container slots; crate renaming and specialized machine menus remain unqualified.",
                "Wires, local energy execution, specialized items and formation gameplay remain unavailable or unqualified.",
            )
            "mekanismgenerators" -> listOf(
                "Solar, Advanced Solar, Wind, Heat, Gas-Burning and Bio-Generator storage, reported rates, charging and fuel/thermal state use native machine screens.",
                "Muffling upgrade insertion, counts and one/all removal are adapted; looping sound parity remains unqualified.",
                "Wind item/world body and rotor animation are adapted; other generators and exact lighting parity remain unavailable.",
            )
            else -> listOf(
                "Twenty-three single processors, all 36 factory variants and all five energy cube menus are adapted. Fuelwood and Resistive Heaters expose native thermal/fuel state and exact adjustable electrical demand. Electric Pump exposes its fluid buffer, resource selection, activity and speed/energy/filter upgrades. Fluidic Plenisher exposes its fluid buffer, traversal phase, activity and speed/energy upgrades.",
                "Optional matching-source snapshots add default-stack food recipes to the native catalog. Combiner dual inputs and Nutritional Liquifier food/fluid state are adapted. Pigment Extractor, Pigment Mixer and Painting Machine use native pigment state and controls. Rotary conversion direction and PRC variable recipes are adapted.",
                "Dissolution, Washer and Crystallizer merged chemical/fluid state, routing, ejection and upgrades use native screens; Oxidizer/Infuser use native gas state. Five fluid tank tiers expose container transfer and equipment slots.",
                "Storage, charging, item outputs, infusion/gas contents, parallel progress, sorting and supported machine upgrade controls use native screens.",
                "Redstone modes, cube energy ports and processor/factory energy, item and declared fluid/chemical side controls are adapted; acknowledged processor/factory item and Separator gas ejection controls are adapted. All five chemical tank tiers expose typed merged storage, routing/ejection and noncreative disposal controls; Owner-only local access modes, effective owner policies and Security Desk policy/trust controls use native screens; Additional machine menus remain unavailable.",
                "Solar Neutron Activator exposes sunlight-driven chemical processing without electrical storage or upgrades. Isotopic Centrifuge exposes powered gas conversion, measured energy use and speed/energy/muffling upgrades. Both expose gas/item routing with fixed-disabled top ports.",
                "QIO Drive Array exposes twelve drive slots, named frequency selection, capacities and owner color/delete controls. QIO world models expose frequency colors and Adapter emission. Robit item skins and Allay geometry follow validated server declarations. Energy cube, fluid tank, transmitter, gear, disassembler and Meka-Tool item presentation is partially adapted; full tool/module behavior, equipped gear and rendering parity remain incomplete.",
            )
        }
        return ModInventoryEntry(mod.id, mod.name, version, ModAvailability.PARTIAL, notes + "Use the matching pinned 1.20.4 NeoForge reference authority; combined Fabric/NeoForge execution is unavailable.")
    }
}
