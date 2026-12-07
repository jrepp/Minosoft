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

import de.bixilon.minosoft.util.json.Jackson
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import javax.imageio.ImageIO

/** Strict diagnostic pixel comparison; this is not a Minecraft framebuffer test. */
class GeckoCandidateVisualParityTest {
    @Test
    fun `candidate paired diagnostic images match pixel for pixel`() {
        val candidate = Path.of(System.getProperty("gecko.candidate") ?: throw SkipException("No candidate supplied"))
        val directory = Path.of(requireNotNull(System.getProperty("gecko.candidateRenderOutput")))
        val metadataPath = directory.resolve("manifest.json")
        if (!Files.isRegularFile(metadataPath)) throw SkipException("Candidate render bundle is unavailable")
        val metadata = Jackson.MAPPER.readTree(read(metadataPath))
        require(!metadata.has("experimentalPartialReferenceExcluded")) { "Partial reference capture cannot serve as candidate visual parity evidence" }
        require(!metadata.has("experimentalScaleGeometryOnly")) { "Unshaded geometry diagnostic cannot serve as candidate visual parity evidence" }
        require(!metadata.has("experimentalLadderCamera")) { "Borrowed fixture camera cannot serve as candidate visual parity evidence" }
        require(!metadata.has("experimentalGameDepth")) { "Experimental game-depth shader cannot serve as native visual parity evidence" }
        require(!metadata.has("experimentalFullViewport")) { "Experimental full viewport cannot serve as native visual parity evidence" }
        require(!metadata.has("experimentalWaveUvProbe")) { "Experimental wave UV probe cannot serve as native visual parity evidence" }
        val referenceHash = metadata["referenceVerticesSha256"]?.asText()
            ?: throw SkipException("Upstream candidate vertex capture is unavailable")
        val candidateManifest = read(candidate.resolve("manifest.json"))
        require(metadata["schema"]?.asInt() == 1 && metadata["candidateManifestSha256"]?.asText() == hash(candidateManifest)) {
            "Candidate visual bundle does not match the supplied manifest"
        }
        val manifest = Jackson.MAPPER.readTree(candidateManifest)
        val textures = manifest["textures"]
        require(manifest["schema"]?.asInt() == 1 && textures?.isArray == true && textures.size() == 1)
        val texture = textures[0]["path"]?.asText() ?: error("Missing candidate texture path")
        require(Regex("textures/texture-[0-9]{2}\\.png").matches(texture)) { "Invalid candidate texture path" }
        val naturalistModel = when (System.getProperty("gecko.naturalistFixture")) { "true" -> "firefly"; "alligator" -> "alligator"; else -> null }
        val naturalist = naturalistModel != null
        if (naturalist) require(manifest["sourceKind"]?.asText() == "pinned-naturalist-$naturalistModel" && manifest["sourceJarSha512"]?.asText() == "de03e454b3f06769c62a981f800952bc2e13d9879532238f657de4b175ff19b46b3b8729ec9be1dd7551dbc8780740ebd089e771b67a030c6f5987c353ca7f9a")
        val files = ((if (naturalist) emptyList() else listOf("source.bbmodel")) + listOf("fixture.geo.json", "fixture.animation.json", texture) + when (naturalistModel) { "alligator" -> listOf("glowmask.png"); "firefly" -> listOf("glow.png"); else -> emptyList() }).associateWith { name ->
            hash(read(candidate.resolve(name))).also { digest ->
                require(manifest["files"]?.get(name)?.asText() == digest && metadata["inputs"]?.get(name)?.asText() == digest) { "Candidate input hash mismatch: $name" }
            }
        }
        val referenceBytes = read(directory.resolve("reference-vertices.json"))
        require(hash(referenceBytes) == referenceHash) { "Reference vertex capture hash mismatch" }
        val reference = Jackson.MAPPER.readTree(referenceBytes)
        require(reference["schema"]?.asInt() == 1 && reference["kind"]?.asText() == "geckolib-candidate-renderer-vertices" &&
            reference["candidateManifestSha256"]?.asText() == metadata["candidateManifestSha256"]?.asText() &&
            reference["geometrySha256"]?.asText() == files["fixture.geo.json"] && reference["animationSha256"]?.asText() == files["fixture.animation.json"] &&
            reference["geckoSha512"]?.asText() == GECKO_HASH && reference["minecraftSha256"]?.asText() == MINECRAFT_HASH) { "Reference capture identity mismatch" }
        val views = requireNotNull(metadata["views"])
        val hashes = requireNotNull(metadata["images"])
        val recorded = requireNotNull(metadata["differentPixels"])
        require(views.isArray && views.size() in 1..68 && hashes.isObject && recorded.isObject)
        val names = views.map { it["image"]?.asText() ?: error("Missing view image") }
        val readback = requireNotNull(metadata["gpuUniformReadback"]) { "GPU skeletal uniform readback is missing" }
        val floatCount = readback["floatsPerFrame"]
        require(readback["frames"]?.isIntegralNumber == true && readback["frames"].intValue() == names.size &&
            readback["bitExact"]?.isBoolean == true && readback["bitExact"].booleanValue() &&
            floatCount?.isIntegralNumber == true && floatCount.intValue() in 16..1024 && floatCount.intValue() % 16 == 0) {
            "GPU skeletal uniform readback is incomplete"
        }
        require(names.toSet().size == names.size && names.all { VIEW_NAME.matches(it) }) { "Invalid or duplicate candidate view" }
        require(reference["frames"]?.fieldNames()?.asSequence()?.toSet() == names.toSet()) { "Reference views differ from rendered views" }
        val facingCounts = if (!naturalist) requireNotNull(metadata["facingControlDifferentPixels"]).also {
            require(it.isObject && it.fieldNames().asSequence().toSet() == names.toSet()) { "Facing control view inventory is invalid" }
        } else null
        val mirrorControl = if (!naturalist) GeckoInheritedMirrorControl.derive(read(candidate.resolve("fixture.geo.json"))) else null
        val mirrorCounts = if (mirrorControl != null) {
            val control = requireNotNull(metadata["mirrorControl"])
            val geometry = read(directory.resolve("mirror-control.geo.json"))
            require(geometry.contentEquals(mirrorControl.geometry) && control["geometrySha256"]?.asText() == hash(geometry)) { "Mirror control geometry differs from its derivation" }
            require(control["changedPaths"]?.isArray == true && control["changedPaths"].map { it.asText() } == mirrorControl.changedPaths) { "Mirror control change list differs" }
            requireNotNull(control["differentPixels"]).also {
                require(it.isObject && it.fieldNames().asSequence().toSet() == names.toSet()) { "Mirror control view inventory is invalid" }
            }
        } else {
            require(metadata["mirrorControl"] == null) { "Unexpected mirror control" }
            null
        }
        val differences = mutableListOf<String>()
        for (name in names) {
            val local = image(directory, name, hashes[name]?.asText())
            val upstream = image(directory, "upstream-$name", hashes["upstream-$name"]?.asText())
            var changed = 0
            for (y in 0 until SIZE) for (x in 0 until SIZE) if (local.getRGB(x, y) != upstream.getRGB(x, y)) changed++
            require(recorded[name]?.isIntegralNumber == true && recorded[name].intValue() == changed) { "Recorded pixel difference disagrees for $name" }
            if (facingCounts != null) {
                val control = image(directory, "facing-control-$name", hashes["facing-control-$name"]?.asText())
                var controlDifference = 0
                for (y in 0 until SIZE) for (x in 0 until SIZE) if (control.getRGB(x, y) != upstream.getRGB(x, y)) controlDifference++
                require(facingCounts[name]?.isIntegralNumber == true && facingCounts[name].intValue() == controlDifference) { "Recorded facing control difference disagrees for $name" }
            }
            if (mirrorCounts != null) {
                val control = image(directory, "mirror-control-$name", hashes["mirror-control-$name"]?.asText())
                var controlDifference = 0
                for (y in 0 until SIZE) for (x in 0 until SIZE) if (control.getRGB(x, y) != local.getRGB(x, y)) controlDifference++
                require(mirrorCounts[name]?.isIntegralNumber == true && mirrorCounts[name].intValue() == controlDifference) { "Recorded mirror control difference disagrees for $name" }
            }
            if (changed != 0) differences += "$name: $changed pixels"
        }
        if (naturalistModel == "firefly") {
            require(metadata["fireflyFeatureRoute"]?.asText() == "naturalist-adapter-proxy-loader-bake") { "Firefly feature route provenance is missing" }
            require(metadata["fireflyMinecraftEyesJarSha256"]?.asText() == MINECRAFT_HASH) { "Firefly Minecraft shader provenance is missing" }
            val recordedLayers = requireNotNull(metadata["fireflyLayerDifferentPixels"])
            val recordedFeature = requireNotNull(metadata["fireflyFeatureDifferentPixels"])
            val recordedMinecraft = requireNotNull(metadata["fireflyMinecraftEyesDifferentPixels"])
            val recordedReferenceNative = requireNotNull(metadata["fireflyMinecraftVsUpstreamNativeEyesPixels"])
            val recordedReversed = requireNotNull(metadata["fireflyMinecraftVsReversedEyesPixels"])
            val recordedControls = requireNotNull(metadata["fireflyMinecraftControls"])
            val recordedUnshaded = requireNotNull(metadata["fireflyUnshadedBaseDifferentPixels"])
            val normalSamples = requireNotNull(metadata["fireflyNormalSamples"])
            require(recordedLayers.isObject && recordedLayers.fieldNames().asSequence().toSet() == names.toSet())
            require(recordedFeature.isObject && recordedFeature.fieldNames().asSequence().toSet() == names.toSet())
            require(recordedMinecraft.isObject && recordedMinecraft.fieldNames().asSequence().toSet() == names.toSet())
            require(recordedReferenceNative.isObject && recordedReferenceNative.fieldNames().asSequence().toSet() == names.toSet())
            require(recordedReversed.isObject && recordedReversed.fieldNames().asSequence().toSet() == names.toSet())
            require(recordedControls.isObject && recordedControls.fieldNames().asSequence().toSet() == names.toSet())
            require(recordedUnshaded.isObject && recordedUnshaded.fieldNames().asSequence().toSet() == names.toSet())
            require(normalSamples.isArray && normalSamples.size() == 60) { "Firefly normal probe inventory is incomplete" }
            require(Files.isRegularFile(directory.resolve("normal-probes.html"))) { "Firefly normal probe page is missing" }
            require(normalSamples.groupBy { it["view"]?.asText() }.mapValues { it.value.size } == mapOf("yaw-225.png" to 30, "yaw-315.png" to 30))
            normalSamples.forEach { sample ->
                require((sample["quad"]?.asInt(-1) ?: -1) in 0..29 && (sample["referenceQuad"]?.asInt(-1) ?: -1) in 0..29 && (sample["transform"]?.asInt(-1) ?: -1) in 0..63)
                for (field in listOf("localNormalAndShade", "upstreamNormalAndShade")) {
                    val values = sample[field]
                    require(values?.isArray == true && values.size() == 4 && values.all { it.isNumber && it.floatValue().isFinite() }) { "Invalid firefly normal probe: $field" }
                }
            }
            var visible = 0
            var minecraftVisible = 0
            var reversedVisible = 0
            var noCullVisible = 0; var noDepthVisible = 0
            val minecraftDifferences = mutableListOf<String>()
            for (name in names) {
                val lit = image(directory, "firefly-lit-$name", hashes["firefly-lit-$name"]?.asText())
                val unlit = image(directory, "firefly-unlit-$name", hashes["firefly-unlit-$name"]?.asText())
                var changed = 0
                for (y in 0 until SIZE) for (x in 0 until SIZE) if (lit.getRGB(x, y) != unlit.getRGB(x, y)) changed++
                require(recordedLayers[name]?.isIntegralNumber == true && recordedLayers[name].intValue() == changed) { "Recorded firefly layer difference disagrees for $name" }
                visible += changed
                for ((state, control) in listOf("lit" to lit, "unlit" to unlit)) {
                    val featureName = "firefly-feature-$state-$name"
                    val feature = image(directory, featureName, hashes[featureName]?.asText())
                    var featureDifference = 0
                    for (y in 0 until SIZE) for (x in 0 until SIZE) if (feature.getRGB(x, y) != control.getRGB(x, y)) featureDifference++
                    require(recordedFeature[name]?.get(state)?.isIntegralNumber == true && recordedFeature[name][state].intValue() == featureDifference) { "Recorded feature difference disagrees for $featureName" }
                    require(featureDifference == 0) { "Feature output differs from native control: $featureName ($featureDifference pixels)" }
                }
                val minecraft = image(directory, "firefly-minecraft-eyes-$name", hashes["firefly-minecraft-eyes-$name"]?.asText())
                val upstreamNative = image(directory, "firefly-upstream-native-eyes-$name", hashes["firefly-upstream-native-eyes-$name"]?.asText())
                val reversed = image(directory, "firefly-reversed-eyes-$name", hashes["firefly-reversed-eyes-$name"]?.asText())
                val featureLit = image(directory, "firefly-feature-lit-$name", hashes["firefly-feature-lit-$name"]?.asText())
                val base = image(directory, "upstream-$name", hashes["upstream-$name"]?.asText())
                val noCull = image(directory, "firefly-minecraft-no-cull-$name", hashes["firefly-minecraft-no-cull-$name"]?.asText())
                val noDepth = image(directory, "firefly-minecraft-no-depth-$name", hashes["firefly-minecraft-no-depth-$name"]?.asText())
                val sameShaderBase = image(directory, "firefly-same-shader-base-$name", hashes["firefly-same-shader-base-$name"]?.asText())
                val sameShaderEyes = image(directory, "firefly-same-shader-eyes-$name", hashes["firefly-same-shader-eyes-$name"]?.asText())
                val unshadedLocal = image(directory, "firefly-unshaded-local-$name", hashes["firefly-unshaded-local-$name"]?.asText())
                val unshadedUpstream = image(directory, "firefly-unshaded-upstream-$name", hashes["firefly-unshaded-upstream-$name"]?.asText())
                var featureDifference = 0; var nativeDifference = 0; var reversedDifference = 0; var noCullDifference = 0; var noDepthDifference = 0; var sameShaderDifference = 0; var unshadedDifference = 0
                for (y in 0 until SIZE) for (x in 0 until SIZE) {
                    val pixel = minecraft.getRGB(x, y)
                    if (pixel != featureLit.getRGB(x, y)) featureDifference++
                    if (pixel != upstreamNative.getRGB(x, y)) nativeDifference++
                    if (pixel != reversed.getRGB(x, y)) reversedDifference++
                    if (pixel != base.getRGB(x, y)) minecraftVisible++
                    if (noCull.getRGB(x, y) != base.getRGB(x, y)) noCullDifference++
                    if (noDepth.getRGB(x, y) != base.getRGB(x, y)) noDepthDifference++
                    if (sameShaderEyes.getRGB(x, y) != sameShaderBase.getRGB(x, y)) sameShaderDifference++
                    if (unshadedLocal.getRGB(x, y) != unshadedUpstream.getRGB(x, y)) unshadedDifference++
                }
                require(recordedMinecraft[name]?.isIntegralNumber == true && recordedMinecraft[name].intValue() == featureDifference) { "Recorded Minecraft eyes difference disagrees for $name" }
                require(recordedReferenceNative[name]?.isIntegralNumber == true && recordedReferenceNative[name].intValue() == nativeDifference) { "Recorded same-geometry eyes difference disagrees for $name" }
                require(recordedReversed[name]?.isIntegralNumber == true && recordedReversed[name].intValue() == reversedDifference) { "Recorded reversed-winding difference disagrees for $name" }
                require(recordedControls[name]?.get("noCullVsBase")?.asInt(-1) == noCullDifference && recordedControls[name]?.get("noDepthVsBase")?.asInt(-1) == noDepthDifference) { "Recorded visibility controls disagree for $name" }
                require(recordedControls[name]?.get("sameShaderEyesVsBase")?.asInt(-1) == sameShaderDifference) { "Recorded same-program depth control disagrees for $name" }
                require(recordedUnshaded[name]?.isIntegralNumber == true && recordedUnshaded[name].intValue() == unshadedDifference) { "Recorded unshaded base difference disagrees for $name" }
                if (featureDifference != 0 || nativeDifference != 0) minecraftDifferences += "$name (feature=$featureDifference, native=$nativeDifference)"
                reversedVisible += reversedDifference
                noCullVisible += noCullDifference; noDepthVisible += noDepthDifference
            }
            require(visible > 0) { "Firefly lit and unlit layers are indistinguishable in every view" }
            val streamLit = image(directory, "naturalist-entity-stream-lit.png", hashes["naturalist-entity-stream-lit.png"]?.asText())
            val streamUnlit = image(directory, "naturalist-entity-stream-unlit.png", hashes["naturalist-entity-stream-unlit.png"]?.asText())
            val stream = requireNotNull(metadata["naturalistEntityStream"])
            for (state in listOf("lit", "unlit")) {
                val counts = requireNotNull(stream[state])
                require(counts["opaqueDraws"]?.isIntegralNumber == true && counts["totalDraws"]?.isIntegralNumber == true &&
                    counts["fallbacks"]?.isIntegralNumber == true && counts["fallbacks"].asLong() == 0L &&
                    if (state == "lit") counts["opaqueDraws"].asLong() >= 1 && counts["totalDraws"].asLong() > counts["opaqueDraws"].asLong()
                    else counts["opaqueDraws"].asLong() >= 2 && counts["totalDraws"].asLong() == counts["opaqueDraws"].asLong()) {
                    "Naturalist entity stream pass evidence differs: $state"
                }
            }
            require((0 until SIZE * SIZE).any { streamLit.getRGB(it % SIZE, it / SIZE) != streamUnlit.getRGB(it % SIZE, it / SIZE) }) {
                "Naturalist entity stream layers are indistinguishable"
            }
            require(reversedVisible > 0) { "Reversed-winding negative control is indistinguishable from the reference" }
            require(noCullVisible > 0 && noDepthVisible > 0) { "Visibility diagnostic controls did not reveal the eyes texture" }
            require(minecraftVisible > 0 && minecraftDifferences.isEmpty()) {
                "Minecraft eyes reference visible pixels=$minecraftVisible; differing views: ${minecraftDifferences.joinToString().ifEmpty { "none" }}"
            }
        }
        if (naturalistModel == "alligator") {
            val glowRoot = Path.of(requireNotNull(System.getProperty("gecko.naturalistAlligatorGlowOutput")))
            require(hash(read(glowRoot.resolve("manifest.json"))) == metadata["glowReferenceManifestSha256"]?.asText()) { "Glow reference manifest hash mismatch" }
            val glowRecorded = requireNotNull(metadata["glowDifferentPixels"])
            val glowVisible = requireNotNull(metadata["glowVisiblePixels"])
            require(glowRecorded.isObject && glowRecorded.fieldNames().asSequence().toSet() == names.toSet())
            require(glowVisible.isObject && glowVisible.fieldNames().asSequence().toSet() == names.toSet())
            var totalVisible = 0
            for (name in names) {
                val localName = "glow-native-$name"; val upstreamName = "glow-upstream-$name"
                val local = image(directory, localName, hashes[localName]?.asText())
                val upstream = image(directory, upstreamName, hashes[upstreamName]?.asText())
                var changed = 0
                for (y in 0 until SIZE) for (x in 0 until SIZE) if (local.getRGB(x, y) != upstream.getRGB(x, y)) changed++
                require(glowRecorded[name]?.isIntegralNumber == true && glowRecorded[name].intValue() == changed) { "Recorded glow pixel difference disagrees for $name" }
                val baseOnlyName = "glow-base-only-$name"
                val baseOnly = image(directory, baseOnlyName, hashes[baseOnlyName]?.asText())
                var visible = 0
                for (y in 0 until SIZE) for (x in 0 until SIZE) if (local.getRGB(x, y) != baseOnly.getRGB(x, y)) visible++
                require(glowVisible[name]?.isIntegralNumber == true && glowVisible[name].intValue() == visible) { "Recorded glow visibility disagrees for $name" }
                totalVisible += visible
                if (changed != 0) differences += "glow-$name: $changed pixels"
            }
            assertTrue(totalVisible > 0, "Alligator glow layer produced no visible pixels in any view")
        }
        assertTrue(differences.isEmpty(), "Strict paired native-shader diagnostic differs: ${differences.joinToString("; ")}")
    }

