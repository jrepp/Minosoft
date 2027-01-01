/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.runtime.content

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.packets.s2c.play.block.BlockDataS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertSame
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

/** Opt-in authoritative upstream input; no rendered/live-socket claim. */
@Test(groups = ["modding", "neoforge"])
class RemoteRegistryCatalogIntegrationTest {
    fun `authoritative catalog materializes and maps every remote state in a host session`() {
        val path = System.getenv("MINOSOFT_REFERENCE_CATALOG") ?: throw SkipException("Set MINOSOFT_REFERENCE_CATALOG to an upstream registry export.")
        val catalog = RemoteRegistryCatalogReader.read(Path.of(path))
        require(catalog.minecraft == "1.20.4" && catalog.mods["mekanism"] == "10.5.20") { "This acceptance fixture requires pinned Mekanism 10.5.20 on Minecraft 1.20.4." }
        IT.VERSION
        val session = createSession(version = "1.20.4")
        SessionContentBridge.register("test:reference", catalog.externalContent()) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            val content = requireNotNull(SessionContentBridge.session(session))
            assertEquals(content.blocks.size, 200)
            assertEquals(content.items.size, 381)
            val machineId = ResourceLocation.of("mekanism:energized_smelter")
            val machine = requireNotNull(session.registries.block[machineId])
            assertEquals(machine.translationKey.toString(), "minecraft:block.mekanism.energized_smelter")
            assertEquals(machine.states.default.properties.entries.associate { it.key.name to it.value.toString() }, mapOf("active" to "false", "facing" to "north"))
            val item = requireNotNull(session.registries.item[machineId])
            assertEquals(item.translationKey, machine.translationKey)
            val chestId = ResourceLocation.of("minecraft:chest")
            val previousChestType = requireNotNull(session.registries.blockEntityType[chestId])
            assertNull(session.registries.blockEntityType[machineId])
            val previousItemId = session.registries.item.getId(item)
            val remoteStateId = catalog.blocks.first { !it.id.startsWith("minecraft:") }.states.first().networkId
            val last = catalog.blocks.last()
            val invalid = catalog.copy(blocks = catalog.blocks.dropLast(1) + last.copy(states = last.states.map { state -> state.copy(properties = state.properties + ("invalid" to "value")) }))
            val failure = runCatching { RemoteRegistryMapping.prepare(session, invalid) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertNull(session.registries.blockState.forceGet(remoteStateId))
            assertEquals(session.registries.item.getId(item), previousItemId)
            val prepared = RemoteRegistryMapping.prepare(session, catalog)
            assertNull(session.registries.blockState.forceGet(remoteStateId))
            assertNull(session.registries.blockEntityType[machineId])
            assertEquals(prepared.commit(), catalog.blocks.sumOf { it.states.size })
            assertSame(session.registries.blockEntityType[chestId], previousChestType)
            for ((id, raw) in catalog.registries.getValue("minecraft:block_entity_type")) {
                assertEquals(session.registries.blockEntityType[raw].identifier.toString(), id)
            }
            val machineTypeId = catalog.registries.getValue("minecraft:block_entity_type").getValue(machineId.toString())
            assertEquals(machineTypeId, 97)
            val wire = OutByteBuffer().apply {
                writeLong(100L) // Packed position (0,100,0), Minecraft 1.20.4.
                writeVarInt(machineTypeId)
                writeNBT(mapOf("id" to machineId.toString(), "progress" to 25), compressed = false, named = false)
            }
            val buffer = PlayInByteBuffer(wire.toArray(), session)
            val packet = BlockDataS2CP(buffer)
            assertEquals(packet.type, machineId)
            assertEquals(packet.nbt?.get("progress"), 25)
            assertEquals(buffer.offset, buffer.size)
            assertNull(session.registries.blockEntityType[machineId]?.build(session, packet.position, machine.states.default))
            for ((id, raw) in catalog.registries.getValue("minecraft:command_argument_type")) {
                assertEquals(session.registries.argumentType[raw].toString(), id)
            }
            assertTrue(session.registries.blockState.forceGet(remoteStateId) != null)
            assertEquals(session.registries.item.getId(item), catalog.registries.getValue("minecraft:item").getValue(machineId.toString()))
            for (block in catalog.blocks) {
                for (state in block.states) {
                    val actual = requireNotNull(session.registries.blockState.forceGet(state.networkId))
                    assertEquals(actual.block.identifier.toString(), block.id)
                }
            }
            assertTrue(runCatching { prepared.commit() }.exceptionOrNull() is IllegalStateException)
        }
        assertNull(SessionContentBridge.session(session))
    }
}
