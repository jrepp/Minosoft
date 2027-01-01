/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.chunk.mesher

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.minosoft.data.container.stack.ItemStack
import de.bixilon.minosoft.data.direction.Directions
import de.bixilon.minosoft.data.entities.block.BlockEntity
import de.bixilon.minosoft.data.registries.blocks.settings.BlockSettings
import de.bixilon.minosoft.data.registries.blocks.state.BlockState
import de.bixilon.minosoft.data.registries.blocks.state.BlockStateFlags
import de.bixilon.minosoft.data.registries.blocks.types.Block
import de.bixilon.minosoft.data.registries.blocks.types.entity.BlockWithEntity
import de.bixilon.minosoft.data.registries.blocks.types.fluid.FluidBlock
import de.bixilon.minosoft.data.registries.dimension.DimensionProperties
import de.bixilon.minosoft.data.registries.fluid.fluids.LavaFluid
import de.bixilon.minosoft.data.registries.fluid.fluids.WaterFluid
import de.bixilon.minosoft.data.registries.identified.Namespaces.minosoft
import de.bixilon.minosoft.data.text.formatting.color.RGBArray
import de.bixilon.minosoft.data.text.formatting.color.RGBColor
import de.bixilon.minosoft.data.text.formatting.color.RGBColor.Companion.rgb
import de.bixilon.minosoft.data.world.chunk.light.types.LightLevel
import de.bixilon.minosoft.data.world.positions.BlockPosition
import de.bixilon.minosoft.data.world.positions.InSectionPosition
import de.bixilon.minosoft.data.world.positions.SectionPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.camera.Camera
import de.bixilon.minosoft.gui.rendering.chunk.entities.BlockEntityRenderer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.BlockVertexConsumer
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMeshBuilder
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMeshes
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import de.bixilon.minosoft.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import de.bixilon.minosoft.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import de.bixilon.minosoft.gui.rendering.chunk.mesher.fluid.FluidSectionMesher
import de.bixilon.minosoft.gui.rendering.gui.GUIRenderer
import de.bixilon.minosoft.gui.rendering.gui.mesh.GUIVertexOptions
import de.bixilon.minosoft.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import de.bixilon.minosoft.gui.rendering.models.block.state.baked.cull.side.SideProperties
import de.bixilon.minosoft.gui.rendering.models.block.state.render.BlockRender
import de.bixilon.minosoft.gui.rendering.models.block.state.render.WorldRenderProps
import de.bixilon.minosoft.gui.rendering.models.fluid.FluidModel
import de.bixilon.minosoft.gui.rendering.models.fluid.fluids.LavaFluidModel
import de.bixilon.minosoft.gui.rendering.models.fluid.fluids.WaterFluidModel
import de.bixilon.minosoft.gui.rendering.system.base.texture.TextureTransparencies
import de.bixilon.minosoft.gui.rendering.system.base.texture.texture.TextureRenderData
import de.bixilon.minosoft.gui.rendering.system.dummy.DummyRenderSystem
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTexture
import de.bixilon.minosoft.gui.rendering.tint.TintManager
import de.bixilon.minosoft.gui.rendering.tint.TintedBlock
import de.bixilon.minosoft.gui.rendering.tint.tints.StaticTintProvider
import de.bixilon.minosoft.gui.rendering.terrain.runtime.TerrainBuildSnapshot
import de.bixilon.minosoft.gui.rendering.terrain.runtime.TerrainSnapshotTintSampler
import de.bixilon.minosoft.gui.rendering.terrain.near.buildSemanticArtifact
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.protocol.network.session.play.SessionTestUtil
import de.bixilon.minosoft.protocol.versions.TestVersions
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.test.ITUtil.allocate
import de.bixilon.minosoft.terrain.model.identity.TerrainBuildIdentity
import de.bixilon.minosoft.terrain.model.identity.TerrainDomain
import de.bixilon.minosoft.terrain.model.identity.TerrainPageKey
import de.bixilon.minosoft.terrain.model.mesh.compareSemantic
import de.bixilon.minosoft.terrain.model.mesh.TerrainPrimitiveTopology
import de.bixilon.minosoft.gui.rendering.util.mesh.uv.PackedUV
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["mesher"], dependsOnGroups = ["rendering", "block"])
class SolidSectionMesherTest {

    private fun createContext(session: PlaySession): RenderContext {
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::camera.forceSet(Camera(context))
        context::tints.forceSet(TintManager(session))


        return context
    }

