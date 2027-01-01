/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.machine.MachinePortAction
import de.bixilon.minosoft.data.container.machine.MachinePortMode
import de.bixilon.minosoft.data.container.machine.MachinePortSide
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.network.client.test.TestNetwork
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class NeoForgePortControlIntegrationTest {
    @Test
    fun `cube ports await authoritative tags encode exact requests and reject stale owners`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned two-module pack"))
        val target = NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val position = BlockPosition(0,4,0)
        val id = ResourceLocation.of("mekanism:basic_energy_cube")
        val network = session.connection as TestNetwork
        network.active = true
        ContentBlockEntities.register("test:port-entity",id) { owner,pos,state -> MekanismEnergyCubeBlockEntity(owner,pos,state) }.use {
            SessionContentBridge.register("test:port-content",target.content) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                val block = requireNotNull(session.registries.block[id])
                session.world[position] = block.states.default
                val chunk = requireNotNull(session.world.chunks[position.chunkPosition])
                val entity = chunk.applyBlockEntityData(position.inChunkPosition, emptyMap()) as MekanismEnergyCubeBlockEntity
                val adapter = NeoForgeMachineAdapter(target.catalog)
                lateinit var container: MachineContainer
                adapter.register("test:ports") { _,_ -> MekanismEnergyCubeConfigurations.Tier(40_000_000_000L.toBigInteger(),40_000_000L.toBigInteger()) }.use {
                    val opening = OutByteBuffer().apply {
                        writeVarInt(5); writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue("mekanism:energy_cube"))
                        writeByte(8);writeShort(4);writeBareByteArray("Cube".encodeToByteArray());writeVarInt(8);writeLong(4L)
                    }.toArray()
                    ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening)
                    container = session.player.items.opened as MachineContainer
                    val ports = requireNotNull(container.portControl)
                    assertNull(ports.snapshot(container))
                    assertFalse(ports.configure(container,MachinePortSide.FRONT,MachinePortAction.NEXT))
                    val full = OutByteBuffer().apply {
                        writeByte(5);writeVarInt(5)
                        writeVarInt(7);writeShort(0);writeVarInt(1);writeByte(0)
                        for (index in 1..2) { writeVarInt(4);writeShort(index);writeVarInt(0) }
                        for (index in 3..4) { writeVarInt(15);writeShort(index);writeVarLong(0L);writeShort(0) }
                    }.toArray()
                    ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),full)
                    // Default renderer ports are not an authoritative configuration.
                    assertNull(ports.snapshot(container))
                    fun update(values: IntArray) = entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to values)))
                    update(intArrayOf(4,1,1,1,1,1))
                    val initial = requireNotNull(ports.snapshot(container))
                    assertEquals(initial.domain,de.bixilon.minosoft.modding.api.energy.EnergyUnits.ELECTRICAL)
                    assertEquals(initial.modes,listOf(MachinePortMode.OUTPUT)+List(5) { MachinePortMode.INPUT })
                    while (network.take()!=null) { /* discard setup packets */ }
                    for ((sideIndex,side) in MachinePortSide.entries.withIndex()) for ((actionIndex,action) in MachinePortAction.entries.withIndex()) {
                        assertTrue(ports.configure(container,side,action))
                        val packet = network.take() as ChannelC2SP
                        assertEquals(packet.channel.toString(),"mekanism:side_data")
                        assertTrue(packet.rawData)
                        assertEquals(packet.data,byteArrayOf(0,0,0,0,0,0,0,4,actionIndex.toByte(),sideIndex.toByte(),0))
                        assertSame(ports.snapshot(container),initial)
                    }
                    update(intArrayOf(7,0,1,4,7,0))
                    val accepted = requireNotNull(ports.snapshot(container))
                    assertEquals(accepted.modes[0],MachinePortMode.BIDIRECTIONAL)
                    expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6)),"scale" to Float.NaN)) }
                    assertSame(ports.snapshot(container),accepted)
                    update(intArrayOf(0))
                    assertNull(ports.snapshot(container))
                    assertFalse(ports.configure(container,MachinePortSide.TOP,MachinePortAction.NEXT))
                    update(intArrayOf(4,1,1,1,1,1))
                    network.active = false
                    assertFalse(ports.configure(container,MachinePortSide.TOP,MachinePortAction.NEXT))
                    network.active = true
                    session.player.items.opened = null
                    assertFalse(ports.configure(container,MachinePortSide.TOP,MachinePortAction.NEXT))
                    session.player.items.opened = container
                    session.world[position] = null
                    assertFalse(ports.configure(container,MachinePortSide.TOP,MachinePortAction.NEXT))
                    session.world[position] = block.states.default
                    assertNull(network.take())
                }
                session.player.items.opened = container
                session.player.items.containers[5] = container
                val retired = requireNotNull(container.portControl)
                assertNull(retired.snapshot(container))
                assertFalse(retired.configure(container,MachinePortSide.TOP,MachinePortAction.NEXT))
                assertFalse(container.cycleRedstone())
                session.player.items.opened = null
                session.player.items.containers.remove(5)
            }
        }
    }
}
