/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBAColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.ContainedFluidBlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.chunk.entities.renderer.ContainedFluidVolume
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.Mesh
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
import de.bixilon.minosoft.modding.event.events.loading.RegistriesLoadEvent
import de.bixilon.minosoft.modding.event.events.session.play.PlaySessionCreateEvent
import de.bixilon.minosoft.modding.event.master.GlobalEventMaster
import de.bixilon.minosoft.modding.runtime.content.ContentBlockEntities
import de.bixilon.minosoft.modding.runtime.content.SessionContentBridge
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil.createSession
import de.bixilon.minosoft.protocol.network.session.play.channel.ClientPayloadChannels
import de.bixilon.minosoft.test.IT
import org.testng.Assert.*
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

class MekanismFluidTankWorldIntegrationTest {
    @Test fun `original tank tile payloads drive native bounded volumes and retire with their owner`() {
        val root = Path.of(System.getenv("MINOSOFT_WORLD_TANK_FIXTURES") ?: throw SkipException("Set original world tank fixtures"))
        val target = NeoForgePackPreflight.inspect(Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact source pack")))
        val records = ObjectMapper().readTree(Files.readAllBytes(root.resolve("manifest.json")))["fluidTanks"]
        assertEquals(records.size(), 5)
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val gui = GuiRenderTestUtil.create();gui.context::session.forceSet(session)
        val position = BlockPosition(0,0,0)
        MekanismFluidTankWorldModels.register("test:world-tank").use {
            expectThrows(IllegalArgumentException::class.java) { MekanismFluidTankWorldModels.register("test:duplicate-world-tank") }
            SessionContentBridge.register("test:world-tank-content",target.content) { it === session }.use {
                GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                session.events.fire(RegistriesLoadEvent(session,session.registries,RegistriesLoadEvent.States.POST))
                MekanismTileUpdates.register("test:world-tank-wire").use {
                    for (record in records) {
                        val block = requireNotNull(session.registries.block[ResourceLocation.of(record["block"].asText())])
                        session.world[position] = block.states.default
                        val chunk = requireNotNull(session.world.chunks[position.chunkPosition])
                        val entity = chunk.applyBlockEntityData(position.inChunkPosition,emptyMap()) as MekanismFluidTankBlockEntity
                        for (sample in record["world"]) {
                            val receipt = sample["packet"];val bytes = Files.readAllBytes(root.resolve(receipt["file"].asText()))
                            assertEquals(bytes.size, receipt["bytes"].asInt())
                            assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), receipt["sha256"].asText())
                            assertTrue(ClientPayloadChannels.dispatch(session,MekanismTileUpdates.channel,bytes))
                            val volumes = entity.volumes()
                            val name = sample["sample"].asText()
                            val expectedCount = if (name == "empty") 0 else if (name == "valve") 2 else 1
                            assertEquals(volumes.size,expectedCount)
                            if (volumes.isEmpty()) continue
                            val center = volumes.first()
                            assertEquals(center.from,Vec3f(.135f,.12375f,.135f))
                            assertEquals(center.to.x,.865f)
                            val expectedTop = when(name) { "low" -> .14710496f; "full", "steam" -> .8757127f; else -> .49958768f }
                            assertEquals(center.to.y,expectedTop,.000001f)
                            assertTrue(center.texture.path.startsWith("textures/"))
                            if(name == "steam") assertEquals(center.tint.alpha,178)
                            if(name == "lava") assertEquals(center.emission,15)
                            val loaded = gui.context.textures.static.create(center.texture)
                            gui.context.textures.prepareDummyTextures()
                            val consumer = RecordingConsumer();center.render(consumer,loaded)
                            assertEquals(consumer.positions.size,5)
                            assertTrue(consumer.positions.flatMap { it.toList() }.all(Float::isFinite))
                            if(name == "valve") {
                                assertFalse(volumes.last().top);assertTrue(volumes.last().flowing)
                                assertEquals(volumes.last().from.x,.3225f)
                                assertEquals(volumes.last().to.y,.87625f)
                            }
                            val accepted = entity.volumes()
                            for (bad in listOf(mapOf("scale" to Float.NaN),mapOf("scale" to 1.01f),mapOf("fluid" to mapOf("FluidName" to "bad", "Amount" to 1)),mapOf("fluid" to mapOf("FluidName" to "minecraft:water", "Amount" to -1)))) {
                                expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(bad) }
                                assertSame(entity.volumes(),accepted)
                            }
                            entity.updateNBT(mapOf("unrelated" to 1));assertEquals(entity.volumes(),accepted)
                        }
                        val original = entity.volumes().first()
                        var selected = listOf(original)
                        val renderer = ContainedFluidBlockEntityRenderer(entity,gui.context) { selected }
                        renderer.load()
                        val field = renderer.javaClass.getDeclaredField("meshes").apply { isAccessible = true }
                        fun meshes() = (field.get(renderer) as List<*>).map { it as Mesh }
                        val first = meshes().single();assertEquals(first.state,MeshStates.LOADED)
                        renderer.load();assertSame(meshes().single(),first)
                        selected = listOf(original.copy(texture = ResourceLocation.of("test:missing-fluid.png")))
                        expectThrows(IllegalArgumentException::class.java) { renderer.load() }
                        assertSame(meshes().single(),first);assertEquals(first.state,MeshStates.LOADED)
                        selected = emptyList();renderer.load();assertEquals(first.state,MeshStates.UNLOADED)
                        renderer.unload();renderer.unload();renderer.drop()
                        expectThrows(IllegalStateException::class.java) { renderer.load() }
                    }
                }
            }
        }
        assertFalse(ContentBlockEntities.contains(ResourceLocation.of("mekanism:basic_fluid_tank")))
    }
    private class RecordingConsumer : BlockVertexConsumer {
        val positions = mutableListOf<FloatArray>()
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) { this.positions += positions.copyOf() }
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray) { this.positions += positions.copyOf() }
    }
}
