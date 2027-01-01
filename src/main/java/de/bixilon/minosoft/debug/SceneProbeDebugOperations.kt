/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.debug

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.minosoft.data.world.positions.SectionPosition
import de.bixilon.minosoft.gui.rendering.RenderContext
import de.bixilon.minosoft.gui.rendering.chunk.ChunkRenderer
import de.bixilon.minosoft.gui.rendering.probe.*
import de.bixilon.minosoft.gui.rendering.system.opengl.OpenGlRenderSystem
import de.bixilon.minosoft.gui.rendering.system.base.buffer.frame.scaledFramebufferSize
import de.bixilon.minosoft.terrain.model.identity.TerrainDomain
import de.bixilon.minosoft.terrain.model.identity.TerrainPageKey
import de.bixilon.minosoft.gui.rendering.system.opengl.probe.OpenGlSceneProbeEngine
import java.util.IdentityHashMap
import java.util.UUID
import kotlin.math.floor

/** Connection-owned GPU cache. All state and GPU work stay on the render thread. */
object SceneProbeDebugOperations {
    private class Owned(val token: String, val connection: String, val session: TerrainSceneProbeSession, val worldEpoch: Long) {
        var disconnect: AutoCloseable? = null
    }
    private val sessions = java.util.Collections.synchronizedMap(IdentityHashMap<RenderContext, Owned>())
    private val emptySchema = DebugJson.MAPPER.createObjectNode().put("type", "object")
    private fun requestSchema(begin: Boolean, end: Boolean) = DebugJson.MAPPER.createObjectNode().apply {
        put("type", "object"); put("additionalProperties", false)
        val fields = putObject("properties")
        if (begin) fields.putObject("sectionRadius").put("type", "integer").put("minimum", 0).put("maximum", 1)
        else {
            fields.putObject("token").put("type", "string").put("minLength", 1).put("maxLength", 64)
            putArray("required").add("token")
            if (!end) fields.putObject("statusOnly").put("type", "boolean")
        }
    }
    private fun descriptor(summary: String, mutation: Boolean, restoration: Boolean = false): DebugOperationDescriptor =
        DebugOperationDescriptor.builder(summary)
            .role(DebugOperationDescriptor.Role.CLIENT).ownerThread(DebugOperationDescriptor.OwnerThread.CLIENT_RENDER)
            .effect(if (mutation) DebugOperationDescriptor.Effect.MUTATION else DebugOperationDescriptor.Effect.READ_ONLY)
            .requestSchema(requestSchema(restoration, mutation && !restoration)).responseSchema(emptySchema)
            .restoration(if (restoration) DebugOperationDescriptor.Restoration.relatedOperation("render.scene-probe.end", "token")
                else DebugOperationDescriptor.Restoration.none())
            .attachment(DebugOperationDescriptor.Attachment.none()).build()

    fun register(registry: DebugOperationRegistry, dispatch: ((RenderContext) -> DebugOperationResult) -> java.util.concurrent.CompletionStage<DebugOperationResult>) {
        registry.register("client", "render.scene-probe.begin", descriptor("Arm a bounded terrain upload tap and rebuild at most 27 loaded sections.", true, true)) { request, body ->
            dispatch { begin(it, request, body) }
        }
        registry.register("client", "render.scene-probe.sample", descriptor("Compare independent loaded-world cubes with cached GPU rays and diagnostic raster replay.", false)) { request, body ->
            dispatch { sample(it, request, body) }
        }
        registry.register("client", "render.scene-probe.end", descriptor("Release this connection's scene probe cache and GPU resources.", true)) { request, body ->
            dispatch {
                requireFields(body, setOf("token"))
                val owned = owned(it, request, body)
                close(it, owned)
                DebugOperationResult.json(DebugJson.MAPPER.createObjectNode().put("closed", true))
            }
        }
    }

