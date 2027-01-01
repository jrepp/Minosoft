/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import com.fasterxml.jackson.databind.json.JsonMapper
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile

class MekanismBlockMiningIntegrationTest {
    @Test
    fun `pinned adapted blocks publish constructor hardness and retain original tool tags`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact two-module pack"))
        val target = NeoForgePackPreflight.inspect(root)
        val selected = target.content.content.filter { it.mining != null }
        assertEquals(selected.size, 88)
        assertEquals(selected.map { it.id }.toSet(), expectedMachineBlocks)
        for (source in target.sources) ZipFile(source.path.toFile()).use { zip ->
            fun tags(name: String): Set<String> {
                val entry = zip.getEntry("data/minecraft/tags/blocks/$name.json") ?: return emptySet()
                val bytes = zip.getInputStream(entry).use { it.readNBytes(65_537) }
                require(bytes.size<=65_536)
                return JsonMapper.builder().build().readTree(bytes).path("values").map { it.asText() }.toSet()
            }
            val mineable = tags("mineable/pickaxe")
            val higherTier = listOf("needs_stone_tool","needs_iron_tool","needs_diamond_tool").flatMap(::tags).toSet()
            val mod = source.artifact.mods.single().id
            for (definition in selected.filter { it.id.substringBefore(':')==mod }) {
                val mining = requireNotNull(definition.mining)
                assertTrue(mining.requiresCorrectToolForDrops)
                assertTrue(definition.id in mineable,"${definition.id} must use upstream pickaxe tag")
                assertFalse(definition.id in higherTier,"Selected source machines do not require a higher pickaxe tier")
                assertEquals(mining.hardness,if (definition.id.endsWith("_energy_cube")) 2f else 3.5f)
            }
        }
        for (id in listOf("mekanism:unrecognized_fluid_tank","test:basic_energy_cube","mekanism:unrecognized_energy_cube")) {
            assertNull(MekanismBlockMining.properties(ResourceLocation.of(id)),"Unsupported mining behavior remains unqualified")
        }
    }
}

// Independent inventory of the machine families in the two-module reference pack.
internal val expectedMachineBlocks = buildSet {
    for (tier in listOf("basic", "advanced", "elite", "ultimate", "creative")) {
        for (type in listOf("energy_cube", "chemical_tank", "fluid_tank")) add("mekanism:${tier}_$type")
        if (tier == "creative") continue
        for (type in listOf("combining", "compressing", "crushing", "enriching", "infusing", "injecting",
            "purifying", "sawing", "smelting")) add("mekanism:${tier}_${type}_factory")
    }
    for (type in listOf("chemical_crystallizer", "chemical_dissolution_chamber", "chemical_infuser",
        "chemical_injection_chamber", "chemical_oxidizer", "chemical_washer", "combiner", "crusher", "electric_pump",
        "electrolytic_separator", "energized_smelter", "enrichment_chamber", "fluidic_plenisher", "fuelwood_heater",
        "isotopic_centrifuge", "metallurgic_infuser", "nutritional_liquifier", "osmium_compressor", "painting_machine",
        "pigment_extractor", "pigment_mixer", "precision_sawmill", "pressurized_reaction_chamber", "purification_chamber",
        "qio_drive_array", "qio_exporter", "qio_importer", "resistive_heater", "rotary_condensentrator", "security_desk",
        "solar_neutron_activator")) add("mekanism:$type")
    for (type in listOf("advanced_solar", "bio", "gas_burning", "heat", "solar", "wind"))
        add("mekanismgenerators:${type}_generator")
}
