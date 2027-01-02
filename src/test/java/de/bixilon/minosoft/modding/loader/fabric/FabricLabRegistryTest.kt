/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.gui.rendering.gui.gui.screen.recipes.ingredientSearchText

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.util.json.Jackson
import de.bixilon.minosoft.data.registries.identified.SourceIdentity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FabricLabRegistryTest {
    @Test
    fun recoveredToolSpeedFollowsSourceStatsAndCurrentWear() {
        val id = ResourceLocation.of("forge_unification:stored_tconstruct_hammer")
        val alias = SourceIdentity(ResourceLocation.of("tconstruct:hammer"), "Hammer")
        val tool = requireNotNull(RecoveredMiningTool.create(id, alias))
        val stats = mutableMapOf<String, Any>("Durability" to 8, "Attack" to 2f, "AttackSpeedMultiplier" to 1f,
            "MiningSpeed" to 10f, "HarvestLevel" to 2)
        val original = mapOf("Count" to 1.toByte(), "Damage" to 2.toShort(), "id" to "tconstruct:hammer",
            "tag" to mapOf("Stats" to stats, "TinkerData" to emptyMap<String, Any>()))
        fun read(wear: Int) = tool.stats(mapOf("ContentForgeWear" to wear, "ContentForgeArchive" to original))
        assertEquals(RecoveredMiningTool.Stats(4f, 2), read(2))
        assertEquals(null, read(1))
        assertEquals(null, read(8))
        stats["Broken"] = 1.toByte()
        assertEquals(null, read(2))
        stats.remove("Broken")
        stats["MiningSpeed"] = Float.NaN
        assertEquals(null, read(2))
        assertEquals(null, RecoveredMiningTool.create(ResourceLocation.of("forge_unification:stored_archive_tconstruct_hammer"), alias))
    }

    @Test
    fun fixedShapesAcceptVisualBasesButRejectGeometryChanges() {
        val slots = listOf("0", "1", "2", "3")
        FabricLabRegistry.checkFixedProperties(emptyMap())
        FabricLabRegistry.checkFixedProperties(mapOf("base" to slots))
        assertFailsWith<IllegalArgumentException> { FabricLabRegistry.checkFixedProperties(mapOf("base" to slots.drop(1))) }
        assertFailsWith<IllegalArgumentException> { FabricLabRegistry.checkFixedProperties(mapOf("base" to slots, "facing" to listOf("north"))) }
    }

    @Test
    fun itemLabelsRequireRegisteredStorageItems() {
        fun parse(key: String, registered: String = key) = FabricLabRegistry.itemSources(Jackson.MAPPER.readTree(
            """{"items":{"$registered":1},"itemSources":{"$key":{"source":{"id":"source:hammer","name":"Hammer"}}}}"""
        ))
        val key = "forge_unification:stored_hammer"
        assertEquals("Hammer", parse(key).getValue(ResourceLocation.of(key)).name)
        assertFailsWith<IllegalArgumentException> { parse(key, "forge_unification:stored_food") }
        assertFailsWith<IllegalArgumentException> { parse("minecraft:stone") }
    }

    @Test
    fun cableVariantsKeepTheirSixWayLinkMasksWithinThePerBlockLimit() {
        fun parse(size: Int) = FabricLabRegistry.order(Jackson.MAPPER.readTree(
            (0 until size).joinToString(prefix = "[", postfix = "]") { """{"wire":"${it / 64}","links":"${it % 64}"}""" }
        ))
        assertEquals(mapOf("wire" to "6", "links" to "63"), parse(448).last())
        assertEquals(512, parse(512).size)
        assertFailsWith<IllegalArgumentException> { parse(447) }
        val oversized = (0..512).joinToString(prefix = "[", postfix = "]") { """{"index":"$it"}""" }
        assertFailsWith<IllegalArgumentException> { FabricLabRegistry.order(Jackson.MAPPER.readTree(oversized)) }
    }

    @Test
    fun ingredientIndexIncludesOriginalNamespaceLabelAndExactRuntimeKey() {
        val runtime = ResourceLocation.of("sample:recovered_legacy_a")
        val text = ingredientSearchText(runtime, ResourceLocation.of("old_pack:cut_stone"), "Carved Marble")
        for (term in listOf("@old_pack", "old_pack:cut_stone", "cut stone", "carved marble", runtime.toString())) {
            assertEquals(true, term in text)
        }
        assertEquals(true, "recovered legacy" in ingredientSearchText(runtime, runtime, null))
    }

    @Test
    fun displayIdentityIsOptionalAndRejectsInvalidNames() {
        fun source(json: String) = FabricLabRegistry.sourceIdentity(Jackson.MAPPER.readTree(json))
        assertEquals(null, source("{}"))
        val alias = requireNotNull(source("""{"source":{"id":"sample:marble","name":"Marble #2"}}"""))
        assertEquals(ResourceLocation.of("sample:marble"), alias.id)
        assertEquals("Marble #2", alias.name)
        assertFailsWith<IllegalArgumentException> { source("""{"source":{"id":"sample:marble","name":"§cAlias"}}""") }
        assertFailsWith<IllegalArgumentException> { source("""{"source":{"id":"invalid","name":"Alias"}}""") }
    }

    @Test
    fun acceptsLargeRecoveredRegistriesWithinTheLimit() {
        val nodes = Jackson.MAPPER.createObjectNode()
        val remote = mutableMapOf<ResourceLocation, Int>()
        for (raw in 0..8192) {
            val id = "lab:material_$raw"
            nodes.put(id, raw)
            remote[ResourceLocation.of(id)] = raw
            if (raw == 8191) FabricLabRegistry.validateIds(nodes, remote, item = true)
        }
        assertFailsWith<IllegalArgumentException> { FabricLabRegistry.validateIds(nodes, remote, item = true) }
    }

    @Test
    fun rejectsMismatchedRegistry() {
        val nodes = Jackson.MAPPER.readTree("""{"lab:bench":{"raw":1058}}""")
        val bench = ResourceLocation.of("lab:bench")
        FabricLabRegistry.validateIds(nodes, mapOf(bench to 1058))
        assertFailsWith<IllegalArgumentException> { FabricLabRegistry.validateIds(nodes, mapOf(bench to 1059)) }
        assertFailsWith<IllegalArgumentException> { FabricLabRegistry.validateIds(nodes, emptyMap()) }
    }

    @Test
    fun preservesOrderAndRejectsInvalidPalettes() {
        fun parse(text: String) = FabricLabRegistry.order(Jackson.MAPPER.readTree(text))
        assertEquals(listOf("west", "east"), parse("""[{"facing":"west"},{"facing":"east"}]""").map { it["facing"] })
        assertFailsWith<IllegalArgumentException> { parse("[{},{}]") }
        assertFailsWith<IllegalArgumentException> { parse("""[{"a":"1","b":"0"},{"a":"0","b":"1"}]""") }
        assertFailsWith<IllegalArgumentException> { parse("""[{"a":"1"},{}]""") }
    }
}
