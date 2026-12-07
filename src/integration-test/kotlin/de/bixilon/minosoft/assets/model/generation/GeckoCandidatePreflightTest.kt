/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.minosoft.assets.model.generation

import de.bixilon.minosoft.assets.directory.DirectoryAssetsManager
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentFormat
import de.bixilon.minosoft.assets.model.skeletal.SkeletalContentParsers
import de.bixilon.minosoft.assets.model.skeletal.gecko.GECKO_PARSER_REGISTRATION
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinder
import de.bixilon.minosoft.util.json.Jackson
import org.testng.SkipException
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.io.ByteArrayInputStream
import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest

class GeckoCandidatePreflightTest {
    @Test
    fun `preflight exact exported candidate`() {
        val candidate = System.getProperty("gecko.candidate") ?: throw SkipException("No candidate supplied")
        val report = requireNotNull(System.getProperty("gecko.report")) { "Missing gecko.report" }
        val source = Path.of(candidate).toAbsolutePath().normalize()
        val destination = Path.of(report).toAbsolutePath().normalize()
        require(!Files.exists(destination)) { "Report already exists: $destination" }
        val names = listOf("source.bbmodel", "fixture.geo.json", "fixture.animation.json")
        val manifestBytes = readBounded(source.resolve("manifest.json"))
        val manifest = Jackson.MAPPER.readTree(manifestBytes)
        require(manifest["schema"]?.asInt() == 1) { "Unsupported export manifest" }
        val files = names.associateWith { name -> verified(source, name, manifest) }.toMutableMap()
        val textures = manifest["textures"]
        require(textures == null || textures.isArray && textures.size() <= MAX_TEXTURES) { "Invalid texture list" }
        val alphaCounts = linkedMapOf<String, TextureAlphaCounts>()
        for (texture in textures ?: emptyList()) {
            val path = texture["path"]?.asText() ?: error("Missing texture path")
            require(TEXTURE_PATH.matches(path) && path !in files) { "Invalid or duplicate texture path: $path" }
            val bytes = verified(source, path, manifest)
            require(files.values.sumOf { it.size.toLong() } + bytes.size <= MAX_TOTAL_BYTES) { "Candidate exceeds total byte limit" }
            val width = texture["width"]?.asInt() ?: 0
            val height = texture["height"]?.asInt() ?: 0
            alphaCounts[path] = validateTexture(bytes, width, height, path)
            files[path] = bytes
        }
        val featureAudit = GeckoCandidateFeatureAudit.inspect(
            files.getValue("source.bbmodel"), files.getValue("fixture.geo.json"), files.getValue("fixture.animation.json"),
            textures?.map { it["name"]?.asText().orEmpty() } ?: emptyList(),
        )
        val textureFindings = GeckoCandidateTextureAudit.inspect(
            files.getValue("source.bbmodel"), textures?.map { files.getValue(it["path"].asText()) } ?: emptyList(),
        )
        val temporary = Files.createTempDirectory("minosoft-gecko-preflight-")
        val assets = DirectoryAssetsManager(temporary)
        val registration = SkeletalContentParsers.register(GECKO_PARSER_REGISTRATION)
        try {
            val geometry = temporary.resolve("assets/acceptance/geo/fixture.geo.json")
            val animations = temporary.resolve("assets/acceptance/animations/fixture.animation.json")
            Files.createDirectories(geometry.parent)
            Files.createDirectories(animations.parent)
            Files.write(geometry, files.getValue("fixture.geo.json"))
            Files.write(animations, files.getValue("fixture.animation.json"))
            files.filterKeys { it.startsWith("textures/") }.forEach { (path, bytes) ->
                val texture = temporary.resolve("assets/acceptance/$path")
                Files.createDirectories(texture.parent)
                Files.write(texture, bytes)
            }
            assets.load()
            val prepared = ContentFidelityLoader(assets).prepare()
            try {
                val model = prepared.value.skeletal.values.flatten().single { it.format == SkeletalContentFormat.GECKOLIB }
                require(model.animations.isNotEmpty()) { "Candidate contains no animations" }
                val unknownBones = model.animations.values.flatMap { it.channels.keys }.filterNot { it in model.bones }.distinct()
                require(unknownBones.isEmpty()) { "Animation references unknown bones: ${unknownBones.joinToString()}" }
                val binding = SkeletalModelBinder.bind(model)
                require(binding.model.transforms.isNotEmpty()) { "Candidate contains no bones" }
                model.animations.values.forEach { SkeletalAnimationEvaluator.evaluate(it, 0.0f) }
                val evidence = Jackson.MAPPER.createObjectNode().apply {
                    put("schema", 1)
                    val alphaNeedsReview = alphaCounts.values.any { it.transparent > 0 || it.partial > 0 }
                    put("status", if (featureAudit.findings.isEmpty() && textureFindings.isEmpty() && !alphaNeedsReview) "preflight-incomplete" else "preflight-needs-review")
                    put("preflightChecksPassed", true)
                    put("compatibilityAssessment", "incomplete")
                    val detected = (featureAudit.features + buildList {
                        if (alphaCounts.values.any { it.transparent > 0 }) add("material.transparent_pixels")
                        if (alphaCounts.values.any { it.partial > 0 }) add("material.partial_alpha")
                    }).distinct().sorted()
                    val features = putArray("features")
                    detected.forEach(features::add)
                    val assessments = putObject("featureAssessment")
                    detected.forEach { assessments.put(it, "unverified") }
                    val findings = putArray("featureFindings")
                    (featureAudit.findings + textureFindings).forEach { finding ->
                        findings.addObject().put("path", finding.path).put("reason", finding.reason)
                    }
                    val alpha = putObject("textureAlpha")
                    alphaCounts.forEach { (path, counts) ->
                        alpha.putObject(path).put("opaque", counts.opaque).put("transparent", counts.transparent).put("partial", counts.partial)
                        if (counts.transparent > 0 || counts.partial > 0) findings.addObject().put("path", path)
                            .put("reason", "Texture contains non-opaque pixels; intended render mode and full game material behavior require review")
                        if (counts.belowCutoutThreshold > 0) findings.addObject().put("path", path)
                            .put("reason", "${counts.belowCutoutThreshold} pixels have alpha 1–25 and are discarded by the default Minecraft 1.20.4 entity cutout. Verify the intended render type, texture filtering and shader-pack behavior.")
                    }
                    put("manifestSha256", hash(manifestBytes))
                    val consumerRoot = Path.of(requireNotNull(System.getProperty("gecko.consumerRoot")))
                    val revision = git(consumerRoot, "rev-parse", "HEAD")
                    put("consumerRevision", revision)
                    val dirty = git(consumerRoot, "status", "--porcelain").isNotEmpty()
                    put("consumerWorktreeDirty", dirty)
                    put("geometryIdentifier", model.identifier)
                    put("boneCount", model.bones.size)
                    put("textureCount", files.keys.count { it.startsWith("textures/") })
                    val clips = putArray("animations")
                    model.animations.keys.sorted().forEach(clips::add)
                    val hashes = putObject("files")
                    files.forEach { (name, bytes) -> hashes.put(name, hash(bytes)) }
                    val checked = putArray("checks")
                    listOf("export-hashes", "content-loader", "skeletal-binding", "initial-poses").forEach(checked::add)
                    if (files.keys.any { it.startsWith("textures/") }) checked.add("texture-png-decode")
                    val pending = putArray("notAssessed")
                    if (dirty) pending.add("uncommitted-consumer-source")
                    listOf("feature-coverage-beyond-preflight", "textures-and-materials", "animation-timeline-parity", "upstream-geckolib", "rendering", "binary-compatibility", "artistic-approval").forEach(pending::add)
                }
                Files.writeString(destination, Jackson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(evidence) + "\n", StandardOpenOption.CREATE_NEW)
            } finally {
                prepared.cleanup.close()
            }
        } finally {
            registration.close()
            if (assets.loaded) assets.unload()
            Files.walk(temporary).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
    }

    @Test
    fun `texture validation rejects invalid dimensions and PNG headers`() {
        val bytes = requireNotNull(javaClass.classLoader.getResourceAsStream("content_fidelity/blockbench-gecko/textures/texture-01.png")).use { it.readBytes() }
        validateTexture(bytes, 16, 16, "fixture")
        expectThrows(IllegalArgumentException::class.java) { validateTexture(bytes, 17, 16, "fixture") }
        expectThrows(IllegalArgumentException::class.java) { validateTexture(bytes, 0, 16, "fixture") }
        val damaged = bytes.copyOf()
        damaged[0] = 0
        expectThrows(IllegalArgumentException::class.java) { validateTexture(damaged, 16, 16, "fixture") }
    }

    private fun validateTexture(bytes: ByteArray, width: Int, height: Int, path: String): TextureAlphaCounts {
        require(width in 1..MAX_DIMENSION && height in 1..MAX_DIMENSION) { "Invalid texture dimensions: $path" }
        require(bytes.size >= 24 && bytes.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE)) { "Invalid PNG: $path" }
        val dimensions = ByteBuffer.wrap(bytes, 16, 8)
        require(dimensions.int == width && dimensions.int == height) { "PNG dimensions differ from manifest: $path" }
        val image = ImageIO.read(ByteArrayInputStream(bytes)) ?: error("Cannot decode PNG: $path")
        require(image.width == width && image.height == height) { "Decoded texture dimensions differ: $path" }
        return countAlpha(image)
    }

