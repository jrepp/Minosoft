/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.minosoft.commands.nodes.SessionNode.Companion.COMMAND_PREFIX
import de.bixilon.minosoft.data.abilities.Gamemodes
import de.bixilon.minosoft.data.container.Container
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.container.types.MerchantContainer
import de.bixilon.minosoft.data.container.types.PlayerInventory
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.minosoft.data.entities.entities.Entity
import de.bixilon.minosoft.data.entities.entities.player.Hands
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.item.stack.StackableItem
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.packets.c2s.play.block.BlockInteractC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.container.ContainerClickC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.interact.EntityAttackC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.interact.EntityEmptyInteractC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.entity.player.SwingArmC2SP
import de.bixilon.minosoft.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import java.util.concurrent.CompletableFuture

/**
 * Lets a tool act as the player: use and attack entities, trade, click in containers, place and break blocks, and
 * run server commands. It needs no window. Every action goes to the server like a player's own, and the server
 * decides; a result says what was sent, and the samples show what came of it.
 */
object WorldInteractionOperations {
    const val MAX_ENTITIES = 256
    const val MAX_ENTITY_RADIUS = 128.0
    const val MAX_COMMAND_LENGTH = 256
    private const val MAX_SLOT = 256

    /** A little more than a player reaches, since the distance is measured to the middle of a block or entity. */
    const val REACH = 6.0

    fun register(operations: DebugOperationRegistry, session: () -> PlaySession) {
        fun operation(name: String, summary: String, reads: Boolean = false, schema: ObjectNode = schema(), work: (PlaySession, JsonNode) -> ObjectNode) {
            operations.register("client", name, descriptor(summary, reads, schema)) { _, body ->
                CompletableFuture.completedFuture(DebugOperationResult.json(work(session(), body)))
            }
        }
        val entity = schema("entityId" to "integer", "sneaking" to "boolean", required = listOf("entityId"))
        val block = schema("x" to "integer", "y" to "integer", "z" to "integer", "face" to "string", required = listOf("x", "y", "z"))

        operation("world.entities", "List loaded entities around the player, the closest first", reads = true, schema("type" to "string", "radius" to "number", "limit" to "integer"), work = ::entities)
        operation("player.command", "Run a server command as the player", schema = schema("command" to "string", required = listOf("command")), work = ::command)
        operation("player.look", "Turn the player", schema = schema("yaw" to "number", "pitch" to "number", required = listOf("yaw", "pitch")), work = ::look)
        operation("player.hold", "Select a hotbar slot and, in creative mode, put an item there", schema = schema("slot" to "integer", "item" to "string", "count" to "integer", required = listOf("slot")), work = ::hold)
        operation("player.use-entity", "Use an entity with the main hand", schema = entity, work = ::useEntity)
        operation("player.attack-entity", "Attack an entity with the main hand", schema = entity, work = ::attackEntity)
        operation("player.use-block", "Use a block, or place the held block against one of its faces", schema = block, work = ::useBlock)
        operation("player.break-block", "Break a block in creative mode", schema = block, work = ::breakBlock)
        operation("container.sample", "Show the open container, and what a merchant offers", reads = true) { it, _ -> container(it) }
        operation("container.click", "Click a slot of the open container; quick moves the whole stack over", schema = schema("slot" to "integer", "quick" to "boolean", required = listOf("slot")), work = ::click)
        operation("container.close", "Close the open container") { it, _ -> close(it) }
        operation("merchant.select", "Pay for a trade of the open merchant; click slot ${MerchantContainer.RESULT_SLOT} to take what is sold", schema = schema("trade" to "integer", required = listOf("trade")), work = ::selectTrade)
    }

    private fun entities(session: PlaySession, body: JsonNode): ObjectNode {
        val radius = body.number("radius", 32.0, 0.0..MAX_ENTITY_RADIUS)
        val limit = body.integer("limit", 64, 1..MAX_ENTITIES)
        val type = body.text("type")?.let(::identifier)
        val player = session.player
        val position = player.physics.position
        val found = session.world.entities.getInRadius(position, radius) { it !== player && (type == null || it.type.identifier == type) }
            .sortedBy { distance(position, it.physics.position) }
        val result = node().put("found", found.size)
        val list = result.putArray("entities")
        for (entity in found) {
            if (list.size() >= limit) break
            val id = session.world.entities.getId(entity) ?: continue // removed meanwhile
            list.addObject().describe(session, id, entity).put("distance", distance(position, entity.physics.position))
        }
        return result
    }

    private fun ObjectNode.describe(session: PlaySession, id: Int, entity: Entity): ObjectNode {
        val position = entity.physics.position
        return put("id", id).put("uuid", session.world.entities.getUUID(entity)?.toString()).put("type", entity.type.identifier.toString())
            .put("name", entity.customName?.message).put("x", position.x).put("y", position.y).put("z", position.z)
    }

