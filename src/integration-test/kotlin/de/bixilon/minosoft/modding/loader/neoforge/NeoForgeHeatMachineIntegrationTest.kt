/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineContainer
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

class NeoForgeHeatMachineIntegrationTest {
    private fun storage(value: String = "160000") = NeoForgeConfigPayload(MekanismHeatConfigurations.STORAGE,"[storage]\nheatGenerator=\"$value\"\n".encodeToByteArray())
    private fun settings(tank: String = "24000", rate: String = "200") = NeoForgeConfigPayload(MekanismHeatConfigurations.GENERATORS,
        "[generators.heat_generator]\ntankCapacity=$tank\nheatGeneration=\"$rate\"\nheatGenerationLava=\"30\"\nheatGenerationNether=\"100\"\n".encodeToByteArray())

    @Test
    fun `heat settings require both source files reject malformed candidates and saturate exact source limits`() {
        IT.VERSION
        val session = createSession(version="1.20.4")
        MekanismHeatConfigurations().use { config ->
            expectThrows(IllegalArgumentException::class.java) { config.limits(session) }
            for (value in listOf("0","-1","NaN","1.00001","18446744073709551616")) {
                expectThrows(IllegalArgumentException::class.java) { config.accept(session,storage(value)) }
            }
            config.accept(session,storage("160000.1250"))
            expectThrows(IllegalArgumentException::class.java) { config.limits(session) }
            for (tank in listOf("0","-1","2147483648","1.5","true")) {
                expectThrows(IllegalArgumentException::class.java) { config.accept(session,settings(tank)) }
            }
            expectThrows(IllegalArgumentException::class.java) { config.accept(session,settings(rate="NaN")) }
            expectThrows(IllegalArgumentException::class.java) { config.accept(session,NeoForgeConfigPayload(MekanismHeatConfigurations.GENERATORS,ByteArray(65537))) }
            config.accept(session,settings())
            val accepted = config.limits(session)
            assertEquals(accepted.energyCapacity,1600001250L.toBigInteger())
            assertEquals(accepted.lavaCapacity,24000L)
            assertEquals(accepted.maxOutput,10200000L.toBigInteger())
            expectThrows(IllegalArgumentException::class.java) { config.accept(session,settings()) }
            expectThrows(IllegalArgumentException::class.java) { config.accept(session,storage()) }
            assertEquals(config.limits(session),accepted)
            config.close()
            expectThrows(IllegalArgumentException::class.java) { config.limits(session) }
        }
        MekanismHeatConfigurations().use { config ->
            val maximum="18446744073709551615.9999"
            config.accept(session,settings("2147483647",maximum))
            config.accept(session,storage(maximum))
            assertEquals(config.limits(session).maxOutput,"184467440737095516159999".toBigInteger())
        }
    }

    @Test
    fun `heat menu normalizes fluid thermal and energy trackers with atomic update rejection`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned two-module pack"))
        val target = NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session = createSession(worldSize=1,version="1.20.4")
        val position=BlockPosition(0,4,0)
        val heat=ResourceLocation.of("mekanismgenerators:heat_generator")
        val open=ResourceLocation.of("neoforge:advanced_open_screen")
        val update=ResourceLocation.of("mekanism:update_container")
        val lava=target.catalog.registries.getValue("minecraft:fluid").getValue("minecraft:lava")
        SessionContentBridge.register("test:heat-content",target.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            session.world[position]=requireNotNull(session.registries.block[heat]).states.default
            val opening=OutByteBuffer().apply {
                writeVarInt(5);writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue(heat.toString()))
                writeByte(8);writeShort(4);writeBareByteArray("Heat".encodeToByteArray());writeVarInt(8);writeLong(4L)
            }.toArray()
            val configs=MekanismHeatConfigurations()
            val adapter=NeoForgeMachineAdapter(target.catalog,NeoForgeMachineAdapter.GeneratorLimits(heat=configs::limits))
            adapter.register("test:heat").use {
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,open,opening) }
                assertNull(session.player.items.opened)
                configs.accept(session,storage());configs.accept(session,settings())
                ClientPayloadChannels.dispatch(session,open,opening)
                val container=session.player.items.opened as MachineContainer
                assertEquals(container.layout.machineSlots,4)
                assertEquals(container.layout.visibleSlots.map { it.id },listOf(2,3))
                assertNull(container.portControl)
                fun property(type: Int,index: Int,write: OutByteBuffer.()->Unit): ByteArray = OutByteBuffer().apply {
                    writeByte(5);writeVarInt(1);writeVarInt(type);writeShort(index);write()
                }.toArray()
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,property(4,3) { writeVarInt(1) }) }
                val full=OutByteBuffer().apply {
                    writeByte(5);writeVarInt(11)
                    for (index in 0..10) when(index) {
                        0 -> { writeVarInt(7);writeShort(0);writeVarInt(1);writeByte(0) }
                        1,2 -> { writeVarInt(4);writeShort(index);writeVarInt(0) }
                        3 -> { writeVarInt(9);writeShort(3);writeByte(1);writeVarInt(lava);writeVarInt(1000);writeByte(0) }
                        4,5,9,10 -> { writeVarInt(2);writeShort(index);writeDouble(when(index) { 4->3500.0;5->10.0;9->-1.5;else->0.25 }) }
                        else -> { writeVarInt(15);writeShort(index);writeVarLong(if(index==7) 12L else 0L);writeShort(if(index==7) 5000 else if(index==8) 1250 else 0) }
                    }
                }.toArray()
                ClientPayloadChannels.dispatch(session,update,full)
                val initial=container.machineState.snapshot
                assertEquals(initial.thermal?.temperatureKelvin,350.0)
                assertEquals(initial.thermal?.transferKelvinPerTick,-1.5)
                assertEquals(initial.tanks.single().fluid,ResourceLocation.of("minecraft:lava"))
                assertEquals(initial.tanks.single().amount,1000L)
                assertEquals(initial.tanks.single().capacity,24000L)
                assertEquals(initial.energy?.value,125000L.toBigInteger())
                assertEquals(initial.energyProductionPerTick,1250L.toBigInteger())
                assertEquals(initial.maxEnergyOutputPerTick,10200000L.toBigInteger())
                val invalid=listOf(property(2,4) { writeDouble(Double.NaN) },property(2,4) { writeDouble(-1.0) },
                    property(2,5) { writeDouble(0.0) },property(2,9) { writeDouble(Double.POSITIVE_INFINITY) },
                    property(9,3) { writeByte(2) },property(4,3) { writeVarInt(-1) },property(4,3) { writeVarInt(24001) },
                    property(9,3) { writeByte(1);writeVarInt(999999);writeVarInt(1);writeByte(0) },full+byteArrayOf(0))
                for (bytes in invalid) {
                    expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,bytes) }
                    assertSame(container.machineState.snapshot,initial)
                }
                ClientPayloadChannels.dispatch(session,update,property(4,3) { writeVarInt(990) })
                assertEquals(container.machineState.snapshot.tanks.single().amount,990L)
                ClientPayloadChannels.dispatch(session,update,property(9,3) { writeByte(0) })
                val empty=container.machineState.snapshot
                assertNull(empty.tanks.single().fluid)
                assertEquals(empty.tanks.single().amount,0L)
                expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session,update,property(4,3) { writeVarInt(1) }) }
                assertSame(container.machineState.snapshot,empty)
            }
            assertNull(session.player.items.opened)
            configs.close()
        }
    }
}
