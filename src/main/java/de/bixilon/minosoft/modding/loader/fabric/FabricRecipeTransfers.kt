/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.modding.api.recipe.RecipeTransfers
import de.bixilon.minosoft.modding.api.recipe.RecipeTransferContext
import de.bixilon.minosoft.modding.api.recipe.RecipeTransferHandler
import de.bixilon.minosoft.recipes.Recipe

data class FabricRecipeTransferContext(
    val renderer: GUIRenderer,
    val recipe: Recipe,
)

interface FabricRecipeTransferHandler {
    fun supports(context: FabricRecipeTransferContext): Boolean
    fun transfer(context: FabricRecipeTransferContext): Boolean
}

object FabricRecipeTransfers {
    fun register(owner: String, handler: FabricRecipeTransferHandler): AutoCloseable =
        RecipeTransfers.register(owner, object : RecipeTransferHandler {
            override fun supports(context: RecipeTransferContext) = handler.supports(context.fabric())
            override fun transfer(context: RecipeTransferContext) = handler.transfer(context.fabric())
        })

    fun supported(context: FabricRecipeTransferContext) = RecipeTransfers.supported(context.native())
    fun transfer(context: FabricRecipeTransferContext) = RecipeTransfers.transfer(context.native())

    private fun RecipeTransferContext.fabric() = FabricRecipeTransferContext(renderer, recipe)
    private fun FabricRecipeTransferContext.native() = RecipeTransferContext(renderer, recipe)
}
