/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.fabric

import de.bixilon.minosoft.data.registries.identified.SourceIdentity
import de.bixilon.minosoft.data.registries.identified.SourceIdentified
import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.NetworkConnection
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path

/** Explicit local Fabric lab export. Never load paths or state definitions supplied by a peer. */
internal class FabricLabRegistry private constructor(private val root: JsonNode) {
    val orders = linkedMapOf<ResourceLocation, List<Map<String, String>>>()
    val entities = linkedMapOf<ResourceLocation, FabricRemoteEntityDefinition>()
    private val blocks = linkedMapOf<ResourceLocation, FabricContentBlock>()
    private val first = linkedMapOf<ResourceLocation, Int>()
    private val items = linkedMapOf<ResourceLocation, FabricContentItem>()

    fun checkOffsets(states: List<de.bixilon.minosoft.data.registries.blocks.state.BlockState>) {
        for ((id, offset) in first) {
            require(states.getOrNull(offset)?.block === blocks[id] && states.getOrNull(offset - 1)?.block !== blocks[id]) {
                "Fabric state offset mismatch for $id at $offset"
            }
        }
    }

    fun validate(decoded: Map<ResourceLocation, Map<ResourceLocation, Int>>) {
        validateIds(root.path("blocks"), decoded.getValue(FabricRemoteRegistrySync.BLOCK))
        validateIds(root.path("items"), decoded.getValue(ResourceLocation.of("minecraft:item")), true)
        validateIds(root.path("entities"), decoded[FabricRemoteRegistrySync.ENTITY_TYPE].orEmpty())
    }

    private fun install(session: PlaySession, remote: Map<ResourceLocation, Int>, itemIds: Map<ResourceLocation, Int>) {
        for ((id, block) in blocks) session.registries.block.add(remote.getValue(id), block)
        for ((id, item) in items) session.registries.item.add(itemIds.getValue(id), item)
    }

