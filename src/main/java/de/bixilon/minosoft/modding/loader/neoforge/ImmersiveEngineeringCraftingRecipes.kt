/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.RecipeCategories
import de.bixilon.minosoft.recipes.crafting.CraftingRuleRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.recipes.processing.DynamicCraftingRecipe

/** Shared crafting descriptions keep rotation, copying, damaged tools and projection limits explicit. */
internal class ImmersiveEngineeringCraftingRecipes(private val wire: ImmersiveEngineeringRecipeWire) {
    private val buffer get()=wire.buffer
    fun decode(type: ResourceLocation,nested: (ResourceLocation)->Recipe): Recipe? = when(type.path) {
        "shaped_fluid" -> CraftingRuleRecipe(type,wire.shaped(),containerDeclarationsRequired=true)
        "shapeless_fluid" -> CraftingRuleRecipe(type,wire.shapeless(),containerDeclarationsRequired=true)
        "turn_and_copy","revolver_assembly" -> {
            val base=wire.shaped();val slots=List(wire.count(9)) { buffer.readVarInt() }
            if(type.path=="revolver_assembly") CraftingRuleRecipe(type,base,copySlots=slots)
            else {
                val pattern=if(wire.flag()) wire.text() else null
                CraftingRuleRecipe(type,base,copySlots=slots,nbtKeyPattern=pattern,quarterTurn=wire.flag(),eighthTurn=wire.flag(),containerDeclarationsRequired=true)
            }
        }
        "no_container_item" -> CraftingRuleRecipe(type,nested(wire.registered("minecraft:recipe_serializer")),suppressRemainders=true)
        "damage_tool" -> {
            val inputs=Array(wire.intCount(8)) { wire.ingredient() };val tool=wire.ingredient();val group=wire.text();val output=wire.itemOutput()
            CraftingRuleRecipe(type,ShapelessRecipe(group,RecipeCategories.MISC,inputs,output?.stack),damagedTool=tool)
        }
        "rgb" -> CraftingRuleRecipe(type,null,dyedTarget=wire.ingredient(),colorNbtKey=wire.text())
        "hammer_crushing" -> {
            val inputs=Array(wire.intCount(9)) { wire.ingredient() };val output=wire.itemOutput()
            ShapelessRecipe("",RecipeCategories.MISC,inputs,output?.stack)
        }
        in SPECIAL -> DynamicCraftingRecipe(type,RecipeCategories.MISC)
        else -> null
    }
    companion object {
        private val SPECIAL=setOf("crafting_special_speedloader_load","crafting_special_flare_bullet_color","crafting_special_potion_bullet_fill",
            "crafting_special_jerrycan_refill","powerpack","earmuffs","revolver_cycle","ie_item_repair","shader_bag")
    }
}
