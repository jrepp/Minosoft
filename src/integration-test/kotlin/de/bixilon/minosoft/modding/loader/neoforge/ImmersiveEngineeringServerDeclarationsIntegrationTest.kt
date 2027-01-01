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
import de.bixilon.minosoft.recipes.Recipe
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.recipes.crafting.CraftingRuleRecipe
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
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

class ImmersiveEngineeringServerDeclarationsIntegrationTest {
    private fun inputs(recipe: Recipe): Array<Ingredient> = when(recipe) {
        is CraftingRuleRecipe -> recipe.base?.let(::inputs) ?: emptyArray()
        is ShapedRecipe -> recipe.ingredients
        is ShapelessRecipe -> recipe.ingredients
        else -> emptyArray()
    }
    @Test fun `server declarations retain a real datapack override and reject mismatched wire records`() {
        val root=System.getenv("MINOSOFT_IE_AUTHORITY_FIXTURES")?.let(Path::of) ?: throw SkipException("Set original server declaration fixtures")
        IT.VERSION
        for((generation,amount) in listOf("baseline" to 1000L,"override" to 250L)) {
            val prefix="neoforge-ie-authority-$generation-"
            val catalog=RemoteRegistryCatalogReader.read(root.resolve(prefix+"registry-snapshot.json"))
            val receipt=Files.readAllBytes(root.resolve(prefix+"recipe-declarations.bin"))
            val packet=Files.readAllBytes(root.resolve(prefix+"recipes.bin"))
            fun hash(bytes: ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val expected=if(generation=="baseline") listOf("18b3da0fc9dc624581f23bb9452d559d619edd60a66db20251ef0b1284465163",
                "b0df7587186a02ff17cc38430d38381a8999c125d920221d489bf4a06fdee9f3","4d7d8c62300b3b002a311d666fcc5de7b59a1d7f33759f0de4db1f1822fe8232")
                else listOf("793765769ac76352f20286edf3b551a81677b076a0e85ccb985105c3360752eb",
                    "c1b42308ec6d3fe95f5909c723e6789b59c42ac0b18278852655537db54427f8","c43e8ed8e36aee7bb2a5aa84e0cdaf5104248148c50e1864113e16a751d8364a")
            assertEquals(listOf(catalog.fingerprint,hash(packet),hash(receipt)),expected)
            val declarations=ImmersiveEngineeringServerDeclarations.decode(receipt,catalog)
            for(bad in listOf(receipt.copyOf(10),receipt+byteArrayOf(0),receipt.clone().apply { this[4]=(this[4].toInt() xor 1).toByte() },
                receipt.clone().apply { this[0]=1 },receipt.clone().apply { for(index in 36..39) this[index]=0xff.toByte() })) {
                expectThrows(Exception::class.java) { ImmersiveEngineeringServerDeclarations.decode(bad,catalog) }
            }
            val session=createSession(version="1.20.4")
            SessionContentBridge.register("test:ie-server-content",catalog.externalContent()) { it===session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                RemoteRegistryMapping.prepare(session,catalog).commit()
                NeoForgeItemIngredients.register("test:ie-server-ingredients").use {
                    MekanismRecipeDecoders(catalog).register("test:ie-server-mek").use {
                        ImmersiveEngineeringRecipeDecoders(catalog,BigDecimal("2.5000"),declarations).register("test:ie-server-recipes").use {
                            val wire=PlayInByteBuffer(packet,session);val decoded=RecipesS2CP(wire).recipes
                            assertEquals(wire.offset,wire.size);assertEquals(decoded.size,3890)
                            assertEquals(decoded.values.count { inputs(it).any { value -> value.containedResource!=null } },15)
                            val target=decoded.getValue(ResourceLocation.of("immersiveengineering:crafting/capacitor_hv"))
                            assertEquals(inputs(target)[4].containedResource?.amount,amount)
                            assertEquals(inputs(target)[4].containedResource?.tag.toString(),"forge:redstone_acid")
                            println("IE_SERVER_DECLARATION generation=$generation capacitor_millibuckets=$amount records=${decoded.size}")
                        }
                        // A changed receipt hash cannot normalize even structurally valid original recipes.
                        val damaged=receipt.clone()
                        DataInputStream(ByteArrayInputStream(damaged)).use { input ->
                            input.skipNBytes(40);input.readUTF();input.readUTF();input.skipNBytes(12);input.readUTF();input.skipNBytes(4)
                            val offset=damaged.size-input.available();damaged[offset]=(damaged[offset].toInt() xor 1).toByte()
                        }
                        val mismatched=ImmersiveEngineeringServerDeclarations.decode(damaged,catalog)
                        ImmersiveEngineeringRecipeDecoders(catalog,BigDecimal("2.5000"),mismatched).register("test:ie-server-rejected").use {
                            expectThrows(IllegalArgumentException::class.java) { RecipesS2CP(PlayInByteBuffer(packet,session)) }
                        }
                    }
                }
            }
        }
    }
}
