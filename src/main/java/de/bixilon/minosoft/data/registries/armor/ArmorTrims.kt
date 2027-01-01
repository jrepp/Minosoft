/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

package de.bixilon.minosoft.data.registries.armor

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.registries.Registries
import de.bixilon.minosoft.data.registries.registries.registry.RegistryItem
import de.bixilon.minosoft.data.registries.registries.registry.codec.IdentifierCodec
import de.bixilon.minosoft.util.KUtil.toResourceLocation

class TrimPattern(override val identifier: ResourceLocation, val asset: ResourceLocation) : RegistryItem() {
    companion object : IdentifierCodec<TrimPattern> {
        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): TrimPattern {
            val asset = data["asset_id"] as? String ?: return TrimPattern(identifier, identifier)
            return TrimPattern(identifier, asset.toResourceLocation())
        }
    }
}

class TrimMaterial(
    override val identifier: ResourceLocation,
    val assetName: String,
    val overrides: Map<String, String>,
) : RegistryItem() {
    companion object : IdentifierCodec<TrimMaterial> {
        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): TrimMaterial {
            val overrides = mutableMapOf<String, String>()
            val values = data["override_armor_materials"] as? Map<*, *>
            for ((key, value) in values.orEmpty()) {
                if (key is String && value is String) overrides[key.removePrefix("minecraft:")] = value
            }
            return TrimMaterial(identifier, data["asset_name"] as? String ?: identifier.path, overrides)
        }
    }
}
