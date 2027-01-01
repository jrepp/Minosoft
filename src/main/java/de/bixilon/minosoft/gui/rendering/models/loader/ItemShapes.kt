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

package de.bixilon.minosoft.gui.rendering.models.loader

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.minosoft.assets.AssetsManager
import de.bixilon.minosoft.data.registries.identified.Namespaces
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.item.ItemModel
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import de.bixilon.minosoft.gui.rendering.models.loader.ModelData
import de.bixilon.kutil.time.DateUtil

/**
 * Vanilla draws beds, heads, chests and the like with code, their item model only says how to hold them.
 * Here they have a shape in `minosoft:models/item_shapes`, its art and how it is displayed stay with the resource pack.
 */
class ItemShapes(private val assets: AssetsManager, private val packFormat: Int) {

    /** @param raw what the resource pack says about [model] itself, without its parents */
    fun apply(file: ResourceLocation, raw: JsonObject, model: ItemModel): ItemModel {
        if (!model.builtinEntity || "elements" in raw) return model
        if (file.namespace != Namespaces.MINECRAFT || !file.path.startsWith(ITEMS)) return model
        val name = file.path.removePrefix(ITEMS)
        val shape = (if (packFormat < UPRIGHT_CHESTS) read("legacy/${seasonal(name)}") else null) ?: read(seasonal(name)) ?: return model

        val textures = shape["textures"]?.toJsonObject() ?: return model
        for (texture in textures.values) {
            if (minecraft(texture.toString()).texture() !in assets) return model // other version, or an incomplete pack
        }
        val template = read("template/${shape["template"]}") ?: throw IllegalArgumentException("$name has no template!")

        return ItemModel.deserialize(model, template + mapOf("textures" to textures))
    }

    private fun seasonal(name: String) = if (name == "chest.json" && DateUtil.christmas) "christmas_chest.json" else name

    private fun read(name: String): JsonObject? {
        val file = ResourceLocation(Namespaces.MINOSOFT, FOLDER + name.removeSuffix(SUFFIX) + SUFFIX)
        return assets.getOrNull(file)?.let(ModelData::read)
    }

    private companion object {
        const val ITEMS = "models/item/"
        const val FOLDER = "models/item_shapes/"
        const val SUFFIX = ".json"
        const val UPRIGHT_CHESTS = 5
    }
}
