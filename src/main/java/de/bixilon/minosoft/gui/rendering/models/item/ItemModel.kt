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

package de.bixilon.minosoft.gui.rendering.models.item

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonList
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelOrientation
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelAssembly
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariants
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.BlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay
import de.bixilon.minosoft.gui.rendering.models.raw.light.GUILights
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import de.bixilon.minosoft.util.KUtil.toResourceLocation

class ItemModel @JvmOverloads constructor(
    val display: Map<DisplayPositions, ModelDisplay>? = null,
    val textures: Map<String, Any>?,
    val builtinEntity: Boolean = false,
    val overrides: List<ItemModelOverride> = emptyList(),
    val elements: List<ModelElement>? = null,
    val guiLight: GUILights = GUILights.SIDE,
    val ambientOcclusion: Boolean = true,
    val quads: List<ModelQuad>? = null,
    val parts: ModelPartVariants? = null,
    val fragments: ModelFragments? = null,
    val assembly: ModelAssembly? = null,
    val orientation: ModelOrientation? = null,
    val spriteLayers: ModelSpriteLayers? = null,
    val views: ModelItemViews? = null,
    val contribution: ResourceLocation? = null,
) {
    init {
        require(views==null || (spriteLayers==null && elements==null && quads==null && parts==null && fragments==null && assembly==null))
        require(listOf(parts,fragments,assembly).count { it!=null }<=1)
        require(fragments == null || elements != null || quads != null) { "Fragment items require complete default geometry." }
    }
    val hasGeometry: Boolean get()=views!=null || spriteLayers!=null || elements!=null || quads!=null || parts!=null || fragments!=null || assembly!=null

    fun load(textures: TextureManager, useParticleFallback: Boolean = false, prepare: ((ItemModel)->ItemModelPrototype?)?=null): ItemModelPrototype? {
        views?.let { definition ->
            fun child(model: ItemModel)=requireNotNull(if(prepare==null) model.load(textures,useParticleFallback) else prepare(model)) { "Item view has no renderable model." }
            val base=child(definition.base);val views=definition.views.mapValues { child(it.value) }
            return ItemModelPrototype(emptyArray(),base.particle,display).decoratedBase {
                ContextItemRender(base.bake(),views.mapValues { it.value.bake() })
            }
        }
        spriteLayers?.let { return SpriteLayerPreparation.prepare(this,it,textures) }
        if (hasGeometry) {
            val block = BlockModel(guiLight, display, elements, this.textures, ambientOcclusion, if(parts == null) quads else (quads ?: emptyList()) + parts.defaultQuads())
            val prepared=block.copy(assembly=assembly,orientation=orientation)
            val apply = BlockStateApply.expand(SingleBlockStateApply(prepared))
            apply.load(textures)
            return ItemModelPrototype(apply,display)
        }
        if (this.textures == null) return null
        val particle = this.textures["particle"]?.let { textures.static.create(it.toResourceLocation().texture()) }

        val layers: MutableList<IndexedValue<Texture>> = mutableListOf()
        for ((key, texture) in this.textures) {
            if (!key.startsWith("layer")) continue
            if (layers.size >= MAX_LAYERS) break
            val index = key.removePrefix("layer").toIntOrNull() ?: continue
            layers += IndexedValue(index, textures.static.create(texture.toResourceLocation().texture()))
        }
        if (layers.isEmpty()) {
            if (!useParticleFallback || particle == null) return null
            return ItemModelPrototype(arrayOf(particle), particle, display)
        }

        layers.sortBy { it.index }
        val array = layers.map { it.value }.toTypedArray()

        return ItemModelPrototype(array, particle, display)
    }

    companion object {

        fun deserialize(parent: ItemModel?, data: JsonObject, resolve: (JsonObject)->BlockModel = { BlockModel.deserialize(null,it) }): ItemModel =
            deserialize(parent,data,resolve) { deserialize(null,it,resolve) }

        fun deserialize(parent: ItemModel?,data: JsonObject,resolve: (JsonObject)->BlockModel,resolveItem: (JsonObject)->ItemModel): ItemModel {
            val blockParent = parent?.let {
                BlockModel(it.guiLight, it.display, it.elements, it.textures, it.ambientOcclusion, it.quads, it.parts, it.fragments, it.assembly, it.orientation)
            }
            val explicitSprites=data.containsKey(ModelSpriteLayers.FIELD)
            val explicitViews=data.containsKey(ModelItemViews.FIELD)
            val geometryFields=setOf("elements",ModelQuad.FIELD,ModelPartVariants.FIELD,ModelFragments.FIELD,ModelAssembly.FIELD)
            val sprites=if(explicitSprites) ModelSpriteLayers.read(requireNotNull(data[ModelSpriteLayers.FIELD]))
                else if(explicitViews || data.keys.any { it in geometryFields }) null else parent?.spriteLayers
            require(!explicitSprites || (!explicitViews && data.keys.none { it in geometryFields }))
            require(!explicitViews || data.keys.none { it in geometryFields })
            val views=if(explicitViews) ModelItemViews.read(requireNotNull(data[ModelItemViews.FIELD]),resolveItem)
                else if(explicitSprites || data.keys.any { it in geometryFields }) null else parent?.views
            val inherited=if(explicitSprites || explicitViews) blockParent?.copy(elements=null,quads=null,parts=null,fragments=null,assembly=null,orientation=null) else blockParent
            val block = BlockModel.deserialize(inherited,data,resolve)

            val overrides = data["overrides"]?.toJsonList()?.take(MAX_OVERRIDES)?.map { entry ->
                val override = entry.toJsonObject()
                    ?: throw IllegalArgumentException("Item model override must be an object.")
                val model = override["model"]?.toString()?.toResourceLocation()
                    ?: throw IllegalArgumentException("Item model override is missing its model.")
                val predicates = override["predicate"]?.toJsonObject()?.entries?.take(MAX_PREDICATES)?.associate { (key, value) ->
                    val number = value as? Number
                        ?: throw IllegalArgumentException("Item model predicate $key must be numeric.")
                    ResourceLocation.of(key) to number.toFloat()
                } ?: emptyMap()
                ItemModelOverride(ItemPredicate(predicates), model)
            } ?: parent?.overrides ?: emptyList()

            val contribution = data["minosoft:contribution"]?.let {
                require(it is String && it.length in 3..256 && it.matches(Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")))
                require(it.substringAfter(':').split('/').none { part -> part=="." || part==".." })
                ResourceLocation.of(it)
            } ?: parent?.contribution
            return ItemModel(
                contribution = contribution,
                display = block.display,
                textures = block.textures,
                builtinEntity = parent?.builtinEntity == true,
                overrides = overrides,
                elements = block.elements,
                guiLight = block.guiLight,
                ambientOcclusion = block.ambientOcclusion,
                quads = block.quads,
                parts = block.parts,
                fragments = block.fragments,
                assembly = block.assembly,
                orientation = block.orientation,
                spriteLayers = sprites,
                views = views,
            )
        }

        private const val MAX_LAYERS = 256
        const val MAX_OVERRIDES = 4096
        private const val MAX_PREDICATES = 64
    }

}

data class ItemModelOverride(
    val predicate: ItemPredicate,
    val model: ResourceLocation,
)
