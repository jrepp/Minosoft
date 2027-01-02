/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.loader.external.RemoteRegistryCatalogReader
import de.bixilon.minosoft.modding.runtime.content.RemoteRegistryMapping
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.packets.s2c.play.recipes.RecipesS2CP
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.modding.api.recipe.RecipePages
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.processing.ProcessingRecipe
import de.bixilon.minosoft.recipes.processing.ProcessInput
import de.bixilon.minosoft.recipes.processing.ProcessProduct
import de.bixilon.minosoft.recipes.processing.ProcessEnergy
import de.bixilon.minosoft.recipes.heat.SmeltingRecipe
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

@Test(groups = ["modding", "neoforge"])
class MekanismRecipesIntegrationTest {
    fun `complete original recipe packet normalizes into native recipes with no trailing bytes`() {
        val path = System.getenv("MINOSOFT_REFERENCE_CATALOG") ?: throw SkipException("Set MINOSOFT_REFERENCE_CATALOG to an upstream export.")
        val catalog = RemoteRegistryCatalogReader.read(Path.of(path))
        val file = Path.of(path).parent.resolve("recipes.bin")
        val bytes = Files.newInputStream(file).use { it.readNBytes(16 * 1024 * 1024 + 1) }
        require(bytes.size <= 16 * 1024 * 1024)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        // Captures are pinned for both core-only serialization orders and the two-module pack.
        // Shared semantic assertions apply to all; module-specific counts and chemistry follow below.
        assertTrue(hash in setOf(
            "226afa6876251177a1e2d5c37efce6af30d983541c9d35fcde88e6c53f26cf39",
            "8a98f6dcda61dd28722c07bf32a013074bc928f33152579304911116c3071319",
            "d54cefae854baa0e1fcd2e592f43d401d2e58f6bd9373114a855efa72b2d1ff7",
        ), "Unpinned original recipe capture: $hash")
        IT.VERSION
        val session = createSession(version = "1.20.4")
        SessionContentBridge.register("test:recipe-content", catalog.externalContent()) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
            RemoteRegistryMapping.prepare(session, catalog).commit()
            NeoForgeItemIngredients.register("test:ingredients").use {
            MekanismRecipeDecoders(catalog).register("test:recipes").use {
                val buffer = PlayInByteBuffer(bytes, session)
                val packet = RecipesS2CP(buffer)
                assertEquals(buffer.offset, buffer.size)
                assertEquals(packet.recipes.size, if (catalog.mods.containsKey("mekanismgenerators")) 2782 else 2747)
                val processing = packet.recipes.values.filterIsInstance<ProcessingRecipe>()
                assertEquals(processing.size, if (catalog.mods.containsKey("mekanismgenerators")) 1253 else 1246)
                assertEquals(processing.map { it.serializer }.toSet().size, 26)
                val browser = RecipePages.snapshot()
                for ((id, recipe) in packet.recipes) {
                    if (recipe !is ProcessingRecipe) continue
                    val pages = browser.describe(id, recipe)
                    assertEquals(pages.size, recipe.conversions.size, id.toString())
                    for ((page, direction) in pages.zip(recipe.conversions)) {
                        assertEquals(page.category, recipe.serializer)
                        val outputs = direction.outputs.mapNotNull { (it.product as? ProcessProduct.Item)?.stack }
                        assertEquals(page.outputs, outputs, id.toString())
                        assertTrue(page.inputs.isNotEmpty() || page.resourceInputs.isNotEmpty() || page.description.isNotBlank(), id.toString())
                        val products = direction.outputs.mapNotNull { it.product as? ProcessProduct.Resource }
                        assertEquals(page.resourceOutputs.size, products.size, id.toString())
                        for ((slot, product) in page.resourceOutputs.zip(products)) {
                            val amount = slot.choices.single()
                            assertEquals(amount.resource.id, product.id)
                            assertEquals(amount.resource.registry, product.registry)
                            assertEquals(amount.amount, product.amount)
                        }
                        for (input in direction.inputs.filterIsInstance<ProcessInput.Resource>()) {
                            assertTrue(page.resourceInputs.any { slot ->
                                slot.choices.any { it.resource.id == input.id && it.resource.registry == input.registry &&
                                    it.resource.tag == input.tag && it.amount == input.amount }
                            }, id.toString())
                        }
                    }
                }
                val smelting = packet.recipes.getValue(ResourceLocation.of("minecraft:iron_ingot_from_smelting_raw_iron")) as SmeltingRecipe
                assertEquals(smelting.result?.item?.identifier.toString(), "minecraft:iron_ingot")
                assertTrue(smelting.ingredient.stacks.any { it?.item?.identifier.toString() == "minecraft:raw_iron" })
                val pigment = packet.recipes.getValue(ResourceLocation.of("mekanism:pigment_mixing/light_blue_red_to_magenta")) as ProcessingRecipe
                val conversion = pigment.conversions.single()
                assertEquals(conversion.inputs.map { (it as ProcessInput.Resource).id.toString() }, listOf("mekanism:light_blue", "mekanism:red"))
                assertEquals(conversion.inputs.map { (it as ProcessInput.Resource).amount }, listOf(1L, 1L))
                val output = conversion.outputs.single().product as ProcessProduct.Resource
                assertEquals(output.id.toString(), "mekanism:magenta")
                assertEquals(output.amount, 2L)
                val energy = packet.recipes.getValue(ResourceLocation.of("mekanism:energy_conversion/redstone")) as ProcessingRecipe
                assertEquals(energy.energyOutput?.amount?.toPlainString(), "10000.0000")
                assertEquals(energy.energyOutput?.unit, ProcessEnergy.JOULE)
                assertTrue(processing.flatMap { it.conversions }.flatMap { it.inputs }.filterIsInstance<ProcessInput.Items>().any { it.nbtCondition?.tag?.get("Damage") == 0 })
                if (catalog.mods.containsKey("mekanismgenerators")) {
                    val fusion = packet.recipes.getValue(ResourceLocation.of("mekanismgenerators:chemical_infusing/fusion_fuel")) as ProcessingRecipe
                    val reaction = fusion.conversions.single()
                    assertEquals(reaction.inputs.map { (it as ProcessInput.Resource).id.toString() },
                        listOf("mekanismgenerators:deuterium", "mekanismgenerators:tritium"))
                    assertEquals(reaction.inputs.map { (it as ProcessInput.Resource).amount }, listOf(1L, 1L))
                    val fuel = reaction.outputs.single().product as ProcessProduct.Resource
                    assertEquals(fuel.id.toString(), "mekanismgenerators:fusion_fuel")
                    assertEquals(fuel.amount, 2L)
                }
                malformedAndBoundaryRecipes(session)
                println("ORIGINAL_RECIPES_DECODED total=${packet.recipes.size} processing=${processing.size} serializers=${processing.map { it.serializer }.toSet().size}")
            }
            }
        }
    }
    private fun malformedAndBoundaryRecipes(session: PlaySession) {
        fun decode(type: String, body: OutByteBuffer): ProcessingRecipe = requireNotNull(ExternalRecipeDecoders.registry.decode(ResourceLocation.of("mekanism:$type"), PlayInByteBuffer(body.toArray(), session))) as ProcessingRecipe
        fun input(out: OutByteBuffer) { out.writeVarInt(0); out.writeVarInt(0); out.writeVarInt(1) }
        val maximumEnergy = OutByteBuffer().apply { input(this); writeVarLong(-1L); writeShort(9999) }
        assertEquals(decode("energy_conversion", maximumEnergy).energyOutput?.amount?.toPlainString(), "18446744073709551615.9999")
        val badFraction = OutByteBuffer().apply { input(this); writeVarLong(0); writeShort(10000) }
        val deep = OutByteBuffer().apply { repeat(18) { writeVarInt(1); writeVarInt(1) }; input(this) }
        val oversized = OutByteBuffer().apply { writeVarInt(1); writeVarInt(257) }
        val negativeCount = OutByteBuffer().apply { writeVarInt(0); writeVarInt(-2) }
        for (body in listOf(badFraction, deep, oversized, negativeCount)) {
            assertTrue(runCatching { decode("energy_conversion", body) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

}
