/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.items.tool.ToolItem
import de.bixilon.minosoft.data.registries.item.items.tool.properties.requirement.requiresToolForDrops
import de.bixilon.minosoft.data.registries.item.items.tool.properties.requirement.ToolRequirement
import de.bixilon.minosoft.data.registries.registries.registry.RegistryItem
import de.bixilon.minosoft.modding.api.content.ContentDefinition
import de.bixilon.minosoft.modding.api.content.ContentMiningProperties
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.tags.*
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

class ContentMiningIntegrationTest {
    @Test
    fun `explicit mining facts use synchronized tool and tier tags while legacy content keeps its defaults`() {
        IT.VERSION
        val session = createSession(version="1.20.4")
        val id = ResourceLocation.of("test:machine")
        val definition = ContentDefinition(id.toString(),true,true)
        val legacy = ContentBlock(id,session,definition)
        val block = ContentBlock(id,session,definition.copy(mining=ContentMiningProperties(3.5f,true)))
        assertEquals(legacy.hardness,3f); assertFalse(legacy.requiresCorrectToolForDrops)
        assertEquals(block.hardness,3.5f); assertTrue(block.requiresCorrectToolForDrops)
        fun tool(name: String) = requireNotNull(session.registries.item[ResourceLocation.of("minecraft:$name")]) as ToolItem
        val wooden = tool("wooden_pickaxe"); val diamond = tool("diamond_pickaxe"); val axe = tool("diamond_axe")
        assertTrue(legacy.isCorrectTool(axe)); assertFalse(block.isCorrectTool(axe))
        fun tags(level: Boolean) {
            val entries = mutableMapOf(ResourceLocation.of("minecraft:mineable/pickaxe") to Tag<RegistryItem>(setOf(block)))
            if(level) entries[ResourceLocation.of("minecraft:needs_stone_tool")] = Tag(setOf(block))
            session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(entries)))
        }
        tags(false)
        for (pick in listOf(wooden,diamond)) assertTrue(pick.isSuitableFor(session,block.states.default,ItemStack(pick)))
        assertEquals(diamond.getMiningSpeed(session,block.states.default,ItemStack(diamond)),8f)
        assertFalse(axe.isSuitableFor(session,block.states.default,ItemStack(axe)))
        assertEquals(axe.getMiningSpeed(session,block.states.default,ItemStack(axe)),1f)
        tags(true)
        assertFalse(wooden.isSuitableFor(session,block.states.default,ItemStack(wooden)),"Insufficient tier must not fall through to a guessed tool policy")
        assertTrue(diamond.isSuitableFor(session,block.states.default,ItemStack(diamond)))
        val chest = session.registries.block[ResourceLocation.of("minecraft:chest")] as ToolRequirement
        assertFalse(chest.requiresToolForDrops(),"Native hand-breakable requirements retain their old divisor")
        val stone = session.registries.block[ResourceLocation.of("minecraft:stone")] as ToolRequirement
        assertTrue(stone.requiresToolForDrops(),"Native tool-required blocks retain their old divisor")
    }
}
