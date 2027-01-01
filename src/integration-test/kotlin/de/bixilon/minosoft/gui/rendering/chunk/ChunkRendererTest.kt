/*
 * Minosoft
 * Copyright (C) 2020-2025 Moritz Zwerger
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

package de.bixilon.minosoft.gui.rendering.chunk

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import de.bixilon.kutil.time.TimeUtil.sleep
import de.bixilon.minosoft.camera.SessionCamera
import de.bixilon.minosoft.config.profile.ProfileTestUtil.createProfiles
import de.bixilon.minosoft.data.entities.entities.player.local.LocalPlayerEntity
import de.bixilon.minosoft.data.registries.blocks.state.TestBlockStates
import de.bixilon.minosoft.data.registries.effects.attributes.EntityAttributes
import de.bixilon.minosoft.data.registries.registries.Registries
import de.bixilon.minosoft.data.world.World
import de.bixilon.minosoft.data.world.chunk.ChunkSection
import de.bixilon.minosoft.data.world.chunk.chunk.Chunk
import de.bixilon.minosoft.data.world.chunk.chunk.ChunkData
import de.bixilon.minosoft.data.world.chunk.heightmap.FixedHeightmap
import de.bixilon.minosoft.data.world.positions.SectionPosition
import de.bixilon.minosoft.data.world.positions.ChunkPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.RenderingStates
import de.bixilon.minosoft.gui.rendering.camera.Camera
import de.bixilon.minosoft.gui.rendering.camera.frustum.FrustumResults
import de.bixilon.minosoft.gui.rendering.camera.occlusion.OcclusionGraph
import de.bixilon.minosoft.gui.rendering.camera.occlusion.SectionPositionSet
import de.bixilon.minosoft.gui.rendering.camera.occlusion.WorldOcclusionManager
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMeshes
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMesh
import de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMeshBuilder
import de.bixilon.minosoft.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import de.bixilon.minosoft.gui.rendering.chunk.queue.culled.CulledQueue
import de.bixilon.minosoft.gui.rendering.chunk.queue.loading.MeshLoadingQueue
import de.bixilon.minosoft.gui.rendering.chunk.queue.loading.MeshUnloadingQueue
import de.bixilon.minosoft.gui.rendering.chunk.queue.meshing.ChunkMeshingQueue
import de.bixilon.minosoft.gui.rendering.chunk.queue.meshing.MeshQueueItem
import de.bixilon.minosoft.gui.rendering.chunk.visible.VisibleMeshes
import de.bixilon.minosoft.gui.rendering.framebuffer.FramebufferShader
import de.bixilon.minosoft.gui.rendering.graph.RenderOwnerId
import de.bixilon.minosoft.gui.rendering.graph.RenderViewId
import de.bixilon.minosoft.gui.rendering.graph.resource.RenderResourcePlan
import de.bixilon.minosoft.gui.rendering.graph.resource.VertexSemantic
import de.bixilon.minosoft.gui.rendering.light.RenderLight
import de.bixilon.minosoft.gui.rendering.renderer.renderer.RendererManager
import de.bixilon.minosoft.gui.rendering.renderer.renderer.pipeline.world.PipelineSemantic
import de.bixilon.minosoft.gui.rendering.shader.Shader
import de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderPipelinePlan
import de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderPipelineRegistry
import de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderProgramPhase
import de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderProgramSource
import de.bixilon.minosoft.gui.rendering.shader.pipeline.WorldShaderPipeline
import de.bixilon.minosoft.gui.rendering.system.dummy.DummyRenderSystem
import de.bixilon.minosoft.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import de.bixilon.minosoft.gui.rendering.system.dummy.texture.DummyTextureManager
import de.bixilon.minosoft.gui.rendering.terrain.near.NearSurfaceCoverage
import de.bixilon.minosoft.gui.rendering.terrain.BuiltInTerrainVertexLayout
import de.bixilon.minosoft.gui.rendering.terrain.TerrainBackendDescriptor
import de.bixilon.minosoft.gui.rendering.terrain.TerrainMaterialClass
import de.bixilon.minosoft.gui.rendering.terrain.runtime.TerrainProductionPhase
import de.bixilon.minosoft.gui.rendering.terrain.runtime.TerrainBuildCause
import de.bixilon.minosoft.gui.rendering.tint.TintManager
import de.bixilon.minosoft.gui.rendering.util.mesh.MeshStates
import de.bixilon.minosoft.modding.event.master.EventMaster
import de.bixilon.minosoft.physics.entities.living.player.PlayerPhysics
import de.bixilon.minosoft.protocol.network.session.play.PlaySession
import de.bixilon.minosoft.test.IT
import de.bixilon.minosoft.test.ITUtil.allocate
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.milliseconds
import org.testng.Assert.assertTrue
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame

@Test(groups = ["chunk_renderer"])
class ChunkRendererTest {
    private val VIEW_DISTANCE = CulledQueue::class.java.getFieldOrNull("viewDistance")!!.field
    private val CULLED = CulledQueue::class.java.getFieldOrNull("culled")!!.field
    private val MESHING_QUEUE = ChunkMeshingQueue::class.java.getFieldOrNull("queue")!!.field
    private val LOADING_QUEUE = MeshLoadingQueue::class.java.getFieldOrNull("meshes")!!.field
    private val LOADED = LoadedMeshes::class.java.getFieldOrNull("meshes")!!.field
    private val UNLOADING_QUEUE = MeshUnloadingQueue::class.java.getFieldOrNull("meshes")!!.field


    private val OCCLUSION = WorldOcclusionManager::class.java.getFieldOrNull("graph")!!.field

    fun `identical in-flight terrain inputs are suppressed by cause`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section, TerrainBuildCause.BLOCK_CHANGE)
        renderer.meshingQueue.add(section, TerrainBuildCause.LEVEL_OF_DETAIL_UPDATE)

        val snapshot = renderer.terrainPerformance.snapshot()
        assert(snapshot.requestedByCause.getValue(TerrainBuildCause.BLOCK_CHANGE) == 1L)
        assert(snapshot.requestedByCause.getValue(TerrainBuildCause.LEVEL_OF_DETAIL_UPDATE) == 1L)
        assert(snapshot.suppressedByCause.getValue(TerrainBuildCause.LEVEL_OF_DETAIL_UPDATE) == 1L)
        assert(renderer.meshingQueue.size == 1)
    }

    fun `occlusion removal advances the visible plan revision`() {
        val renderer = create()
        val visible = VisibleMeshes(renderer.visibility)
        val mesh = ChunkMesh(DummyVertexBuffer(ChunkMeshBuilder.ChunkMeshStruct)).apply {
            occlusion = ChunkMesh.OcclusionStates.INVISIBLE
        }
        visible.meshes[ChunkMeshTypes.OPAQUE.ordinal] += mesh
        val revision = visible.revision

        visible.removeInvisibleMeshes()

        assert(visible.meshes[ChunkMeshTypes.OPAQUE.ordinal].isEmpty())
        assert(visible.revision == revision + 1L)
    }

    private fun ChunkRenderer.create(position: ChunkPosition, visible: Boolean, neighbours: Boolean): Chunk {
        val chunk = world.chunks.update(position, ChunkData(), true)

        if (neighbours) {
            for (x in position.x - 1..position.x + 1) {
                for (z in position.x - 1..position.x + 1) {
                    if (x == position.x && z == position.z) continue
                    world.chunks.update(ChunkPosition(x, z), ChunkData(), false)
                }
            }
        }
        if (!visible) {
            OCCLUSION[context.camera.occlusion] = SectionPositionSet(ChunkPosition(0, 0), 5, 0, 10)
        }

        return chunk
    }

    private fun ChunkRenderer.isOutOfViewDistance(chunk: Chunk): Boolean {
        return chunk in VIEW_DISTANCE.get<HashSet<Chunk>>(culledQueue)
    }

    private fun ChunkRenderer.isCulled(section: ChunkSection): Boolean {
        val map = CULLED.get<HashMap<ChunkPosition, HashSet<ChunkSection>>>(culledQueue)

        return map[section.chunk.position]?.contains(section) ?: false
    }

    private fun ChunkRenderer.isMeshing(section: ChunkSection): Boolean {
        val items = MESHING_QUEUE.get<List<MeshQueueItem>>(meshingQueue)

        return items.find { it.section == section } != null
    }

    private fun ChunkRenderer.isLoading(section: ChunkSection): Boolean {
        val queue = LOADING_QUEUE.get<ArrayDeque<ChunkMeshes>>(loadingQueue)

        return queue.find { it.section == section } != null
    }

    private fun ChunkRenderer.isLoaded(section: ChunkSection): Boolean {
        val map = LOADED.get<MutableMap<ChunkPosition, Int2ObjectOpenHashMap<ChunkMeshes>>>(loaded)

        return map[section.chunk.position]?.get(section.height) != null
    }

    private fun ChunkRenderer.isUnloading(section: ChunkSection): Boolean {
        val meshes = UNLOADING_QUEUE.get<ArrayDeque<ChunkMeshes>>(unloadingQueue)

        return meshes.find { it.section == section } != null
    }

    private fun create(): ChunkRenderer {
        val player = LocalPlayerEntity::class.java.allocate()

        val session = PlaySession::class.java.allocate()
        session::player.forceSet(player)
        session::profiles.forceSet(createProfiles())
        session::world.forceSet(World((session)).apply { view.viewDistance = 10 })
        session::events.forceSet(EventMaster())
        session::registries.forceSet(Registries(version = IT.VERSION).apply { parent = IT.REGISTRIES })

        player::session.forceSet(session)
        player::attributes.forceSet(EntityAttributes())
        player::class.java.getFieldOrNull("physics")!!.field[player] = PlayerPhysics(player)


        session::camera.forceSet(SessionCamera(session))
        session.camera::entity.forceSet(DataObserver(player))

        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context::light.forceSet(RenderLight(context))
        context::camera.forceSet(Camera(context))
        context::state.forceSet(DataObserver(RenderingStates.RUNNING))
        context::tints.forceSet(TintManager(session))
        context::shaderPipeline.forceSet(ShaderPipelineRegistry())


        return ChunkRenderer(session, context)
    }

    fun `outdoor columns publish their lower geometry only with the surface`() {
        val renderer = create()
        val camera = renderer.create(ChunkPosition(0, 0), true, false)
        camera.light::heightmap.forceSet(FixedHeightmap(Int.MIN_VALUE))
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        chunk.light::heightmap.forceSet(FixedHeightmap(51))
        val lower = chunk.sections.create(1)!!.apply { blocks[1, 2, 3] = TestBlockStates.MODEL1 }
        val top = chunk.sections.create(3)!!.apply { blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.upload(lower)
        assert(renderer.isLoaded(lower))
        assert(renderer.loaded.visibilitySnapshot().candidates.isEmpty())
        assert(renderer.visibility.meshes.meshes.all { it.isEmpty() })
        val shadowSections = mutableListOf<ChunkMeshes>()
        renderer.loaded.forEachLoaded(shadowSections::add)
        assert(shadowSections.isEmpty())
        assert(chunk.position !in renderer.loaded.ownershipSnapshot().chunks)

        renderer.upload(top)
        assert(renderer.loaded.visibilitySnapshot().candidates.map { it.first.section }.toSet() == setOf(lower, top))
        assert(chunk.position in renderer.loaded.ownershipSnapshot().chunks)
        val appearance = renderer.loaded.visibilitySnapshot().candidates.map { it.first.loadingStartedFrame }.toSet()
        assert(appearance.size == 1 && appearance.single() >= 0L)
        renderer.loaded.forEachLoaded(shadowSections::add)
        assert(shadowSections.map { it.section }.toSet() == setOf(lower, top))
        assert(renderer.visibility.meshes.meshes.sumOf { it.size } == 2)

        // A changed surface awaiting replacement retains existing drawable sections.
        chunk.light::heightmap.forceSet(FixedHeightmap(67))
        renderer.upload(lower)
        assert(renderer.loaded.visibilitySnapshot().candidates.size == 2)
        assert(renderer.loaded.visibilitySnapshot().candidates.map { it.first.loadingStartedFrame }.toSet() == appearance)
        assert(chunk.position in renderer.loaded.ownershipSnapshot().chunks)
        renderer.loaded -= renderer.loaded.visibilitySnapshot().candidates.single { it.first.section === top }.first.position
        assert(renderer.loaded.visibilitySnapshot().candidates.isEmpty())
    }

    fun `surface sections respect real block skylight entry semantics at boundaries`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        chunk.light::heightmap.forceSet(FixedHeightmap(64))
        val surface = chunk.sections.create(4)!!
        assert(NearSurfaceCoverage.requiredSections(chunk) == setOf(3))
        // These states return ABOVE in LightHeightmap; height 65 owns section 4.
        for (identifier in listOf("minecraft:water", "minecraft:ice")) {
            surface.blocks[1, 0, 3] = IT.REGISTRIES.block[identifier]!!.states.default
            chunk.light::heightmap.forceSet(FixedHeightmap(65))
            assert(NearSurfaceCoverage.requiredSections(chunk) == setOf(4)) { identifier }
        }
        // A shulker admits and filters skylight: IN points at y=64 itself.
        chunk.light::heightmap.forceSet(FixedHeightmap(64))
        surface.blocks[1, 0, 3] = IT.REGISTRIES.block["minecraft:shulker_box"]!!.states.default
        assert(NearSurfaceCoverage.requiredSections(chunk) == setOf(3, 4))
    }

    fun `underground and skyless views do not wait for an unreachable surface`() {
        val renderer = create()
        val camera = renderer.create(ChunkPosition(0, 0), true, false)
        camera.light::heightmap.forceSet(FixedHeightmap.MAX_VALUE)
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        chunk.light::heightmap.forceSet(FixedHeightmap(251))
        val lower = chunk.sections.create(1)!!.apply { blocks[1, 2, 3] = TestBlockStates.MODEL1 }
        renderer.upload(lower)
        assert(renderer.loaded.visibilitySnapshot().candidates.single().first.section === lower)
        assert(chunk.position !in renderer.loaded.ownershipSnapshot().chunks)

        // Re-entering daylight reapplies staging, including to shadow traversal.
        camera.light::heightmap.forceSet(FixedHeightmap(Int.MIN_VALUE))
        assert(renderer.loaded.visibilitySnapshot().candidates.isEmpty())
        var shadows = 0
        renderer.loaded.forEachLoaded { shadows++ }
        assert(shadows == 0)
    }

    private fun ChunkRenderer.upload(section: ChunkSection) {
        invalidate(section)
        meshingQueue.work()
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            meshingQueue.publishCompleted()
            if (isLoading(section)) break
        }
        assert(isLoading(section))
        loadingQueue.work()
        assert(isLoaded(section))
    }

    fun `hidden resident section keeps its drawable until replacement is uploaded`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2,2), true, true)
        val section = chunk.sections.create(1)!!.apply { blocks[1,2,3] = TestBlockStates.MODEL1 }
        renderer.upload(section)
        val position = SectionPosition.of(section)
        val previous = checkNotNull(renderer.loaded[position])
        OCCLUSION[renderer.context.camera.occlusion] = SectionPositionSet(ChunkPosition(0,0),5,0,10)

        renderer.invalidate(section, TerrainBuildCause.LIGHT_CHANGE)

        assertSame(previous, renderer.loaded[position])
        assertTrue(renderer.isMeshing(section))
        assertFalse(renderer.isCulled(section))
        assertFalse(renderer.isUnloading(section))
        renderer.meshingQueue.clear()
    }

    fun `world resource invalidation rebuilds hidden resident canopy without withdrawing surface ownership`() {
        val renderer = create()
        val camera = renderer.create(ChunkPosition(0,0), true, false)
        camera.light::heightmap.forceSet(FixedHeightmap(Int.MIN_VALUE))
        val chunk = renderer.create(ChunkPosition(2,2), true, true)
        chunk.light::heightmap.forceSet(FixedHeightmap(51))
        val lower = chunk.sections.create(1)!!.apply { blocks[1,2,3] = TestBlockStates.MODEL1 }
        val canopy = chunk.sections.create(3)!!.apply { blocks[1,2,3] = TestBlockStates.MODEL1 }
        renderer.upload(lower); renderer.upload(canopy)
        val groundBefore = checkNotNull(renderer.loaded[SectionPosition.of(lower)])
        val canopyBefore = checkNotNull(renderer.loaded[SectionPosition.of(canopy)])
        assertTrue(chunk.position in renderer.loaded.ownershipSnapshot().chunks)
        OCCLUSION[renderer.context.camera.occlusion] = SectionPositionSet(ChunkPosition(0,0),5,0,10)

        renderer.invalidate(renderer.world, TerrainBuildCause.RESOURCE_GENERATION_CHANGE)

        assertSame(groundBefore, renderer.loaded[SectionPosition.of(lower)])
        assertSame(canopyBefore, renderer.loaded[SectionPosition.of(canopy)])
        assertTrue(chunk.position in renderer.loaded.ownershipSnapshot().chunks)
        assertTrue(renderer.isMeshing(lower)); assertTrue(renderer.isMeshing(canopy))
        assertFalse(renderer.isUnloading(lower)); assertFalse(renderer.isUnloading(canopy))
        renderer.meshingQueue.clear()
    }

    fun `fresh hidden surface dependency is requested without requiring camera movement`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2,2), false, true)
        chunk.light::heightmap.forceSet(FixedHeightmap(51))
        val canopy = chunk.sections.create(3)!!.apply { blocks[1,2,3] = TestBlockStates.MODEL1 }
        val underground = chunk.sections.create(1)!!.apply { blocks[1,2,3] = TestBlockStates.MODEL1 }

        renderer.invalidate(chunk, TerrainBuildCause.RESOURCE_GENERATION_CHANGE)

        assertTrue(renderer.isMeshing(canopy))
        assertFalse(renderer.isMeshing(underground))
        assertTrue(renderer.isCulled(underground))
        renderer.meshingQueue.clear()
    }

    fun `culled surface dependency can enter mesh queue while its section stays hidden`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2,2), false, true)
        chunk.light::heightmap.forceSet(FixedHeightmap(51))
        val canopy = chunk.sections.create(3)!!.apply { blocks[1,2,3] = TestBlockStates.MODEL1 }
        val underground = chunk.sections.create(1)!!.apply { blocks[1,2,3] = TestBlockStates.MODEL1 }
        renderer.culledQueue += chunk

        renderer.culledQueue.enqueue()

        assertTrue(renderer.isMeshing(canopy))
        assertFalse(renderer.isCulled(canopy))
        assertFalse(renderer.isMeshing(underground))
        assertTrue(renderer.isCulled(underground))
        renderer.meshingQueue.clear()
    }

    fun `empty hidden section still withdraws obsolete resident geometry`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2,2), true, true)
        val section = chunk.sections.create(1)!!.apply { blocks[1,2,3] = TestBlockStates.MODEL1 }
        renderer.upload(section)
        OCCLUSION[renderer.context.camera.occlusion] = SectionPositionSet(ChunkPosition(0,0),5,0,10)
        section.blocks.clear()

        renderer.invalidate(section, TerrainBuildCause.BLOCK_CHANGE)

        assertFalse(renderer.isLoaded(section))
        assertTrue(renderer.isUnloading(section))
    }

    fun `block entity phases let each renderer bind its exact scene shader`() {
        val renderer = create()
        renderer.registerPasses()

        val blockEntityLayers = renderer.passes.declarations.filter {
            it.semantic == PipelineSemantic.BLOCK_ENTITIES ||
                it.semantic == PipelineSemantic.BLOCK_ENTITIES_TRANSLUCENT
        }
        assert(blockEntityLayers.size == 2)
        assert(blockEntityLayers.all { it.shader == null })
    }

    fun `directly add to out of view distance`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(100, 100), true, true)

        renderer.invalidate(chunk)
        assert(renderer.isOutOfViewDistance(chunk))
    }
    // TODO: work on out of view distance

    fun `directly add to culled queue if invisible`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), false, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        assert(renderer.isCulled(section))
        assert(!renderer.isMeshing(section))
    }
    // TODO: work on culled queue

    fun `directly add to meshing queue if visible`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        assert(!renderer.isCulled(section))
        assert(renderer.isMeshing(section))
    }

    fun `meshing queue mesh it`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        renderer.meshingQueue.work()
        assert(!renderer.isMeshing(section))
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            renderer.meshingQueue.publishCompleted()
            if (renderer.isLoading(section)) break
        }
        assert(renderer.isLoading(section))
        val telemetry = renderer.terrainPerformance.snapshot()
        assert(telemetry.requestedBuilds >= 1L)
        assert(telemetry.startedBuilds == 1L)
        assert(telemetry.successfulBuilds == 1L)
        assert(telemetry.outputBytes > 0L)
        assert(telemetry.phases.getValue(TerrainProductionPhase.QUEUE_WAIT).samples == 1L)
        assert(telemetry.phases.getValue(TerrainProductionPhase.SNAPSHOT_CAPTURE).samples == 1L)
        assert(telemetry.phases.getValue(TerrainProductionPhase.MESH_BUILD).samples == 1L)
        assert(telemetry.phases.getValue(TerrainProductionPhase.WORKER_BUSY).samples == 1L)
    }

    fun `queued invalidation coalesces to latest terrain revision`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)
        renderer.invalidate(section)

        renderer.meshingQueue.work()
        assert(!renderer.isMeshing(section))
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            renderer.meshingQueue.publishCompleted()
            if (renderer.isLoading(section)) break
        }
        assert(renderer.isLoading(section))
    }

    fun `loading queue load it`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)

        renderer.meshingQueue.work()
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            renderer.meshingQueue.publishCompleted()
            if (renderer.isLoading(section)) break
        }
        renderer.loadingQueue.work()
        assert(!renderer.isLoading(section))
        assert(renderer.isLoaded(section))
        val telemetry = renderer.terrainPerformance.snapshot()
        assert(telemetry.pendingUploads == 0)
        assert(telemetry.uploadedBytes == telemetry.outputBytes)
        assert(telemetry.phases.getValue(TerrainProductionPhase.UPLOAD).samples == 1L)
    }

    fun `terrain backend close releases loaded meshes before context destruction`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)
        renderer.meshingQueue.work()
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            renderer.meshingQueue.publishCompleted()
            if (renderer.isLoading(section)) break
        }
        renderer.loadingQueue.work()

        val loaded = renderer.loaded.visibilitySnapshot().candidates.single().first
        val gpuMeshes = ArrayList<de.bixilon.minosoft.gui.rendering.chunk.mesh.ChunkMesh>()
        loaded.meshes.forEach { _, mesh -> gpuMeshes += mesh }
        assert(gpuMeshes.isNotEmpty())
        assert(gpuMeshes.all { it.state == MeshStates.LOADED })

        renderer.terrain.close()

        assert(!renderer.isLoaded(section))
        assert(!renderer.isUnloading(section))
        assert(gpuMeshes.all { it.state == MeshStates.UNLOADED })
    }

    fun `direct production pipeline leases preserve generation and component retirement`() {
        val chunks = create()
        val manager = RendererManager(chunks.context)
        chunks.context::renderer.forceSet(manager)
        manager.register(chunks)

        val initial = manager.pipeline.terrainSelection()
        assert(initial.generation == 0L)
        assert(initial.identity.nearProviderId == chunks.terrain.selection().owner.value)

        val selected = object : WorldShaderPipeline {
            override val owner = RenderOwnerId("minosoft:test-complete-pipeline")
            override val plan = ShaderPipelinePlan(
                owner = owner,
                packName = "complete-pipeline-test",
                fingerprint = "2".repeat(64),
                views = setOf(RenderViewId.MAIN),
                resources = RenderResourcePlan(emptyList(), emptyList()),
                programs = listOf(
                    ShaderProgramSource(
                        name = "terrain",
                        phase = ShaderProgramPhase.TERRAIN,
                        vertex = "void main() {}",
                        fragment = "void main() {}",
                        uniforms = emptySet(),
                        samplers = emptySet(),
                    ),
                ),
                requiredTerrainSemantics = setOf(VertexSemantic.POSITION),
            )
            var closed = false
            override fun bindTerrain(view: RenderViewId, material: TerrainMaterialClass, fallback: Shader) = Unit
            override fun composite(fallback: FramebufferShader): FramebufferShader = fallback
            override fun close() {
                closed = true
            }
        }
        val registration = chunks.context.shaderPipeline.replace(chunks.terrain.descriptor()) { selected }
        val installed = manager.pipeline.terrainSelection()

        assert(installed.generation == 1L)
        assert(installed.identity.shaderPipelineGeneration == chunks.context.shaderPipeline.selection().generation)
        registration.close()
        assert(selected.closed)

        val restored = manager.pipeline.terrainSelection()
        assert(restored.generation == 2L)

        manager.unload()
        chunks.context.shaderPipeline.close()
    }

    fun `mesh publication rejects a stale snapshot without a visibility gap`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)
        renderer.meshingQueue.work()
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            renderer.meshingQueue.publishCompleted()
            if (renderer.isLoading(section)) break
        }
        renderer.loadingQueue.work()

        val stale = renderer.loaded.visibilitySnapshot()
        val mesh = stale.candidates.single { (candidate, _) -> candidate.section === section }.first
        val loadedMeshes = HashSet<Any>()
        mesh.meshes.forEach { _, chunkMesh -> loadedMeshes += chunkMesh }
        assert(renderer.visibility.meshes.meshes.any { meshList -> meshList.any { it in loadedMeshes } })

        val staleVisible = VisibleMeshes(renderer.visibility)
        staleVisible.unsafeAdd(mesh, FrustumResults.FULLY_INSIDE)

        renderer.loaded -= mesh.position

        assert(!renderer.loaded.publishVisibility(stale, staleVisible))
        assert(renderer.visibility.meshes.meshes.all { meshList -> meshList.none { it in loadedMeshes } })

        val current = renderer.loaded.visibilitySnapshot()
        assert(renderer.loaded.publishVisibility(current, VisibleMeshes(renderer.visibility)))
    }

    fun `loading queue rejects a mesh from the retired shader material generation`() {
        val renderer = create()
        val chunk = renderer.create(ChunkPosition(2, 2), true, true)
        val section = chunk.sections.create(1)!!.apply { this.blocks[1, 2, 3] = TestBlockStates.MODEL1 }

        renderer.invalidate(section)
        renderer.meshingQueue.work()
        for (i in 0 until 100) {
            sleep(10.milliseconds)
            renderer.meshingQueue.publishCompleted()
            if (renderer.isLoading(section)) break
        }
        assert(renderer.isLoading(section))

        val owner = RenderOwnerId("minosoft:test-shader")
        val plan = ShaderPipelinePlan(
            owner = owner,
            packName = "retired-mesh-test",
            fingerprint = "1".repeat(64),
            views = setOf(RenderViewId.MAIN),
            resources = RenderResourcePlan(emptyList(), emptyList()),
            programs = listOf(
                ShaderProgramSource(
                    name = "terrain",
                    phase = ShaderProgramPhase.TERRAIN,
                    vertex = "void main() {}",
                    fragment = "void main() {}",
                    uniforms = emptySet(),
                    samplers = emptySet(),
                ),
            ),
            requiredTerrainSemantics = setOf(VertexSemantic.BLOCK_ID),
        )
        val terrain = TerrainBackendDescriptor(
            owner = RenderOwnerId("minosoft:test-terrain"),
            implementation = "test",
            materials = TerrainMaterialClass.entries.toSet(),
            vertexLayout = BuiltInTerrainVertexLayout.VALUE,
            supportsAuxiliaryViews = true,
        )
        val registration = renderer.context.shaderPipeline.replace(terrain) {
            object : WorldShaderPipeline {
                override val owner = owner
                override val plan = plan
                override fun bindTerrain(view: RenderViewId, material: TerrainMaterialClass, fallback: Shader) = Unit
                override fun composite(fallback: FramebufferShader): FramebufferShader = fallback
                override fun close() = Unit
            }
        }

        renderer.loadingQueue.work()

        assert(!renderer.isLoading(section))
        assert(!renderer.isLoaded(section))
        assert(renderer.isMeshing(section))
        assert(renderer.terrainPerformance.snapshot().staleBuilds == 1L)
        registration.close()
    }

    // TODO: all the short paths, interrupting, visible meshes, level of detail
    // TODO: is unloading
    // TODO: remove if empty
}
