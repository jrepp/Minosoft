/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.BoundedNetworkNbt
import de.bixilon.minosoft.recipes.ExternalIngredientDecoders
import de.bixilon.minosoft.recipes.Ingredient
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.Path

class ImmersiveEngineeringIngredientsIntegrationTest {
    @Test fun `custom ingredient callback preserves quantities exact NBT and ownership`() {
        IT.VERSION
        val session=createSession(version="1.20.4")
        fun buffer(raw: Map<String,Any>)=PlayInByteBuffer(OutByteBuffer().apply { writeVarInt(-1);writeNBT(raw,false,false);writeVarInt(1234) }.toArray(),session)
        val declaration=mapOf("tag" to "c:water","amount" to 1000,"nbt" to mapOf("Potion" to "minecraft:healing"))
        fun envelope(value: Map<String,Any>)=mapOf("type" to "immersiveengineering:fluid_stack","value" to value)
        val valid=envelope(declaration)
        NeoForgeItemIngredients.register("test:ie-common-ingredient").use {
            val registration=ImmersiveEngineeringIngredients.register("test:ie-fluid-ingredient")
            try {
                val packet=buffer(valid)
                val ingredient=ExternalIngredientDecoders.registry.decode(ResourceLocation.of("minecraft:item"),packet) as Ingredient
                assertTrue(ingredient.stacks.isEmpty(),"Representative buckets are not an item whitelist")
                val condition=requireNotNull(ingredient.containedResource)
                assertEquals(condition.amount,1000L);assertEquals(condition.tag,ResourceLocation.of("c:water"))
                val requiredNbt=requireNotNull(condition.nbt)
                assertTrue(requiredNbt.matches(mapOf("Potion" to "minecraft:healing")))
                assertFalse(requiredNbt.matches(mapOf("Potion" to "minecraft:healing","extra" to 1)))
                assertEquals(packet.readVarInt(),1234);assertEquals(packet.offset,packet.size)
                val list=declaration.minus("tag").minus("nbt")+mapOf("fluids" to listOf("minecraft:water"))
                val single=NeoForgeItemIngredients.read(buffer(envelope(list)))
                assertEquals(single.containedResource?.resources,setOf(ResourceLocation.of("minecraft:water")))
                val bad=listOf(envelope(declaration+mapOf("amount" to 0)),envelope(declaration+mapOf("amount" to 1000L)),
                    envelope(declaration+mapOf("fluids" to emptyList<String>())),valid+mapOf("unexpected" to 1),envelope(declaration.minus("tag")),
                    envelope(list+mapOf("fluids" to listOf("minecraft:water","minecraft:water"))),valid+mapOf("type" to "minecraft:item"),
                    valid+mapOf("type" to "item"),envelope(declaration+mapOf("nbt" to "not a compound")))
                for(raw in bad) expectThrows(IllegalArgumentException::class.java) { NeoForgeItemIngredients.read(buffer(raw)) }
            } finally { registration.close() }
            registration.close()
            expectThrows(IllegalArgumentException::class.java) { NeoForgeItemIngredients.read(buffer(valid)) }
            assertTrue("test:ie-fluid-ingredient" !in ExternalIngredientDecoders.registry.owners())
        }
    }

    @Test fun `original ingredient codec declarations preserve all IE fluid selections`() {
        val path=System.getenv("MINOSOFT_IE_INGREDIENT_DECLARATIONS") ?: throw SkipException("Set original declaration fixture, not recipes.bin")
        IT.VERSION
        val session=createSession(version="1.20.4")
        val file=Path.of(path)
        val fixture=Files.newInputStream(file).use { it.readNBytes(10*1024*1024+1) }
        require(fixture.size<=10*1024*1024)
        val hash=MessageDigest.getInstance("SHA-256").digest(fixture).joinToString("") { "%02x".format(it) }
        assertEquals(hash,"c7e80e39da9b12bdaaf261edd571c4b88b21a62476cfccf7c94f376aa2c6b810","Unpinned original ingredient declarations")
        var fluids=0;val tags=mutableSetOf<String>()
        NeoForgeItemIngredients.register("test:ie-original-common").use {
            ImmersiveEngineeringIngredients.register("test:ie-original-fluid").use {
                DataInputStream(ByteArrayInputStream(fixture)).use { input ->
                    assertEquals(input.readInt(),1)
                    val count=input.readInt();require(count in 1..4096)
                    repeat(count) {
                        val recipe=input.readUTF();require(recipe.length<=256)
                        require(input.readInt() in 0..4095)
                        val length=input.readInt();require(length in 1..1_048_576)
                        val bytes=input.readNBytes(length);require(bytes.size==length)
                        val packet=PlayInByteBuffer(bytes,session)
                        assertEquals(packet.readVarInt(),-1)
                        val raw=BoundedNetworkNbt.read(packet) as Map<*,*>
                        if(raw["type"]=="immersiveengineering:fluid_stack") {
                            packet.offset=0
                            val ingredient=NeoForgeItemIngredients.read(packet)
                            assertEquals(packet.offset,packet.size)
                            val condition=requireNotNull(ingredient.containedResource)
                            assertEquals(condition.registry,ImmersiveEngineeringIngredients.FLUID)
                            assertEquals(condition.unit,ImmersiveEngineeringIngredients.MILLIBUCKET)
                            val declared=raw["value"] as Map<*,*>
                            assertEquals(condition.amount,(declared["amount"] as Int).toLong())
                            assertEquals(condition.tag?.toString(),declared["tag"])
                            condition.tag?.toString()?.let(tags::add)
                            assertTrue(ingredient.stacks.isEmpty())
                            fluids++
                            println("IE_INGREDIENT_DECLARATION recipe=$recipe tag=${condition.tag} amount=${condition.amount}")
                        } else {
                            packet.offset=0
                            NeoForgeItemIngredients.read(packet)
                            assertEquals(packet.offset,packet.size)
                        }
                    }
                    assertEquals(input.read(),-1)
                }
            }
        }
        assertEquals(fluids,7)
        assertEquals(tags,setOf("forge:concrete","forge:creosote","forge:redstone_acid","forge:plantoil","forge:phenolic_resin","forge:ethanol","minecraft:water"))
        println("ORIGINAL_IE_INGREDIENT_DECLARATIONS fluids=$fluids tags=$tags")
    }
}
