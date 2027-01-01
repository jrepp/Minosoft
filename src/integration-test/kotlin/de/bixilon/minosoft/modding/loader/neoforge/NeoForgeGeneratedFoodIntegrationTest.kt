/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.modding.api.content.RemoteRegistryIds
import de.bixilon.minosoft.modding.api.contribution.ContributionPublication
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ConfigurationPayloadHandlers
import de.bixilon.minosoft.protocol.packets.s2c.play.recipes.RecipesS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.ExternalRecipeContributions
import de.bixilon.minosoft.recipes.processing.*
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.nio.file.Files
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.math.BigDecimal
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class NeoForgeGeneratedFoodIntegrationTest {
    private val root get()=Path.of(System.getenv("MINOSOFT_GENERATED_FOOD_FIXTURES") ?: throw SkipException("Set original food declarations"))
    private fun id(value: String)=ResourceLocation.of(value)
    private fun fixture()=Files.readAllBytes(root.resolve("neoforge-generated-food-source-food-recipes-catalog.json")) to Files.readAllBytes(root.resolve("neoforge-generated-food-source-food-recipes.bin"))
    private fun empty(session: de.bixilon.minosoft.protocol.network.session.play.PlaySession)=RecipesS2CP(PlayInByteBuffer(byteArrayOf(0),session))
    private fun chunks(catalog: ByteArray,table: ByteArray): List<ByteArray> {
        val bytes=catalog+table;val hash=MessageDigest.getInstance("SHA-256").digest(bytes)
        return (bytes.indices step NeoForgeSnapshotSync.CHUNK_BYTES).map {offset ->val count=minOf(NeoForgeSnapshotSync.CHUNK_BYTES,bytes.size-offset)
            ByteBuffer.allocate(68+count).putInt(1).putLong(1L).putLong(2L).putInt(catalog.size).putInt(table.size).putInt(offset).put(hash).putInt(count).put(bytes,offset,count).array()}
    }
    @Test fun `original generated food table has exact base recipes and rejects malformed defaults`() {
        val (raw,bytes)=fixture();val catalog=RemoteRegistryCatalogReader.read(root.resolve("neoforge-generated-food-source-food-recipes-catalog.json"));val original=MekanismFoodDeclarations.decode(bytes,catalog)
        assertEquals(original.foods.size,40);assertEquals(original.durationTicks,100);assertEquals(original.joulesPerTick,BigDecimal("200"))
        for((name,amount) in mapOf("apple" to 200,"bread" to 250,"cooked_beef" to 400))assertEquals(original.foods.single {it.item==id("minecraft:$name")}.amount,amount)
        assertFalse(original.foods.any {it.item==id("minecraft:cobblestone")})
        fun table(rate: String="200.0001",amount: Int=200,food: String="minecraft:apple",duplicate: Boolean=false): ByteArray {
            val data=ByteArrayOutputStream();DataOutputStream(data).use {out ->out.writeInt(1);out.write(MessageDigest.getInstance("SHA-256").digest(raw));out.writeInt(100);out.writeUTF(rate);out.writeInt(if(duplicate)2 else 1);repeat(if(duplicate)2 else 1){out.writeUTF(food);out.writeUTF("mekanism:nutritional_paste");out.writeInt(amount)}};return data.toByteArray()
        }
        IT.VERSION;val session=createSession(version="1.20.4");val fractional=MekanismFoodDeclarations.decode(table(),catalog).recipes(session).values.single() as ProcessingRecipe
        assertEquals(fractional.energyRequired?.amount,BigDecimal("20000.0100"));val input=fractional.conversions.single().inputs.single() as ProcessInput.Items;assertTrue(requireNotNull(input.nbtCondition).strict);assertTrue(requireNotNull(input.nbtCondition?.tag).isEmpty());assertTrue(requireNotNull(input.nbtCondition?.attachments).isEmpty())
        for(bad in listOf(bytes+byteArrayOf(0),bytes.clone().apply {this[4]=(this[4].toInt() xor 1).toByte()},table(amount=10001),table(amount=0),table(food="minecraft:missing_food"),table(duplicate=true),table(rate="1e1000000")))expectThrows(IllegalArgumentException::class.java){MekanismFoodDeclarations.decode(bad,catalog)}
    }
    @Test fun `food snapshot reaches generic recipe consumers only after acknowledgement and retires without stale entries`() {
        val (raw,bytes)=fixture();val catalog=RemoteRegistryCatalogReader.read(root.resolve("neoforge-generated-food-source-food-recipes-catalog.json"));val parts=chunks(raw,bytes);IT.VERSION;val session=createSession(version="1.20.4");de.bixilon.minosoft.modding.runtime.content.SessionContentBridge.register("test:food-content",catalog.externalContent()){it===session}.use {
        de.bixilon.minosoft.modding.event.master.GlobalEventMaster.fire(de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent(session))
        session.events.fire(de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent(session,session.registries,de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent.States.POST))
        de.bixilon.minosoft.modding.runtime.content.RemoteRegistryMapping.prepare(session,catalog).commit()
        var acknowledgement=byteArrayOf();val sync=MekanismFoodRecipeSync(catalog){_,value ->acknowledgement=value};val lease=sync.register("test:food-sync")
        try {
            empty(session).handle(session);assertEquals(session.registries.recipes.size,0)
            for(part in parts.dropLast(1)){assertTrue(ConfigurationPayloadHandlers.handle(session,MekanismFoodRecipeSync.CHUNK,part));assertNull(sync.declarations(session));assertTrue(ExternalRecipeContributions.registry.snapshot(session).isEmpty())}
            assertTrue(ConfigurationPayloadHandlers.handle(session,MekanismFoodRecipeSync.CHUNK,parts.last()));assertEquals(acknowledgement,parts.first().copyOfRange(4,20)+parts.first().copyOfRange(32,64))
            assertEquals(session.registries.recipes.size,40);val recipe=session.registries.recipes[id("mekanism:nutritional_liquification/minecraft/apple")] as ProcessingRecipe
            assertEquals(recipe.durationTicks,100);assertEquals(recipe.energyRequired?.amount,BigDecimal("20000"));assertEquals((recipe.conversions.single().outputs.single().product as ProcessProduct.Resource).amount,200L);assertEquals(session.registries.recipes.toList().size,40)
            val page=de.bixilon.minosoft.debug.RecipeCatalogDebugCapture.capture(session.registries.recipes,de.bixilon.minosoft.debug.DebugJson.MAPPER.readTree("""{"prefix":"mekanism:nutritional_liquification/","limit":64}"""));assertEquals(page["returned"].asInt(),40);assertEquals(page["recipes"].first {it["id"].asText().endsWith("/apple")}["conversions"][0]["outputs"][0]["amount"].asText(),"200")
            expectThrows(de.bixilon.minosoft.debug.DebugOperationException::class.java){de.bixilon.minosoft.debug.RecipeCatalogDebugCapture.capture(session.registries.recipes,de.bixilon.minosoft.debug.DebugJson.MAPPER.readTree("""{"limit":65}"""))}
            assertSame(ExternalRecipeContributions.registry.snapshot(session),ExternalRecipeContributions.registry.snapshot(session))
            val peer=createSession(version="1.20.4");empty(peer).handle(peer);assertEquals(peer.registries.recipes.size,0)
        } finally {lease.close()}
        assertNull(sync.declarations(session));assertEquals(session.registries.recipes.size,0);assertNull(session.registries.recipes[id("mekanism:nutritional_liquification/minecraft/apple")]);assertFalse(ConfigurationPayloadHandlers.handle(session,MekanismFoodRecipeSync.CHUNK,parts.first()))
        for(sequence in listOf(listOf(parts[1]),listOf(parts[0],parts[0]),parts.dropLast(1)+parts.last().clone().apply {this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()})) {
            var acknowledged=false;val candidate=MekanismFoodRecipeSync(catalog){_,_ ->acknowledged=true}
            candidate.register("test:food-invalid").use {expectThrows(IllegalArgumentException::class.java){sequence.forEach {ConfigurationPayloadHandlers.handle(session,MekanismFoodRecipeSync.CHUNK,it)}};assertNull(candidate.declarations(session));assertFalse(acknowledged)}
        }
        val failing=MekanismFoodRecipeSync(catalog){_,_ ->throw IllegalStateException("closed transport")}
        failing.register("test:food-send-failure").use {expectThrows(IllegalStateException::class.java){parts.forEach {ConfigurationPayloadHandlers.handle(session,MekanismFoodRecipeSync.CHUNK,it)}};assertNull(failing.declarations(session));assertTrue(ExternalRecipeContributions.registry.snapshot(session).isEmpty())}
    }
    }
    @Test fun `recipe contributions publish transactionally reject collisions and disappear on retirement`() {
        IT.VERSION;val session=createSession(version="1.20.4");empty(session).handle(session);val registry=session.registries.recipes
        val baseId=id("test:base");val extraId=id("test:extra");fun recipe(name:String)=ProcessingRecipe(id("test:$name"),listOf(ProcessConversion(listOf(ProcessInput.Resource(id("test:resource"),id("test:input"),1L)),emptyList())))
        val base=recipe("base");val extra=recipe("extra");registry.add(null,baseId,base)
        val lease=ContributionPublication.shared.prepare {ExternalRecipeContributions.registry.register("test:recipe-owner"){if(it===session)mapOf(extraId to extra) else emptyMap()}.also {assertNull(registry[extraId]);assertFalse(ExternalRecipeContributions.registry.owners().contains("test:recipe-owner"))}}
        try {assertSame(registry[baseId],base);assertSame(registry[extraId],extra);assertEquals(registry.size,2);assertEquals(registry.getResourceLocation(extra),extraId)
            ExternalRecipeContributions.registry.register("test:recipe-conflict"){mapOf(baseId to extra)}.use {expectThrows(IllegalArgumentException::class.java){empty(session).handle(session)}}
            assertSame(registry[baseId],base);assertSame(registry[extraId],extra)
            expectThrows(IllegalStateException::class.java){ContributionPublication.shared.prepare {ExternalRecipeContributions.registry.register("test:recipe-rollback"){mapOf(id("test:rollback") to extra)};throw IllegalStateException("reject candidate")}}
            assertNull(registry[id("test:rollback")])
        }finally{lease.close()}
        assertNull(registry[extraId]);assertSame(registry[baseId],base);assertEquals(registry.size,1)
        registry.add(null,id("test:alias"),base);val page=de.bixilon.minosoft.debug.RecipeCatalogDebugCapture.capture(registry,de.bixilon.minosoft.debug.DebugJson.MAPPER.readTree("""{"prefix":"test:","limit":16}"""));assertEquals(page["recipes"].map {it["id"].asText()},listOf("test:alias","test:base"));registry.clear();assertEquals(registry.size,0);assertTrue(registry.namedSnapshot().isEmpty())
    }
}