    private fun createSession(
        blocks: Map<BlockPosition, BlockState?>,
        version: String? = null,
    ): PlaySession {
        val session = SessionTestUtil.createSession(worldSize = 2, version = version)
        for ((position, block) in blocks) {
            session.world[position] = block!!
        }

        return session
    }

    private fun PlaySession.mesh(afterCapture: (TerrainBuildSnapshot) -> Unit = {}): ChunkMeshes? {
        val context = createContext(this)
        val mesher = SolidSectionMesher(context)

        val chunk = world.chunks[0, 0]!!
        val section = chunk.sections[0]!!
        val blending = profiles.rendering.biome.blending
        val snapshot = TerrainBuildSnapshot.capture(
            section,
            TerrainSnapshotTintSampler.requiredHalo(blending.enabled, blending.radius),
        )
        check(snapshot.entities.size == section.entities.count)
        afterCapture(snapshot)
        val meshes = ChunkMeshesBuilder(
            context,
            section,
            ChunkMeshDetails.ALL + ChunkMeshDetails.CULL_FULL_OPAQUE,
            snapshot = snapshot,
        )
        val cache = ChunkMeshCache(context, contentModels = null)

        mesher.mesh(snapshot, meshes)

        val built = meshes.build(SectionPosition.of(chunk.position, 0)) ?: return null
        val renderers = built.entityPositions.mapNotNull { position ->
            section.entities[position]?.let { cache.createEntity(position, it) }
        }
        built.attachEntities(renderers.takeIf { it.isNotEmpty() }?.toTypedArray())
        return built
    }


    private fun mesh(blocks: Map<BlockPosition, BlockState?>): ChunkMeshes? {
        val session = createSession(blocks)

        return session.mesh()
    }