    private fun image(root: Path, name: String, expectedHash: String?): BufferedImage {
        val bytes = read(root.resolve(name))
        require(hash(bytes) == expectedHash) { "Candidate image hash mismatch: $name" }
        require(bytes.size >= 24 && bytes.copyOfRange(0, 8).contentEquals(PNG)) { "Invalid PNG: $name" }
        val dimensions = ByteBuffer.wrap(bytes, 16, 8)
        require(dimensions.int == SIZE && dimensions.int == SIZE) { "Invalid image dimensions: $name" }
        val image = ImageIO.read(bytes.inputStream()) ?: error("Cannot decode PNG: $name")
        require(image.width == SIZE && image.height == SIZE)
        return image
    }

    private fun read(path: Path): ByteArray {
        require(!Files.isSymbolicLink(path) && !Files.isSymbolicLink(path.parent) && Files.isRegularFile(path) && Files.size(path) in 1..16L * 1024 * 1024) { "Invalid acceptance artifact: $path" }
        return Files.readAllBytes(path).also { require(it.size in 1..16 * 1024 * 1024) }
    }

    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private companion object {
        const val SIZE = 256
        val VIEW_NAME = Regex("(?:yaw-[0-9]+|clip-[0-9]+-sample-[0-9]+)\\.png")
        const val GECKO_HASH = "6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568"
        const val MINECRAFT_HASH = "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21"
        val PNG = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
    }
}
