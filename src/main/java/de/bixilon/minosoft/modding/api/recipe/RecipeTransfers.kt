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

package de.bixilon.minosoft.modding.api.recipe

import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.modding.api.contribution.PublishedCallbacks
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.data.container.Container
import de.bixilon.minosoft.data.container.types.CraftingContainer
import de.bixilon.minosoft.data.container.types.PlayerInventory
import de.bixilon.minosoft.gui.rendering.gui.input.ModifierKeys
import de.bixilon.minosoft.protocol.protocol.ProtocolVersions
import de.bixilon.minosoft.protocol.packets.c2s.play.recipe.CraftingRecipeC2SP

data class RecipeTransferContext @JvmOverloads constructor(
    val renderer: GUIRenderer,
    val recipe: Recipe,
    val identifier: ResourceLocation? = renderer.session.registries.recipes.getResourceLocation(recipe),
)

interface RecipeTransferHandler {
    fun supports(context: RecipeTransferContext): Boolean
    fun transfer(context: RecipeTransferContext): Boolean
}

object RecipeTransfers {
    private val handlers = PublishedCallbacks<String, RecipeTransferHandler>("recipe-transfers", String::class.java, 64)

    fun register(owner: String, handler: RecipeTransferHandler): AutoCloseable {
        require(owner.isNotBlank() && owner.length <= 256)
        val callback = RecipeCallback("transfer/$owner")
        return handlers.register(owner, object : RecipeTransferHandler {
            override fun supports(context: RecipeTransferContext) = callback.run(false) { handler.supports(context) }
            override fun transfer(context: RecipeTransferContext) = callback.run(false) { handler.transfer(context) }
        })
    }

    fun supported(context: RecipeTransferContext): Boolean =
        handlers.snapshot().any { h -> h.invoke { it.supports(context) } == true } || CraftingGridTransfer.supports(context)

    fun transfer(context: RecipeTransferContext): Boolean {
        for (handler in handlers.snapshot()) {
            val result = handler.invoke { if (it.supports(context)) it.transfer(context) else null }
            if (result != null) return result
        }
        return CraftingGridTransfer.transfer(context)
    }
}

// Vanilla recipe placement is a request. Inventory changes come from the server.
internal object CraftingGridTransfer : RecipeTransferHandler {
    internal fun fits(recipe: Recipe, side: Int): Boolean = when (recipe) {
        is ShapedRecipe -> recipe.width in 1..side && recipe.height in 1..side &&
            recipe.ingredients.size == recipe.width * recipe.height
        is ShapelessRecipe -> recipe.ingredients.size in 1..side * side
        else -> false
    }

    private fun target(context: RecipeTransferContext): Container? {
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
        val id = context.identifier ?: return null
        if (recipes[id] !== context.recipe) return null
        if (recipes.isUnlocked(id) == false) return null
        return container
    }

    override fun supports(context: RecipeTransferContext) = target(context) != null

    override fun transfer(context: RecipeTransferContext): Boolean {
        val container = target(context) ?: return false
        val all = context.renderer.isKeyDown(ModifierKeys.SHIFT)
        context.renderer.session.connection += CraftingRecipeC2SP(container.id, context.recipe, all, context.identifier)
        return true
    }
}