    fun `test simple stone block`() {
        val queue = TestQueue()
        val stone = queue.fullOpaque()
        val meshes = mesh(mapOf(BlockPosition(2, 2, 2) to stone))!!

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 2, 2), stone),
        )

        assertEquals(meshes.min, InSectionPosition(2, 2, 2))
        assertEquals(meshes.max, InSectionPosition(2, 2, 2))
    }

    fun `solid meshing does not observe mutation after snapshot capture`() {
        val queue = TestQueue()
        val stone = queue.fullOpaque()
        val position = BlockPosition(2, 2, 2)
        val session = createSession(mapOf(position to stone))

        val meshes = session.mesh { session.world[position] = null }!!

        queue.assert(TestQueue.RenderedBlock(position, stone))
        assertEquals(meshes.min, InSectionPosition(2, 2, 2))
        assertEquals(meshes.max, InSectionPosition(2, 2, 2))
    }

    @Test(enabled = false)
    fun assertDetachedAndLegacySemanticMatrix() {
        check(IT.VERSION.name.isNotBlank())
        for (version in SEMANTIC_VERSIONS) {
            for (fixture in SemanticFixture.entries) {
                val legacy = buildSemanticFixture(snapshotPath = false, version, fixture)
                val detached = buildSemanticFixture(snapshotPath = true, version, fixture)
                try {
                    val comparison = legacy.compareSemantic(detached)

                    assertTrue(
                        comparison.equivalent,
                        "version=$version fixture=$fixture comparison=$comparison " +
                            "legacyBounds=${legacy.bounds} detachedBounds=${detached.bounds} " +
                            "legacyEntities=${legacy.entityPositions} detachedEntities=${detached.entityPositions}",
                    )
                    assertTrue(legacy.streams.all { it.topology == TerrainPrimitiveTopology.QUADS })
                    assertTrue(detached.streams.all { it.topology == TerrainPrimitiveTopology.QUADS })
                } finally {
                    legacy.close()
                    detached.close()
                }
            }
        }
        assertDetachedFluidMaterialMatrix()
    }

    private fun assertDetachedFluidMaterialMatrix() {
        val assets = semanticFluidAssets()
        val signatureChecks = org.testng.asserts.SoftAssert()
        for (version in SEMANTIC_VERSIONS) {
            val signatures = FluidSemanticFixture.entries.associateWith { fixture ->
                val first = buildFluidSemanticFixture(version, fixture, assets)
                val second = buildFluidSemanticFixture(version, fixture, assets)
                try {
                    val comparison = first.compareSemantic(second)
                    assertTrue(
                        comparison.equivalent,
                        "version=$version fixture=$fixture comparison=$comparison",
                    )
                    assertEquals(first.streams.map { it.partitionId }, listOf("near:translucent"))
                    assertEquals(
                        first.streams.map { it.material.value },
                        listOf("minosoft:terrain/translucent"),
                    )
                    assertTrue(first.streams.all { it.topology == TerrainPrimitiveTopology.QUADS })
                    val stream = first.streams.single()
                    val vertexDigest = java.security.MessageDigest.getInstance("SHA-256").digest(stream.vertices.copyBytes())
                    assertEquals(java.util.HexFormat.of().formatHex(vertexDigest), EXPECTED_FLUID_VERTEX_DIGESTS.getValue(fixture),
                        "version=$version fixture=$fixture vertex bytes differ from the September reference")
                    val indices = java.nio.ByteBuffer.wrap(stream.indices.copyBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    assertEquals(List(indices.remaining() / Int.SIZE_BYTES) { indices.int }, EXPECTED_FLUID_INDICES,
                        "version=$version fixture=$fixture native quad diagonal or winding changed")
                    FluidSemanticSignature.from(first)
                } finally {
                    first.close()
                    second.close()
                }
            }
            assertNotEquals(
                signatures.getValue(FluidSemanticFixture.WATER_STILL).contentDigest,
                signatures.getValue(FluidSemanticFixture.WATER_FLOWING).contentDigest,
                "version=$version still and flowing water must preserve distinct model asset roles/geometry",
            )
            assertNotEquals(
                signatures.getValue(FluidSemanticFixture.WATER_STILL).contentDigest,
                signatures.getValue(FluidSemanticFixture.LAVA_STILL).contentDigest,
                "version=$version water and lava must preserve distinct model asset roles/material inputs",
            )
            signatureChecks.assertEquals(
                signatures,
                EXPECTED_FLUID_SIGNATURES,
                "version=$version normalized fluid semantics changed: actual=$signatures expected=$EXPECTED_FLUID_SIGNATURES",
            )
        }
        signatureChecks.assertAll()
    }

    private fun buildFluidSemanticFixture(
        version: String,
        fixture: FluidSemanticFixture,
        assets: FluidSemanticAssets,
    ): de.bixilon.minosoft.terrain.model.mesh.TerrainMeshArtifact {
        val session = createSession(emptyMap(), version)
        val center = BlockPosition(6, 7, 9)
        val (block, model) = when (fixture) {
            FluidSemanticFixture.WATER_STILL,
            FluidSemanticFixture.WATER_FLOWING ->
                requireNotNull(session.registries.block[WaterFluid]) { "Missing water block for $version" } to
                    assets.water

            FluidSemanticFixture.LAVA_STILL ->
                requireNotNull(session.registries.block[LavaFluid]) { "Missing lava block for $version" } to
                    assets.lava
        }
        val fluid = when (fixture) {
            FluidSemanticFixture.WATER_STILL,
            FluidSemanticFixture.WATER_FLOWING -> requireNotNull(session.registries.fluid[WaterFluid])
            FluidSemanticFixture.LAVA_STILL -> requireNotNull(session.registries.fluid[LavaFluid])
        }
        fluid.model = model
        val level = if (fixture == FluidSemanticFixture.WATER_FLOWING) 3 else 0
        session.world[center] = block.states.withProperties(FluidBlock.LEVEL to level)

        val context = createContext(session)
        val section = session.world.chunks[0, 0]!!.sections[0]!!
        val blending = session.profiles.rendering.biome.blending
        val snapshot = TerrainBuildSnapshot.capture(
            section,
            TerrainSnapshotTintSampler.requiredHalo(blending.enabled, blending.radius),
        )
        val builder = ChunkMeshesBuilder(
            context,
            section,
            ChunkMeshDetails.ALL + ChunkMeshDetails.CULL_FULL_OPAQUE,
            snapshot = snapshot,
        )
        FluidSectionMesher(context).mesh(snapshot, builder)
        return try {
            builder.buildSemanticArtifact(SEMANTIC_IDENTITY, snapshot.connectivity())
        } finally {
            builder.drop()
        }
    }

    private fun semanticFluidAssets(): FluidSemanticAssets {
        // Keep the production model/tint branches while pinning physical texture slots so this
        // headless cross-version digest is independent of atlas packing and OpenGL realization.
        val waterStill = fluidTexture(1)
        val waterFlowing = fluidTexture(2)
        val waterOverlay = fluidTexture(3)
        val lavaStill = fluidTexture(4)
        val lavaFlowing = fluidTexture(5)
        return FluidSemanticAssets(
            water = WaterFluidModel().apply {
                still = waterStill
                flowing = waterFlowing
                overlay = waterOverlay
            },
            lava = LavaFluidModel().apply {
                still = lavaStill
                flowing = lavaFlowing
            },
        )
    }

    private fun fluidTexture(shaderId: Int) = DummyTexture().apply {
        transparency = TextureTransparencies.TRANSLUCENT
        renderData = FluidSemanticTextureRenderData(shaderId)
    }

    private fun buildSemanticFixture(
        snapshotPath: Boolean,
        version: String,
        fixture: SemanticFixture,
    ): de.bixilon.minosoft.terrain.model.mesh.TerrainMeshArtifact {
        val queue = TestQueue()
        val center = BlockPosition(6, 7, 9)
        val blocks = when (fixture) {
            SemanticFixture.OPAQUE_MODEL -> mapOf(center to queue.fullOpaque())
            SemanticFixture.TINTED_MODEL -> mapOf(center to queue.tinted())
            SemanticFixture.LIGHTED_MODEL -> mapOf(center to queue.lighted())
            SemanticFixture.MESHED_ENTITY -> mapOf(center to queue.meshedOnlyEntity())
            SemanticFixture.RENDERER_ENTITY -> mapOf(center to queue.blockEntity())
            SemanticFixture.NEIGHBOUR_CULLING -> {
                val neighbours = Array(6) { queue.nonTouching(it) }
                mapOf(
                    center + Directions.DOWN to neighbours[0],
                    center + Directions.UP to neighbours[1],
                    center + Directions.NORTH to neighbours[2],
                    center + Directions.SOUTH to neighbours[3],
                    center + Directions.WEST to neighbours[4],
                    center + Directions.EAST to neighbours[5],
                    center to queue.neighbours(neighbours),
                )
            }
        }
        val session = createSession(blocks, version)
        if (fixture == SemanticFixture.LIGHTED_MODEL) {
            session.world.dimension = DimensionProperties()
            val section = session.world.chunks[0, 0]!!.sections[0]!!
            section.light.light[InSectionPosition(6, 6, 9)] = LightLevel(block = 1, sky = 0)
            section.light.light[InSectionPosition(6, 8, 9)] = LightLevel(block = 2, sky = 0)
            section.light.light[InSectionPosition(6, 7, 8)] = LightLevel(block = 3, sky = 0)
            section.light.light[InSectionPosition(6, 7, 10)] = LightLevel(block = 4, sky = 0)
            section.light.light[InSectionPosition(5, 7, 9)] = LightLevel(block = 5, sky = 0)
            section.light.light[InSectionPosition(7, 7, 9)] = LightLevel(block = 6, sky = 0)
            section.light.light[InSectionPosition(6, 7, 9)] = LightLevel(block = 7, sky = 0)
        }
        val context = createContext(session)
        val mesher = SolidSectionMesher(context)
        val chunk = session.world.chunks[0, 0]!!
        val section = chunk.sections[0]!!
        val blending = session.profiles.rendering.biome.blending
        val snapshot = TerrainBuildSnapshot.capture(
            section,
            TerrainSnapshotTintSampler.requiredHalo(blending.enabled, blending.radius),
        )
        val builder = ChunkMeshesBuilder(
            context,
            section,
            ChunkMeshDetails.ALL + ChunkMeshDetails.CULL_FULL_OPAQUE,
            snapshot = snapshot.takeIf { snapshotPath },
        )
        if (snapshotPath) {
            mesher.mesh(snapshot, builder)
        } else {
            mesher.mesh(section, ChunkMeshCache(context, null), chunk.neighbours, section.neighbours, builder)
            builder.entityPositions = snapshot.entities.map { it.position }
        }
        return try {
            builder.buildSemanticArtifact(SEMANTIC_IDENTITY, snapshot.connectivity())
        } finally {
            builder.drop()
        }
    }

    fun `tinted and untinted block`() {
        val queue = TestQueue()
        val untinted = queue.fullOpaque()
        val tinted = queue.tinted()
        mesh(mapOf(
            BlockPosition(2, 2, 2) to untinted,
            BlockPosition(2, 3, 2) to tinted,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 2, 2), untinted),
            TestQueue.RenderedBlock(BlockPosition(2, 3, 2), tinted, 0x123456.rgb()),
        )
    }

    fun `test 2 stone block in extreme directions`() {
        val queue = TestQueue()
        val stone = queue.fullOpaque()
        val meshes = mesh(mapOf(
            BlockPosition(0, 0, 0) to stone,
            BlockPosition(15, 15, 15) to stone,
        ))!!

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(0, 0, 0), stone),
            TestQueue.RenderedBlock(BlockPosition(15, 15, 15), stone),
        )

        assertEquals(meshes.min, InSectionPosition(0, 0, 0))
        assertEquals(meshes.max, InSectionPosition(15, 15, 15))
        assertEquals(meshes.entities, null)
    }

    fun `optimize out when all neighbour blocks are full opaque`() {
        val queue = TestQueue()
        val stone = queue.fullOpaqueFlagged()
        val small = queue.nonTouching()
        mesh(mapOf(
            BlockPosition(2, 1, 2) to stone,
            BlockPosition(2, 3, 2) to stone,
            BlockPosition(2, 2, 1) to stone,
            BlockPosition(2, 2, 3) to stone,
            BlockPosition(1, 2, 2) to stone,
            BlockPosition(3, 2, 2) to stone,

            BlockPosition(2, 2, 2) to small,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 1, 2), stone),
            TestQueue.RenderedBlock(BlockPosition(2, 3, 2), stone),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 1), stone),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 3), stone),
            TestQueue.RenderedBlock(BlockPosition(1, 2, 2), stone),
            TestQueue.RenderedBlock(BlockPosition(3, 2, 2), stone),
        )
    }

    fun `render stub block entity`() {
        val queue = TestQueue()
        val entity = queue.blockEntity()
        val stone = queue.fullOpaque()
        val meshes = mesh(mapOf(
            BlockPosition(2, 2, 2) to entity,
            BlockPosition(2, 5, 2) to stone,
        ))!!

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 5, 2), stone),
        )
        queue.assert(
            TestQueue.RenderedEntity(BlockPosition(2, 2, 2), entity),
        )
        assertEquals(meshes.entities?.size, 1)
    }

    fun `optimize out block entity if all neighbour blocks are full opaque`() {
        val queue = TestQueue()
        val opaque = queue.fullOpaqueFlagged()
        val entity = queue.blockEntity()
        mesh(mapOf(
            BlockPosition(2, 1, 2) to opaque,
            BlockPosition(2, 3, 2) to opaque,
            BlockPosition(2, 2, 1) to opaque,
            BlockPosition(2, 2, 3) to opaque,
            BlockPosition(1, 2, 2) to opaque,
            BlockPosition(3, 2, 2) to opaque,

            BlockPosition(2, 2, 2) to entity,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 1, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 3, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 1), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 3), opaque),
            TestQueue.RenderedBlock(BlockPosition(1, 2, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(3, 2, 2), opaque),
        )
        assertEquals(queue.entities.size, 0)
    }

    fun `not optimize out block entity if one neighbour blocks is not full opaque`() {
        val queue = TestQueue()
        val opaque = queue.fullOpaqueFlagged(1)
        val small = queue.nonTouching(1)
        mesh(mapOf(
            BlockPosition(2, 1, 2) to opaque,
            BlockPosition(2, 3, 2) to opaque,
            BlockPosition(1, 2, 2) to opaque,
            BlockPosition(3, 2, 2) to opaque,
            BlockPosition(2, 2, 1) to opaque,
            BlockPosition(2, 2, 3) to small,

            BlockPosition(2, 2, 2) to opaque,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 1, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 3, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 1), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 3), small),
            TestQueue.RenderedBlock(BlockPosition(1, 2, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(3, 2, 2), opaque),

            TestQueue.RenderedBlock(BlockPosition(2, 2, 2), opaque),
        )
        assertEquals(queue.entities.size, 0)
    }

    fun `render meshed`() {
        val queue = TestQueue()
        val entity = queue.blockEntity()
        val stone = queue.fullOpaque()
        mesh(mapOf(
            BlockPosition(2, 2, 2) to entity,
            BlockPosition(2, 5, 2) to stone,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 5, 2), stone),
        )
        queue.assert(
            TestQueue.RenderedEntity(BlockPosition(2, 2, 2), entity),
        )
    }

    fun `render meshed only`() {
        val queue = TestQueue()
        val entity = queue.meshedOnlyEntity()
        val stone = queue.fullOpaque()
        mesh(mapOf(
            BlockPosition(2, 2, 2) to entity,
            BlockPosition(2, 5, 2) to stone,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 5, 2), stone),
        )
        queue.assert(
            TestQueue.RenderedEntity(BlockPosition(2, 2, 2), entity, true),
        )
    }

    fun `simple light`() {
        val queue = TestQueue()
        val stone = queue.lighted()
        val session = createSession(emptyMap())
        session.world.dimension = DimensionProperties()
        session.world[BlockPosition(6, 7, 9)] = stone
        val chunk = session.world.chunks[0, 0]!!
        val section = chunk.sections[0]!!
        section.light.light[InSectionPosition(6, 6, 9)] = LightLevel(block = 1, sky = 0)
        section.light.light[InSectionPosition(6, 8, 9)] = LightLevel(block = 2, sky = 0)
        section.light.light[InSectionPosition(6, 7, 8)] = LightLevel(block = 3, sky = 0)
        section.light.light[InSectionPosition(6, 7, 10)] = LightLevel(block = 4, sky = 0)
        section.light.light[InSectionPosition(5, 7, 9)] = LightLevel(block = 5, sky = 0)
        section.light.light[InSectionPosition(7, 7, 9)] = LightLevel(block = 6, sky = 0)

        section.light.light[InSectionPosition(6, 7, 9)] = LightLevel(block = 7, sky = 0)

        session.mesh()
    }

    fun `neighbours are correctly set`() {
        val queue = TestQueue()
        val blocks = Array(6) { queue.nonTouching(it) }
        mesh(mapOf(
            BlockPosition(2, 1, 2) to blocks[0],
            BlockPosition(2, 3, 2) to blocks[1],
            BlockPosition(2, 2, 1) to blocks[2],
            BlockPosition(2, 2, 3) to blocks[3],
            BlockPosition(1, 2, 2) to blocks[4],
            BlockPosition(3, 2, 2) to blocks[5],

            BlockPosition(2, 2, 2) to queue.neighbours(blocks),
        ))

        assertEquals(queue.blocks.size, 7)
    }
    /*
    @Test
    fun benchmark() {
        MinosoftSIT.setup()
        RenderTestLoader().init()
        val session = SessionTestUtil.createSession(worldSize = 2)
        val context = createContext(session)
        val mesher = SolidSectionMesher(context)
        
        val chunk = session.world.chunks[0,0]!!
        val section = chunk.getOrPut(2,false)!!
        
        val random = Random(12L.murmur64())
        val block = session.registries.block[StoneBlock.Block]!!.states.default
        for(index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            if(!random.nextBoolean()) continue
            section.blocks[index] = block
        }
        
        println("Starting")

       val time = measureTime {
            for (i in 0 until 30_000) {
                val meshes = ChunkMeshes(context, chunk.chunkPosition, 2, true)

                mesher.mesh(chunk.chunkPosition, 2, chunk, section, chunk.neighbours.get()!!, section.neighbours!!, meshes)
                
                meshes.unload()
            }
        }
        println("Took: ${time.format()}")
    }
     */

    // TODO: test sign block entity rendering
    // TODO: test skylight (w/ heightmap), fast bedrock, camera offset, block random offset

    class TestQueue {
        val blocks: MutableSet<RenderedBlock> = mutableSetOf()
        val entities: MutableSet<RenderedEntity> = mutableSetOf()


        fun assert(vararg blocks: RenderedBlock) {
            assertEquals(this.blocks, blocks.toSet())
        }

        fun assert(vararg entities: RenderedEntity) {
            assertEquals(this.entities, entities.toSet())
        }

        data class RenderedBlock(
            val position: BlockPosition,
            val block: BlockState,
            val tint: RGBColor? = null,
        )

        data class RenderedEntity(
            val position: BlockPosition,
            val block: BlockState,
            val meshed: Boolean = false,
        )
    }

    fun block(index: Int = 0): Block = object : Block(minosoft("test$index"), BlockSettings(TestVersions.TEST, null, null)) {
        override val hardness get() = 0.0f
    }

    fun TestQueue.fullOpaque(index: Int = 0): BlockState {
        val block = block(index)
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = TestModel(this, SideProperties(arrayOf(FaceProperties(Vec2f.EMPTY, Vec2f(1.0f), TextureTransparencies.OPAQUE)), TextureTransparencies.OPAQUE))

        return state
    }

    fun TestQueue.fullOpaqueFlagged(index: Int = 0): BlockState {
        val block = block(index)
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block) + BlockStateFlags.FULL_OPAQUE)
        state.model = TestModel(this, SideProperties(arrayOf(FaceProperties(Vec2f.EMPTY, Vec2f(1.0f), TextureTransparencies.OPAQUE)), TextureTransparencies.OPAQUE))

        return state
    }

    fun TestQueue.nonTouching(index: Int = 0): BlockState {
        val block = block(index)
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = TestModel(this, null)

        return state
    }

    fun TestQueue.tinted(): BlockState {
        val block = object : Block(minosoft("test3"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())), TintedBlock {
            override val hardness get() = 0.0f
            override val tintProvider = StaticTintProvider(0x123456.rgb())
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = TestModel(this, null)

        return state
    }

    fun TestQueue.lighted(required: IntArray = IntArray(7) { it + 1 }): BlockState {
        val block = object : Block(minosoft("testdroelf"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())) {
            override val hardness get() = 0.0f
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = object : TestModel(this, null) {
            override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
                assertEquals(props.light.size, 7)
                for ((index, entry) in props.light.withIndex()) {
                    assertEquals(required[index], entry.toInt() and 0xFF)
                }
                return super.render(props, position, state, entity, tints)
            }
        }

        return state
    }

    fun TestQueue.neighbours(required: Array<BlockState>): BlockState {
        val block = object : Block(minosoft("testdroelfe"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())) {
            override val hardness get() = 0.0f
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = object : TestModel(this, null) {
            override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
                assertEquals(props.neighbours.size, 6)
                for ((index, entry) in props.neighbours.withIndex()) {
                    assertEquals(required[index], entry)
                }
                return super.render(props, position, state, entity, tints)
            }
        }

        return state
    }

    fun TestQueue.blockEntity(): BlockState {
        val block = object : Block(minosoft("test2"), BlockSettings(TestVersions.TEST, null, null)), BlockWithEntity<BlockEntity> {
            override val hardness get() = 0.0f

            private inner class ABlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {

                override fun createRenderer(context: RenderContext) = object : BlockEntityRenderer {
                    override val entity get() = this@ABlockEntity

                    init {
                        entities.add(TestQueue.RenderedEntity(position, state, false)).let { if (!it) throw IllegalArgumentException("Twice!!!") }
                    }

                    override fun draw() = Broken()
                    override fun drop() = Broken()
                    override fun load() = Broken()
                    override fun unload() = Broken()
                }
            }

            override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) = ABlockEntity(session, position, state)
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))

        return state
    }

    fun TestQueue.meshedOnlyEntity(): BlockState {
        val block = object : Block(minosoft("test4"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())), BlockWithEntity<BlockEntity> {
            override val hardness get() = 0.0f
            override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) = object : BlockEntity(session, position, state) {
                private var marker = "captured"

                override fun toNbt(nbt: MutableMap<String, Any>) {
                    nbt["marker"] = marker
                }

                override fun updateNBT(nbt: Map<String, Any>) {
                    marker = nbt["marker"]?.toString() ?: error("Missing detached marker")
                }
            }

            init {
                this.model = object : BlockRender {

                    override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
                        assertEquals(entity?.toNbt()?.get("marker"), "captured")
                        val data = (props.mesh as ChunkMeshesBuilder).opaque.data
                        repeat(ChunkMeshBuilder.ChunkMeshStruct.floats) { data.add(if (it == 0) 1f else 0f) }
                        entities.add(TestQueue.RenderedEntity(position, state, true)).let { if (!it) throw IllegalArgumentException("Twice!!!") }

                        return true
                    }

                    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = Broken()
                    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = Broken()
                    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Broken()
                }
            }

        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))

        return state
    }

    private open class TestModel(val queue: TestQueue, val properties: SideProperties?) : BlockRender {

        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = Broken()
        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = Broken()
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Broken()

        override fun getProperties(direction: Directions) = this.properties

        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
            val data = (props.mesh as ChunkMeshesBuilder).opaque.data
            repeat(ChunkMeshBuilder.ChunkMeshStruct.floats) { data.add(if (it == 0) 1f else 0f) }
            queue.blocks.add(TestQueue.RenderedBlock(position, state, tints?.getOrNull(0))).let { if (!it) throw IllegalArgumentException("Twice!!!") }
            return true
        }
    }

    private companion object {
        enum class SemanticFixture {
            OPAQUE_MODEL,
            TINTED_MODEL,
            LIGHTED_MODEL,
            MESHED_ENTITY,
            RENDERER_ENTITY,
            NEIGHBOUR_CULLING,
        }

        enum class FluidSemanticFixture {
            WATER_STILL,
            WATER_FLOWING,
            LAVA_STILL,
        }

        data class FluidSemanticAssets(
            val water: FluidModel,
            val lava: FluidModel,
        )

        private class FluidSemanticTextureRenderData(
            override val shaderTextureId: Int,
        ) : TextureRenderData {
            override fun transformUV(uv: Vec2f) = uv
            override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
            override fun transformU(u: Float) = u
            override fun transformV(v: Float) = v
            override fun transformUV(uv: PackedUV) = uv
        }

        data class FluidSemanticSignature(
            val bounds: String,
            val vertexBytes: Int,
            val indexBytes: Int,
            val contentDigest: String,
        ) {
            companion object {
                fun from(artifact: de.bixilon.minosoft.terrain.model.mesh.TerrainMeshArtifact): FluidSemanticSignature {
                    val stream = artifact.streams.single()
                    return FluidSemanticSignature(
                        bounds = artifact.bounds.toString(),
                        vertexBytes = stream.vertices.size,
                        indexBytes = stream.indices.size,
                        contentDigest = artifact.digest.encodedValue,
                    )
                }
            }
        }

        val SEMANTIC_VERSIONS = listOf("1.7.10", "1.12.2", "1.19.3")

        private const val FLUID_BOUNDS =
            "TerrainArtifactBounds(minimum=TerrainArtifactCoordinate(x=6, y=7, z=9), " +
                "maximumInclusive=TerrainArtifactCoordinate(x=6, y=7, z=9))"

        // The Gecko quad-basis change began honoring flipDiagonal in native QUADS.
        // September vertex bytes remain exact; each native quad's index cycle rotates
        // by one, preserving winding while selecting the requested split diagonal.
        val EXPECTED_FLUID_INDICES = listOf(
            1, 0, 3, 2, 1, 2, 3, 0, 5, 6, 7, 4,
            9, 8, 11, 10, 9, 10, 11, 8, 13, 12, 15, 14, 13, 14, 15, 12,
            17, 16, 19, 18, 17, 18, 19, 16, 21, 20, 23, 22, 21, 22, 23, 20,
        )
        val EXPECTED_FLUID_VERTEX_DIGESTS = mapOf(
            FluidSemanticFixture.WATER_STILL to "209709bfe789c8b973fcd3391ec1777ae3f868770bd171d31425b49e67495a94",
            FluidSemanticFixture.WATER_FLOWING to "73c5091894fdf345c125271823b0fa1eff1ff0dc8b22ce7abd203340a106b004",
            FluidSemanticFixture.LAVA_STILL to "cc850099fca3b1b8b842c0da9f5296ec78f8099ec3dbbebde9129217bccf4ebb",
        )

        val EXPECTED_FLUID_SIGNATURES = mapOf(
            FluidSemanticFixture.WATER_STILL to FluidSemanticSignature(
                bounds = FLUID_BOUNDS,
                vertexBytes = 2_016,
                indexBytes = 176,
                contentDigest = "d4f7ea68b795efaf2ccbd08a9af218d645377128f43950282579398c9a25d8d4",
            ),
            FluidSemanticFixture.WATER_FLOWING to FluidSemanticSignature(
                bounds = FLUID_BOUNDS,
                vertexBytes = 2_016,
                indexBytes = 176,
                contentDigest = "36e7fd94b071f9cbd06135ccd667f728cdccff476264d37e21733ee7ac0b264c",
            ),
            FluidSemanticFixture.LAVA_STILL to FluidSemanticSignature(
                bounds = FLUID_BOUNDS,
                vertexBytes = 2_016,
                indexBytes = 176,
                contentDigest = "a4bc17c75a8b9e2b7d593a1787efccb8361761c993fb463d091ddfd4196b2264",
            ),
        )

        val SEMANTIC_IDENTITY = TerrainBuildIdentity(
            page = TerrainPageKey(TerrainDomain.NEAR, 0, 0L, 0L, 0L, 1L),
            requestRevision = 1L,
            capturedModelRevision = 1L,
            providerGeneration = 1L,
            layoutGeneration = 1L,
            materialGeneration = 1L,
            coverageGeneration = 0L,
            prioritySequence = 1L,
        )
    }
}