    private fun command(session: PlaySession, body: JsonNode): ObjectNode {
        val command = body.text("command")!!.removePrefix(COMMAND_PREFIX.toString())
        if (command.isBlank() || command.length > MAX_COMMAND_LENGTH) throw invalid("a command has 1..$MAX_COMMAND_LENGTH characters")
        try {
            session.util.typeChat("$COMMAND_PREFIX$command")
        } catch (error: Exception) {
            throw invalid("the command was not sent: ${error.message}")
        }
        return node().put("sent", command)
    }

    private fun look(session: PlaySession, body: JsonNode): ObjectNode {
        val rotation = EntityRotation(body.number("yaw", 0.0, -180.0..180.0).toFloat(), body.number("pitch", 0.0, -90.0..90.0).toFloat())
        session.player.forceRotate(rotation)
        return node().put("yaw", rotation.yaw).put("pitch", rotation.pitch)
    }

    private fun hold(session: PlaySession, body: JsonNode): ObjectNode {
        val slot = body.integer("slot", 0, 0 until PlayerInventory.HOTBAR_SLOTS)
        val items = session.player.items
        body.text("item")?.let { name ->
            if (session.player.gamemode != Gamemodes.CREATIVE) throw invalid("only creative mode creates items")
            val item = session.registries.item[identifier(name)] ?: throw invalid("unknown item: $name")
            val stack = ItemStack(item, body.integer("count", 1, 1..if (item is StackableItem) item.maxStackSize else 1))
            val inventorySlot = PlayerInventory.HOTBAR_OFFSET + slot
            session.connection.send(ItemStackCreateC2SP(inventorySlot, stack))
            items.inventory.items[inventorySlot] = stack
        }
        items.hotbar = slot
        session.connection.send(HotbarSlotC2SP(slot))
        return node().put("slot", slot).also { it.putStack("item", items.inventory.items[PlayerInventory.HOTBAR_OFFSET + slot]) }
    }

    private fun useEntity(session: PlaySession, body: JsonNode): ObjectNode {
        val (id, entity) = reachable(session, body)
        val sneaking = body.path("sneaking").asBoolean(false)
        // A player's client sends both: the first is for entities whose parts differ, such as armor stands.
        session.connection.send(EntityInteractPositionC2SP(id, Vec3f(0.0f, entity.dimensions.y / 2, 0.0f), Hands.MAIN, sneaking))
        session.connection.send(EntityEmptyInteractC2SP(id, Hands.MAIN, sneaking))
        session.connection.send(SwingArmC2SP(Hands.MAIN))
        return node().describe(session, id, entity)
    }

    private fun attackEntity(session: PlaySession, body: JsonNode): ObjectNode {
        val (id, entity) = reachable(session, body)
        session.connection.send(EntityAttackC2SP(id, body.path("sneaking").asBoolean(false)))
        session.connection.send(SwingArmC2SP(Hands.MAIN))
        return node().describe(session, id, entity)
    }

    private fun reachable(session: PlaySession, body: JsonNode): Pair<Int, Entity> {
        val id = body.integer("entityId", -1, 0..Int.MAX_VALUE)
        val entity = session.world.entities[id] ?: throw invalid("entity $id is not loaded")
        checkReach(session, entity.physics.position)
        return Pair(id, entity)
    }

    private fun useBlock(session: PlaySession, body: JsonNode): ObjectNode {
        val position = reachableBlock(session, body)
        val face = face(body.text("face"))
        val cursor = Vec3d(0.5 + face.vector.x / 2.0, 0.5 + face.vector.y / 2.0, 0.5 + face.vector.z / 2.0)
        val held = session.player.items.inventory.getHotbarSlot(session.player.items.hotbar)
        session.connection.send(BlockInteractC2SP(position, face, cursor, held, Hands.MAIN, false, session.sequence.getAndIncrement()))
        session.connection.send(SwingArmC2SP(Hands.MAIN))
        return BlockPositionDebugJson.toJson(position).put("face", face.name.lowercase())
    }

