/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes

import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.processing.ProcessInput
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ContainedResourceConditionTest {
    private val fluid=ResourceLocation.of("minecraft:fluid")
    private val unit=ResourceLocation.of("minosoft:millibucket")
    private val water=ResourceLocation.of("minecraft:water")
    @Test fun `metadata demand retains domain unit amount tag and immutable exact NBT`() {
        val bytes=byteArrayOf(1,2)
        val raw=mutableMapOf<String,Any>("Potion" to "minecraft:healing","bytes" to bytes)
        val exact=ExactRecipeNbt(raw)
        bytes[0]=9;raw.clear()
        assertTrue(exact.matches(mapOf("bytes" to byteArrayOf(1,2),"Potion" to "minecraft:healing")))
        assertFalse(exact.matches(mapOf("bytes" to listOf<Byte>(1,2),"Potion" to "minecraft:healing")))
        assertFalse(exact.matches(mapOf("bytes" to byteArrayOf(1,2),"Potion" to "minecraft:healing","extra" to 1)))
        val ids=mutableSetOf(water)
        val condition=ContainedResourceCondition(fluid,unit,ids,null,1000)
        ids.clear()
        assertTrue(condition.matchesResource(fluid,unit,water,1000))
        assertFalse(condition.matchesResource(fluid,unit,water,999))
        assertFalse(condition.matchesResource(ResourceLocation.of("mekanism:gas"),unit,water,1000))
        assertFalse(condition.matchesResource(fluid,ResourceLocation.of("minosoft:bucket"),water,1000))
        val tag=ResourceLocation.of("c:water")
        val tagged=ContainedResourceCondition(fluid,unit,emptySet(),tag,1)
        assertTrue(tagged.matchesResource(fluid,unit,water,1,setOf(tag)))
        assertFalse(tagged.matchesResource(fluid,unit,water,1))
    }
    @Test fun `invalid or oversized NBT and resource demands reject explicitly`() {
        var nested: Any=1
        repeat(34) { nested=listOf(nested) }
        for(raw in listOf(mapOf("x" to nested),mapOf("x" to Double.NaN),mapOf("x" to ByteArray(65537)),mapOf("x" to Any()))) {
            assertThrows(IllegalArgumentException::class.java) { ExactRecipeNbt(raw) }
        }
        assertThrows(IllegalArgumentException::class.java) { ContainedResourceCondition(fluid,unit,setOf(water),water,1) }
        assertThrows(IllegalArgumentException::class.java) { ContainedResourceCondition(fluid,unit,setOf(water),null,0) }
        assertFalse(ContainedResourceCondition(fluid,unit,emptySet(),null,1).matchesResource(fluid,unit,water,1))
    }
    @Test fun `legacy Java constructor arities remain available`() {
        Ingredient::class.java.getConstructor(emptyArray<ItemStack?>().javaClass,ItemNbtCondition::class.java)
        ProcessInput.Items::class.java.getConstructor(List::class.java,Int::class.javaPrimitiveType,ItemNbtCondition::class.java)
        assertNotEquals(Ingredient(emptyArray()),Ingredient(emptyArray(),containedResource=ContainedResourceCondition(fluid,unit,setOf(water),null,1)))
    }
}
