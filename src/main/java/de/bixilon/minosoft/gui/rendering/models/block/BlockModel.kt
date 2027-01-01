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

package de.bixilon.minosoft.gui.rendering.models.block

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonList
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelElement
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelOrientation
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelAssembly
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelFragments
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelPartVariants
import de.bixilon.minosoft.gui.rendering.models.block.element.ModelQuad
import de.bixilon.minosoft.gui.rendering.models.raw.display.DisplayPositions
import de.bixilon.minosoft.gui.rendering.models.raw.display.ModelDisplay
import de.bixilon.minosoft.gui.rendering.models.raw.light.GUILights
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureManager
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.Texture
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture
import de.bixilon.minosoft.util.KUtil.toResourceLocation
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.util.*

data class BlockModel @JvmOverloads constructor(
    val guiLight: GUILights = GUILights.SIDE,
    val display: Map<DisplayPositions, ModelDisplay>? = null,
    val elements: List<ModelElement>?,
    val textures: Map<String, Any>?, // either String or ResourceLocation
    val ambientOcclusion: Boolean = true,
    val quads: List<ModelQuad>? = null,
    val parts: ModelPartVariants? = null,
    val fragments: ModelFragments? = null,
    val assembly: ModelAssembly? = null,
    val orientation: ModelOrientation? = null,
) {
    init {
        require(listOf(parts,fragments,assembly).count { it!=null }<=1)
        require(assembly==null || orientation==null) { "Assembly root orientations must be composed into their children." }
        require(fragments == null || elements != null || quads != null) { "Fragment models require complete default geometry." }
    }
    val hasGeometry: Boolean get()=elements!=null || quads!=null || parts!=null || fragments!=null || assembly!=null
    val loadedTextures: HashMap<String, Texture> = hashMapOf()

    fun createTexture(name: String, textures: TextureManager): Texture? {
        // the # is optional for faces: vanilla's heavy core uses just the name of the texture variable
        val variable = this.textures?.get(name.removePrefix("#"))
        if (variable is ResourceLocation) return textures.static.create(variable)
        if (name.startsWith("#")) return null

        return textures.static.create(name.toResourceLocation())
    }

    fun getOrNullTexture(name: String, textures: TextureManager): Texture? {
        this.loadedTextures[name]?.let { return it }

        val texture = createTexture(name, textures) ?: return null

        this.loadedTextures[name] = texture
        return texture
    }

    fun getTexture(name: String, textures: TextureManager): Texture {
        val texture = getOrNullTexture(name, textures)
        if (texture == null) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find mapped texture ${name}, please check for broken resource packs!" }
            return textures.debugTexture
        }

        return texture
    }

    fun getTexture(name: String): Texture? {
        return this.loadedTextures[name]
    }

    companion object {

        fun display(data: JsonObject, parent: Map<DisplayPositions, ModelDisplay>?): Map<DisplayPositions, ModelDisplay>? {
            if (data.isEmpty()) return parent

            val display: MutableMap<DisplayPositions, ModelDisplay> = parent?.toMutableMap() ?: EnumMap(DisplayPositions::class.java)

            for ((key, value) in data) {
                display[DisplayPositions[key]] = ModelDisplay.deserialize(value.asJsonObject())
            }

            return display
        }


        private fun elements(data: List<JsonObject>): List<ModelElement>? {
            if (data.isEmpty()) return emptyList()

            val elements: MutableList<ModelElement> = ArrayList(data.size)

            for (entry in data.reversed()) {
                elements += ModelElement.deserialize(entry) ?: continue
            }

            if (elements.isEmpty()) return emptyList()

            return elements
        }

        fun textures(data: JsonObject, parent: Map<String, Any>?): Map<String, Any>? {
            if (data.isEmpty()) return parent

            val textures: MutableMap<String, Any> = parent?.toMutableMap() ?: mutableMapOf()

            for ((name, value) in data) {
                val string = value.toString()
                if (!string.startsWith('#')) {
                    // not a variable
                    textures[name] = string.toResourceLocation().texture()
                } else {
                    textures[name] = string.substring(1)
                }
            }

            return textures.resolveTextures()
        }

        private fun Map<String, Any>.resolve(value: Any, output: MutableMap<String, Any>): Any {
            if (value !is String) return value // texture identifier
            val resolved = this[value] ?: return value
            output[value] = resolved // cache result, even if not needed
            return resolved
        }

        private fun Map<String, Any>.resolveTextures(): Map<String, Any> {
            if (size <= 1) return this // if it has just one element, we can not resolve anything

            val output: MutableMap<String, Any> = mutableMapOf()

            for ((entry, value) in this) {
                output[entry] = resolve(value, output)
            }

            return output
        }

        fun deserialize(parent: BlockModel?, data: JsonObject, resolve: (JsonObject)->BlockModel = { deserialize(null,it) }): BlockModel {
            val guiLight = data["gui_light"]?.let { GUILights[it] } ?: parent?.guiLight ?: GUILights.SIDE
            val display = data["display"]?.toJsonObject()?.let { display(it, parent?.display) } ?: parent?.display
            val explicitQuads=data.containsKey(ModelQuad.FIELD)
            val explicitParts=data.containsKey(ModelPartVariants.FIELD)
            val explicitFragments=data.containsKey(ModelFragments.FIELD)
            val explicitAssembly=data.containsKey(ModelAssembly.FIELD)
            require(listOf(explicitParts,explicitFragments,explicitAssembly).count { it }<=1)
            require(!explicitFragments || !explicitParts) { "Fragments and alternatives cannot be declared together." }
            val elements = if(explicitQuads || explicitParts || explicitAssembly) null else data["elements"]?.toJsonList()?.let { elements(it.unsafeCast()) } ?: parent?.elements
            val quads = if(explicitQuads) ModelQuad.read(requireNotNull(data[ModelQuad.FIELD]))
                else if(data.containsKey("elements") || explicitParts || explicitAssembly) null else parent?.quads
            val parts = if(explicitParts) ModelPartVariants.read(requireNotNull(data[ModelPartVariants.FIELD]))
                else if(data.containsKey("elements") || explicitQuads || explicitFragments || explicitAssembly) null else parent?.parts
            val fragments = if(explicitFragments) ModelFragments.read(requireNotNull(data[ModelFragments.FIELD]))
                else if(data.containsKey("elements") || explicitQuads || explicitParts || explicitAssembly) null else parent?.fragments
            val assembly = if(explicitAssembly) ModelAssembly.read(requireNotNull(data[ModelAssembly.FIELD]),resolve)
                else if(data.containsKey("elements") || explicitQuads || explicitParts || explicitFragments) null else parent?.assembly
            val textures = data["textures"]?.toJsonObject()?.let { textures(it, parent?.textures) } ?: parent?.textures
            val ambientOcclusion = data["ambientocclusion"]?.toBoolean() ?: parent?.ambientOcclusion ?: true


            val orientation=if(data.containsKey(ModelOrientation.FIELD)) ModelOrientation.read(requireNotNull(data[ModelOrientation.FIELD])) else parent?.orientation
            return BlockModel(guiLight, display, elements, textures, ambientOcclusion, quads, parts, fragments, assembly, orientation)
        }
    }
}
