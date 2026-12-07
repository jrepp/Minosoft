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

package de.bixilon.minosoft.assets.model.generation

import de.bixilon.minosoft.util.json.Jackson
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.util.Base64
import javax.imageio.ImageIO

/** Compare bounded embedded source PNG pixels with the corresponding exported PNG. */
internal object GeckoCandidateTextureAudit {
    fun inspect(source: ByteArray, exported: List<ByteArray>): List<GeckoCandidateFeatureAudit.Finding> {
        val textures = Jackson.MAPPER.readTree(source)["textures"]
        if (textures == null || !textures.isArray || textures.size() != exported.size || textures.size() > 32) {
            return listOf(GeckoCandidateFeatureAudit.Finding("source.textures", "Embedded textures could not be paired with exports"))
        }
        val findings = mutableListOf<GeckoCandidateFeatureAudit.Finding>()
        var comparedPixels = 0L
        textures.forEachIndexed { index, texture ->
            val path = "source.textures[$index]"
            fun finding(reason: String) { findings += GeckoCandidateFeatureAudit.Finding(path, reason) }
            val layers = texture["layers_enabled"]
            if (layers != null && (!layers.isBoolean || layers.booleanValue())) {
                finding("Layered source texture pixels require review"); return@forEachIndexed
            }
            val data = texture["source"]?.takeIf { it.isTextual }?.textValue()
            if (data == null || !data.startsWith(PREFIX) || data.length > MAX_BASE64_LENGTH) {
                finding("Embedded PNG source is missing, external, or oversized"); return@forEachIndexed
            }
            val bytes = try { Base64.getDecoder().decode(data.substring(PREFIX.length)) } catch (_: IllegalArgumentException) {
                finding("Embedded PNG source has invalid base64"); return@forEachIndexed
            }
            val dimensions = pngDimensions(bytes)
            val outputDimensions = pngDimensions(exported[index])
            if (dimensions == null || outputDimensions == null) {
                finding("Source or exported PNG dimensions could not be verified"); return@forEachIndexed
            }
            if (dimensions != outputDimensions) {
                finding("Embedded and exported PNG dimensions differ"); return@forEachIndexed
            }
            val pixels = dimensions.first.toLong() * dimensions.second
            if (comparedPixels + pixels > MAX_PIXELS) {
                finding("Source-to-export pixel comparison exceeded its budget"); return@forEachIndexed
            }
            comparedPixels += pixels
            val original = try { ImageIO.read(ByteArrayInputStream(bytes)) } catch (_: java.io.IOException) { null }
            val result = try { ImageIO.read(ByteArrayInputStream(exported[index])) } catch (_: java.io.IOException) { null }
            if (original == null || result == null || original.width != dimensions.first || original.height != dimensions.second || result.width != dimensions.first || result.height != dimensions.second) {
                finding("Source or exported PNG could not be decoded"); return@forEachIndexed
            }
            var changed = 0
            for (y in 0 until dimensions.second) for (x in 0 until dimensions.first) if (original.getRGB(x, y) != result.getRGB(x, y)) changed++
            if (changed != 0) finding("Embedded and exported PNG pixels differ at $changed pixels")
        }
        return findings
    }

    private fun pngDimensions(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 24 || !bytes.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE)) return null
        val header = ByteBuffer.wrap(bytes, 16, 8)
        val width = header.int; val height = header.int
        return if (width in 1..MAX_DIMENSION && height in 1..MAX_DIMENSION) width to height else null
    }

    private const val PREFIX = "data:image/png;base64,"
    private const val MAX_BASE64_LENGTH = 16 * 1024 * 1024
    private const val MAX_DIMENSION = 2_048
    private const val MAX_PIXELS = 16L * 1024 * 1024
    private val PNG_SIGNATURE = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
}
