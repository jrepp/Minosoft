/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.data.world.positions.SectionPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.camera.frustum.FrustumResults
import de.bixilon.minosoft.gui.rendering.chunk.ChunkRenderer
import de.bixilon.minosoft.gui.rendering.shader.pipeline.IrisComputeProgramSource
import de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderProgramSource
import de.bixilon.minosoft.gui.rendering.system.base.buffer.frame.scaledFramebufferSize
import de.bixilon.minosoft.gui.rendering.terrain.distant.DistantTerrainRenderer
import de.bixilon.minosoft.terrain.model.coverage.TerrainCoverageCell
import de.bixilon.minosoft.terrain.runtime.storage.TerrainSelectionPublicationSnapshot
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.HexFormat

/** Render-thread-only, bounded serializers over existing immutable diagnostic snapshots. */
object DebugRenderQueries {
    const val SCHEMA_VERSION = 1
    const val MAX_INLINE_BYTES = 8 * 1024
    const val MAX_ROWS = 32
    const val MAX_SOURCE_LINES = 32
    const val MAX_FIELDS = 16
    private const val MAX_ASSEMBLED_BYTES = 32 * 1024
    private const val MAX_PROGRAM_NAME = 128
    private const val MAX_ROW_TEXT = 192
    private val EXPECTED_FIELDS = setOf(
        "frame", "worldEpoch", "graphGeneration", "shaderGeneration", "terrainGeneration",
    )
    private val SOURCE_STAGES = linkedSetOf(
        "vertex", "tessellation_control", "tessellation_evaluation", "geometry", "fragment", "compute",
    )

    enum class Section(val wireName: String) {
        SUMMARY("summary"),
        GRAPH("graph"),
        SHADERS("shaders"),
        DRAWS("draws"),
        TERRAIN("terrain"),
        COVERAGE("coverage"),
    }

    enum class NativeVisibilityEvidence(val wireName: String) {
        ABSENT_OR_AWAITING_UPLOAD("absent_or_awaiting_upload"),
        OUTSIDE_DISTANCE("outside_distance"),
        OUTSIDE_FRUSTUM("outside_frustum"),
        DISCONNECTED_OR_OCCLUDED("disconnected_or_occluded"),
        VISIBLE_CANDIDATE("visible_candidate"),
    }

    data class ExpectedCorrelation(
        val frame: Long? = null,
        val worldEpoch: Long? = null,
        val graphGeneration: Long? = null,
        val shaderGeneration: Long? = null,
        val terrainGeneration: Long? = null,
    )

    data class QueryRequest(
        val sections: List<Section>,
        val maxRows: Int,
        val expected: ExpectedCorrelation,
        val position: SectionPosition?,
        val fields: List<String>?,
    )

    data class SourceRequest(
        val program: String,
        val stage: String,
        val startLine: Int,
        val lineCount: Int,
        val expected: ExpectedCorrelation,
    )

    data class Correlation(
        val endpointGeneration: Int,
        val frame: Long,
        val worldEpoch: Long,
        val graphGeneration: Long,
        val shaderGeneration: Long,
        val terrainGeneration: Long?,
    )

