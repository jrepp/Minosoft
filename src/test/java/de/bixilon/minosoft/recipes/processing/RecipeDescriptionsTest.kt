/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.recipes.processing

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class RecipeDescriptionsTest {
    private val fluid=ResourceLocation.of("minecraft:fluid")
    private val water=ResourceLocation.of("minecraft:water")
    private val unit=ResourceLocation.of("minosoft:millibucket")
    @Test fun `staged outputs and retained inputs snapshot their own source collections`() {
        de.bixilon.minosoft.recipes.crafting.ShapedRecipe::class.java.getConstructor(Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,
            String::class.java,de.bixilon.minosoft.recipes.RecipeCategories::class.java,
            emptyArray<de.bixilon.minosoft.recipes.Ingredient>().javaClass,de.bixilon.minosoft.data.container.stack.ItemStack::class.java)
        val first=mutableListOf(ProcessOutput(ProcessProduct.Resource(fluid,water,1)))
        val second=mutableListOf(ProcessOutput(ProcessProduct.Resource(fluid,water,2)))
        val input=ProcessInput.Resources(fluid,unit,listOf(water),1000)
        val stages=StagedProcessingRecipe(ResourceLocation.of("fixture:stages"),input,first,second,ProcessEnergy(ProcessEnergy.JOULE,BigDecimal.ONE))
        first.clear();second.clear()
        assertEquals(1L,(stages.first.single().product as ProcessProduct.Resource).amount)
        assertEquals(2L,(stages.second.single().product as ProcessProduct.Resource).amount)
        assertThrows(UnsupportedOperationException::class.java) { (stages.first as MutableList).clear() }
        val retained=mutableListOf<ProcessInput>(input)
        val process=ProcessingRecipe(ResourceLocation.of("fixture:process"),listOf(ProcessConversion(listOf(input),emptyList())))
        val recipe=ProcessRequirementsRecipe(process,retained)
        retained.clear();assertEquals(1,recipe.retained.size)
    }
    @Test fun `empty fluid selection stays an unsatisfiable fluid demand and choices cannot alias callers`() {
        val empty=ProcessInput.Resources(fluid,unit,emptyList(),1000)
        assertEquals(fluid,empty.registry);assertEquals(unit,empty.unit);assertTrue(empty.choices.isEmpty())
        val choices=mutableListOf(water)
        val selection=ProcessInput.Resources(fluid,unit,choices,1000)
        choices.clear();assertEquals(listOf(water),selection.choices)
        assertThrows(UnsupportedOperationException::class.java) { (selection.choices as MutableList).clear() }
        assertThrows(IllegalArgumentException::class.java) { ProcessInput.Resources(fluid,unit,listOf(water,water),1000) }
        assertThrows(IllegalArgumentException::class.java) { ProcessInput.Resources(fluid,unit,listOf(water),0) }
    }
    @Test fun `shared description budget bounds aggregate children and cyclic native contributions`() {
        val leaf=object : de.bixilon.minosoft.recipes.Recipe { override val category: de.bixilon.minosoft.recipes.RecipeCategories? = null }
        val group=RecipeGroup(ResourceLocation.of("fixture:group"),ResourceLocation.of("fixture:source"),listOf(leaf,leaf))
        assertEquals(3,de.bixilon.minosoft.recipes.RecipeTreeBudget.count(group,3))
        assertThrows(IllegalArgumentException::class.java) { de.bixilon.minosoft.recipes.RecipeTreeBudget.count(group,2) }
        val cycle=object : de.bixilon.minosoft.recipes.CompositeRecipe {
            override val category: de.bixilon.minosoft.recipes.RecipeCategories? = null
            override val children: List<de.bixilon.minosoft.recipes.Recipe> get()=listOf(this)
        }
        assertThrows(IllegalArgumentException::class.java) { de.bixilon.minosoft.recipes.RecipeTreeBudget.count(cycle,16) }
    }

}
