/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

package de.bixilon.minosoft.data.registries

import de.bixilon.minosoft.data.registries.registries.Registries
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

@Test
class ArmorTrimRegistryTest {
    fun `session registry sync replaces trim assets and overrides`() {
        val registry = Registries(version = IT.VERSION)
        fun entry(name: String, id: Int, element: Map<String, Any>) = mapOf("name" to name, "id" to id, "element" to element)
        val pattern = entry("pack:crest", 4, mapOf("asset_id" to "minecraft:coast"))
        val metal = entry("pack:metal", 6, mapOf("asset_name" to "iron", "override_armor_materials" to mapOf("minecraft:iron" to "iron_darker")))
        registry.updateNbt(IT.VERSION, mapOf("minecraft:trim_pattern" to mapOf("value" to listOf(pattern)), "minecraft:trim_material" to listOf(metal)))
        assertEquals(registry.trimPattern.getOrNull(4)?.asset?.path, "coast")
        assertEquals(registry.trimMaterial["pack:metal"]?.overrides?.get("iron"), "iron_darker")
        registry.updateNbt(IT.VERSION, mapOf("minecraft:trim_pattern" to emptyList<Any>()))
        assertNull(registry.trimPattern.getOrNull(4))
        assertNull(registry.trimPattern["pack:crest"])
    }
}
