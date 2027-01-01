/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.minosoft.camera.target.targets.BlockTarget
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.entities.EntityRotation
import de.bixilon.minosoft.data.registries.blocks.types.fluid.FluidBlock
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.ContentBlockItem
import de.bixilon.minosoft.modding.runtime.content.ContentPlacementRules
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path

class MekanismPlacementIntegrationTest {
    @Test
    fun `native item predicts source facing and fluid state before any world or inventory mutation`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact two-module pack"))
        val source = NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session = createSession(worldSize=1,version="1.20.4")
        val origin = BlockPosition(0,4,0); val position = BlockPosition(0,5,0)
        val stone = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:stone")]).states.default
        val target = BlockTarget(Vec3d(.5,5.0,.5),2.0,Directions.UP,stone,null,origin)
        SessionContentBridge.register("test:placement-content",source.content) { it === session }.use {
            GlobalEventMaster.fire(PlaySessionCreateEvent(session))
            session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
            session.world[origin] = stone
            val ids = source.content.blocks.filter { it.mining!=null }.map { ResourceLocation.of(it.id) }
            MekanismPlacement.register("test:placement",source.catalog).use {
                val machines = setOf("mekanism:energized_smelter", "mekanism:crusher", "mekanism:enrichment_chamber",
                    "mekanism:metallurgic_infuser", "mekanismgenerators:solar_generator","mekanismgenerators:advanced_solar_generator","mekanismgenerators:wind_generator","mekanismgenerators:heat_generator") +
                    listOf("basic", "advanced", "elite", "ultimate", "creative").map { "mekanism:${it}_energy_cube" }
                assertEquals(ids.map { it.toString() }.toSet(), machines)
                for (id in ids) {
                    assertTrue(ContentPlacementRules.contains(id))
                    val item = session.registries.item[id] as ContentBlockItem
                    val stack = ItemStack(item)
                    for ((yaw,expected) in listOf(0f to "north",90f to "east",180f to "south",270f to "west")) {
                        session.player.forceRotate(EntityRotation(yaw,0f))
                        val state = item.getPlacementState(session,target,stack)
                        assertEquals(state.properties.entries.single { it.key.name=="facing" }.value.toString(),expected)
                        assertNull(session.world[position]); assertEquals(stack.count,1)
                    }
                    session.player.forceRotate(EntityRotation(90f,64.5f))
                    val up = item.getPlacementState(session,target,stack)
                    assertEquals(up.properties.entries.single { it.key.name=="facing" }.value.toString(),if(id.path.endsWith("_energy_cube")) "up" else "east")
                }
                for (id in listOf("mekanism:basic_energy_cube","mekanismgenerators:heat_generator")) {
                    val cube = session.registries.item[ResourceLocation.of(id)] as ContentBlockItem
                    for ((name,level,expected) in listOf(Triple("water",0,"water"),Triple("water",3,"empty"),Triple("lava",0,"lava"),Triple("lava",8,"empty"))) {
                        session.world[position] = requireNotNull(session.registries.block[ResourceLocation.of("minecraft:$name")]).states.withProperties(FluidBlock.LEVEL to level)
                        val state = cube.getPlacementState(session,target,ItemStack(cube))
                        assertEquals(state.properties.entries.single { it.key.name=="fluid_logged" }.value.toString(),expected)
                        assertEquals(session.world[position]?.block?.identifier.toString(),"minecraft:$name","Prediction must not replace the fluid")
                    }
                }
            }
            assertTrue(ids.none(ContentPlacementRules::contains))
            val item = session.registries.item[ResourceLocation.of("mekanism:energized_smelter")] as ContentBlockItem
            session.player.forceRotate(EntityRotation(90f,0f))
            assertEquals(item.getPlacementState(session,target,ItemStack(item)).properties.entries.single { it.key.name=="facing" }.value.toString(),"north","Unloaded source rules restore the legacy default path")
        }
    }
}
