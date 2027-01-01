/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.loader

import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.json.JsonMapper
import de.bixilon.kutil.json.JsonObject
import java.io.InputStream

/** One bounded model JSON boundary shared by block, item and inherited override loading. */
object ModelData {
    const val MAX_BYTES=1_048_576
    private val reader=JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build().apply {
        factory.setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).maxStringLength(32_768).maxNumberLength(32).build())
    }.readerFor(object : TypeReference<Map<String,Any>>() {})
    fun read(input: InputStream): JsonObject = input.use {
        val bytes=it.readNBytes(MAX_BYTES+1);require(bytes.size<=MAX_BYTES) { "Model JSON exceeds its byte budget." }
        val data: JsonObject?=reader.readValue(bytes)
        require(data!=null && data.size<=4096) { "Invalid model JSON object." };data
    }
}
