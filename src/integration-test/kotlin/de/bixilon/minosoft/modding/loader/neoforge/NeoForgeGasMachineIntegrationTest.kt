/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.container.actions.types.SlotSwapContainerAction
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class NeoForgeGasMachineIntegrationTest {
    @org.testng.annotations.DataProvider(name="gasMachines")
    fun gasMachines(): Array<Array<String>> = arrayOf(arrayOf("osmium_compressor"),arrayOf("purification_chamber"),arrayOf("chemical_injection_chamber"))
    @Test(dataProvider="gasMachines") fun `source gas tracker full and size updates normalize typed chemical state atomically`(name: String) {
        val root=Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned Generators pack"))
        val target=NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4")
        val machine=ResourceLocation.of("mekanism:$name")
        val update=ResourceLocation.of("mekanism:update_container")
        val types=target.catalog.registries.getValue("mekanism:gas")
        val opening=OutByteBuffer().apply {
            writeVarInt(5); writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(machine.toString()))
            writeByte(8); writeShort(7); writeBareByteArray("GasTest".encodeToByteArray()); writeVarInt(8); writeLong(4L)
        }.toArray()
        fun delta(type: Int,body: OutByteBuffer.()->Unit)=OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(type); writeShort(3); body() }.toArray()
        SessionContentBridge.register("test:gas-content",target.content) { it===session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0,4,0)]=requireNotNull(session.registries.block[machine]).states.default
            val iron=requireNotNull(session.registries.item[ResourceLocation.of("minecraft:iron_ingot")])
            session.player.items.inventory.setHotbarSlot(0,ItemStack(iron))
            val adapter=NeoForgeMachineAdapter(target.catalog)
            adapter.register("test:gas-machine").use {
                ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening)
                val container=session.player.items.opened as MachineContainer
                assertEquals(container.layout.machineSlots,6)
                assertEquals(container.layout.visibleSlots.map { it.id },listOf(2,3,4,5))
                assertNull(container.getSlotType(0)); assertNull(container.getSlotType(1))
                assertEquals(container.items[33]?.item,iron)
                assertEquals(container.getSlotSwap(SlotSwapContainerAction.SwapTargets.HOTBAR_1),33)
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,delta(5) { writeVarLong(10) }) }
                assertEquals(container.machineState.snapshot.revision,0L)
                val full=OutByteBuffer().apply {
                    writeByte(5); writeVarInt(15)
                    for(index in 0..14) when(index) {
                        0 -> { writeVarInt(7); writeShort(index); writeVarInt(1); writeByte(0) }
                        1,2,13,14 -> { writeVarInt(4); writeShort(index); writeVarInt(if(index==14) 200 else 0) }
                        3 -> { writeVarInt(10); writeShort(index); writeByte(1); writeVarInt(types.getValue("mekanism:oxygen")); writeVarLong(20) }
                        in 4..7 -> { writeVarInt(15); writeShort(index); writeVarLong(when(index) { 5 -> 10000; 6 -> 50; 7 -> 8000; else -> 0 }); writeShort(0) }
                        else -> { writeVarInt(0); writeShort(index); writeByte(0) }
                    }
                }.toArray()
                ClientPayloadChannels.dispatch(session,update,full)
                val initial=container.machineState.snapshot
                assertEquals(initial.chemicals.single().domain,ResourceLocation.of("mekanism:gas"))
                assertEquals(initial.chemicals.single().chemical,ResourceLocation.of("mekanism:oxygen"))
                assertEquals(initial.chemicals.single().amount,20L); assertEquals(initial.chemicals.single().capacity,210L)
                assertEquals(initial.energy?.value,80_000_000L.toBigInteger()); assertEquals(initial.progress?.capacity,200L.toBigInteger())
                for(payload in listOf(delta(5) { writeVarLong(211) },delta(5) { writeVarLong(-1) },delta(10) { writeByte(1); writeVarInt(Int.MAX_VALUE) },delta(10) { writeByte(2) },delta(4) { writeVarInt(5) },delta(10) { writeByte(1); writeVarInt(types.getValue("mekanism:oxygen")); writeVarLong(211) })) {
                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,payload) }
                    assertEquals(container.machineState.snapshot,initial,"Rejected gas updates preserve the complete accepted chemical/energy/progress state")
                }
                ClientPayloadChannels.dispatch(session,update,delta(5) { writeVarLong(10) })
                assertEquals(container.machineState.snapshot.chemicals.single().amount,10L)
                ClientPayloadChannels.dispatch(session,update,delta(10) { writeByte(0) })
                assertNull(container.machineState.snapshot.chemicals.single().chemical)
                assertEquals(container.machineState.snapshot.chemicals.single().amount,0L)
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,delta(5) { writeVarLong(10) }) }
                assertEquals(container.machineState.snapshot.revision,3L)
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,delta(11) { writeByte(0) }) }
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,delta(10) { writeByte(1);writeVarInt(types.getValue("mekanism:empty")) }) }
                ClientPayloadChannels.dispatch(session,update,delta(10) { writeByte(1); writeVarInt(types.getValue("mekanism:hydrogen")); writeVarLong(40) })
                assertEquals(container.machineState.snapshot.chemicals.single().chemical,ResourceLocation.of("mekanism:hydrogen"))
                assertEquals(container.machineState.snapshot.energy,initial.energy)
            }
            assertNull(session.player.items.opened); assertNull(session.player.items.containers[5]); assertTrue(adapter.snapshot().isEmpty())
        }
    }
}
