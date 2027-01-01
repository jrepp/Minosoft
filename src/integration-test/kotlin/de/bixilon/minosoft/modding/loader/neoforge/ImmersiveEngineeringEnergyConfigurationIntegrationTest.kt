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
import de.bixilon.minosoft.modding.runtime.content.RemoteRegistryMapping
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.packets.s2c.play.recipes.RecipesS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.processing.ProcessEnergy
import de.bixilon.minosoft.recipes.processing.ProcessingRecipe
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path

class ImmersiveEngineeringEnergyConfigurationIntegrationTest {
    @Test fun `independent session rates normalize original recipes without granting disabled interoperability`() {
        val path=System.getenv("MINOSOFT_IE_RECIPE_CATALOG") ?: throw SkipException("Set original recipe catalog")
        val packetPath=System.getenv("MINOSOFT_IE_RECIPE_PACKET") ?: throw SkipException("Set original full recipe packet")
        val catalog=RemoteRegistryCatalogReader.read(Path.of(path));val packet=Files.readAllBytes(Path.of(packetPath))
        IT.VERSION
        val sessions=List(2) { createSession(version="1.20.4") }
        val configurations=MekanismEnergyConversionConfigurations()
        fun config(rate: String,disabled: Boolean)=NeoForgeConfigPayload(MekanismEnergyConversionConfigurations.FILE_NAME,
            "[general.energy_conversion]\nfeConversionRate=\"$rate\"\nblacklistForge=$disabled\n".encodeToByteArray())
        SessionContentBridge.register("test:ie-rates-content",catalog.externalContent()) { it in sessions }.use {
            for(session in sessions) {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                RemoteRegistryMapping.prepare(session,catalog).commit()
            }
            NeoForgeItemIngredients.register("test:ie-rates-items").use {
                MekanismRecipeDecoders(catalog).register("test:ie-rates-mek").use {
                    ImmersiveEngineeringRecipeDecoders(catalog,configurations).register("test:ie-rates-recipes").use {
                        val type=ResourceLocation.of("immersiveengineering:alloy")
                        val before=PlayInByteBuffer(byteArrayOf(),sessions[0])
                        expectThrows(IllegalArgumentException::class.java) { ExternalRecipeDecoders.registry.decode(type,before) }
                        assertEquals(before.offset,0,"Missing configuration fails before reading an unframed body")
                        configurations.accept(sessions[0],NeoForgeConfigPayload("unrelated.toml",byteArrayOf()))
                        expectThrows(IllegalArgumentException::class.java) { configurations.settings(sessions[0]) }
                        configurations.accept(sessions[0],config("0.1250",true))
                        configurations.accept(sessions[1],config("7.3333",false))
                        for((index,expected) in listOf("200.0000","11733.2800").withIndex()) {
                            val wire=PlayInByteBuffer(packet,sessions[index]);val recipes=RecipesS2CP(wire).recipes
                            assertEquals(wire.offset,wire.size);assertEquals(recipes.size,3890)
                            val crusher=recipes.getValue(ResourceLocation.of("immersiveengineering:crusher/cobblestone")) as ProcessingRecipe
                            assertEquals(crusher.energyRequired?.amount,BigDecimal(expected))
                            assertEquals(crusher.energyRequired?.unit,ProcessEnergy.JOULE)
                        }
                        assertFalse(configurations.settings(sessions[0]).forgeEnabled)
                        assertTrue(configurations.settings(sessions[1]).forgeEnabled)
                        expectThrows(IllegalArgumentException::class.java) { configurations.accept(sessions[0],config("1.0000",false)) }
                        assertEquals(configurations.settings(sessions[0]).joulesPerFlux,BigDecimal("0.1250"))
                        configurations.close()
                        for(session in sessions) expectThrows(IllegalArgumentException::class.java) { configurations.settings(session) }
                        expectThrows(IllegalArgumentException::class.java) { ExternalRecipeDecoders.registry.decode(type,PlayInByteBuffer(byteArrayOf(),sessions[1])) }
                    }
                }
            }
        }
        configurations.close()
    }
}
