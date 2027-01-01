/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.minosoft.data.Axes
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.assets.TestAssetsManager.box
import de.bixilon.minosoft.data.registries.identified.ResourceLocation
import de.bixilon.minosoft.data.registries.blocks.state.BlockStateFlags
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.gui.test.GuiRenderTestUtil
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createAssets
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.createLoader
import de.bixilon.minosoft.gui.rendering.models.ModelTestUtil.prepareDummyTextures
import de.bixilon.minosoft.gui.rendering.models.block.BlockModel
import de.bixilon.minosoft.gui.rendering.models.block.BlockModelContributions
import de.bixilon.minosoft.gui.rendering.models.block.state.apply.SingleBlockStateApply
import de.bixilon.minosoft.gui.rendering.models.block.state.variant.SingleVariantBlockModel
import de.bixilon.minosoft.gui.rendering.models.block.element.FaceVertexData
import de.bixilon.minosoft.gui.rendering.models.block.state.render.VariantPartsBlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.system.base.texture.shader.ShaderTexture
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.array.PackedUVArray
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

class MekanismEnergyCubeWorldIntegrationTest {
    @Test
    fun `normal state loading and chunk data select original cube geometry in all orientations`() {
        val root = Path.of(System.getenv("MINOSOFT_NEOFORGE_GENERATORS_PACK") ?: throw SkipException("Set exact two-module pack"))
        val target = NeoForgePackPreflight.inspect(root)
        IT.VERSION
        val session = createSession(worldSize = 1, version = "1.20.4")
        val gui = GuiRenderTestUtil.create()
        val loader = createLoader()
        loader::context.forceSet(gui.context)
        loader.block.javaClass.getDeclaredField("loader").apply { isAccessible = true }.set(loader.block, loader)
        gui.context::session.forceSet(session)
        gui.context::models.forceSet(loader)
        val tiers = listOf("basic", "advanced", "elite", "ultimate", "creative")
        val source = target.sources.single { it.artifact.mods.single().id == "mekanism" }
        ZipFile(source.path.toFile()).use { zip ->
            assertNotNull(zip.getEntry("assets/mekanism/${MekanismEnergyCore.texture.path}"), "Core texture must use the original non-textures resource directory")
            val names = listOf("block/energy_cube/base") + tiers.map { "block/energy_cube/$it" }
            val assets = loader.createAssets(names.associate { name ->
                "mekanism:$name" to zip.getInputStream(zip.getEntry("assets/mekanism/models/$name.json")).use { it.readBytes().decodeToString() }
            } + ("minecraft:block/block" to "{}"))
            for (tier in tiers) {
                val path = "assets/mekanism/blockstates/${tier}_energy_cube.json"
                assets.push(ResourceLocation.of("mekanism:blockstates/${tier}_energy_cube.json"), zip.getInputStream(zip.getEntry(path)).use { it.readBytes().decodeToString() })
            }
            session::assets.forceSet(assets.box())
            MekanismEnergyCubeWorldModels.register("test:cube-world").use {
                expectThrows(IllegalArgumentException::class.java) { MekanismEnergyCubeWorldModels.register("test:duplicate") }
                SessionContentBridge.register("test:cube-content", target.content) { it === session }.use {
                    GlobalEventMaster.fire(PlaySessionCreateEvent(session))
                    session.events.fire(RegistriesLoadEvent(session, session.registries, RegistriesLoadEvent.States.POST))
                    val position = BlockPosition(0, 4, 0)
                    val chunk = requireNotNull(session.world.chunks[position.chunkPosition])
                    for (tier in tiers) {
                        val block = requireNotNull(session.registries.block[ResourceLocation.of("mekanism:${tier}_energy_cube")])
                        val prototype = requireNotNull(loader.block.loadState(block))
                        gui.context.textures.prepareDummyTextures()
                        prototype.bake(gui.context, block)
                        assertEquals(block.states.count(), 18)
                        for (state in block.states) {
                            assertTrue(BlockStateFlags.ENTITY in state.flags)
                            val render = state.model
                            assertTrue(render is VariantPartsBlockRender)
                            session.world[position] = state
                            val entity = chunk.applyBlockEntityData(position.inChunkPosition, mapOf("componentConfig" to mapOf("config0" to intArrayOf(4, 1, 1, 1, 1, 1)), "scale" to 0.5f))
                            assertTrue(entity is MekanismEnergyCubeBlockEntity)
                            entity as MekanismEnergyCubeBlockEntity
                            assertEquals(entity.sideStates(), intArrayOf(2, 1, 1, 1, 1, 1))
                            assertEquals(entity.energyScale, 0.5f)
                            fun count(): Int {
                                val ledTexture = gui.context.textures.static.create(ResourceLocation.of("mekanism:textures/block/models/leds.png"))
                                val consumer = CountingConsumer(ledTexture)
                                val props = WorldRenderProps(Vec3f.EMPTY, consumer, null, arrayOfNulls(6), ByteArray(7) { -1 }, ChunkMeshDetails.ALL, null)
                                requireNotNull(render).render(props, position, state, entity, null)
                                if (entity.sideStates().contentEquals(intArrayOf(2, 1, 1, 1, 1, 1))) {
                                    assertEquals(consumer.lit.size, 40)
                                    val facing = state.properties.entries.single { it.key.name == "facing" }.value.toString()
                                    val axis = when (facing) { "east", "west" -> Axes.X; "up", "down" -> Axes.Y; else -> Axes.Z }
                                    val center = consumer.lit.map { it[axis] }.average()
                                    assertTrue(if (facing in listOf("east", "up", "south")) center > 0.93 else center < 0.07, "$facing rotates the lit front side")
                                }
                                return consumer.count
                            }
                            assertEquals(count(), 222)
                            entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(6))))
                            assertEquals(count(), 156)
                            entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to intArrayOf(7))))
                            assertEquals(count(), 167, "Partial tags preserve unmentioned sides")
                            expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to IntArray(7)))) }
                            expectThrows(IllegalArgumentException::class.java) { entity.updateNBT(mapOf("scale" to Float.NaN)) }
                            assertEquals(count(), 167, "Invalid tag must preserve the last good snapshot")
                            entity.updateNBT(mapOf("componentConfig" to mapOf("config0" to intArrayOf(5))))
                            assertEquals(count(), 156, "Unregistered OUTPUT_1 world slot info is inactive")
                        }
                    }
                    val basePath = ResourceLocation.of("mekanism:models/block/energy_cube/base.json")
                    val original = assets[basePath].use { it.readBytes().decodeToString() }
                    val nonfinite = original.replaceFirst("\"from\":[3,13,0]", "\"from\":[1e300,13,0]")
                    assertNotEquals(nonfinite, original)
                    assets.push(basePath, nonfinite)
                    expectThrows(IllegalArgumentException::class.java) { MekanismEnergyCubeGeometry.load(gui.context) }
                    assets.push(basePath, "{}")
                    val block = requireNotNull(session.registries.block[ResourceLocation.of("mekanism:basic_energy_cube")])
                    val explicit = SingleBlockStateApply(BlockModel(elements = emptyList(), textures = emptyMap()))
                    val replacement = BlockModelContributions.prepare(gui.context, block, SingleVariantBlockModel(explicit))
                    assertSame(replacement.choose(block.states.default.properties), explicit, "Explicit pack geometry bypasses the custom decoder")
                }
            }
            assertFalse(ContentBlockEntities.contains(ResourceLocation.of("mekanism:basic_energy_cube")))
        }
    }

    private class CountingConsumer(private val led: ShaderTexture) : BlockVertexConsumer {
        var count = 0
        val lit = mutableListOf<Vec3f>()
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            count++
            if (texture === led && (0..3).all { uv[it].u < 0.1f }) {
                for (vertex in 0..3) lit += Vec3f(positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
            }
        }
    }
}
