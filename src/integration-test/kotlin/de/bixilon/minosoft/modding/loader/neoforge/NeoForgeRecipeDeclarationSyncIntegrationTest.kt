/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.PacketTestUtil.test
import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.packets.c2s.common.ChannelC2SP
import de.bixilon.minosoft.protocol.packets.s2c.play.recipes.RecipesS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.recipes.crafting.CraftingRuleRecipe
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

class NeoForgeRecipeDeclarationSyncIntegrationTest {
    @Test fun `original live configuration transfers bind declarations before original recipe decoding`() {
        val root=System.getenv("MINOSOFT_IE_SYNC_FIXTURES")?.let(Path::of) ?: throw SkipException("Set live configuration payload fixtures")
        val pinned=System.getenv("MINOSOFT_IE_INITIAL_CATALOG")?.let(Path::of) ?: throw SkipException("Set pinned three-mod content catalog")
        val catalog=RemoteRegistryCatalogReader.read(pinned)
        val captured=Files.readAllBytes(root.resolve("neoforge-ie-sync-live-payloads.bin"))
        val hash=MessageDigest.getInstance("SHA-256").digest(captured).joinToString("") { "%02x".format(it) }
        assertEquals(hash,"5d6a427629bb593590fa6a2b427332853caccb695ae6a1507a1eb61b8a2b9e12")
        val records=DataInputStream(ByteArrayInputStream(captured)).use { input ->
            val count=input.readInt();require(count in 1..4096)
            List(count) { val id=ResourceLocation.of(input.readUTF());val length=input.readInt();require(length in 0..8*1024*1024);id to input.readNBytes(length) }
                .also { require(input.read()==-1) }
        }
        val chunks=records.filter { it.first==NeoForgeRecipeDeclarationSync.CHUNK }.map { it.second }
        assertEquals(chunks.size,161)
        IT.VERSION
        val session=createSession(version="1.20.4")
        val sync=NeoForgeRecipeDeclarationSync(catalog)
        val offer=NeoForgeNetworkContract.offer(catalog,true)
        val conversions=MekanismEnergyConversionConfigurations()
        val handshake=NeoForgeHandshake(catalog,offer,acceptConfig=conversions::accept)
        SessionContentBridge.register("test:ie-live-content",catalog.externalContent()) { it===session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            handshake.register("test:ie-live-handshake").use {
                val lease=sync.register("test:ie-live-sync")
                try {
                    var received=0
                    for((id,payload) in records) {
                        assertNull(sync.declarations(session))
                        if(!ConfigurationPayloadHandlers.handle(session,id,payload)) {
                            assertTrue(id.toString() in setOf("minecraft:register","minecraft:unregister","minecraft:brand"),"Unsupported original configuration payload: $id")
                            // Vanilla brand/channel control is outside the owned loader handshake.
                        }
                        if(id==NeoForgeRecipeDeclarationSync.CHUNK && ++received==chunks.size) break
                    }
                    assertNotNull(sync.declarations(session))
                    assertNull(handshake.snapshot(session)?.failure)
                    assertTrue(requireNotNull(handshake.snapshot(session)).mappedStates>0)
                    val sent=mutableListOf<ChannelC2SP>()
                    while(true) { val packet=session.test().take() ?: break;if(packet is ChannelC2SP) sent+=packet }
                    val acknowledgement=sent.single { it.channel==NeoForgeRecipeDeclarationSync.ACK }
                    assertEquals(acknowledgement.data,chunks.first().copyOfRange(4,20)+chunks.first().copyOfRange(32,64))
                    NeoForgeItemIngredients.register("test:ie-live-ingredients").use {
                        MekanismRecipeDecoders(catalog).register("test:ie-live-mek").use {
                            ImmersiveEngineeringRecipeDecoders(catalog,conversions) { requireNotNull(sync.declarations(it)) }
                                .register("test:ie-live-recipes").use {
                                    val bytes=Files.readAllBytes(root.resolve("neoforge-ie-sync-live-recipes.bin"))
                                    assertEquals(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
                                        "be2e9709ae9f0d8760901260525354f55d79a3d36cb1a62189ed58f2cddaad43")
                                    val wire=PlayInByteBuffer(bytes,session);val packet=RecipesS2CP(wire)
                                    assertEquals(wire.offset,wire.size);assertEquals(packet.recipes.size,3890)
                                    fun inputs(recipe: Recipe): Array<Ingredient> = when(recipe) {
                                        is CraftingRuleRecipe -> recipe.base?.let { inputs(it) } ?: emptyArray()
                                        is ShapedRecipe -> recipe.ingredients
                                        is ShapelessRecipe -> recipe.ingredients
                                        else -> emptyArray()
                                    }
                                    assertEquals(packet.recipes.values.count { inputs(it).any { value -> value.containedResource!=null } },15)
                                    val capacitor=packet.recipes.getValue(ResourceLocation.of("immersiveengineering:crafting/capacitor_hv")) as ShapedRecipe
                                    assertEquals(capacitor.ingredients[4].containedResource?.amount,1000L)
                                    assertEquals(conversions.settings(session).joulesPerFlux,BigDecimal("2.5000"))
                                    assertTrue(conversions.settings(session).forgeEnabled)
                                    val crusher=packet.recipes.getValue(ResourceLocation.of("immersiveengineering:crusher/cobblestone")) as de.bixilon.minosoft.recipes.processing.ProcessingRecipe
                                    assertEquals(crusher.energyRequired?.amount,BigDecimal("4000.0000"))
                                    println("IE_LIVE_CONFIGURATION chunks=${chunks.size} recipes=${packet.recipes.size} native_ack_bytes=${acknowledgement.data.size}")
                                }
                        }
                    }
                } finally { lease.close() }
                lease.close();assertNull(sync.declarations(session))
                assertFalse(ConfigurationPayloadHandlers.handle(session,NeoForgeRecipeDeclarationSync.CHUNK,chunks.first()))
            }
            fun rejects(sequence: List<ByteArray>) {
                var acknowledged=false
                val candidate=NeoForgeRecipeDeclarationSync(catalog) { _,_ -> acknowledged=true }
                candidate.register("test:ie-live-malformed").use {
                    expectThrows(IllegalArgumentException::class.java) {
                        sequence.forEach { ConfigurationPayloadHandlers.handle(session,NeoForgeRecipeDeclarationSync.CHUNK,it) }
                    }
                    assertNull(candidate.declarations(session));assertFalse(acknowledged)
                    expectThrows(IllegalArgumentException::class.java) { ConfigurationPayloadHandlers.handle(session,NeoForgeRecipeDeclarationSync.CHUNK,chunks.first()) }
                }
            }
            rejects(listOf(chunks[1]))
            rejects(listOf(chunks[0],chunks[0]))
            rejects(listOf(chunks[0],chunks[1].clone().apply { this[4]=(this[4].toInt() xor 1).toByte() }))
            rejects(chunks.dropLast(1)+chunks.last().clone().apply { this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte() })
            val failingAck=NeoForgeRecipeDeclarationSync(catalog) { _,_ -> throw IllegalStateException("transport closed") }
            failingAck.register("test:ie-live-send-failure").use {
                expectThrows(IllegalStateException::class.java) { chunks.forEach { ConfigurationPayloadHandlers.handle(session,NeoForgeRecipeDeclarationSync.CHUNK,it) } }
                assertNull(failingAck.declarations(session))
            }
        }
        conversions.close()
        expectThrows(IllegalArgumentException::class.java) { conversions.settings(session) }
        val unmapped=createSession(version="1.20.4")
        NeoForgeRecipeDeclarationSync(catalog).register("test:ie-unmapped-sync").use {
            expectThrows(IllegalArgumentException::class.java) { ConfigurationPayloadHandlers.handle(unmapped,NeoForgeRecipeDeclarationSync.CHUNK,chunks.first()) }
        }
    }
}
