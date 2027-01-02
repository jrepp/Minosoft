/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.json.JsonMapper
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Declarative asset-pipeline contributions read from a pack's
 * `metadata/assets-contributions.json` (or a mod jar's
 * `META-INF/minosoft-assets.json`).
 *
 * Lets a NeoForge pack enable the generic model normalizers and item-view
 * rewrites without a bespoke Kotlin loader section — new integrations become
 * configuration instead of code.
 *
 * Schema v1:
 * ```json
 * {
 *   "schema": 1,
 *   "elementLighting": true,
 *   "compositeModels": true,
 *   "objModels": false,
 *   "itemViews": ["mekanism:models/item/meka_tool.json"]
 * }
 * ```
 */
data class AssetContributions(
    val elementLighting: Boolean = false,
    val compositeModels: Boolean = false,
    val objModels: Boolean = false,
    val itemViews: Set<ResourceLocation> = emptySet(),
) {
    val isEmpty: Boolean get() = !elementLighting && !compositeModels && !objModels && itemViews.isEmpty()

    companion object {
        val EMPTY = AssetContributions()
        private const val MAX_BYTES = 64 * 1024
        private const val MAX_ITEMS = 256
        private val JSON = JsonMapper.builder().build()
        private val IDENTIFIER = Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")

        fun readFile(path: Path): AssetContributions {
            if (!Files.isRegularFile(path)) return EMPTY
            val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_BYTES + 1) }
            require(bytes.size <= MAX_BYTES) { "Asset contributions manifest exceeds $MAX_BYTES bytes." }
            return decode(bytes)
        }

        fun decode(bytes: ByteArray): AssetContributions {
            val root: JsonNode = try {
                JSON.readTree(bytes)
            } catch (error: IOException) {
                throw IllegalArgumentException("Invalid asset contributions manifest.", error)
            } catch (error: Exception) {
                throw IllegalArgumentException("Invalid asset contributions manifest.", error)
            }
            require(root.isObject) { "Asset contributions manifest must be a JSON object." }
            require(root.path("schema").isIntegralNumber && root.path("schema").canConvertToInt() && root.path("schema").intValue() == 1) {
                "Unsupported asset contributions schema."
            }
            val itemViews = LinkedHashSet<ResourceLocation>()
            val viewsNode = root.path("itemViews")
            if (!viewsNode.isMissingNode && !viewsNode.isNull) {
                require(viewsNode.isArray && viewsNode.size() <= MAX_ITEMS) { "Invalid asset contributions itemViews list." }
                for (entry in viewsNode) {
                    require(entry.isTextual) { "Asset contribution item view must be a resource location string." }
                    val raw = entry.textValue()
                    require(raw.length <= 256 && IDENTIFIER.matches(raw)) { "Invalid item view identifier: $raw" }
                    itemViews += ResourceLocation.of(raw)
                }
            }
            return AssetContributions(
                elementLighting = bool(root, "elementLighting"),
                compositeModels = bool(root, "compositeModels"),
                objModels = bool(root, "objModels"),
                itemViews = itemViews,
            )
        }

        private fun bool(root: JsonNode, field: String): Boolean {
            val node = root.path(field)
            if (node.isMissingNode || node.isNull) return false
            require(node.isBoolean) { "Asset contributions field '$field' must be a boolean." }
            return node.booleanValue()
        }
    }
}