    private fun verified(root: Path, name: String, manifest: com.fasterxml.jackson.databind.JsonNode): ByteArray =
        readBounded(root.resolve(name)).also { bytes ->
            require(manifest["files"]?.get(name)?.asText() == hash(bytes)) { "Hash mismatch: $name" }
        }

    private fun readBounded(path: Path): ByteArray {
        require(Files.isRegularFile(path) && Files.size(path) in 1..MAX_BYTES) { "Missing, empty or oversized input: $path" }
        return Files.readAllBytes(path).also { require(it.size.toLong() in 1..MAX_BYTES) { "Input changed size: $path" } }
    }

    private fun git(root: Path, vararg args: String): String {
        val process = ProcessBuilder(listOf("git") + args).directory(root.toFile()).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        require(process.waitFor() == 0) { "Cannot identify consumer revision" }
        return output.trim()
    }

    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    data class TextureAlphaCounts(val opaque: Int, val transparent: Int, val partial: Int, val belowCutoutThreshold: Int = 0)

    companion object {
        internal fun countAlpha(image: BufferedImage): TextureAlphaCounts {
            var opaque = 0; var transparent = 0; var partial = 0; var belowCutoutThreshold = 0
            for (y in 0 until image.height) for (x in 0 until image.width) {
                when (image.getRGB(x, y) ushr 24) {
                    0 -> transparent++
                    255 -> opaque++
                    else -> { partial++; if ((image.getRGB(x, y) ushr 24) <= 25) belowCutoutThreshold++ }
                }
            }
            return TextureAlphaCounts(opaque, transparent, partial, belowCutoutThreshold)
        }

        private const val MAX_BYTES = 16L * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
        private const val MAX_TEXTURES = 32
        private const val MAX_DIMENSION = 2_048
        private val TEXTURE_PATH = Regex("textures/texture-[0-9]{2}\\.png")
        private val PNG_SIGNATURE = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
    }
}
