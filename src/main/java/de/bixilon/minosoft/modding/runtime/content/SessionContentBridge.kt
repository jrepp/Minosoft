/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.data.registries.identified.SourceIdentity
import de.bixilon.minosoft.data.registries.identified.SourceIdentified
import de.bixilon.minosoft.data.registries.blocks.MinecraftBlocks
import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperties
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import de.bixilon.minosoft.data.registries.shapes.aabb.AABB
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.BlockShapeSnapshot
import de.bixilon.minosoft.data.registries.blocks.types.properties.shape.ContextualBlockShape
import de.bixilon.minosoft.modding.api.content.ContentDefinition
import de.bixilon.minosoft.modding.api.content.WorldContent

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.data.registries.blocks.types.properties.InteractBlockHandler
import de.bixilon.minosoft.input.interaction.InteractionResults
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.assets.model.skeletal.gecko.runtime.GeckoLibBlockEntityModelRegistry
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.types.entity.BlockWithEntity
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.data.registries.blocks.settings.BlockSettings
import de.bixilon.minosoft.data.registries.blocks.properties.BlockProperty
import de.bixilon.minosoft.data.registries.blocks.properties.list.BlockPropertyList
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.state.manager.PropertyStateManager
import de.bixilon.minosoft.data.registries.blocks.state.manager.SingleStateManager
import de.bixilon.minosoft.data.registries.blocks.types.Block
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.items.Item
import de.bixilon.minosoft.data.registries.item.items.block.PlaceableItem
import de.bixilon.minosoft.data.registries.item.stack.StackableItem
import de.bixilon.minosoft.data.registries.item.items.tool.properties.requirement.ToolDropRequirement
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.listener.CallbackEventListener.Companion.listen
import de.bixilon.minosoft.modding.event.listener.EventListener
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.util.logging.Log
import de.bixilon.minosoft.util.logging.LogLevels
import de.bixilon.minosoft.util.logging.LogMessageType
import java.util.Collections
import java.util.WeakHashMap

data class ContentRegistryEntry(
    val paletteId: Int,
    val identifier: String,
    val block: Boolean,
    val item: Boolean,
)

data class ContentRegistryState(
    val paletteId: Int,
    val identifier: String,
    val properties: Map<String, String>,
)

data class ContentRegistrySnapshot(
    val namespace: String,
    val fingerprint: String,
    val entries: List<ContentRegistryEntry>,
    val states: List<ContentRegistryState>,
) {
    private val byPaletteId = entries.associateBy(ContentRegistryEntry::paletteId)
    private val byIdentifier = entries.associateBy(ContentRegistryEntry::identifier)
    private val statesByPaletteId = states.associateBy(ContentRegistryState::paletteId)
    private val statesByIdentity = states.associateBy { it.identifier to it.properties }

    fun identifier(paletteId: Int): String? = byPaletteId[paletteId]?.identifier
    fun paletteId(identifier: String): Int? = byIdentifier[identifier]?.paletteId
    fun state(paletteId: Int): ContentRegistryState? = statesByPaletteId[paletteId]
    fun statePaletteId(identifier: String, properties: Map<String, String> = emptyMap()): Int? = statesByIdentity[identifier to properties]?.paletteId

    fun validate(content: WorldContent) {
        require(namespace == content.namespace) { "Registry namespace mismatch: $namespace != ${content.namespace}" }
        require(fingerprint == content.fingerprint) { "Registry fingerprint mismatch for $namespace." }
        require(entries.map { it.identifier } == content.content.map { it.id }) { "Registry entry mismatch for $namespace." }
        val expectedStates = content.blocks.flatMap { definition -> definition.stateProperties().map { definition.id to it } }
        require(states.map { it.identifier to it.properties } == expectedStates) { "Registry block-state mismatch for $namespace." }
    }

    companion object {
        fun of(content: WorldContent): ContentRegistrySnapshot {
            val entries = content.content.mapIndexed { index, definition ->
                ContentRegistryEntry(index + MOD_PALETTE_BASE, definition.id, definition.hasBlockState, definition.hasItemModel)
            }
            var stateId = MOD_STATE_PALETTE_BASE
            val states = buildList {
                for (definition in content.blocks) {
                    val properties = definition.stateProperties()
                    require(size.toLong() + properties.size <= MAX_TOTAL_STATES) {
                        "Content namespace ${content.namespace} exceeds the $MAX_TOTAL_STATES total block-state limit."
                    }
                    properties.mapTo(this) { ContentRegistryState(stateId++, definition.id, it) }
                }
            }
            return ContentRegistrySnapshot(content.namespace, content.fingerprint, entries, states)
        }

        private const val MOD_PALETTE_BASE = 0x01000000
        private const val MOD_STATE_PALETTE_BASE = 0x02000000
        private const val MAX_TOTAL_STATES = 1_000_000
    }
}

