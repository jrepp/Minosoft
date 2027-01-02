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

package de.bixilon.minosoft.gui.rendering.entities.renderer.living.npc

import de.bixilon.minosoft.assets.util.InputStreamUtil.readJson
import de.bixilon.minosoft.data.entities.entities.npc.villager.data.VillagerData
import de.bixilon.minosoft.data.registries.identified.Namespaces.minecraft
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModelLayer
import de.bixilon.minosoft.gui.rendering.entities.renderer.living.MobModels.textured
import de.bixilon.minosoft.gui.rendering.models.loader.ModelLoader
import de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import de.bixilon.minosoft.gui.rendering.skeletal.model.SkeletalModel
import de.bixilon.minosoft.gui.rendering.textures.TextureUtil.texture

/** A villager wears the clothes of its biome, above it the ones of its profession and a badge for its level */
object VillagerClothes {
    private const val TYPE = "type"
    private const val PROFESSION = "profession"
    private const val HEADLESS = "type_headless"
    private const val LEVEL = "profession_level"
    private val BADGES = listOf("stone", "iron", "gold", "emerald", "diamond")
    private val UNEMPLOYED = minecraft("none")
    private val NITWIT = minecraft("nitwit")

    /** How much of the head the clothes cover, the texture tells it */
    enum class Hat {
        NONE,
        PARTIAL,
        FULL,
        ;

        val path = name.lowercase()
    }

    fun model(kind: String, name: ResourceLocation) = ResourceLocation(name.namespace, "entities/villager/$kind/${name.path}").sModel()
    fun model(kind: String, hat: Hat, name: ResourceLocation) = model("$kind/${hat.path}", name)

    /** @param exists if there is such a model, others (e.g. of a mod without a texture) are skipped */
    fun layers(data: VillagerData, baby: Boolean, exists: (ResourceLocation) -> Boolean): List<MobModelLayer> {
        val layers: MutableList<ResourceLocation> = ArrayList(3)
        val profession = data.profession.identifier

        val typeHat = Hat.entries.find { exists(model(TYPE, it, data.type)) }
        val professionHat = if (baby) null else Hat.entries.find { exists(model(PROFESSION, it, profession)) }

        if (typeHat != null) {
            val covered = professionHat == Hat.FULL || (professionHat == Hat.PARTIAL && typeHat == Hat.FULL)
            layers += if (covered) model(HEADLESS, data.type) else model(TYPE, typeHat, data.type)
        }
        if (professionHat != null) layers += model(PROFESSION, professionHat, profession)
        if (!baby && profession != UNEMPLOYED && profession != NITWIT) {
            val badge = model(LEVEL, minecraft(BADGES[(data.level - 1).coerceIn(BADGES.indices)]))
            if (exists(badge)) layers += badge
        }
        return layers.map { MobModelLayer(it) }
    }

    fun register(loader: ModelLoader, model: SkeletalModel) {
        val registries = loader.context.session.registries
        val headless = model.copy(elements = model.elements - "head")

        // an entry of the server can repeat one of the version
        for (type in registries.villagerType.toSet()) {
            val texture = loader.texture(TYPE, type) ?: continue
            loader.skeletal.register(model(TYPE, loader.hat(texture), type), model.textured(texture))
            loader.skeletal.register(model(HEADLESS, type), headless.textured(texture))
        }
        for (profession in registries.villagerProfession.mapTo(HashSet()) { it.identifier }) {
            val texture = loader.texture(PROFESSION, profession) ?: continue
            loader.skeletal.register(model(PROFESSION, loader.hat(texture), profession), model.textured(texture))
        }
        for (badge in BADGES) {
            val texture = loader.texture(LEVEL, minecraft(badge)) ?: continue
            loader.skeletal.register(model(LEVEL, minecraft(badge)), model.textured(texture))
        }
    }

    private fun ModelLoader.texture(kind: String, name: ResourceLocation): ResourceLocation? {
        val texture = ResourceLocation(name.namespace, "entity/villager/$kind/${name.path}")
        val stream = context.session.assets.getOrNull(texture.texture()) ?: return null
        stream.close()
        return texture
    }

    private fun ModelLoader.hat(texture: ResourceLocation): Hat {
        val file = texture.texture()
        val meta: Map<String, Any> = context.session.assets.getOrNull(ResourceLocation(file.namespace, file.path + ".mcmeta"))?.readJson() ?: return Hat.NONE
        val hat = (meta["villager"] as? Map<*, *>)?.get("hat") ?: return Hat.NONE
        return Hat.entries.find { it.path == hat } ?: Hat.NONE
    }
}
