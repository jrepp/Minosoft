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
import de.bixilon.minosoft.protocol.protocol.buffers.OutByteBuffer
import de.bixilon.minosoft.protocol.protocol.buffers.play.PlayInByteBuffer
import de.bixilon.minosoft.recipes.ExternalRecipeDecoders
import de.bixilon.minosoft.recipes.crafting.CraftingRuleRecipe
import de.bixilon.minosoft.recipes.crafting.ShapedRecipe
import de.bixilon.minosoft.recipes.crafting.ShapelessRecipe
import de.bixilon.minosoft.recipes.processing.*
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

class ImmersiveEngineeringRecipesIntegrationTest {
    @Test fun `complete original three mod packet retains typed native recipe descriptions`() {
        val path=System.getenv("MINOSOFT_IE_RECIPE_CATALOG") ?: throw SkipException("Set exact three-mod registry fixture")
        val packetPath=System.getenv("MINOSOFT_IE_RECIPE_PACKET") ?: throw SkipException("Set matching original packet")
        val catalog=RemoteRegistryCatalogReader.read(Path.of(path))
        val bytes=Files.newInputStream(Path.of(packetPath)).use { it.readNBytes(16*1024*1024+1) };require(bytes.size<=16*1024*1024)
        val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val packets = mapOf(
            "793765769ac76352f20286edf3b551a81677b076a0e85ccb985105c3360752eb" to
                "3464ee4e19338daea4a3dae9283e5918c97a03778da4725b96a5a06900698aa9",
            "0f24f31e1c4114a7c56acb6ef0c2c925cede6e35b7cb7293d3bf719438ec259c" to
                "23b7043ebe945ae9d96af99e4513341ee3b2d5677a272601c7c77b4b48e15900",
        )
        assertEquals(hash, packets.getValue(catalog.fingerprint))
        IT.VERSION
        val session=createSession(version="1.20.4")
        SessionContentBridge.register("test:ie-recipe-content",catalog.externalContent()) { it===session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            RemoteRegistryMapping.prepare(session,catalog).commit()
            NeoForgeItemIngredients.register("test:ie-recipe-ingredients").use {
                MekanismRecipeDecoders(catalog).register("test:ie-mek-recipes").use {
                    for(ratio in listOf(BigDecimal.ZERO,BigDecimal("-1"),BigDecimal("0.000000001"))) {
                        expectThrows(IllegalArgumentException::class.java) { ImmersiveEngineeringRecipeDecoders(catalog,ratio) }
                    }
                    val decoder=ImmersiveEngineeringRecipeDecoders(catalog,BigDecimal("2.5000"))
                    val registration=decoder.register("test:ie-recipes")
                    try {
                        val wire=PlayInByteBuffer(bytes,session);val packet=RecipesS2CP(wire)
                        assertEquals(wire.offset,wire.size,"Every original unframed record must consume exactly its body")
                        assertEquals(packet.recipes.size,3890)
                        val ie=packet.recipes.filterKeys { it.namespace=="immersiveengineering" }
                        assertTrue(ie.isNotEmpty())
                        println("IE_TYPED_RECIPE_CLASSES "+ie.values.groupingBy { it.javaClass.simpleName }.eachCount())
                        val cobble=ie.getValue(ResourceLocation.of("immersiveengineering:crusher/cobblestone")) as ProcessingRecipe
                        assertEquals(cobble.energyRequired?.amount,BigDecimal("4000.0000"))
                        assertEquals(cobble.energyRequired?.unit,ProcessEnergy.JOULE)
                        assertEquals((cobble.conversions.single().outputs.single().product as ProcessProduct.Item).stack.item.identifier.toString(),"minecraft:gravel")
                        val press=ie.getValue(ResourceLocation.of("immersiveengineering:metalpress/blaze_rod")) as ProcessRequirementsRecipe
                        assertEquals((press.process.conversions.single().inputs.single() as ProcessInput.Items).count,5)
                        assertEquals((press.retained.single() as ProcessInput.Items).alternatives.single().item.identifier.toString(),"immersiveengineering:mold_rod")
                        val crop=ie.getValue(ResourceLocation.of("immersiveengineering:cloche/wheat")) as CultivationRecipe
                        assertEquals(crop.seed.stacks.single()?.item?.identifier.toString(),"minecraft:wheat_seeds")
                        assertEquals(crop.durationTicks,640);assertEquals(crop.visual.kind,GrowthVisualKind.CROP)
                        assertEquals(crop.visual.blocks.single().toString(),"minecraft:wheat")
                        val cold=ie.getValue(ResourceLocation.of("immersiveengineering:thermoelectric/blue_ice")) as BlockTemperatureRecipe
                        assertEquals(cold.temperatureKelvin,200);assertEquals(cold.blocks.single().toString(),"minecraft:blue_ice")
                        val refinery=ie.getValue(ResourceLocation.of("immersiveengineering:refinery/acetaldehyde")) as ProcessRequirementsRecipe
                        assertEquals((refinery.process.conversions.single().inputs.single() as ProcessInput.Resources).amount,8L)
                        assertEquals(refinery.process.energyRequired?.amount,BigDecimal("300.0000"))
                        assertEquals(refinery.retained.size,1)
                        val groups=ie.values.filterIsInstance<RecipeGroup>()
                        assertEquals(groups.size,3)
                        val recycling=groups.flatMap { it.recipes }.filterIsInstance<RecyclingRecipe>()
                        assertTrue(recycling.isNotEmpty())
                        assertTrue(recycling.flatMap { it.outputs }.any { it.amount>1.0 },"Fractional recovery quantities are not output probabilities")
                        assertTrue(recycling.all { it.scalesWithRemainingDurability && it.materialFractionDenominator==9 })
                        assertEquals(groups.sumOf { it.recipes.size },305)
                        val molds=ie.values.filterIsInstance<ProcessRequirementsRecipe>().filter { it.retained.isNotEmpty() }
                        assertTrue(molds.isNotEmpty(),"Molds and catalysts remain retained requirements")
                        assertTrue(ie.values.filterIsInstance<CraftingRuleRecipe>().any { it.containerDeclarationsRequired })
                        assertTrue(ie.values.any { it is BlockTemperatureRecipe })
                        assertTrue(ie.values.any { it is MineralDistributionRecipe })
                        assertTrue(ie.values.any { it is CultivationRecipe })
                        println("ORIGINAL_THREE_MOD_RECIPES total=${packet.recipes.size} ie=${ie.size} generated=${groups.sumOf { it.recipes.size }}")
                        fun decode(name: String,body: OutByteBuffer)=ExternalRecipeDecoders.registry.decode(ResourceLocation.of("immersiveengineering:$name"),PlayInByteBuffer(body.toArray(),session))
                        for((name,body) in listOf("windmill_biome" to OutByteBuffer().apply { writeByte(2) },
                            "mineral_mix" to OutByteBuffer().apply { writeVarInt(65) },
                            "generated_list" to OutByteBuffer().apply { writeVarInt(8193) },
                            "squeezer" to OutByteBuffer().apply { writeByte(0);writeByte(0);writeInt(1);writeVarInt(0);writeInt(-1) },
                            "unknown_serializer" to OutByteBuffer())) {
                            expectThrows(IllegalArgumentException::class.java) { decode(name,body) }
                        }
                        val shaped=OutByteBuffer().apply {
                            writeString("");writeVarInt(3);writeVarInt(1);writeVarInt(1);writeVarInt(1)
                            repeat(2) { writeByte(1);writeVarInt(catalog.registries.getValue("minecraft:item").getValue("minecraft:stick"));writeByte(1);writeByte(0) }
                            writeByte(0)
                        }
                        val silent=decode("shaped_fluid",shaped) as CraftingRuleRecipe
                        assertFalse((silent.base as ShapedRecipe).showNotification,"Source notification flags remain available in the common recipe")
                        val deep=OutByteBuffer().apply { repeat(18) { writeString("immersiveengineering:no_container_item") } }
                        expectThrows(IllegalArgumentException::class.java) { decode("no_container_item",deep) }
                    } finally { registration.close() }
                    registration.close()
                    val artifact=System.getenv("MINOSOFT_IE_ARTIFACT") ?: throw SkipException("Set pinned original IE artifact for source restoration")
                    val declarations=ImmersiveEngineeringCraftingDeclarations.read(Path.of(artifact))
                    ImmersiveEngineeringRecipeDecoders(catalog,BigDecimal("2.5000"),declarations).register("test:ie-source-recipes").use {
                        val sourceWire=PlayInByteBuffer(bytes,session)
                        val normalized=RecipesS2CP(sourceWire).recipes
                        assertEquals(sourceWire.offset,sourceWire.size)
                        assertEquals(normalized.size,3890)
                        fun inputs(recipe: de.bixilon.minosoft.recipes.Recipe): Array<de.bixilon.minosoft.recipes.Ingredient> = when(recipe) {
                            is CraftingRuleRecipe -> recipe.base?.let { inputs(it) } ?: emptyArray()
                            is ShapedRecipe -> recipe.ingredients
                            is ShapelessRecipe -> recipe.ingredients
                            else -> emptyArray()
                        }
                        val restored=normalized.filterValues { inputs(it).any { input -> input.containedResource!=null } }
                        assertEquals(restored.size,15)
                        for((name,tag,slot) in listOf(Triple("capacitor_hv","forge:redstone_acid",4),
                            Triple("treated_wood_horizontal","forge:creosote",4),Triple("concrete","minecraft:water",4))) {
                            val id=ResourceLocation.of("immersiveengineering:crafting/$name")
                            val recipe=normalized.getValue(id)
                            val ingredient=inputs(recipe)[slot]
                            assertEquals(ingredient.containedResource?.tag.toString(),tag)
                            assertEquals(ingredient.containedResource?.amount,1000L)
                            assertTrue(ingredient.stacks.isNotEmpty(),"Expanded display containers remain available")
                            if(recipe is CraftingRuleRecipe) assertFalse(recipe.containerDeclarationsRequired)
                        }
                        val id=ResourceLocation.of("immersiveengineering:crafting/capacitor_hv")
                        val shaped=normalized.getValue(id) as ShapedRecipe
                        expectThrows(IllegalArgumentException::class.java) {
                            declarations.restore(id,ResourceLocation.of("minecraft:crafting_shaped"),
                                ShapedRecipe(1,1,shaped.group,shaped.category,shaped.ingredients,shaped.result))
                        }
                        assertFalse(declarations.contains(id,ResourceLocation.of("minecraft:crafting_shapeless")))
                        assertFalse(declarations.contains(null,ResourceLocation.of("minecraft:crafting_shaped")))
                        println("IE_SOURCE_FLUID_RECIPES restored=${restored.size} total=${normalized.size}")
                    }
                    assertTrue("test:ie-source-recipes" !in ExternalRecipeDecoders.registry.owners())
                    assertTrue("test:ie-recipes" !in ExternalRecipeDecoders.registry.owners())
                    assertNull(ExternalRecipeDecoders.registry.decode(ResourceLocation.of("immersiveengineering:alloy"),PlayInByteBuffer(byteArrayOf(),session)))
                }
            }
        }
    }
}