    @JvmField
    val QUERY_DESCRIPTOR: DebugOperationDescriptor = DebugOperationDescriptor.builder(
        "Read selected bounded render diagnostics from one correlated render-thread snapshot.",
    )
        .role(DebugOperationDescriptor.Role.CLIENT)
        .ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER)
        .effect(DebugOperationDescriptor.Effect.READ_ONLY)
        .requestSchema(queryRequestSchema())
        .responseSchema(queryResponseSchema())
        .restoration(DebugOperationDescriptor.Restoration.none())
        .attachment(DebugOperationDescriptor.Attachment.none())
        .build()

    @JvmField
    val SHADER_SOURCE_DESCRIPTOR: DebugOperationDescriptor = DebugOperationDescriptor.builder(
        "Read a digest or bounded line window from one pipeline-transformed shader stage.",
    )
        .role(DebugOperationDescriptor.Role.CLIENT)
        .ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER)
        .effect(DebugOperationDescriptor.Effect.READ_ONLY)
        .requestSchema(shaderSourceRequestSchema())
        .responseSchema(shaderSourceResponseSchema())
        .restoration(DebugOperationDescriptor.Restoration.none())
        .attachment(DebugOperationDescriptor.Attachment.none())
        .build()

    fun query(context: RenderContext, request: DebugRequestContext, body: JsonNode): DebugOperationResult {
        val parsed = parseQuery(body)
        val correlation = correlation(context, request.endpoint().generation)
        requireExpected(parsed.expected, correlation)
        val chunks = context.renderer[ChunkRenderer]
        val distant = context.renderer.filterIsInstance<DistantTerrainRenderer>().singleOrNull()
        val shaderSelection = context.shaderPipeline.selection()
        val shaderPlan = context.shaderPipeline.plan()
        val shaderDiagnostics by lazy(LazyThreadSafetyMode.NONE) { context.shaderPipeline.diagnostics() }
        val rowBudget = RowBudget(parsed.maxRows)
        val result = DebugJson.MAPPER.createObjectNode().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("maxRows", parsed.maxRows)
            set<ObjectNode>("correlation", correlation.toJson())
            putArray("sections").also { sections -> parsed.sections.forEach { sections.add(it.wireName) } }
        }
        val data = result.putObject("data")
        for (section in parsed.sections) {
            when (section) {
                Section.SUMMARY -> data.set<ObjectNode>(section.wireName, summary(context, chunks, shaderSelection))
                Section.GRAPH -> data.set<ObjectNode>(section.wireName, graph(context, rowBudget))
                Section.SHADERS -> data.set<ObjectNode>(section.wireName, shaders(shaderPlan, shaderDiagnostics, rowBudget))
                Section.DRAWS -> data.set<ObjectNode>(section.wireName, draws(shaderDiagnostics, rowBudget))
                Section.TERRAIN -> data.set<ObjectNode>(section.wireName, terrain(context, chunks, distant))
                Section.COVERAGE -> data.set<ObjectNode>(section.wireName, coverage(chunks, distant, parsed.position, rowBudget))
            }
        }
        requireByteBudget(data, MAX_ASSEMBLED_BYTES, "assembled render data")
        if (parsed.fields != null) {
            result.set<ObjectNode>("data", projectData(data, parsed.fields))
            result.put("projectedFields", parsed.fields.size)
        }
        result.put("rows", rowBudget.used)
        result.put("rowsTruncated", rowBudget.truncated)
        requireStable(context, correlation)
        requireInlineBudget(result)
        return DebugOperationResult.json(result)
    }

    fun shaderSource(context: RenderContext, request: DebugRequestContext, body: JsonNode): DebugOperationResult {
        val parsed = parseSource(body)
        val correlation = correlation(context, request.endpoint().generation)
        requireExpected(parsed.expected, correlation)
        val plan = context.shaderPipeline.plan()
            ?: throw DebugOperationException("not_ready", "no shader-pack pipeline source is active")
        val source = selectSource(plan.programs, plan.computePrograms, parsed.program, parsed.stage)
        val result = sourceWindow(source, parsed.startLine, parsed.lineCount).apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("program", parsed.program)
            put("stage", parsed.stage)
            put("sourceKind", "pipeline_transformed")
            put("runtimeTextureSpecializationIncluded", false)
            set<ObjectNode>("correlation", correlation.toJson())
        }
        requireStable(context, correlation)
        requireInlineBudget(result)
        return DebugOperationResult.json(result)
    }

    internal fun parseQuery(body: JsonNode): QueryRequest {
        requireObject(body, "render.query")
        requireOnly(body, setOf("sections", "maxRows", "expected", "section", "fields"), "render.query")
        val sectionsNode = body["sections"]
        val sections = if (sectionsNode == null) {
            listOf(Section.SUMMARY)
        } else {
            if (!sectionsNode.isArray || sectionsNode.isEmpty || sectionsNode.size() > Section.entries.size) {
                invalid("render.query sections must contain one to ${Section.entries.size} values")
            }
            val selected = linkedSetOf<Section>()
            sectionsNode.forEach { value ->
                if (!value.isTextual) invalid("render.query section names must be strings")
                val section = Section.entries.singleOrNull { it.wireName == value.asText() }
                    ?: invalid("unknown render.query section: ${value.asText()}")
                if (!selected.add(section)) invalid("duplicate render.query section: ${section.wireName}")
            }
            selected.sortedBy(Section::ordinal)
        }
        val maxRows = boundedInt(body["maxRows"], "maxRows", 1, MAX_ROWS, 16)
        return QueryRequest(
            sections,
            maxRows,
            parseExpected(body["expected"]),
            parsePosition(body["section"]),
            parseFields(body["fields"]),
        )
    }

    internal fun parseSource(body: JsonNode): SourceRequest {
        requireObject(body, "render.shader-source")
        requireOnly(body, setOf("program", "stage", "startLine", "lineCount", "expected"), "render.shader-source")
        val program = body.path("program")
        if (!program.isTextual || program.asText().isBlank() || program.asText().length > MAX_PROGRAM_NAME) {
            invalid("render.shader-source program must contain 1 to $MAX_PROGRAM_NAME characters")
        }
        val stage = body.path("stage")
        val stageName = stage.takeIf(JsonNode::isTextual)?.asText()
        if (stageName !in SOURCE_STAGES) invalid("render.shader-source stage is unsupported: $stageName")
        return SourceRequest(
            program = program.asText(),
            stage = checkNotNull(stageName),
            startLine = boundedInt(body["startLine"], "startLine", 1, Int.MAX_VALUE, 1),
            lineCount = boundedInt(body["lineCount"], "lineCount", 0, MAX_SOURCE_LINES, 0),
            expected = parseExpected(body["expected"]),
        )
    }

    internal fun sourceWindow(source: String, startLine: Int, lineCount: Int): ObjectNode {
        require(startLine >= 1)
        require(lineCount in 0..MAX_SOURCE_LINES)
        val totalLines = if (source.isEmpty()) 0 else source.count { it == '\n' } + 1
        val result = DebugJson.MAPPER.createObjectNode().apply {
            put("sha256", sha256(source))
            put("bytes", source.toByteArray(StandardCharsets.UTF_8).size)
            put("lineCount", totalLines)
            put("startLine", startLine)
            put("requestedLines", lineCount)
        }
        val lines = result.putArray("lines")
        if (lineCount == 0 || startLine > totalLines) {
            result.put("returnedLines", 0)
            return result
        }
        var lineNumber = 1
        var lineStart = 0
        var returned = 0
        var index = 0
        while (index <= source.length && returned < lineCount) {
            if (index == source.length || source[index] == '\n') {
                if (lineNumber >= startLine) {
                    var lineEnd = index
                    if (lineEnd > lineStart && source[lineEnd - 1] == '\r') lineEnd--
                    val raw = source.substring(lineStart, lineEnd)
                    lines.addObject().apply {
                        put("number", lineNumber)
                        put("text", raw.take(MAX_ROW_TEXT))
                        put("truncated", raw.length > MAX_ROW_TEXT)
                    }
                    returned++
                }
                lineNumber++
                lineStart = index + 1
            }
            index++
        }
        result.put("returnedLines", returned)
        result.put("windowTruncated", startLine + returned - 1 < totalLines)
        return result
    }

    internal fun explainNativeVisibility(
        loaded: Boolean,
        inDistance: Boolean,
        inFrustum: Boolean,
        visibleCandidate: Boolean,
    ): NativeVisibilityEvidence = when {
        !loaded -> NativeVisibilityEvidence.ABSENT_OR_AWAITING_UPLOAD
        !inDistance -> NativeVisibilityEvidence.OUTSIDE_DISTANCE
        !inFrustum -> NativeVisibilityEvidence.OUTSIDE_FRUSTUM
        !visibleCandidate -> NativeVisibilityEvidence.DISCONNECTED_OR_OCCLUDED
        else -> NativeVisibilityEvidence.VISIBLE_CANDIDATE
    }

    private fun correlation(context: RenderContext, endpointGeneration: Int): Correlation {
        val chunks = context.renderer[ChunkRenderer]
        return Correlation(
            endpointGeneration = endpointGeneration,
            frame = context.frameNumber,
            worldEpoch = context.session.world.terrainEpoch,
            graphGeneration = context.renderer.pipeline.generation.number,
            shaderGeneration = context.shaderPipeline.selection().generation,
            terrainGeneration = chunks?.let { context.renderer.pipeline.terrainSelection().generation },
        )
    }

    private fun Correlation.toJson() = DebugJson.MAPPER.createObjectNode().apply {
        put("endpointGeneration", endpointGeneration)
        put("frame", frame)
        put("worldEpoch", worldEpoch)
        put("graphGeneration", graphGeneration)
        put("shaderGeneration", shaderGeneration)
        terrainGeneration?.let { put("terrainGeneration", it) }
    }

    internal fun requireExpected(expected: ExpectedCorrelation, actual: Correlation) {
        val mismatch = when {
            expected.frame != null && expected.frame != actual.frame -> "frame"
            expected.worldEpoch != null && expected.worldEpoch != actual.worldEpoch -> "worldEpoch"
            expected.graphGeneration != null && expected.graphGeneration != actual.graphGeneration -> "graphGeneration"
            expected.shaderGeneration != null && expected.shaderGeneration != actual.shaderGeneration -> "shaderGeneration"
            expected.terrainGeneration != null && expected.terrainGeneration != actual.terrainGeneration -> "terrainGeneration"
            else -> null
        }
        if (mismatch != null) {
            throw DebugOperationException("not_ready", "render query $mismatch changed before capture")
        }
    }

    private fun requireStable(context: RenderContext, before: Correlation) {
        val after = correlation(context, before.endpointGeneration)
        requireStable(before, after)
    }

    internal fun requireStable(before: Correlation, after: Correlation) {
        if (before != after) throw DebugOperationException("not_ready", "render generations changed during query capture")
    }

    private fun summary(
        context: RenderContext,
        chunks: ChunkRenderer?,
        shader: de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderPipelineRegistry.Selection,
    ) = DebugJson.MAPPER.createObjectNode().apply {
        put("renderState", context.state.name.lowercase())
        put("dimension", context.session.world.name?.toString())
        put("shaderOwner", shader.owner.value)
        put("shaderPack", shader.packName)
        put("shaderFingerprint", shader.fingerprint)
        put("framebufferWidth", context.window.size.x)
        put("framebufferHeight", context.window.size.y)
        val worldTarget = context.framebuffer.main
        val worldSize = scaledFramebufferSize(worldTarget.size, worldTarget.scale)
        put("worldFramebufferWidth", worldSize.x)
        put("worldFramebufferHeight", worldSize.y)
        put("worldFramebufferScale", worldTarget.scale)
        put("semanticCaptureCoordinates", "world_framebuffer_pixels")
        val view = context.session.world.view
        put("profileViewDistance", context.session.profiles.block.viewDistance)
        put("serverViewDistance", view.serverViewDistance)
        put("effectiveNativeViewDistance", view.viewDistance)
        put("serverViewDistanceAuthority", view.serverViewDistanceAuthority.name.lowercase())
        chunks?.visibility?.sectionPosition?.let { position ->
            putObject("visibilityCameraSection").put("x", position.x).put("y", position.y).put("z", position.z)
        }
    }

    private fun graph(context: RenderContext, rows: RowBudget) = DebugJson.MAPPER.createObjectNode().apply {
        val graph = context.renderer.pipeline.generation
        put("generation", graph.number)
        put("passCount", graph.passes.size)
        val values = putArray("passes")
        for (pass in graph.passes) {
            if (!rows.take()) break
            values.addObject().apply {
                putBounded("id", pass.id.value)
                putBounded("owner", pass.owner.value)
                put("view", pass.view.value)
                put("phase", pass.phase.name.lowercase())
                pass.semantic?.let { putBounded("semantic", it) }
                put("dependencyCount", pass.after.size)
            }
        }
        put("returnedPasses", values.size())
        put("truncatedPasses", graph.passes.size - values.size())
    }

    private fun shaders(
        plan: de.bixilon.minosoft.gui.rendering.shader.pipeline.ShaderPipelinePlan?,
        diagnostics: de.bixilon.minosoft.gui.rendering.shader.pipeline.WorldShaderPipelineDiagnostics,
        rows: RowBudget,
    ) = DebugJson.MAPPER.createObjectNode().apply {
        put("selectedProfile", diagnostics.selectedProfile)
        put("graphicsPrograms", plan?.programs?.size ?: 0)
        put("computePrograms", plan?.computePrograms?.size ?: 0)
        put("compiledScenePrograms", diagnostics.compiledScenePrograms)
        put("compiledShadowScenePrograms", diagnostics.compiledShadowScenePrograms)
        put("frameUniformUploads", diagnostics.frameUniformUploads)
        put("drawUniformUploads", diagnostics.drawUniformUploads)
        val available = (plan?.programs?.size ?: 0) + (plan?.computePrograms?.size ?: 0)
        val programs = putArray("programs")
        for (program in plan?.programs.orEmpty().sortedWith(compareBy(ShaderProgramSource::phase, ShaderProgramSource::name))) {
            if (!rows.take()) break
            programs.addObject().apply {
                putBounded("name", program.name)
                put("phase", program.phase.name.lowercase())
                put("stages", listOfNotNull(
                    "vertex",
                    "tessellation_control".takeIf { program.tessellationControl != null },
                    "tessellation_evaluation".takeIf { program.tessellationEvaluation != null },
                    "geometry".takeIf { program.geometry != null },
                    "fragment",
                ).joinToString(","))
                put("uniforms", program.uniforms.size)
                put("samplers", program.samplers.size)
            }
        }
        for (program in plan?.computePrograms.orEmpty().sortedWith(compareBy(IrisComputeProgramSource::phase, IrisComputeProgramSource::name))) {
            if (!rows.take()) break
            programs.addObject().apply {
                putBounded("name", program.name)
                put("phase", program.phase.name.lowercase())
                put("stages", "compute")
                put("uniforms", program.uniforms.size)
                put("samplers", program.samplers.size)
            }
        }
        put("returnedPrograms", programs.size())
        put("truncatedPrograms", available - programs.size())
    }

    private fun draws(
        diagnostics: de.bixilon.minosoft.gui.rendering.shader.pipeline.WorldShaderPipelineDiagnostics,
        rows: RowBudget,
    ) = DebugJson.MAPPER.createObjectNode().apply {
        put("cumulative", true)
        put("diagnosticTraceSampleRate", diagnostics.diagnosticTraceSampleRate)
        val sources = listOf(
            "terrain_bind" to diagnostics.selectedTerrainBinds,
            "scene_bind" to diagnostics.selectedSceneBinds,
            "scene_draw" to diagnostics.submittedSceneDraws,
            "scene_vertices" to diagnostics.submittedSceneVertices,
            "scene_rejected" to diagnostics.rejectedSceneBinds,
            "scene_fallback" to diagnostics.fallbackSceneBinds,
            "depth_snapshot" to diagnostics.depthSnapshots,
            "fullscreen_execution" to diagnostics.fullscreenProgramExecutions,
        )
        val total = sources.sumOf { it.second.size }
        val counters = putArray("counters")
        sourceLoop@ for ((kind, values) in sources) {
            for ((key, count) in values) {
                if (!rows.take()) break@sourceLoop
                counters.addObject().apply {
                    put("kind", kind)
                    putBounded("key", key)
                    put("count", count)
                }
            }
        }
        put("counterCount", total)
        put("returnedCounters", counters.size())
        put("truncatedCounters", total - counters.size())
    }

    private fun terrain(
        context: RenderContext,
        chunks: ChunkRenderer?,
        distant: DistantTerrainRenderer?,
    ) = DebugJson.MAPPER.createObjectNode().apply {
        if (chunks == null) {
            put("available", false)
            return@apply
        }
        put("available", true)
        val selection = context.renderer.pipeline.terrainSelection()
        put("generation", selection.generation)
        put("nearProvider", selection.identity.nearProviderId)
        put("nearProviderGeneration", selection.identity.nearProviderGeneration)
        put("distantProvider", selection.identity.distantProviderId)
        selection.identity.distantProviderGeneration?.let { put("distantProviderGeneration", it) }
        put("loadedNativeChunks", chunks.loaded.size)
        put("culledQueue", chunks.culledQueue.size)
        put("meshingQueue", chunks.meshingQueue.size)
        put("loadingQueue", chunks.loadingQueue.size)
        val visible = chunks.visibility.meshes
        put("visibleRevision", visible.revision)
        put("visibleSections", visible.sections.size)
        put("visibleConventionalMeshes", visible.meshes.sumOf { it.size })
        put("visibleBlockEntities", visible.entities.size)
        chunks.regionTerrain?.metrics()?.let { near ->
            putObject("nearSubmission").apply {
                put("activePages", near.activePages)
                put("pendingSubmissions", near.pendingSubmissionCount)
                put("pendingFences", near.pendingSubmissionFences)
                put("drawBatches", near.drawBatches)
                put("drawCommands", near.drawCommands)
                put("drawVertices", near.drawVertices)
            }
        }
        distant?.hierarchyDiagnostics()?.let { far ->
            putObject("distantSubmission").apply {
                put("configuredDistanceChunks", far.configuredRenderDistanceChunks)
                put("effectiveDistanceChunks", far.effectiveRenderDistanceChunks)
                put("indexedPages", far.indexedPages)
                put("queuedBuildPages", far.queuedBuildPages)
                put("pendingUploadPages", far.pendingUploadPages)
                put("mainSelectedPages", far.mainSelectedPages)
                put("mainMaskedPages", far.mainMaskedPages)
                put("drawBatches", far.drawBatches)
                put("drawCommands", far.drawCommands)
                put("drawVertices", far.drawVertices)
            }
        }
    }

    private fun coverage(
        chunks: ChunkRenderer?,
        distant: DistantTerrainRenderer?,
        position: SectionPosition?,
        rows: RowBudget,
    ) = DebugJson.MAPPER.createObjectNode().apply {
        if (chunks == null) {
            put("available", false)
            return@apply
        }
        put("available", true)
        val ownership = chunks.loaded.ownershipSnapshot()
        put("ownershipRevision", ownership.revision)
        put("readyNativeChunks", ownership.chunks.size)
        val lifecycle = ownership.lifecycle
        if (lifecycle != null) {
            put("worldEpoch", lifecycle.worldEpoch)
            put("coverageRevision", lifecycle.revision)
            put("lifecycleRevision", lifecycle.lifecycleRevision)
            put("providerGeneration", lifecycle.providerGeneration)
            val counts = putObject("states")
            lifecycle.cells.groupingBy { it.state.name.lowercase() }.eachCount().toSortedMap().forEach(counts::put)
            // Native surface coverage is chunk-wide and is encoded with y=0;
            // a section query therefore matches its x/z chunk instead of the
            // selected section y.
            val selectedCells = if (position == null) lifecycle.cells else lifecycle.cells.filter {
                it.page.x == position.x.toLong() && it.page.z == position.z.toLong()
            }
            val cells = putArray("cells")
            for (cell in selectedCells) {
                if (!rows.take()) break
                cells.add(cell.toJson())
            }
            put("cellCount", selectedCells.size)
            put("returnedCells", cells.size())
            put("truncatedCells", selectedCells.size - cells.size())
        }
        chunks.regionTerrain?.publicationDiagnostics()?.selection?.let { publication ->
            set<ObjectNode>("nearPublication", publication.toJson())
        }
        distant?.hierarchyDiagnostics()?.selectionPublication?.let { publication ->
            set<ObjectNode>("distantPublication", publication.toJson())
        }
        position?.let { selected ->
            set<ObjectNode>(
                "section",
                sectionEvidence(chunks, selected, selected.chunkPosition in ownership.chunks),
            )
        }
    }

    private fun sectionEvidence(chunks: ChunkRenderer, position: SectionPosition, readyNativeChunk: Boolean) =
        DebugJson.MAPPER.createObjectNode().apply {
            put("x", position.x)
            put("y", position.y)
            put("z", position.z)
            val mesh = chunks.loaded[position]
            val loaded = mesh != null
            val inDistance = chunks.visibility.isInViewDistance(position)
            val frustum = mesh?.let { chunks.visibility.contains(position, it.min, it.max) }
            val visibleCandidate = mesh?.let { candidate ->
                val visible = chunks.visibility.meshes
                if (visible.sections.any { it === candidate }) {
                    true
                } else {
                    var found = false
                    candidate.meshes.forEach { _, part ->
                        if (visible.meshes.any { meshes -> meshes.any { it === part } }) found = true
                    }
                    found
                }
            } ?: false
            put("loadedMesh", loaded)
            put("readyNativeChunk", readyNativeChunk)
            put("inViewDistance", inDistance)
            if (frustum == null) putNull("frustum") else put("frustum", frustum.name.lowercase())
            put("visibleCandidate", visibleCandidate)
            put("evidence", explainNativeVisibility(
                loaded,
                inDistance,
                frustum != null && frustum != FrustumResults.OUTSIDE,
                visibleCandidate,
            ).wireName)
            putNull("submitted")
            put("qualification", "visibility evidence does not prove an exact draw submission")
            put("evidenceGranularity", "conservative_boundary")
            putArray("combinedEvidenceCategories").add("absent_or_awaiting_upload").add("disconnected_or_occluded")
        }

    private fun TerrainCoverageCell.toJson() = DebugJson.MAPPER.createObjectNode().apply {
        put("x", page.x)
        put("y", page.y)
        put("z", page.z)
        put("detailLevel", page.detailLevel)
        put("state", state.name.lowercase())
        put("surfaceRelevant", surfaceRelevant)
        put("contributesCoverage", contributesCoverage)
        put("transitionAgeFrames", transitionAgeFrames)
        put("coverageAgeFrames", coverageAgeFrames)
    }

    private fun TerrainSelectionPublicationSnapshot.toJson() = DebugJson.MAPPER.createObjectNode().apply {
        put("generation", generation)
        put("retainedPages", retainedPageCount)
        putArray("views").also { values ->
            views.forEach { view ->
                values.addObject().apply {
                    put("view", view.view.value)
                    put("desiredPages", view.desiredPageCount)
                    put("activePages", view.activePageCount)
                    put("missingPages", view.missingPageCount)
                }
            }
        }
    }

    private fun selectSource(
        graphics: List<ShaderProgramSource>,
        compute: List<IrisComputeProgramSource>,
        program: String,
        stage: String,
    ): String {
        if (stage == "compute") {
            val selected = compute.singleOrNull { it.name == program }
                ?: invalid("unknown compute shader program: $program")
            return selected.source
        }
        val selected = graphics.singleOrNull { it.name == program }
            ?: invalid("unknown graphics shader program: $program")
        return when (stage) {
            "vertex" -> runtimeSource(selected.vertex, selected.inspectionVertex)
            "tessellation_control" -> selected.tessellationControl?.let {
                runtimeSource(it, selected.inspectionTessellationControl)
            }
            "tessellation_evaluation" -> selected.tessellationEvaluation?.let {
                runtimeSource(it, selected.inspectionTessellationEvaluation)
            }
            "geometry" -> selected.geometry?.let { runtimeSource(it, selected.inspectionGeometry) }
            "fragment" -> runtimeSource(selected.fragment, selected.inspectionFragment)
            else -> null
        } ?: invalid("shader program $program has no $stage stage")
    }

    private fun runtimeSource(raw: String, inspection: String?): String =
        if ("MINOSOFT_STATE_ABI_" in raw || "MINOSOFT_VERTEX_ABI_" in raw) raw else inspection ?: raw

    private fun parseExpected(value: JsonNode?): ExpectedCorrelation {
        if (value == null) return ExpectedCorrelation()
        requireObject(value, "expected")
        requireOnly(value, EXPECTED_FIELDS, "expected")
        fun field(name: String): Long? = value[name]?.let {
            if (!it.isIntegralNumber || !it.canConvertToLong() || it.asLong() < 0L) invalid("expected.$name must be a non-negative integer")
            it.asLong()
        }
        return ExpectedCorrelation(
            frame = field("frame"),
            worldEpoch = field("worldEpoch"),
            graphGeneration = field("graphGeneration"),
            shaderGeneration = field("shaderGeneration"),
            terrainGeneration = field("terrainGeneration"),
        )
    }

    private fun parsePosition(value: JsonNode?): SectionPosition? {
        if (value == null) return null
        requireObject(value, "section")
        requireOnly(value, setOf("x", "y", "z"), "section")
        fun coordinate(name: String): Int {
            val node = value.path(name)
            if (!node.isIntegralNumber || !node.canConvertToInt()) invalid("section.$name must be a 32-bit integer")
            return node.asInt()
        }
        return SectionPosition(coordinate("x"), coordinate("y"), coordinate("z"))
    }

    private fun boundedInt(value: JsonNode?, name: String, minimum: Int, maximum: Int, default: Int): Int {
        if (value == null) return default
        if (!value.isIntegralNumber || !value.canConvertToInt() || value.asInt() !in minimum..maximum) {
            invalid("$name must be an integer from $minimum through $maximum")
        }
        return value.asInt()
    }

    private fun requireObject(value: JsonNode, name: String) {
        if (!value.isObject) invalid("$name body must be an object")
    }

    private fun requireOnly(value: JsonNode, allowed: Set<String>, name: String) {
        val unknown = value.properties().map { it.key }.filterNot(allowed::contains)
        if (unknown.isNotEmpty()) invalid("$name contains unknown fields: ${unknown.sorted().joinToString()}")
    }

    internal fun requireInlineBudget(result: ObjectNode) {
        requireByteBudget(result, MAX_INLINE_BYTES, "render query")
    }

    private fun requireByteBudget(value: JsonNode, maximum: Int, label: String) {
        val bytes = DebugJson.MAPPER.writeValueAsBytes(value).size
        if (bytes > maximum) throw DebugOperationException(
            "limit_exceeded",
            "$label produced $bytes bytes; request fewer sections, fields or rows within the $maximum byte limit",
        )
    }

    internal fun projectData(data: ObjectNode, fields: List<String>): ObjectNode {
        val projected = DebugJson.MAPPER.createObjectNode()
        for (pointer in fields) {
            val segments = pointerSegments(pointer)
            var source: JsonNode = data
            var target = projected
            for ((index, segment) in segments.withIndex()) {
                if (!source.isObject || !source.has(segment)) {
                    invalid("render.query field does not identify an available object field: $pointer")
                }
                source = source.get(segment)
                if (index == segments.lastIndex) {
                    target.set<JsonNode>(segment, source.deepCopy())
                } else {
                    if (!source.isObject) invalid("render.query fields may traverse only objects: $pointer")
                    target = target.withObject(segment)
                }
            }
        }
        return projected
    }

    private fun parseFields(value: JsonNode?): List<String>? {
        if (value == null) return null
        if (!value.isArray || value.isEmpty || value.size() > MAX_FIELDS) {
            invalid("render.query fields must contain one to $MAX_FIELDS JSON pointers")
        }
        val fields = value.map { field ->
            if (!field.isTextual || field.asText().length > 512) invalid("render.query fields must be bounded strings")
            field.asText().also(::pointerSegments)
        }
        if (fields.distinct().size != fields.size) invalid("render.query fields must not contain duplicates")
        return fields
    }

    private fun pointerSegments(pointer: String): List<String> {
        if (!pointer.startsWith('/') || pointer.length < 2) invalid("render.query fields must be non-root JSON pointers")
        val segments = pointer.substring(1).split('/').map { encoded ->
            if (encoded.isEmpty() || INVALID_POINTER_ESCAPE.containsMatchIn(encoded)) invalid("invalid render.query JSON pointer: $pointer")
            encoded.replace("~1", "/").replace("~0", "~")
        }
        if (segments.size > 6 || segments.any { it.length > 128 }) invalid("render.query JSON pointer is too deep or wide: $pointer")
        return segments
    }

    private fun ObjectNode.putBounded(name: String, value: String) {
        put(name, value.take(MAX_ROW_TEXT))
        if (value.length > MAX_ROW_TEXT) put("${name}Truncated", true)
    }

    private class RowBudget(private val maximum: Int) {
        var used = 0
            private set
        var truncated = false
            private set

        fun take(): Boolean {
            if (used >= maximum) {
                truncated = true
                return false
            }
            used++
            return true
        }
    }

    private fun sha256(source: String): String = HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(source.toByteArray(StandardCharsets.UTF_8)),
    )

    private fun invalid(message: String): Nothing = throw DebugOperationException("invalid_request", message)

    private fun queryRequestSchema(): ObjectNode {
        val expected = expectedSchema()
        val section = objectSchema(
            false,
            mapOf("x" to typeSchema("integer"), "y" to typeSchema("integer"), "z" to typeSchema("integer")),
            setOf("x", "y", "z"),
        )
        val sectionNames = typeSchema("string").apply {
            putArray("enum").also { values -> Section.entries.forEach { values.add(it.wireName) } }
        }
        return objectSchema(
            false,
            mapOf(
                "sections" to typeSchema("array").apply {
                    set<ObjectNode>("items", sectionNames)
                    put("minItems", 1)
                    put("maxItems", Section.entries.size)
                },
                "maxRows" to typeSchema("integer").apply {
                    put("minimum", 1)
                    put("maximum", MAX_ROWS)
                },
                "expected" to expected,
                "section" to section,
                "fields" to typeSchema("array").apply {
                    set<ObjectNode>("items", typeSchema("string").apply { put("maxLength", 512) })
                    put("minItems", 1)
                    put("maxItems", MAX_FIELDS)
                },
            ),
        )
    }

    private fun shaderSourceRequestSchema(): ObjectNode {
        val stages = typeSchema("string").apply {
            putArray("enum").also { values -> SOURCE_STAGES.forEach(values::add) }
        }
        return objectSchema(
            false,
            mapOf(
                "program" to typeSchema("string").apply { put("maxLength", MAX_PROGRAM_NAME) },
                "stage" to stages,
                "startLine" to typeSchema("integer").apply { put("minimum", 1) },
                "lineCount" to typeSchema("integer").apply {
                    put("minimum", 0)
                    put("maximum", MAX_SOURCE_LINES)
                },
                "expected" to expectedSchema(),
            ),
            setOf("program", "stage"),
        )
    }

    private fun expectedSchema(): ObjectNode = objectSchema(
        false,
        EXPECTED_FIELDS.associateWith { typeSchema("integer").apply { put("minimum", 0) } },
    )

    private fun correlationSchema(): ObjectNode = objectSchema(
        false,
        mapOf(
            "endpointGeneration" to typeSchema("integer").apply { put("minimum", 0) },
            "frame" to typeSchema("integer").apply { put("minimum", 0) },
            "worldEpoch" to typeSchema("integer").apply { put("minimum", 0) },
            "graphGeneration" to typeSchema("integer").apply { put("minimum", 0) },
            "shaderGeneration" to typeSchema("integer").apply { put("minimum", 0) },
            "terrainGeneration" to typeSchema("integer").apply { put("minimum", 0) },
        ),
        setOf("endpointGeneration", "frame", "worldEpoch", "graphGeneration", "shaderGeneration"),
    )

    private fun queryResponseSchema(): ObjectNode = objectSchema(
        true,
        mapOf(
            "schemaVersion" to typeSchema("integer").apply {
                put("minimum", SCHEMA_VERSION)
                put("maximum", SCHEMA_VERSION)
            },
            "maxRows" to typeSchema("integer").apply {
                put("minimum", 1)
                put("maximum", MAX_ROWS)
            },
            "correlation" to correlationSchema(),
            "sections" to typeSchema("array").apply { set<ObjectNode>("items", typeSchema("string")) },
            "data" to openObjectSchema(),
            "rows" to typeSchema("integer").apply {
                put("minimum", 0)
                put("maximum", MAX_ROWS)
            },
            "rowsTruncated" to typeSchema("boolean"),
        ),
        setOf("schemaVersion", "maxRows", "correlation", "sections", "data", "rows", "rowsTruncated"),
    )

    private fun shaderSourceResponseSchema(): ObjectNode = objectSchema(
        true,
        mapOf(
            "schemaVersion" to typeSchema("integer").apply {
                put("minimum", SCHEMA_VERSION)
                put("maximum", SCHEMA_VERSION)
            },
            "program" to typeSchema("string").apply { put("maxLength", MAX_PROGRAM_NAME) },
            "stage" to typeSchema("string"),
            "sourceKind" to typeSchema("string"),
            "runtimeTextureSpecializationIncluded" to typeSchema("boolean"),
            "sha256" to typeSchema("string").apply { put("maxLength", 64) },
            "bytes" to typeSchema("integer").apply { put("minimum", 0) },
            "lineCount" to typeSchema("integer").apply { put("minimum", 0) },
            "returnedLines" to typeSchema("integer").apply {
                put("minimum", 0)
                put("maximum", MAX_SOURCE_LINES)
            },
            "correlation" to correlationSchema(),
        ),
        setOf(
            "schemaVersion", "program", "stage", "sourceKind", "runtimeTextureSpecializationIncluded",
            "sha256", "bytes", "lineCount", "returnedLines", "correlation",
        ),
    )

    private fun openObjectSchema(): ObjectNode = typeSchema("object").put("additionalProperties", true)

    private fun objectSchema(
        additionalProperties: Boolean,
        properties: Map<String, ObjectNode> = emptyMap(),
        required: Set<String> = emptySet(),
    ): ObjectNode = typeSchema("object").apply {
        putObject("properties").also { target ->
            properties.forEach { (name, schema) -> target.set<ObjectNode>(name, schema) }
        }
        putArray("required").also { target -> required.sorted().forEach(target::add) }
        put("additionalProperties", additionalProperties)
    }

    private fun typeSchema(type: String): ObjectNode = DebugJson.MAPPER.createObjectNode().put("type", type)

    private val INVALID_POINTER_ESCAPE = Regex("~(?:[^01]|$)")

}
