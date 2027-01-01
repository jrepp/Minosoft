/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.container.machine.MachineContainer
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.api.content.RemoteRegistryIds
import de.bixilon.minosoft.modding.runtime.content.RemoteRegistryMapping
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.processing.ProcessingRecipe
import de.bixilon.minosoft.recipes.processing.ProcessProduct
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertNoPacket
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.assertPacket
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class NeoForgeSessionRegistryIntegrationTest {
    @Test fun `validated handshake item menu and gas permutations reach native consumers`() {
        val path=System.getenv("MINOSOFT_REFERENCE_CATALOG") ?: throw SkipException("Set original Core registry export")
        val catalog=RemoteRegistryCatalogReader.read(Path.of(path))
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4")
        val overrides=linkedMapOf<String,Map<String,Int>>()
        for((name,a,b) in listOf(Triple("minecraft:item","minecraft:iron_ingot","minecraft:gold_ingot"),
            Triple("minecraft:menu","mekanism:purification_chamber","mekanism:chemical_injection_chamber"),
            Triple("mekanism:gas","mekanism:oxygen","mekanism:hydrogen"))) {
            val pinned=catalog.registries.getValue(name)
            overrides[name]=pinned.toMutableMap().also { it[a]=pinned.getValue(b);it[b]=pinned.getValue(a) }
        }
        val handshake=NeoForgeHandshake(catalog,NeoForgeNetworkOffer(emptyList(),emptyList()))
        fun receive(name: String,bytes: ByteArray)=ConfigurationPayloadHandlers.handle(session,ResourceLocation.of("neoforge:$name"),bytes)
        SessionContentBridge.register("test:session-ids-content",catalog.externalContent()) { it===session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            handshake.register("test:session-ids").use {
                receive("register",byteArrayOf(0,0));session.assertPacket(ChannelC2SP::class.java)
                receive("network",byteArrayOf(0,0))
                receive("frozen_registry_sync_start",OutByteBuffer().apply { writeVarInt(overrides.size);for(id in overrides.keys) writeString(id) }.toArray())
                for((id,entries) in overrides) receive("frozen_registry",OutByteBuffer().apply {
                    writeString(id);writeVarInt(entries.size)
                    for((name,raw) in entries) { writeVarInt(raw);writeString(name) }
                    writeVarInt(0)
                }.toArray())
                assertNull(session.registries.remoteRegistryIds,"No session IDs publish before completion")
                receive("frozen_registry_sync_completed",byteArrayOf())
                val ack=session.assertPacket(ChannelC2SP::class.java);assertEquals(ack.channel.toString(),"neoforge:frozen_registry_sync_completed")
                assertEquals(handshake.snapshot(session)?.registries,3)
                assertNull(handshake.snapshot(session)?.failure)
                assertEquals(session.registries.item[overrides.getValue("minecraft:item").getValue("minecraft:iron_ingot")].identifier,ResourceLocation.of("minecraft:iron_ingot"))
                val machine=ResourceLocation.of("mekanism:purification_chamber")
                session.world[BlockPosition(0,4,0)]=requireNotNull(session.registries.block[machine]).states.default
                NeoForgeMachineAdapter(catalog).register("test:session-id-machines").use {
                    ClientPayloadChannels.dispatch(session,ResourceLocation.of("neoforge:advanced_open_screen"),OutByteBuffer().apply {
                        writeVarInt(5);writeVarInt(overrides.getValue("minecraft:menu").getValue(machine.toString()))
                        writeByte(8);writeShort(4);writeBareByteArray("Test".encodeToByteArray());writeVarInt(8);writeLong(4L)
                    }.toArray())
                    val container=session.player.items.opened as MachineContainer
                    assertEquals(container.type.identifier,machine)
                    ClientPayloadChannels.dispatch(session,ResourceLocation.of("mekanism:update_container"),OutByteBuffer().apply {
                        writeByte(5);writeVarInt(15)
                        for(index in 0..14) when(index) {
                            0 -> { writeVarInt(7);writeShort(index);writeVarInt(1);writeByte(0) }
                            1,2,13,14 -> { writeVarInt(4);writeShort(index);writeVarInt(if(index==14) 200 else 0) }
                            3 -> { writeVarInt(10);writeShort(index);writeByte(1);writeVarInt(overrides.getValue("mekanism:gas").getValue("mekanism:oxygen"));writeVarLong(20) }
                            in 4..7 -> { writeVarInt(15);writeShort(index);writeVarLong(if(index==5) 10000 else 0);writeShort(0) }
                            else -> { writeVarInt(0);writeShort(index);writeByte(0) }
                        }
                    }.toArray())
                    assertEquals(container.machineState.snapshot.chemicals.single().chemical,ResourceLocation.of("mekanism:oxygen"))
                }
                MekanismRecipeDecoders(catalog).register("test:session-id-recipes").use {
                    val body=OutByteBuffer().apply { writeVarInt(0);writeVarInt(0);writeVarInt(1);writeVarInt(overrides.getValue("mekanism:gas").getValue("mekanism:oxygen"));writeVarLong(10) }
                    val recipe=ExternalRecipeDecoders.registry.decode(ResourceLocation.of("mekanism:gas_conversion"),PlayInByteBuffer(body.toArray(),session)) as ProcessingRecipe
                    assertEquals((recipe.conversions.single().outputs.single().product as ProcessProduct.Resource).id,ResourceLocation.of("mekanism:oxygen"))
                }
            }
        }
    }

    @Test fun `original IE restart catalogs map different numeric IDs in separate native sessions`() {
        val before=System.getenv("MINOSOFT_IE_INITIAL_CATALOG") ?: throw SkipException("Set initial three-mod export")
        val after=System.getenv("MINOSOFT_IE_RESTART_CATALOG") ?: throw SkipException("Set cold-restart three-mod export")
        val initial=RemoteRegistryCatalogReader.read(Path.of(before));val restarted=RemoteRegistryCatalogReader.read(Path.of(after))
        val first=RemoteRegistryIds.prepare(initial);val second=RemoteRegistryIds.prepare(initial,restarted.registries)
        val key="immersiveengineering:shader_bag_ie_masterwork"
        val old=first.entries.getValue("minecraft:item").getValue(key);val next=second.entries.getValue("minecraft:item").getValue(key)
        assertTrue(old!=next)
        IT.VERSION
        val a=createSession(version="1.20.4");val b=createSession(version="1.20.4")
        SessionContentBridge.register("test:ie-session-ids",initial.externalContent()) { it===a || it===b }.use {
            for((session,ids) in listOf(a to first,b to second)) {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                val candidate=RemoteRegistryMapping.prepare(session,initial,ids)
                assertNull(session.registries.remoteRegistryIds)
                candidate.commit()
                assertEquals(session.registries.item[ids.entries.getValue("minecraft:item").getValue(key)].identifier,ResourceLocation.of(key))
            }
            assertEquals(a.registries.item[old].identifier,ResourceLocation.of(key))
            assertEquals(b.registries.item[next].identifier,ResourceLocation.of(key))
            assertTrue(a.registries.item[next].identifier!=ResourceLocation.of(key))
            assertTrue(b.registries.item[old].identifier!=ResourceLocation.of(key))
        }
    }
}
