/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.minosoft.data.registries.identified.ResourceLocation

internal object ContentSkeletalModelNames {
    // Keep the original relative path for nested item armor and block models.
    fun texture(source: ResourceLocation): ResourceLocation? {
        if (!source.path.startsWith("geo/") || !source.path.endsWith(".geo.json")) return null
        val path = source.path.removePrefix("geo/").removeSuffix(".geo.json")
        if (path.isBlank() || path.split('/').any { it.isEmpty() || it == ".." || it == "." }) return null
        val relative = when {
            path.startsWith("item/") || path.startsWith("block/") || path.startsWith("gear/") -> path
            '/' !in path -> "gear/$path"
            else -> return null
        }
        return ResourceLocation(source.namespace, "textures/$relative.png")
    }

    fun model(source: ResourceLocation, identifier: String): ResourceLocation {
        val safeSource = source.path.lowercase().replace(Regex("[^a-z0-9/._-]"), "_")
        val safeIdentifier = identifier.lowercase().replace(Regex("[^a-z0-9/._-]"), "_")
        return ResourceLocation("minosoft", "content/${source.namespace}/$safeSource/$safeIdentifier.smodel")
    }

    fun entity(content: de.bixilon.minosoft.assets.model.skeletal.SkeletalContent): ResourceLocation {
        val file = content.source.path.substringAfterLast('/')
        val path = when {
            file.endsWith(".geo.json", ignoreCase = true) -> file.dropLast(".geo.json".length)
            else -> file.substringBeforeLast('.')
        }
        return ResourceLocation(content.source.namespace, path)
    }
}
