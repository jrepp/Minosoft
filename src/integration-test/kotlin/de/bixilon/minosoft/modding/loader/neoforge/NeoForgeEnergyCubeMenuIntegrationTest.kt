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
import de.bixilon.minosoft.data.container.types.PlayerInventory
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.modding.runtime.content.ContentBlock
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.packets.s2c.play.container.ContainerItemsS2CP
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.math.BigInteger
import java.nio.file.Path

class NeoForgeEnergyCubeMenuIntegrationTest {
    @Test
    fun `all cube tiers use exact five trackers and forty three correctly mapped native slots`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set pinned two-module pack"))
        val target = NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val position = BlockPosition(0, 4, 0)
        val open = ResourceLocation.of("neoforge:advanced_open_screen")
        val update = ResourceLocation.of("mekanism:update_container")
        val tiers = listOf("basic", "advanced", "elite", "ultimate", "creative")
        val storage = listOf("4000000", "16000000", "64000000", "256000000", "18446744073709551615.9999")
        val outputs = listOf("4000", "16000", "64000", "256000", "18446744073709551615.9999")
        val toml = "[tier.energy_cubes]\n" + tiers.indices.joinToString("\n") { "${tiers[it]}Storage=\"${storage[it]}\"\n${tiers[it]}Output=\"${outputs[it]}\"" }
        val opening = OutByteBuffer().apply {
            writeVarInt(5); writeVarInt(target.catalog.registries.getValue("minecraft:menu").getValue("mekanism:energy_cube"))
            writeByte(8); writeShort(4); writeBareByteArray("Cube".encodeToByteArray()); writeVarInt(8); writeLong(4L)
        }.toArray()
        SessionContentBridge.register("test:cube-menu-content", target.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            MekanismEnergyCubeConfigurations().use { config ->
                expectThrows(IllegalArgumentException::class.java) { config.tier(session, "basic") }
                config.accept(session, NeoForgeConfigPayload(MekanismEnergyCubeConfigurations.FILE_NAME, toml.encodeToByteArray()))
                expectThrows(IllegalArgumentException::class.java) { config.accept(session, NeoForgeConfigPayload(MekanismEnergyCubeConfigurations.FILE_NAME, toml.encodeToByteArray())) }
                for (tier in tiers) {
                    val block = requireNotNull(session.registries.block[ResourceLocation.of("mekanism:${tier}_energy_cube")])
                    assertTrue((block as ContentBlock).definition.consumesInteraction)
                    session.world[position] = block.states.default
                    val adapter = NeoForgeMachineAdapter(target.catalog)
                    adapter.register("test:cube-missing-config").use {
                        expectThrows(IllegalStateException::class.java) { ClientPayloadChannels.dispatch(session, open, opening) }
                        assertNull(session.player.items.opened)
                    }
                    adapter.register("test:cube-menu", config::tier).use {
                        val inventory = session.player.items.inventory
                        val iron = requireNotNull(session.registries.item[ResourceLocation.of("minecraft:iron_ingot")])
                        val helmet = requireNotNull(session.registries.item[ResourceLocation.of("minecraft:iron_helmet")])
                        inventory.setHotbarSlot(0, ItemStack(iron))
                        inventory.items[PlayerInventory.OFFHAND_SLOT] = ItemStack(iron)
                        assertTrue(ClientPayloadChannels.dispatch(session, open, opening))
                        val container = session.player.items.opened as MachineContainer
                        assertEquals(container.layout.machineSlots, 2)
                        assertEquals(container.layout.equipmentSlots.map { it.id }, (38..42).toList())
                        assertEquals(container.layout.equipmentSlots.map { it.playerSlot }, listOf(5, 6, 7, 8, 45))
                        assertEquals(container.getSlotSwap(SlotSwapContainerAction.SwapTargets.OFFHAND), 42)
                        assertEquals(container.items[29]?.item, iron)
                        assertEquals(container.items[42]?.item, iron)
                        val contents = OutByteBuffer().apply {
                            writeByte(5); writeVarInt(1); writeVarInt(43)
                            repeat(43) { slot ->
                                writeBoolean(slot in listOf(29, 38, 42))
                                if (slot in listOf(29, 38, 42)) {
                                    writeVarInt(session.registries.item.getId(if (slot == 38) helmet else iron)); writeByte(if (slot == 29) 3 else 1); writeByte(0)
                                }
                            }
                            writeBoolean(false)
                        }.toArray()
                        ContainerItemsS2CP(PlayInByteBuffer(contents, session)).handle(session)
                        assertEquals(inventory.getHotbarSlot(0)?.count, 3)
                        assertEquals(inventory.items[5]?.item, helmet)
                        assertEquals(inventory.items[45]?.item, iron)
                        container.items[38] = null; container.items[42] = null
                        assertNull(inventory.items[5]); assertNull(inventory.items[45])
                        val limits = config.tier(session, tier)
                        val initialValue = limits.capacity - BigInteger.valueOf(10000)
                        val full = OutByteBuffer().apply {
                            writeByte(5); writeVarInt(5)
                            writeVarInt(7); writeShort(0); writeVarInt(1); writeByte(0)
                            for (index in 1..2) { writeVarInt(4); writeShort(index); writeVarInt(0) }
                            for ((index, value) in listOf(3 to limits.capacity, 4 to initialValue)) {
                                writeVarInt(15); writeShort(index); writeVarLong(value.divide(BigInteger.valueOf(10000)).toLong())
                                writeShort(value.mod(BigInteger.valueOf(10000)).toInt())
                            }
                        }.toArray()
                        assertTrue(ClientPayloadChannels.dispatch(session, update, full))
                        val initial = container.machineState.snapshot
                        assertEquals(initial.energyQuantityUnit, de.bixilon.minosoft.modding.api.energy.EnergyUnits.jouleQuanta(4))
                        val local = de.bixilon.minosoft.modding.api.energy.AtomicEnergyStorage(requireNotNull(initial.energyQuantityUnit), limits.capacity, initialValue)
                        val receiver = de.bixilon.minosoft.modding.api.energy.AtomicEnergyStorage(requireNotNull(initial.energyQuantityUnit), limits.capacity)
                        assertEquals(local.transferTo(receiver, initialValue).committedAmount, initialValue)
                        assertEquals(receiver.amount, initialValue)
                        assertSame(container.machineState.snapshot, initial)
                        assertEquals(initial.energy?.value, initialValue)
                        assertEquals(initial.energy?.capacity, limits.capacity)
                        assertEquals(initial.energyInputPerTick, limits.capacity)
                        assertEquals(initial.maxEnergyOutputPerTick, limits.output)
                        val invalid = OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(4); writeShort(1); writeVarInt(9) }.toArray()
                        expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, update, invalid) }
                        assertSame(container.machineState.snapshot, initial)
                        val fraction = OutByteBuffer().apply { writeByte(5); writeVarInt(1); writeVarInt(6); writeShort(4); writeShort(1234) }.toArray()
                        assertTrue(ClientPayloadChannels.dispatch(session, update, fraction))
                        assertEquals(container.machineState.snapshot.energy?.value, initialValue.divide(BigInteger.valueOf(10000)) * BigInteger.valueOf(10000) + BigInteger.valueOf(1234))
                        session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
                        expectThrows(IllegalArgumentException::class.java) { ClientPayloadChannels.dispatch(session, open, opening) }
                        assertSame(session.player.items.opened, container)
                    }
                    assertNull(session.player.items.opened)
                }
            }
        }
    }
}
