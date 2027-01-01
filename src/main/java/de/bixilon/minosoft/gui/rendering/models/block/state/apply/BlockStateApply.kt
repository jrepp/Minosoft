/*
 * Minosoft
 * Copyright (C) 2020-2023 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.models.block.state.apply

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariantState
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockRender
import de.bixilon.minosoft.gui.rendering.models.loader.BlockLoader
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager

interface BlockStateApply {

    fun load(textures: TextureManager)
    fun bake(): BlockRender?

    companion object {

        fun expand(single: SingleBlockStateApply): BlockStateApply {
            single.model.assembly?.let { assembly ->
                val base=single.copy(model=single.model.copy(assembly=null,elements=null,quads=emptyList()))
                val children=assembly.children.mapValues { (_,model) -> expand(single.copy(model=model)) }
                return AssemblyBlockStateApply(base,children,assembly.itemOrder)
            }
            single.model.fragments?.let { fragments ->
                val full = single.copy(model = single.model.copy(fragments = null))
                val pieces = fragments.parts.mapValues { (_,quads) ->
                    single.copy(model = single.model.copy(elements = null, quads = quads, fragments = null))
                }
                return FragmentBlockStateApply(full,pieces)
            }
            val parts = single.model.parts ?: return single
            val base = single.copy(model = single.model.copy(parts = null, quads = single.model.quads ?: emptyList()))
            val groups = parts.groups.map { group -> group.map { quads ->
                single.copy(model = single.model.copy(elements = null, quads = quads, parts = null))
            } }
            return VariantPartsBlockStateApply(base, groups) { entity ->
                (entity as? ModelPartVariantState)?.modelPartSelection() ?: parts.defaults.toIntArray()
            }
        }

        fun deserialize(loader: BlockLoader, data: Any): BlockStateApply? {
            if (data is Map<*, *>) {
                val single = SingleBlockStateApply.deserialize(loader, data.asJsonObject()) ?: return null
                return expand(single)
            }
            if (data is List<*>) return WeightedBlockStateApply.deserialize(loader, data.unsafeCast())

            throw IllegalArgumentException("Can not deserialize $data!")
        }
    }
}