private class ContentStringProperty(name: String, private val values: List<String>) : BlockProperty<String>(name) {
    override fun parse(value: Any): String = value.toString().lowercase().also {
        require(it in values) { "Invalid $name value: $value (expected one of $values)" }
    }

    override fun iterator(): Iterator<String> = values.iterator()
}

private class ContentPropertyList(definition: ContentDefinition) : BlockPropertyList {
    val entries = definition.blockProperties.mapValues { (name, values) -> ContentStringProperty(name, values) }

    override fun get(name: String): BlockProperty<*>? = entries[name]

    override fun unpack(): List<Map<BlockProperty<*>, Any>> {
        var states: List<Map<BlockProperty<*>, Any>> = listOf(emptyMap())
        for (property in entries.values) {
            states = states.flatMap { state -> property.map { value -> state + (property to value) } }
        }
        return states
    }
}

private val panelBounds = listOf(
    AABB(0.25, 0.0, 0.25, 0.75, 0.125, 0.75), AABB(0.25, 0.875, 0.25, 0.75, 1.0, 0.75),
    AABB(0.25, 0.25, 0.0, 0.75, 0.75, 0.125), AABB(0.25, 0.25, 0.875, 0.75, 0.75, 1.0),
    AABB(0.0, 0.25, 0.25, 0.125, 0.75, 0.75), AABB(0.875, 0.25, 0.25, 1.0, 0.75, 0.75),
)