    private fun breakBlock(session: PlaySession, body: JsonNode): ObjectNode {
        if (session.player.gamemode != Gamemodes.CREATIVE) throw invalid("only creative mode breaks blocks at once")
        val position = reachableBlock(session, body)
        val face = face(body.text("face"))
        session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.START_DIGGING, position, face, session.sequence.getAndIncrement()))
        session.connection.send(SwingArmC2SP(Hands.MAIN))
        return BlockPositionDebugJson.toJson(position).put("face", face.name.lowercase())
    }

    private fun reachableBlock(session: PlaySession, body: JsonNode): BlockPosition {
        val position = BlockPositionDebugJson.parse(body)
        checkReach(session, Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5))
        return position
    }

    private fun checkReach(session: PlaySession, position: Vec3d) {
        val eye = session.player.physics.position.let { Vec3d(it.x, it.y + session.player.eyeHeight, it.z) }
        val distance = distance(eye, position)
        if (distance > REACH) throw invalid("%.1f blocks away, further than $REACH".format(distance))
    }

    private fun container(session: PlaySession): ObjectNode {
        val container = session.player.items.opened ?: return node().put("open", false)
        val result = node().put("open", true).put("id", container.id).put("type", container.type.identifier.toString()).put("title", container.title?.message)
        val slots = result.putObject("slots")
        container.lock.acquired { for ((slot, stack) in container.items) slots.putStack(slot.toString(), stack) }
        result.putStack("floating", container.floating)
        if (container !is MerchantContainer) return result
        val trades = container.trades ?: return result
        val list = result.putArray("trades")
        for (trade in trades) {
            list.addObject().put("enabled", trade.isEnabled).put("uses", trade.usages).put("maxUses", trade.maxUsages).apply {
                putStack("first", trade.input1); putStack("second", trade.input2); putStack("sold", trade.output)
            }
        }
        return result
    }

    /** The server compares the outcome with what the client expected, and then sends every slot that differs. */
    private fun click(session: PlaySession, body: JsonNode): ObjectNode {
        val container = opened(session)
        val slot = body.integer("slot", 0, 0..MAX_SLOT)
        val quick = body.path("quick").asBoolean(false)
        session.connection.send(ContainerClickC2SP(container.id, container.serverRevision, slot, if (quick) 1 else 0, 0, 0, Int2ObjectOpenHashMap(), container.floating))
        return node().put("id", container.id).put("slot", slot).put("quick", quick)
    }

    private fun close(session: PlaySession): ObjectNode {
        val container = opened(session)
        container.close()
        return node().put("id", container.id)
    }

    private fun selectTrade(session: PlaySession, body: JsonNode): ObjectNode {
        val container = opened(session) as? MerchantContainer ?: throw invalid("the open container is not a merchant")
        val offered = container.trades?.size ?: throw DebugOperationException("not_ready", "the merchant has not offered anything yet")
        if (offered == 0) throw invalid("the merchant offers nothing")
        val trade = body.integer("trade", 0, 0 until offered)
        container.select(trade)
        return node().put("id", container.id).put("trade", trade)
    }

    private fun opened(session: PlaySession): Container = session.player.items.opened ?: throw DebugOperationException("not_ready", "no container is open")

    private fun ObjectNode.putStack(name: String, stack: ItemStack?) {
        if (stack == null) return
        putObject(name).put("item", stack.item.identifier.toString()).put("count", stack.count)
    }

    private fun distance(a: Vec3d, b: Vec3d): Double {
        val x = a.x - b.x
        val y = a.y - b.y
        val z = a.z - b.z
        return Math.sqrt(x * x + y * y + z * z)
    }

    internal fun face(name: String?): Directions {
        if (name == null) return Directions.UP
        return Directions.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: throw invalid("unknown face: $name")
    }

    private fun identifier(name: String): ResourceLocation = try {
        ResourceLocation.of(name)
    } catch (error: Exception) {
        throw invalid("invalid identifier: $name")
    }

    internal fun JsonNode.text(field: String): String? {
        val value = path(field)
        if (value.isMissingNode || value.isNull) return null
        if (!value.isTextual) throw invalid("$field must be text")
        return value.textValue()
    }

    internal fun JsonNode.integer(field: String, default: Int, allowed: IntRange): Int {
        val value = path(field)
        val number = if (value.isMissingNode) default else if (value.isIntegralNumber && value.canConvertToInt()) value.intValue() else throw invalid("$field must be a whole number")
        if (number !in allowed) throw invalid("$field must be within $allowed")
        return number
    }

    internal fun JsonNode.number(field: String, default: Double, allowed: ClosedFloatingPointRange<Double>): Double {
        val value = path(field)
        val number = if (value.isMissingNode) default else if (value.isNumber) value.doubleValue() else throw invalid("$field must be a number")
        if (!number.isFinite() || number !in allowed) throw invalid("$field must be within $allowed")
        return number
    }

    private fun invalid(message: String) = DebugOperationException("invalid_request", message)

    private fun node(): ObjectNode = DebugJson.MAPPER.createObjectNode()

    private fun schema(vararg fields: Pair<String, String>, required: List<String> = emptyList()): ObjectNode = node().apply {
        put("type", "object")
        putObject("properties").apply { for ((name, type) in fields) putObject(name).put("type", type) }
        putArray("required").apply { required.forEach(::add) }
        put("additionalProperties", false)
    }

    private fun descriptor(summary: String, reads: Boolean, request: ObjectNode): DebugOperationDescriptor = DebugOperationDescriptor.builder(summary)
        .role(DebugOperationDescriptor.Role.CLIENT)
        .ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_SESSION)
        .effect(if (reads) DebugOperationDescriptor.Effect.READ_ONLY else DebugOperationDescriptor.Effect.MUTATION)
        .requestSchema(request)
        .responseSchema(node().put("type", "object").put("additionalProperties", true))
        .restoration(DebugOperationDescriptor.Restoration.none())
        .attachment(DebugOperationDescriptor.Attachment.none())
        .build()
}
