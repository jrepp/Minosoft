/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper

import de.bixilon.minosoft.assets.ExternalAssetProviders
import de.bixilon.minosoft.modding.api.ModAvailability
import de.bixilon.minosoft.modding.api.ModPackInventory
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.ExternalPackLoader
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.protocol.packets.s2c.play.recipes.RecipesS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.file.Files
import java.nio.file.Path

class NeoForgeImmersiveActivationIntegrationTest {
    @Test fun `normal three mod activation owns live declarations recipes structures and independent inventory entries`() {
        val root=Path.of(System.getenv("MINOSOFT_NEOFORGE_IMMERSIVE_PACK") ?: throw SkipException("Set pinned three-mod prepared pack"))
        val fixtures=Path.of(System.getenv("MINOSOFT_IE_SYNC_FIXTURES") ?: throw SkipException("Set original configuration fixtures"))
        val target=NeoForgePackPreflight.inspect(root)
        assertEquals(target.sources.size,3)
        assertEquals(target.sources.single { it.artifact.mods.single().id=="immersiveengineering" }.artifact.sha256,NeoForgePackPreflight.IMMERSIVE_SHA256)
        val before=ExternalAssetProviders.snapshot()
        IT.VERSION
        val session=createSession(version="1.20.4")
        var active: AutoCloseable?=null
        try {
            active=ExternalPackLoader.activate(root)
            assertEquals(ExternalAssetProviders.snapshot().size,before.size+4)
            val mods=requireNotNull(ModPackInventory.current()).mods.associateBy { it.id }
            assertEquals(mods.keys,setOf("mekanism","mekanismgenerators","immersiveengineering"))
            assertEquals(mods.getValue("immersiveengineering").version,"11.7.0-184")
            assertTrue(mods.values.all { it.availability==ModAvailability.PARTIAL })
            val nativeChest = session.registries.containerType[ResourceLocation.of("minecraft:generic_9x3")]
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            val records=DataInputStream(ByteArrayInputStream(Files.readAllBytes(fixtures.resolve("neoforge-ie-sync-live-payloads.bin")))).use { input ->
                List(input.readInt()) { val channel=ResourceLocation.of(input.readUTF());val size=input.readInt();channel to input.readNBytes(size) }
            }
            for((id,payload) in records) {
                val handled=ConfigurationPayloadHandlers.handle(session,id,payload)
                assertTrue(handled || id.toString() in setOf("minecraft:register","minecraft:unregister","minecraft:brand"),"Unhandled configuration $id")
            }
            val wire=PlayInByteBuffer(Files.readAllBytes(fixtures.resolve("neoforge-ie-sync-live-recipes.bin")),session)
            val recipes=RecipesS2CP(wire)
            assertEquals(wire.offset,wire.size);assertEquals(recipes.recipes.size,3890)
            val crusher=recipes.recipes.getValue(ResourceLocation.of("immersiveengineering:crusher/cobblestone")) as de.bixilon.minosoft.recipes.processing.ProcessingRecipe
            assertEquals(crusher.energyRequired?.amount,java.math.BigDecimal("4000.0000"))
            val capacitor=recipes.recipes.getValue(ResourceLocation.of("immersiveengineering:crafting/capacitor_hv")) as de.bixilon.minosoft.recipes.crafting.ShapedRecipe
            assertEquals(capacitor.ingredients[4].containedResource?.amount,1000L)
            val structures=Path.of(System.getenv("MINOSOFT_IE_STRUCTURE_PACKET") ?: throw SkipException("Set original structures"))
            assertTrue(ClientPayloadChannels.dispatch(session,ImmersiveEngineeringStructures.CHANNEL,Files.readAllBytes(structures)))
            assertEquals(session.registries.structures.snapshot().structures.size,22)
            val native = de.bixilon.minosoft.debug.StructureCatalogDebugCapture.capture(session.registries.structures.snapshot(),ObjectMapper().createObjectNode())
            assertEquals(native["totalParts"].asInt(),1364); assertEquals(native["totalNbtParts"].asInt(),52)
            val remoteIds = requireNotNull(session.registries.remoteRegistryIds)
            for ((id, raw) in remoteIds.entries.getValue("minecraft:menu")) assertEquals(session.registries.containerType[raw].identifier.toString(), id)
            assertSame(session.registries.containerType[ResourceLocation.of("minecraft:generic_9x3")], nativeChest)
            val type = requireNotNull(session.registries.containerType[ImmersiveEngineeringContainers.CRATE])
            val menuWire = de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer().apply {
                writeVarInt(121)
                writeVarInt(remoteIds.entries.getValue("minecraft:menu").getValue(ImmersiveEngineeringContainers.CRATE.toString()))
                writeNBT(mapOf("text" to "Original crate"), compressed = false, named = false)
            }
            val menuBuffer = PlayInByteBuffer(menuWire.toArray(), session)
            val open = de.bixilon.minosoft.protocol.packets.s2c.play.container.OpenContainerS2CP(menuBuffer)
            assertEquals(menuBuffer.offset, menuBuffer.size)
            assertSame(open.containerType, type)
            open.handle(session)
            val crate = session.player.items.opened as de.bixilon.minosoft.data.container.types.generic.Generic9x3Container
            assertEquals(crate.rows, 3)
            assertEquals(crate.sections[0].count, 27)
            assertSame(crate.type, type)
            active.close();active=null
            assertNull(session.player.items.opened)
            assertFalse(session.player.items.containers.containsKey(121))
            // A retained session type must resolve retirement instead of invoking the old source edge.
            assertTrue(type.factory.build(session, type, null, 0, 122) is de.bixilon.minosoft.data.container.types.UnknownContainer)
            assertTrue(session.registries.structures.snapshot().structures.isEmpty())
            assertFalse(ConfigurationPayloadHandlers.handle(session,NeoForgeRecipeDeclarationSync.CHUNK,byteArrayOf()))
        } finally { active?.close() }
        assertEquals(ExternalAssetProviders.snapshot(),before)
        assertNull(ModPackInventory.current())
    }
}
