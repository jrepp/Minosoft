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

class NeoForgeSeparatorIntegrationTest {
    @Test fun `separator preserves independent gas outputs and fluid input with atomic rollback`() {
        val root=Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned Generators pack"))
        val target=NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4")
        val machine=ResourceLocation.of("mekanism:electrolytic_separator")
        val update=ResourceLocation.of("mekanism:update_container")
        val gases=target.catalog.registries.getValue("mekanism:gas")
        val water=target.catalog.registries.getValue("minecraft:fluid").getValue("minecraft:water")
        val opening=OutByteBuffer().apply {
            writeVarInt(5);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(machine.toString()))
            writeByte(8);writeShort(9);writeBareByteArray("Separator".encodeToByteArray());writeVarInt(8);writeLong(4L)
        }.toArray()
        fun delta(type: Int,index: Int,body: OutByteBuffer.()->Unit)=OutByteBuffer().apply {
            writeByte(5);writeVarInt(1);writeVarInt(type);writeShort(index);body()
        }.toArray()
        SessionContentBridge.register("test:separator-content",target.content) { it===session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            session.world[BlockPosition(0,4,0)]=requireNotNull(session.registries.block[machine]).states.default
            val iron=requireNotNull(session.registries.item[ResourceLocation.of("minecraft:iron_ingot")])
            session.player.items.inventory.setHotbarSlot(0,ItemStack(iron))
            val adapter=NeoForgeMachineAdapter(target.catalog)
            adapter.register("test:separator").use {
                ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),opening)
                val container=session.player.items.opened as MachineContainer
                assertEquals(container.layout.machineSlots,6)
                assertEquals(container.layout.visibleSlots.map { it.id },listOf(2,3,4,5))
                assertTrue(container.layout.visibleSlots.all { it.insertable },"Gas output slots accept empty receiving containers")
                assertNull(container.getSlotType(0));assertNull(container.getSlotType(1))
                assertEquals(container.items[33]?.item,iron)
                assertEquals(container.getSlotSwap(SlotSwapContainerAction.SwapTargets.HOTBAR_1),33)
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,delta(5,4) { writeVarLong(1) }) }
                assertEquals(container.machineState.snapshot.revision,0L)
                val full=OutByteBuffer().apply {
                    writeByte(5);writeVarInt(19)
                    for(index in 0..18) when(index) {
                        0 -> { writeVarInt(7);writeShort(index);writeVarInt(1);writeByte(0) }
                        1,2,16,17 -> { writeVarInt(4);writeShort(index);writeVarInt(0) }
                        3,4 -> { writeVarInt(10);writeShort(index);writeByte(1);writeVarInt(gases.getValue(if(index==3) "mekanism:hydrogen" else "mekanism:oxygen"));writeVarLong(if(index==3) 200 else 100) }
                        5 -> { writeVarInt(9);writeShort(index);writeByte(1);writeVarInt(water);writeVarInt(1000);writeByte(0) }
                        in 6..9,18 -> { writeVarInt(15);writeShort(index);writeVarLong(when(index) { 7 -> 160000;8,18 -> 80;9 -> 8000;else -> 0 });writeShort(0) }
                        else -> { writeVarInt(0);writeShort(index);writeByte(0) }
                    }
                }.toArray()
                ClientPayloadChannels.dispatch(session,update,full)
                val initial=container.machineState.snapshot
                assertNull(initial.progress,"Instantaneous operations do not expose fabricated progress")
                assertEquals(initial.chemicals.map { it.id },listOf("left_output","right_output"))
                assertEquals(initial.chemicals.map { it.chemical },listOf(ResourceLocation.of("mekanism:hydrogen"),ResourceLocation.of("mekanism:oxygen")))
                assertEquals(initial.chemicals.map { it.amount },listOf(200L,100L))
                assertTrue(initial.chemicals.all { it.capacity==2400L && it.domain==ResourceLocation.of("mekanism:gas") })
                assertEquals(initial.tanks.single().amount,1000L);assertEquals(initial.tanks.single().capacity,24000L)
                assertEquals(initial.energy?.value,80_000_000L.toBigInteger())
                val bad=listOf(delta(5,3) { writeVarLong(2401) },delta(5,4) { writeVarLong(-1) },delta(4,5) { writeVarInt(24001) },
                    delta(4,16) { writeVarInt(3) },delta(4,17) { writeVarInt(-1) },delta(11,3) { writeByte(0) },
                    delta(10,4) { writeByte(1);writeVarInt(Int.MAX_VALUE) })
                for(payload in bad) {
                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,payload) }
                    assertEquals(container.machineState.snapshot,initial)
                }
                // An earlier valid gas delta must also roll back when the later fluid fails.
                val mixed=OutByteBuffer().apply { writeByte(5);writeVarInt(2);writeVarInt(5);writeShort(3);writeVarLong(220);writeVarInt(4);writeShort(5);writeVarInt(24001) }.toArray()
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,mixed) }
                ClientPayloadChannels.dispatch(session,update,delta(4,5) { writeVarInt(800) })
                assertEquals(container.machineState.snapshot.chemicals,initial.chemicals)
                ClientPayloadChannels.dispatch(session,update,delta(5,3) { writeVarLong(180) })
                assertEquals(container.machineState.snapshot.chemicals[0].amount,180L)
                assertEquals(container.machineState.snapshot.chemicals[1],initial.chemicals[1])
                ClientPayloadChannels.dispatch(session,update,delta(5,4) { writeVarLong(0) })
                assertNull(container.machineState.snapshot.chemicals[1].chemical)
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,delta(5,4) { writeVarLong(1) }) }
                ClientPayloadChannels.dispatch(session,update,delta(10,4) { writeByte(1);writeVarInt(gases.getValue("mekanism:oxygen"));writeVarLong(2400) })
                assertEquals(container.machineState.snapshot.chemicals[1].amount,2400L)
                assertEquals(container.machineState.snapshot.chemicals[0].amount,180L)
                assertEquals(container.machineState.snapshot.tanks.single().amount,800L)
            }
            assertNull(session.player.items.opened);assertNull(session.player.items.containers[5]);assertTrue(adapter.snapshot().isEmpty())
        }
    }
}