open class ContentBlock @JvmOverloads constructor(
    identifier: ResourceLocation,
    session: PlaySession,
    val definition: ContentDefinition,
    private val geometry: Block? = null,
    private val passable: Boolean = false,
    private val fixed: Map<String, String> = emptyMap(),
    override val sourceIdentity: SourceIdentity? = null,
    private val mountedPanel: Boolean = false,
    private val sliding: Boolean = false,
    override val contextualShapeFallback: BlockShapeSnapshot? = null,
) : Block(identifier, BlockSettings(session.version)), CollidableBlock, OutlinedBlock, SourceIdentified, ContextualBlockShape, InteractBlockHandler, ToolDropRequirement {
    override val collisionShape get() = if (geometry == null && !passable && !mountedPanel) AABB.BLOCK else null
    override val outlineShape get() = if (passable) AABB.BLOCK else collisionShape

    override val translationKey = ResourceLocation.of("minecraft:${super.translationKey.path}")
    override val hardness = definition.mining?.hardness ?: 3.0f
    override val requiresCorrectToolForDrops = definition.mining?.requiresCorrectToolForDrops ?: false
    // Explicit mining metadata uses ordinary synchronized tool/tier tags. Preserve
    // legacy content's permissive behavior when no mining contract was supplied.
    override fun isCorrectTool(item: Item) = definition.mining == null
    override val lightProperties get() = if (geometry != null) null else if (definition.nonOpaque)
        de.bixilon.minosoft.data.registries.blocks.light.TransparentProperty else de.bixilon.minosoft.data.registries.blocks.light.OpaqueProperty
    private val contentProperties = ContentPropertyList(definition)
    override val properties: BlockPropertyList = contentProperties

    // A retracted sliding leaf occupies just the three-pixel jamb on its hinge side.
    private fun slidingJamb(facing: String, hinge: String): AABB {
        val left = hinge == "left"
        val edge = 13.0 / 16.0
        val width = 3.0 / 16.0
        val x = if (facing == "west" || (facing == "south" && left) || (facing == "north" && !left)) edge else 0.0
        val z = if (facing == "north" || (facing == "west" && left) || (facing == "east" && !left)) edge else 0.0
        return AABB(x, 0.0, z, x + width, 1.0, z + width)
    }

    // Use the session's vanilla shapes while keeping content IDs, string properties and models.
    private fun createState(values: Map<BlockProperty<*>, Any>): BlockState {
        if (mountedPanel) {
            val side = values.values.single().toString().toInt() / 16
            val bounds = panelBounds[side]
            return BlockState(this, values, flags, definition.luminance, collisionShape = bounds, outlineShape = bounds)
        }
        val template = geometry ?: return BlockState(this, values, flags, luminance = definition.luminance)
        val parsed = if (template.identifier == MinecraftBlocks.WHITE_CARPET) {
            // Belt direction and flipping select artwork. The thin collision template has one state.
            emptyMap()
        } else if (template.identifier == MinecraftBlocks.IRON_BARS) {
            val mask = values.values.single().toString().toInt()
            val directions = listOf("north", "east", "south", "west")
            val links = directions.mapIndexed { i, direction -> direction to ((mask and (1 shl i)) != 0).toString() }
            (links + ("waterlogged" to "false")).associate { (key, value) -> BlockProperties.parseProperty(template, key, value) }
        } else if (fixed.isEmpty()) {
            values.map { (key, value) -> BlockProperties.parseProperty(template, key.name, value) }.toMap()
        } else {
            fixed.map { (key, value) -> BlockProperties.parseProperty(template, key, value) }.toMap()
        }
        val native = template.states.single { it.properties == parsed }
        if (sliding) {
            val parts = values.entries.associate { it.key.name to it.value.toString() }
            if (parts["open"] == "true") {
                val bounds = slidingJamb(parts.getValue("facing"), parts.getValue("hinge"))
                return BlockState(this, values, flags, definition.luminance,
                    collisionShape = bounds, outlineShape = bounds, lightProperties = template.getLightProperties(native))
            }
        }
        return BlockState(this, values, flags, definition.luminance,
            collisionShape = (template as CollidableBlock).getCollisionShape(native),
            outlineShape = (template as OutlinedBlock).getOutlineShape(native),
            lightProperties = template.getLightProperties(native))
    }

    init {
        val stateProperties = properties.unpack()
        if (stateProperties.size == 1 && stateProperties.single().isEmpty()) {
            val state = createState(emptyMap())
            this::states.forceSet(SingleStateManager(state))
        } else {
            val states = stateProperties.mapTo(linkedSetOf()) { createState(it) }
            val values: Map<BlockProperty<*>, Array<Any>> = contentProperties.entries.values.associate { property ->
                (property as BlockProperty<*>) to property.map { it as Any }.toTypedArray()
            }
            val default = definition.defaultProperties?.let { properties ->
                requireNotNull(states.firstOrNull { state -> state.properties.all { (property, value) ->
                    properties[property.name]?.let { property.parse(it) } == value
                } && state.properties.size == properties.size }) { "Invalid default properties for $identifier" }
            } ?: states.first()
            this::states.forceSet(PropertyStateManager(values, states, default))
        }
    }

    override fun interact(session: PlaySession, target: BlockTarget, hand: Hands, stack: ItemStack?): InteractionResults =
        if (definition.consumesInteraction && !session.player.isSneaking) InteractionResults.SUCCESS else InteractionResults.IGNORED

    fun state(properties: Map<String, String>): BlockState {
        val parsed = properties.map { (name, value) ->
            val property = requireNotNull(this.properties[name]) { "Unknown property $name for $identifier" }
            property to requireNotNull(property.parse(value))
        }.toMap()
        return states.first { it.properties == parsed }
    }
}

/** A source-native block-entity host only for an explicitly registered Gecko route. */
class SkeletalContentBlock(
    identifier: ResourceLocation,
    session: PlaySession,
    definition: ContentDefinition,
) : ContentBlock(identifier, session, definition), BlockWithEntity<BlockEntity> {
    override fun interact(session: PlaySession, target: BlockTarget, hand: Hands, stack: ItemStack?): InteractionResults =
        super<BlockWithEntity>.interact(session, target, hand, stack)

    override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState): BlockEntity? {
        if (GeckoLibBlockEntityModelRegistry.identity(identifier) == null) return null
        return SkeletalContentBlockEntity(session, position, state)
    }
}

class SkeletalContentBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state)

open class ContentItem(identifier: ResourceLocation) : Item(identifier), StackableItem {
    override val translationKey = ResourceLocation.of("minecraft:${super.translationKey.path}")
}

class ContentBlockItem(
    identifier: ResourceLocation,
    private val contentBlock: ContentBlock,
) : ContentItem(identifier), PlaceableItem, SourceIdentified {
    override val sourceIdentity get() = contentBlock.sourceIdentity
    override val translationKey get() = contentBlock.translationKey
    override fun getPlacementState(session: PlaySession, target: BlockTarget, stack: ItemStack): BlockState =
        ContentPlacementRules.predict(session, contentBlock, target, stack)
}

data class SessionContent(
    val snapshot: ContentRegistrySnapshot,
    val blocks: Map<String, ContentBlock>,
    val items: Map<String, ContentItem>,
)