    private fun begin(context: RenderContext, request: DebugRequestContext, body: JsonNode): DebugOperationResult {
        requireFields(body, setOf("sectionRadius"))
        check(sessions[context] == null) { "A scene probe already owns this context" }
        val radiusNode = body["sectionRadius"]
        require(radiusNode == null || radiusNode.isIntegralNumber && radiusNode.canConvertToInt())
        val radius = radiusNode?.intValue() ?: 1
        require(radius in 0..1)
        val system = context.system as? OpenGlRenderSystem ?: error("Scene probes require an OpenGL backend")
        val chunks = context.renderer[ChunkRenderer] ?: error("Near terrain renderer unavailable")
        check(chunks.regionTerrain != null) { "Scene probes require the region terrain publication path" }
        val eye = context.camera.view.view.eyePosition
        val sx = floor(eye.x / 16).toInt(); val sy = floor(eye.y / 16).toInt(); val sz = floor(eye.z / 16).toInt()
        val sections = buildList {
            for (x in sx-radius..sx+radius) for (y in sy-radius..sy+radius) for (z in sz-radius..sz+radius) {
                val position = SectionPosition(x,y,z)
                context.session.world.chunks[position.chunkPosition]?.sections?.get(y)?.let(::add)
            }
        }
        val epoch = context.session.world.terrainEpoch
        val pages = sections.map { TerrainPageKey(TerrainDomain.NEAR, 0, it.chunk.position.x.toLong(), it.height.toLong(), it.chunk.position.z.toLong(), epoch) }.toSet()
        require(pages.isNotEmpty()) { "No loaded sections at the camera" }
        val expectedPublications = pages.filter { page -> chunks.loaded[SectionPosition(page.x.toInt(),page.y.toInt(),page.z.toInt())]
            ?.let { it.terrainMaterials.isNotEmpty() && it in chunks.visibility.meshes.sections } == true }.toSet()
        val engine = OpenGlSceneProbeEngine(system.resources)
        val session = try { TerrainSceneProbeSession(context, pages, engine, expectedPublications) } catch (failure: Throwable) { engine.close(); throw failure }
        val owned = Owned(UUID.randomUUID().toString(), request.connectionId(), session, epoch)
        sessions[context] = owned
        try {
            owned.disconnect = request.onConnectionClose { context.queue += { if (sessions[context] === owned) close(context, owned) } }
            sections.forEach(chunks::invalidate)
            return DebugOperationResult.json(DebugJson.MAPPER.createObjectNode().put("token", owned.token)
                .put("sectionsRequested", pages.size).put("scope", "near terrain geometry replay; alpha texture semantics unqualified"))
        } catch (failure: Throwable) { close(context, owned); throw failure }
    }

    private fun sample(context: RenderContext, request: DebugRequestContext, body: JsonNode): DebugOperationResult {
        requireFields(body, setOf("token", "statusOnly"))
        require(body["statusOnly"] == null || body["statusOnly"].isBoolean)
        val owned = owned(context, request, body)
        check(owned.worldEpoch == context.session.world.terrainEpoch) { "Scene probe world epoch changed; close and begin again" }
        val session = owned.session
        val response = DebugJson.MAPPER.createObjectNode().apply {
            put("schema", 1); put("frame", context.frameNumber); put("worldEpoch", owned.worldEpoch)
            put("endpointGeneration", request.endpoint().generation)
            put("graphGeneration", context.renderer.pipeline.generation.number)
            put("shaderGeneration", context.shaderPipeline.selection().generation)
            put("token", owned.token); put("pendingPages", session.pendingPages())
            put("unobservedPages", session.pages.count { it !in session.observedPages() })
            put("rejectedPages", session.failures().size); put("fullAcceptance", "INCOMPLETE")
            set<JsonNode>("cache", DebugJson.MAPPER.valueToTree(session.engine.metrics()))
            put("naturalShaderPixels", "NOT_CAPTURED_BY_REPLAY")
        }
        if (body.path("statusOnly").asBoolean(false)) return DebugOperationResult.json(response)
        response.set<JsonNode>("meshes", DebugJson.MAPPER.valueToTree(session.meshes()))
        response.set<JsonNode>("cacheFailures", DebugJson.MAPPER.valueToTree(session.failures().map { it.key.toString() to it.value }))
        val origin = context.camera.offset.offset
        val eye = context.camera.view.view.eyePosition
        val localEye = ProbeVector((eye.x-origin.x).toFloat(), (eye.y-origin.y).toFloat(), (eye.z-origin.z).toFloat())
        val matrix = context.camera.matrix.viewProjectionMatrix._0.array.copyOf()
        val camera = ProbeCamera(matrix, localEye, 64, 64)
        val pixels = List(64) { (it % 8 * 8 + 4) to (it / 8 * 8 + 4) }
        val rays = pixels.map { camera.ray(it.first, it.second, ProbeDomain.OPAQUE).let { ray -> ray.copy(far = maxOf(ray.near + .001f, minOf(ray.far, 64f))) } }
        val expected = context.session.world.lock.acquired { rays.map { SceneProbeWorldOracle.trace(context, it) } }
        val translations = session.translations()
        val cast = session.engine.cast(rays, translations)
        val raster = session.engine.raster(64, 64, matrix, localEye, ProbeDomain.OPAQUE, translations)
        val rows = response.putArray("samples")
        for (index in rays.indices) {
            val (x,y) = pixels[index]
            val prediction = expected[index]
            val actual = raster[y * 64 + x]
            val page = if (prediction.x != null && prediction.y != null && prediction.z != null) TerrainPageKey(
                TerrainDomain.NEAR, 0, Math.floorDiv(prediction.x,16).toLong(), Math.floorDiv(prediction.y,16).toLong(),
                Math.floorDiv(prediction.z,16).toLong(), owned.worldEpoch) else null
            val qualified = prediction.status == "QUALIFIED_CUBE" && page in session.observedPages() && session.pendingPages() == 0 && session.failures().isEmpty()
            val failures = arrayListOf<String>()
            if (qualified) {
                val distance = requireNotNull(prediction.hit).distance
                if (cast[index].hit == null || kotlin.math.abs(cast[index].hit!!.distance - distance) > .05f) failures.add("WORLD_TO_GPU_GEOMETRY")
                if (actual.hit == null || kotlin.math.abs(camera.distance(x,y, requireNotNull(actual.windowDepth)) - distance) > .05f) failures.add("WORLD_TO_RASTER_DEPTH")
            }
            rows.addObject().apply {
                put("x", x); put("y", y); put("status", if (!qualified) "INCOMPLETE" else if (failures.isEmpty()) "PASS" else "FAIL")
                set<JsonNode>("expectedWorld", DebugJson.MAPPER.valueToTree(prediction))
                set<JsonNode>("gpuRay", DebugJson.MAPPER.valueToTree(cast[index]))
                set<JsonNode>("gpuRaster", DebugJson.MAPPER.valueToTree(actual))
                set<JsonNode>("failures", DebugJson.MAPPER.valueToTree(failures))
                val expectedMesh = page?.let { key -> context.renderer[ChunkRenderer]?.loaded?.get(SectionPosition(key.x.toInt(),key.y.toInt(),key.z.toInt())) }
                putObject("stages").apply {
                    put("worldExpected", prediction.hit != null)
                    prediction.assetResolved?.let { put("assetResolved", it) }
                    put("meshBuilt", expectedMesh != null)
                    put("uploaded", expectedMesh?.regionBacked == true)
                    put("selected", context.renderer[ChunkRenderer]?.visibility?.meshes?.sections?.contains(expectedMesh) == true)
                    put("physicalProductionDraw", "NOT_OBSERVED_PER_OBJECT")
                }
                put("drawEvidence", "DIAGNOSTIC_REPLAY")
            }
        }
        response.putArray("viewProjectionColumnMajor").also { a -> matrix.forEach { a.add(it) } }
        val viewport = scaledFramebufferSize(context.framebuffer.main.size, context.framebuffer.main.scale)
        response.put("sourceWorldWidth", viewport.x); response.put("sourceWorldHeight", viewport.y)
        return DebugOperationResult.json(response)
    }

