/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.gui.rendering.skeletal.gecko

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.util.json.Jackson
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.minosoft.gui.rendering.skeletal.baked.BakedSkeletalModel
import java.nio.file.Files
import java.nio.file.Path

internal data class GeckoCaptureView(
    val file: String,
    val label: String,
    val yaw: Int,
    val clip: String? = null,
    val seconds: Float = 0.0f,
    val authoredSeconds: Double? = null,
)
internal data class GeckoCaptureSampleProbe(val quad: Int, val x: Int, val y: Int, val native: FloatArray, val upstream: FloatArray)
internal data class GeckoCaptureNormalProbeSample(val view: String, val quad: Int, val referenceQuad: Int, val transform: Int, val local: FloatArray, val upstream: FloatArray, val inputNormal: FloatArray, val inputTransform: FloatArray, val inputUpstream: FloatArray, val mask: Int)

internal data class GeckoCandidateCaptureReportInput(
    val output: Path,
    val metadata: ObjectNode,
    val views: List<GeckoCaptureView>,
    val normalProbeSamples: List<GeckoCaptureNormalProbeSample>,
    val emptyCollapsedFrames: Set<String>,
    val smallProjectedFrames: Set<String>,
    val reference: JsonNode?,
    val scaleGeometryOnly: Boolean,
    val excludedScaleFrames: Set<String>,
    val genericLocalExperiment: Boolean,
    val scaleDepthExperiment: Boolean,
    val localPoints: Set<String>,
    val facingControls: Set<String>,
    val mirrorControl: GeckoInheritedMirrorControl.Result?,
    val glowReference: String?,
    val fireflyGlowModel: BakedSkeletalModel?,
    val probeView: String,
    val reorderedReferenceVsNative: Int?,
    val reorderedReferenceVsUpstream: Int?,
    val faceDifferences: Map<Int, Triple<Int, Int, Int>>,
    val transformNames: Map<Int, String>,
    val sampleProbes: List<GeckoCaptureSampleProbe>,
    val partialScaleReference: Boolean,
)

internal object GeckoCandidateCaptureReportWriter {
    private const val SIZE = 256