object SessionContentBridge {
    private val sessions = Collections.synchronizedMap(WeakHashMap<PlaySession, SessionContent>())

    fun register(
        owner: String,
        content: WorldContent,
        accepts: (PlaySession) -> Boolean = { true },
    ): AutoCloseable {
        val snapshot = ContentRegistrySnapshot.of(content)
        snapshot.validate(content)
        val sessionListeners = Collections.synchronizedMap(WeakHashMap<PlaySession, EventListener>())
        val createListener = GlobalEventMaster.listen<PlaySessionCreateEvent> { created ->
            val session = created.session
            if (!accepts(session)) return@listen
            val listener = session.events.listen<RegistriesLoadEvent> registry@{ event ->
                if (event.state != RegistriesLoadEvent.States.POST) return@registry
                install(owner, event.session, content, snapshot)
            }
            sessionListeners[session] = listener
        }
        return AutoCloseable {
            GlobalEventMaster.unregister(createListener)
            synchronized(sessionListeners) {
                for ((session, listener) in sessionListeners) {
                    session.events.unregister(listener)
                }
                sessionListeners.clear()
            }
            synchronized(sessions) {
                sessions.entries.removeIf { it.value.snapshot == snapshot }
            }
        }
    }

    fun session(session: PlaySession): SessionContent? = sessions[session]

    /** Explicit local authoring only. Never infer registered blocks from arbitrary resource packs. */
    internal fun installLocalPreview(session: PlaySession) {
        val path = System.getenv("MINOSOFT_LOCAL_BLOCKS")?.takeIf { it.isNotBlank() } ?: return
        require(session.connection is de.bixilon.minosoft.local.LocalConnection)
        val content = de.bixilon.minosoft.modding.loader.fabric.FabricWorldContentReader.readLocalPreview(java.nio.file.Path.of(path))
        for (definition in content.blocks) {
            require(session.registries.block[ResourceLocation.of(definition.id)] == null) {
                "Local preview cannot replace registered block ${definition.id}"
            }
        }
        val snapshot = ContentRegistrySnapshot.of(content)
        snapshot.validate(content)
        install("local-preview", session, content, snapshot)
    }

    private fun install(owner: String, session: PlaySession, content: WorldContent, snapshot: ContentRegistrySnapshot) {
        check(sessions[session] == null) { "Content ${content.namespace} is already installed in this session." }
        val blocks = linkedMapOf<String, ContentBlock>()
        val items = linkedMapOf<String, ContentItem>()
        for (entry in snapshot.entries) {
            val identifier = ResourceLocation.of(entry.identifier)
            val definition = content.content.single { it.id == entry.identifier }
            val block = if (definition.hasBlockState) (when {
                ContentBlockEntities.contains(identifier) -> EntityContentBlock(identifier, session, definition)
                GeckoLibBlockEntityModelRegistry.identity(identifier) != null -> SkeletalContentBlock(identifier, session, definition)
                else -> ContentBlock(identifier, session, definition)
            }).also {
                session.registries.block.add(entry.paletteId, it)
                blocks[entry.identifier] = it
            } else null
            if (definition.hasItemModel) {
                val item = if (block == null) ContentItem(identifier) else ContentBlockItem(identifier, block)
                session.registries.item.add(entry.paletteId, item)
                items[entry.identifier] = item
            }
        }
        for (state in snapshot.states) {
            val block = requireNotNull(blocks[state.identifier])
            session.registries.blockState[state.paletteId] = block.state(state.properties)
        }
        sessions[session] = SessionContent(snapshot, blocks, items)
        Log.log(LogMessageType.MOD_LOADING, LogLevels.INFO) {
            "CONTENT_REGISTRY_SYNCED namespace=${content.namespace} fingerprint=${content.fingerprint} blocks=${blocks.size} items=${items.size} registry=${snapshot.entries.size} states=${snapshot.states.size} owner=$owner"
        }
    }
}

private fun ContentDefinition.stateProperties(): List<Map<String, String>> {
    var states: List<Map<String, String>> = listOf(emptyMap())
    for ((name, values) in blockProperties) {
        require(values.isNotEmpty()) { "Content block property $name has no values." }
        require(states.size.toLong() * values.size <= MAX_STATES_PER_BLOCK) {
            "Content block $id exceeds the $MAX_STATES_PER_BLOCK expanded-state limit."
        }
        states = states.flatMap { state -> values.map { value -> state + (name to value) } }
    }
    return states
}

private const val MAX_STATES_PER_BLOCK = 65_536