    internal fun supportsNativeCapture(context: RenderContext, semantic: de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureSemantic): Boolean =
        context.shaderPipeline.plan() == null && context.system is OpenGlRenderSystem &&
            semantic == de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureSemantic.PRE_HAND_DEPTH

    internal fun captureEvidence(
        owner: Any,
        region: de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureRegion,
        semantic: de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureSemantic,
    ): SceneProbeCaptureEvidence? {
        val context = owner as? RenderContext ?: return null
        if (sessions[context] == null) return null
        if (semantic != de.bixilon.minosoft.gui.rendering.util.ScheduledCaptureSemantic.PRE_HAND_DEPTH) return null
        val worldSize = scaledFramebufferSize(context.framebuffer.main.size, context.framebuffer.main.scale)
        val matrix = context.camera.matrix.viewProjectionMatrix._0.array.copyOf()
        val origin = context.camera.offset.offset
        val eye = context.camera.view.view.eyePosition
        val localEye = ProbeVector((eye.x-origin.x).toFloat(), (eye.y-origin.y).toFloat(), (eye.z-origin.z).toFloat())
        val camera = ProbeCamera(matrix, localEye, worldSize.x, worldSize.y)
        val nativeDepth = context.shaderPipeline.plan() == null
        val samples = context.session.world.lock.acquired {
            ProbeDepthSampling.indices(region.width, region.height).map { index ->
                val x = index % region.width; val y = region.height - 1 - index / region.width
                val expected = if (nativeDepth) SceneProbeWorldOracle.trace(context,
                    camera.ray(region.x+x, worldSize.y-1-region.y-y, ProbeDomain.OPAQUE))
                    else SceneProbeWorldOracle.Result("UNQUALIFIED_SHADER_DEPTH_DOMAIN")
                SceneProbeExpectedPixel(x, y, expected.status, expected.hit?.distance, expected.hit?.normal, expected.block, expected.assetResolved)
            }
        }
        return SceneProbeCaptureEvidence(if (nativeDepth) "native_shared_pre_hand" else "UNQUALIFIED_SHADER_DEPTH_DOMAIN",
            worldSize.x, worldSize.y, matrix.toList(), localEye, samples)
    }

    private fun owned(context: RenderContext, request: DebugRequestContext, body: JsonNode): Owned {
        val token = body.path("token").takeIf { it.isTextual && it.textValue().length <= 64 }?.textValue()
        val owned = checkNotNull(sessions[context]) { "No active scene probe" }
        require(token == owned.token && owned.connection == request.connectionId()) { "Scene probe ownership mismatch" }
        return owned
    }
    fun closeAll(context: RenderContext) { sessions[context]?.let { close(context, it) } }
    private fun close(context: RenderContext, owned: Owned) {
        if (sessions[context] !== owned) return
        sessions.remove(context)
        try { owned.disconnect?.close() } finally { owned.session.close() }
    }
    private fun requireFields(body: JsonNode, allowed: Set<String>) {
        require(body.isObject && body.fieldNames().asSequence().all { it in allowed }) { "Unsupported scene probe fields" }
    }
}
