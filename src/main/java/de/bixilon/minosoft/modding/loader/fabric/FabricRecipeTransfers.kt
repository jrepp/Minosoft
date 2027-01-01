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
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.data.container.Container
import de.bixilon.minosoft.data.container.types.CraftingContainer
import de.bixilon.minosoft.data.container.types.PlayerInventory
import de.bixilon.minosoft.gui.rendering.gui.input.ModifierKeys
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions
import de.bixilon.minosoft.protocol.packets.c2s.play.recipe.CraftingRecipeC2SP

data class FabricRecipeTransferContext(
    val renderer: GUIRenderer,
    val recipe: Recipe,
)

interface FabricRecipeTransferHandler {
    fun supports(context: FabricRecipeTransferContext): Boolean
    fun transfer(context: FabricRecipeTransferContext): Boolean
}

object FabricRecipeTransfers {
    private val handlers = FabricHookRegistry<FabricRecipeTransferHandler>("recipe-transfers")

    fun register(owner: String, handler: FabricRecipeTransferHandler): AutoCloseable = handlers.register(owner, handler)

    fun supported(context: FabricRecipeTransferContext): Boolean =
        handlers.snapshot().any { it.hook.supports(context) }

    fun transfer(context: FabricRecipeTransferContext): Boolean {
        for (handler in handlers.snapshot()) {
            if (handler.hook.supports(context) && handler.hook.transfer(context)) return true
        }
        return false
    }
}

// Vanilla recipe placement is a request. Inventory changes come from the server.
internal object CraftingGridTransfer : FabricRecipeTransferHandler {
    internal fun fits(recipe: Recipe, side: Int): Boolean = when (recipe) {
        is ShapedRecipe -> recipe.width in 1..side && recipe.height in 1..side &&
            recipe.ingredients.size == recipe.width * recipe.height
        is ShapelessRecipe -> recipe.ingredients.size in 1..side * side
        else -> false
    }

    private fun target(context: FabricRecipeTransferContext): Container? {
        val session = context.renderer.session
        if (session.version.versionId != ProtocolVersions.V_1_20_4) return null
        val container = session.player.items.opened ?: return null
        val side = when (container) {
            is PlayerInventory -> 2
            is CraftingContainer -> 3
            else -> return null
        }
        if (container.floating != null || !fits(context.recipe, side)) return null
        val recipes = session.registries.recipes
        val id = recipes.getResourceLocation(context.recipe) ?: return null
        if (recipes.isUnlocked(id) == false) return null
        return container
    }

    override fun supports(context: FabricRecipeTransferContext) = target(context) != null

    override fun transfer(context: FabricRecipeTransferContext): Boolean {
        val container = target(context) ?: return false
        val all = context.renderer.isKeyDown(ModifierKeys.SHIFT)
        context.renderer.session.connection += CraftingRecipeC2SP(container.id, context.recipe, all)
        return true
    }
}
