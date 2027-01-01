/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.PosedSkeletalBlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Path
import java.util.zip.ZipFile

class MekanismWindWorldIntegrationTest {
    @Test fun `original world model prepares native lit retained geometry and active state ticks with owned cleanup`() {
        val root=Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact two-module pack"))
        val target=NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session=createSession(worldSize=1,version="1.20.4")
        val gui=GuiRenderTestUtil.create(); val loader=createLoader()
        gui.context::session.forceSet(session); gui.context::models.forceSet(loader); loader::context.forceSet(gui.context)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible=true }.set(loader.block,loader)
        val source=target.sources.single { it.artifact.mods.single().id=="mekanismgenerators" }
        ZipFile(source.path.toFile()).use { zip ->
            val name="assets/mekanismgenerators/models/block/wind_generator.json"
            val text=zip.getInputStream(zip.getEntry(name)).use { it.readBytes().decodeToString() }
            assertTrue(text.contains("mekanism:block/nothing"))
            val assets=loader.createAssets(mapOf("mekanismgenerators:block/wind_generator" to text,"mekanism:block/nothing" to "{}"))
            assets.push(ResourceLocation.of("mekanismgenerators:blockstates/wind_generator.json"),zip.getInputStream(zip.getEntry("assets/mekanismgenerators/blockstates/wind_generator.json")).use { it.readBytes().decodeToString() })
            session::assets.forceSet(assets.box())
            MekanismWindWorldModels.register("test:wind-world").use {
                expectThrows(IllegalArgumentException::class.java) { MekanismWindWorldModels.register("test:wind-world-duplicate") }
                SessionContentBridge.register("test:wind-world-content",target.content) { it===session }.use {
                    GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                    session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                    val id=MekanismWindWorldModels.id
                    val block=requireNotNull(session.registries.block[id])
                    val prototype=requireNotNull(loader.block.loadState(block))
                    gui.context.textures.prepareDummyTextures(); prototype.bake(gui.context,block)
                    assertEquals(block.states.count(),24)
                    val position=BlockPosition(0,4,0)
                    for (state in block.states) {
                        val entity=ContentBlockEntities.build(session,position,state) as MekanismWindBlockEntity
                        val active=state.properties.entries.single { it.key.name=="active" }.value.toString()=="true"
                        entity.sample(0.0,false); entity.sample(3.0,false)
                        assertEquals(entity.angle,if(active) 3f*entity.speed() else 0f)
                        val paused=entity.sample(3.5,true); assertEquals(paused,entity.angle)
                        assertEquals(entity.sample(4.0,false),entity.angle)
                    }
                    val inactive=block.states.first { s -> s.properties.entries.single { it.key.name=="active" }.value.toString()=="false" }
                    val active=block.states.first { s -> s.properties.entries.single { it.key.name=="active" }.value.toString()=="true" }
                    var ticks=0.0
                    val entity=MekanismWindBlockEntity(session,position,active) { ticks }
                    entity.sample(0.0,false); ticks=1.0; entity.sample(ticks,false)
                    val stopped=entity.angle; entity.update(inactive); entity.sample(50.0,false); assertEquals(entity.angle,stopped)
                    val model=MekanismWindWorldModels.bake(gui.context)
                    assertEquals(model.transformCount,2); assertEquals(model.transform.children.keys,setOf("rotor"))
                    val renderer=PosedSkeletalBlockEntityRenderer(entity,gui.context,model,id.toString()) { }
                    renderer.load(); renderer.load(); assertEquals(model.mesh.state,MeshStates.LOADED)
                    renderer.unload(); renderer.unload(); renderer.drop(); assertEquals(model.mesh.state,MeshStates.UNLOADED)
                    val dropped=MekanismWindWorldModels.bake(gui.context)
                    PosedSkeletalBlockEntityRenderer(entity,gui.context,dropped,id.toString()) { }.apply { drop(); drop() }
                    assertEquals(dropped.mesh.state,MeshStates.UNLOADED)
                }
            }
            assertFalse(ContentBlockEntities.contains(MekanismWindWorldModels.id))
            assertFalse(BlockModelContributions.contains(MekanismWindWorldModels.id))
        }
    }
}