    fun write(input: GeckoCandidateCaptureReportInput) {
        val output = input.output
        val metadata = input.metadata
        val views = input.views
        val normalProbeSamples = input.normalProbeSamples
        val emptyCollapsedFrames = input.emptyCollapsedFrames
        val smallProjectedFrames = input.smallProjectedFrames
        val reference = input.reference
        val scaleGeometryOnly = input.scaleGeometryOnly
        val excludedScaleFrames = input.excludedScaleFrames
        val genericLocalExperiment = input.genericLocalExperiment
        val scaleDepthExperiment = input.scaleDepthExperiment
        val localPoints = input.localPoints
        val facingControls = input.facingControls
        val mirrorControl = input.mirrorControl
        val glowReference = input.glowReference
        val fireflyGlowModel = input.fireflyGlowModel
        val probeView = input.probeView
        val reorderedReferenceVsNative = input.reorderedReferenceVsNative
        val reorderedReferenceVsUpstream = input.reorderedReferenceVsUpstream
        val faceDifferences = input.faceDifferences
        val transformNames = input.transformNames
        val sampleProbes = input.sampleProbes
        val partialScaleReference = input.partialScaleReference
                    Files.writeString(output.resolve("manifest.json"), Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(metadata) + "\n")
                    fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
                    if (normalProbeSamples.isNotEmpty()) {
                        val normalRows = normalProbeSamples.filter { it.local[3] != it.upstream[3] }.joinToString("") { sample ->
                            "<tr><td>${escape(sample.view)}</td><td>${sample.quad}</td><td>${sample.referenceQuad}</td><td>${sample.local.joinToString(", ")}</td><td>${sample.upstream.joinToString(", ")}</td></tr>"
                        }
                        Files.writeString(output.resolve("normal-probes.html"), """<!doctype html><meta charset="utf-8"><title>GPU normal and shade probes</title><style>body{font:16px system-ui;background:#1b2028;color:white}td,th{padding:.5rem;text-align:left}</style><h1>GPU normal and shade probes</h1><p>Matched quads in the selected diagnostic views. Each value is normal x, y, z and directional shade from the production shader functions. Rows with equal shade are omitted; the manifest retains all samples.</p><table><thead><tr><th>View</th><th>Native quad</th><th>Reference quad</th><th>Native</th><th>Reference</th></tr></thead><tbody>$normalRows</tbody></table><p><a href="index.html">Return to views</a></p>""")
                    }
                    val cards = views.joinToString("\n") { view ->
                        val note = when (view.file) {
                            in emptyCollapsedFrames -> " · collapsed to zero area"
                            in smallProjectedFrames -> " · subpixel or very small projection"
                            else -> ""
                        }
                        "<figure><img src=\"${view.file}\" alt=\"Minosoft ${escape(view.label)}\"><figcaption>Minosoft · ${escape(view.label)}$note</figcaption></figure>" +
                            (if (reference != null) "<figure><img src=\"upstream-${view.file}\" alt=\"GeckoLib ${escape(view.label)}\"><figcaption>GeckoLib vertices · ${escape(view.label)}${if (scaleGeometryOnly && view.file in excludedScaleFrames) " · reference normals replaced; unshaded" else if (scaleGeometryOnly) " · unshaded" else ""}</figcaption></figure>" else "") +
                            (if (genericLocalExperiment) "<figure><img src=\"native-local-order-${view.file}\" alt=\"Experimental local geometry\"><figcaption>Experimental local geometry</figcaption></figure>" else "") +
                            (if (scaleDepthExperiment) "<figure><img src=\"native-local-order-${view.file}\" alt=\"Native local geometry replay ${escape(view.label)}\"><figcaption>Experimental native local geometry · ${metadata["nativeLocalOrderDifferentPixels"][view.file].asInt()} pixels differ from reference-vertex replay</figcaption></figure>" else "") +
                            (if (scaleDepthExperiment) GeckoCandidateCaptureDiagnostics.magnifiedScaleCard(view.file, metadata) else "") +
                            (if (view.file in localPoints) "<figure><img src=\"cpu-local-${view.file}\" alt=\"CPU local positions ${escape(view.label)}\"><figcaption>CPU local positions, upstream UVs and normals · ${escape(view.label)}</figcaption></figure>" else "") +
                            (if (view.file in facingControls) "<figure><img src=\"facing-control-${view.file}\" alt=\"Separated facing control ${escape(view.label)}\"><figcaption>Separated facing control · ${metadata["facingControlDifferentPixels"][view.file].asInt()} pixels differ from reference</figcaption></figure>" else "") +
                            (if (mirrorControl != null) "<figure><img src=\"mirror-control-${view.file}\" alt=\"Explicit cube mirror control ${escape(view.label)}\"><figcaption>Explicit cube-mirror control · ${metadata["mirrorControl"]["differentPixels"][view.file].asInt()} pixels differ from native</figcaption></figure>" else "") +
                            (if (glowReference != null) "<figure><img src=\"glow-native-${view.file}\" alt=\"Minosoft base and glow ${escape(view.label)}\"><figcaption>Minosoft base and glow · ${escape(view.label)}</figcaption></figure><figure><img src=\"glow-upstream-${view.file}\" alt=\"GeckoLib base and glow ${escape(view.label)}\"><figcaption>GeckoLib base and glow · ${escape(view.label)}</figcaption></figure><figure><img src=\"glow-base-only-${view.file}\" alt=\"Base without glow ${escape(view.label)}\"><figcaption>Base without glow · ${metadata["glowVisiblePixels"][view.file].asInt()} glow pixels</figcaption></figure>" else "") +
                            (if (fireflyGlowModel != null) "<figure><img src=\"firefly-unlit-${view.file}\" alt=\"Firefly unlit ${escape(view.label)}\"><figcaption>Native cutout layer · ${escape(view.label)}</figcaption></figure><figure><img src=\"firefly-lit-${view.file}\" alt=\"Firefly lit ${escape(view.label)}\"><figcaption>Native additive layer · ${metadata["fireflyLayerDifferentPixels"][view.file].asInt()} pixels differ from cutout</figcaption></figure>" else "") +
                            (if (fireflyGlowModel != null) "<figure><img src=\"firefly-feature-unlit-${view.file}\" alt=\"Feature firefly unlit ${escape(view.label)}\"><figcaption>Entity feature cutout · ${metadata["fireflyFeatureDifferentPixels"][view.file]["unlit"].asInt()} pixels differ from control</figcaption></figure><figure><img src=\"firefly-feature-lit-${view.file}\" alt=\"Feature firefly lit ${escape(view.label)}\"><figcaption>Entity feature eyes · ${metadata["fireflyFeatureDifferentPixels"][view.file]["lit"].asInt()} pixels differ from control</figcaption></figure>" else "") +
                            (if (fireflyGlowModel != null) "<figure><img src=\"firefly-minecraft-eyes-${view.file}\" alt=\"Minecraft eyes fragment ${escape(view.label)}\"><figcaption>GeckoLib vertices and Minecraft eyes fragment · ${metadata["fireflyMinecraftEyesDifferentPixels"][view.file].asInt()} pixels differ from feature</figcaption></figure>" else "") +
                            (if (fireflyGlowModel != null) "<figure><img src=\"firefly-upstream-native-eyes-${view.file}\" alt=\"Native shader on GeckoLib eyes vertices ${escape(view.label)}\"><figcaption>GeckoLib vertices and native eyes shader · ${metadata["fireflyMinecraftVsUpstreamNativeEyesPixels"][view.file].asInt()} pixels differ from Minecraft fragment</figcaption></figure>" else "") +
                            (if (fireflyGlowModel != null) "<figure><img src=\"firefly-reversed-eyes-${view.file}\" alt=\"Reversed winding control ${escape(view.label)}\"><figcaption>Reversed winding control · ${metadata["fireflyMinecraftVsReversedEyesPixels"][view.file].asInt()} pixels differ from Minecraft fragment</figcaption></figure>" else "") +
                            (if (fireflyGlowModel != null) "<figure><img src=\"firefly-minecraft-no-cull-${view.file}\" alt=\"Minecraft eyes without culling ${escape(view.label)}\"><figcaption>No-cull diagnostic · ${metadata["fireflyMinecraftControls"][view.file]["noCullVsBase"].asInt()} pixels differ from base</figcaption></figure><figure><img src=\"firefly-minecraft-no-depth-${view.file}\" alt=\"Minecraft eyes without depth test ${escape(view.label)}\"><figcaption>No-depth diagnostic · ${metadata["fireflyMinecraftControls"][view.file]["noDepthVsBase"].asInt()} pixels differ from base</figcaption></figure>" else "") +
                            (if (fireflyGlowModel != null) "<figure><img src=\"firefly-same-shader-base-${view.file}\" alt=\"Same-program base ${escape(view.label)}\"><figcaption>Same-program unshaded cutout base</figcaption></figure><figure><img src=\"firefly-same-shader-eyes-${view.file}\" alt=\"Same-program eyes ${escape(view.label)}\"><figcaption>Same-program eyes · ${metadata["fireflyMinecraftControls"][view.file]["sameShaderEyesVsBase"].asInt()} pixels differ from base</figcaption></figure>" else "") +
                            (if (fireflyGlowModel != null) "<figure><img src=\"firefly-unshaded-local-${view.file}\" alt=\"Unshaded native base ${escape(view.label)}\"><figcaption>Unshaded native base · ${metadata["fireflyUnshadedBaseDifferentPixels"][view.file].asInt()} pixels differ from upstream</figcaption></figure><figure><img src=\"firefly-unshaded-upstream-${view.file}\" alt=\"Unshaded upstream base ${escape(view.label)}\"><figcaption>Unshaded upstream base</figcaption></figure>" else "") +
                            (if (view.file == probeView && reorderedReferenceVsNative != null) "<figure><img src=\"reference-native-order.png\" alt=\"Reference vertices in native face order\"><figcaption>Reference vertices in native face order · $reorderedReferenceVsNative pixels differ from native, $reorderedReferenceVsUpstream from reference order</figcaption></figure>" else "")
                    }
                    val isolatedCards = faceDifferences.entries.joinToString("\n") { (index, data) ->
                        val label = "quad $index (${escape(transformNames.getValue(data.second))}): ${data.third} differing pixels"
                        "<figure><img src=\"isolated-native-$index.png\" alt=\"Minosoft $label\"><figcaption>Minosoft · $label</figcaption></figure>" +
                            "<figure><img src=\"isolated-upstream-$index.png\" alt=\"GeckoLib $label\"><figcaption>GeckoLib · $label</figcaption></figure>"
                    }
                    fun formatProbe(values: FloatArray) = if (values[3] == 0f) "not rasterized" else "u=${"%.9f".format(java.util.Locale.ROOT, values[0])}, v=${"%.9f".format(java.util.Locale.ROOT, values[1])}, alpha=${"%.4f".format(java.util.Locale.ROOT, values[2])}"
                    val probeRows = sampleProbes.joinToString("") { sample ->
                        "<tr><td>${sample.quad}</td><td>${sample.x}, ${sample.y}</td><td>${formatProbe(sample.native)}</td><td>${formatProbe(sample.upstream)}</td></tr>"
                    }
                    Files.writeString(output.resolve("index.html"), """<!doctype html><html lang="en"><meta charset="utf-8"><title>Candidate native shader views</title><style>body{font:16px system-ui;background:#1b2028;color:white}main{display:flex;flex-wrap:wrap}img{width:384px;image-rendering:pixelated;background:#26303b}figure{margin:1rem}td,th{padding:.5rem;text-align:left}</style><h1>Candidate native shader views</h1>${if (scaleDepthExperiment) "<p>Experimental full-viewport and reconstructed GUI-depth shader: not production rendering or visual parity evidence.</p>" else ""}${if (scaleGeometryOnly) "<p>Unshaded geometry diagnostic: all poses are shown. The ${excludedScaleFrames.size} poses with extreme or non-finite reference normals use zero replacement normals; lighting is disabled for both images. This is not normal or lighting parity, strict visual parity, or a Minecraft framebuffer.</p>" else if (partialScaleReference) "<p>Partial diagnostic: ${excludedScaleFrames.size} reference frames with extreme or non-finite normals are excluded. This cannot serve as strict visual parity evidence.</p>" else ""}<p>Neutral and sampled animation poses with a static base texture. Firefly layer views use the retained glow texture, controlled lighting and the native shader. Feature views activate the Naturalist adapter and update a proxy entity through the production feature. The model and layer map are baked by Minosoft's content loader. The Minecraft eyes view uses the pinned fragment on captured GeckoLib vertices with controlled white vertex color and identity fog; the base uses Minosoft's shader. The same-program depth control uses the eyes program for both passes, with an unshaded test-only cutout branch for the base. These are not Minecraft game-framebuffer captures. Where shown, GeckoLib vertices and normals use the same native shader, camera and texture as Minosoft; the upstream animation processor's startup epoch is aligned. These are diagnostic images, not a Minecraft framebuffer or artistic approval.</p>${if (localPoints.isNotEmpty()) "<p>CPU-local controls substitute nearest CPU-transformed Minosoft positions into upstream quads while retaining upstream UVs and normals. This isolates position-transform/rasterization effects; it is not the production rendering path.</p>" else ""}${if (facingControls.isNotEmpty()) "<p>The separated facing control applies view yaw separately to the standing turn already baked into the mesh. It reproduces the previous native arithmetic as a diagnostic negative control and does not override the production gate.</p>" else ""}${if (mirrorControl != null) "<p>The explicit cube-mirror control sets omitted cube mirror flags under mirrored bones in a derived geometry. It is a diagnostic alternative, not an export edit, target approval, or a Minecraft framebuffer.</p>" else ""}<p>${if (emptyCollapsedFrames.isNotEmpty()) "${emptyCollapsedFrames.size} sampled poses have no visible pixels because all cube faces collapse to zero area; see the manifest." else ""} ${if (smallProjectedFrames.isNotEmpty()) "${smallProjectedFrames.size} sampled poses project to at most a few pixels; see the manifest." else ""}</p><p><a href="manifest.json">Capture manifest</a>${if (normalProbeSamples.isNotEmpty()) " · <a href=\"normal-probes.html\">GPU normal and shade probes</a>" else ""}</p><main>$cards</main>${if (isolatedCards.isNotEmpty()) "<h2>Isolated face differences for $probeView</h2><p>Each matched face is drawn alone with the same camera and shader; ${if (scaleDepthExperiment) "all faces are shown for this experiment" else "only differing faces are shown"}.</p><main>$isolatedCards</main><h3>Floating-point fragment probes</h3><p>UV coordinates are in the physical texture-array page (${metadata["probeTextureArrayWidth"].asInt()} × ${metadata["probeTextureArrayHeight"].asInt()} pixels); alpha is sampled before cutoff. The probe disables discard to show both samples.</p><table><thead><tr><th>Native quad</th><th>Pixel</th><th>Minosoft</th><th>GeckoLib vertices</th></tr></thead><tbody>$probeRows</tbody></table>" else ""}</html>""")
                    if (fireflyGlowModel != null) {
                        val page = output.resolve("index.html")
                        val extra = "<h2>Naturalist feature using the entity normal stream</h2><p>Actual native feature and material passes, with the pinned firefly textures. These are not Minecraft framebuffer captures.</p><main><figure><img src=\"naturalist-entity-stream-unlit.png\" alt=\"Unlit firefly stream\"><figcaption>Unlit layer</figcaption></figure><figure><img src=\"naturalist-entity-stream-lit.png\" alt=\"Lit firefly stream\"><figcaption>Lit eyes layer</figcaption></figure></main>"
                        Files.writeString(page, Files.readString(page).replace("</html>", extra + "</html>"))
                    }
    }
}