    companion object {
        // The template supplies collision. Only the four visual base slots can vary independently.
        internal fun checkFixedProperties(properties: Map<String, List<String>>) {
            require(properties.isEmpty() || properties.keys == setOf("base") &&
                properties.getValue("base").toSet() == setOf("0", "1", "2", "3")) {
                "Fixed lab shapes only support the four saved material slots"
            }
        }

        private val fixedStairs = (0..7).map { "stair$it" }.toSet()
        private val token = Regex("[a-z0-9_-]{1,64}")
        private const val MAX_ENTRIES = 8192
        private const val MAX_STATES_PER_BLOCK = 512
        private const val LIMIT = 4 * 1024 * 1024

        internal fun validateIds(nodes: JsonNode, remote: Map<ResourceLocation, Int>, item: Boolean = false) {
            require(nodes.isObject && nodes.size() <= MAX_ENTRIES)
            val custom = remote.filterKeys { it.namespace != "minecraft" }
            require(custom.size == nodes.size() && remote.values.toSet().size == remote.size)
            for ((id, raw) in custom) {
                val node = nodes.path(id.toString())
                val number = if (item) node else node.path("raw")
                require(number.isInt && number.intValue() == raw && raw in 0..65535) { "Lab registry mismatch for $id" }
            }
        }

        internal fun order(nodes: JsonNode): List<Map<String, String>> {
            require(nodes.isArray && nodes.size() in 1..MAX_STATES_PER_BLOCK)
            val states = nodes.map { state ->
                require(state.isObject && state.size() <= 12)
                state.properties().associate { (name, value) ->
                    require(name.matches(token) && value.isTextual && value.asText().matches(token))
                    name to value.asText()
                }
            }
            require(states.distinct().size == states.size && states.all { it.keys == states.first().keys })
            var size = 1
            for (key in states.first().keys) {
                size *= states.map { it.getValue(key) }.distinct().size
                require(size <= states.size)
            }
            require(size == states.size)
            return states
        }

        internal fun sourceIdentity(node: JsonNode): SourceIdentity? {
            val source = node.get("source") ?: return null
            val id = source.path("id").asText("")
            val name = source.path("name").asText("")
            require(id.matches(Regex("[a-z0-9_-]{1,64}:[a-z0-9_./-]{1,128}")))
            require(name.length in 1..160 && name.isNotBlank() && name.none { it.isISOControl() || it == '§' })
            return SourceIdentity(ResourceLocation.of(id), name)
        }

        internal fun itemSources(root: JsonNode): Map<ResourceLocation, SourceIdentity> {
            val sources = root.get("itemSources") ?: return emptyMap()
            require(sources.isObject && sources.size() <= MAX_ENTRIES)
            val recovered = Regex("forge_unification:(stored|produce)_[a-z0-9_]+")
            return sources.properties().associate { (key, value) ->
                require(key.matches(recovered) && root.path("items").has(key) && !root.path("blocks").has(key))
                ResourceLocation.of(key) to requireNotNull(sourceIdentity(value))
            }
        }

        internal fun readExport(file: String): JsonNode {
            val path = Path.of(file)
            require(Files.isRegularFile(path))
            val bytes = Files.newInputStream(path).use { it.readNBytes(LIMIT + 1) }
            require(bytes.size <= LIMIT)
            return Jackson.MAPPER.readTree(bytes)
        }

        fun preload(session: PlaySession): FabricLabRegistry? {
            val file = System.getenv("MINOSOFT_LAB_REGISTRY") ?: return null
            val address = (session.connection as? NetworkConnection)?.address ?: return null
            if (address.hostname != "127.0.0.1" || address.toString() != System.getenv("MINOSOFT_LAB_ADDRESS")) return null
            require(session.version.name == "1.20.4")
            val root = readExport(file)
            ContentForgeCompatibilityAdapter.verifySession(root)
            require(root.path("minecraft").asText() == session.version.name)
            val identifier = Regex("[a-z0-9_-]{1,64}:[a-z0-9_-]{1,128}")
            fun ids(key: String): Map<ResourceLocation, Int> {
                val nodes = root.path(key)
                require(nodes.isObject && nodes.size() <= MAX_ENTRIES)
                val values = nodes.properties().associate { (name, node) ->
                    require(name.matches(identifier))
                    ResourceLocation.of(name) to (if (key == "items") node else node.path("raw")).asInt(-1)
                }
                validateIds(nodes, values, key == "items")
                return values
            }
            val blocks = ids("blocks")
            val items = ids("items")
            val aliases = itemSources(root)
            val entities = ids("entities")
            val lab = FabricLabRegistry(root)
            var total = 0
            for ((id, raw) in blocks) {
                if (id.namespace == "minecraft") continue
                require(session.registries.block[id] == null && session.registries.block.getOrNull(raw) == null)
                val node = root.path("blocks").path(id.toString())
                val states = order(node.path("states"))
                total += states.size
                require(total <= 16384)
                val properties = states.first().keys.associateWith { key -> states.map { it.getValue(key) }.distinct() }
                val definition = FabricContentDefinition(id.toString(), true, id in items, properties,
                    node.path("nonOpaque").asBoolean(), node.path("luminance").asInt(-1))
                val shape = node.path("geometry").asText("generic")
                val fixed = when (shape) {
                    "upper", "lower" -> mapOf("type" to if (shape == "upper") "top" else "bottom", "waterlogged" to "false")
                    in fixedStairs -> {
                        val bits = shape.last().digitToInt()
                        mapOf("facing" to listOf("east", "west", "south", "north")[bits and 3],
                            "half" to if (bits < 4) "bottom" else "top", "shape" to "straight", "waterlogged" to "false")
                    }
                    else -> emptyMap()
                }
                if (fixed.isNotEmpty()) checkFixedProperties(properties)
                val template = when (shape) {
                    "generic", "passable" -> null
                    "door", "sliding" -> "minecraft:oak_door"
                    "hatch" -> "minecraft:oak_trapdoor"
                    "carpet" -> "minecraft:white_carpet"
                    "glow_panel" -> {
                        require(properties.keys == setOf("panel") && properties.getValue("panel").toSet() == (0..95).map(Int::toString).toSet())
                        null
                    }
                    "screen" -> {
                        require(properties.keys == setOf("links") && properties.getValue("links").toSet() == (0..15).map { it.toString() }.toSet())
                        "minecraft:iron_bars"
                    }
                    "stairs", in fixedStairs -> "minecraft:brick_stairs"
                    "slab", "upper", "lower" -> "minecraft:brick_slab"
                    else -> error("Unknown lab geometry for $id")
                }?.let { requireNotNull(session.registries.block[ResourceLocation.of(it)]) }
                lab.blocks[id] = FabricContentBlock(id, session, definition, template, passable = shape == "passable",
                    fixed = fixed, sourceIdentity = sourceIdentity(node), mountedPanel = shape == "glow_panel",
                    sliding = shape == "sliding")
                lab.first[id] = node.path("first").asInt(-1)
                lab.orders[id] = states
            }
            for ((id, raw) in items) {
                if (id.namespace == "minecraft") continue
                require(session.registries.item[id] == null && session.registries.item.getOrNull(raw) == null)
                val alias = aliases[id]
                lab.items[id] = lab.blocks[id]?.let { FabricContentBlockItem(id, it) }
                    ?: alias?.let { RecoveredMiningTool.create(id, it) }
                    ?: if (alias == null) FabricContentItem(id) else object : FabricContentItem(id), SourceIdentified {
                        override val sourceIdentity = alias
                    }
            }
            for (id in entities.keys) {
                if (id.namespace == "minecraft") continue
                val node = root.path("entities").path(id.toString())
                lab.entities[id] = FabricRemoteEntityDefinition(id, node.path("width").floatValue(), node.path("height").floatValue(),
                    FabricRemoteEntityKind.valueOf(node.path("kind").asText()))
            }
            // Model baking precedes network configuration. Keep the same instances for both.
            lab.install(session, blocks, items)
            return lab
        }
    }
}
