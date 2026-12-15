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

internal object GeckoCandidateAuthoredKeys {
    private const val MAX_CLIPS = 16
    private const val MAX_KEYS_PER_CLIP = 32
    private const val MAX_KEYS_PER_ACTOR = 512
    private const val MAX_SOURCE_FRAMES_PER_CLIP = 10_000

    fun times(source: ByteArray, exportedClips: Set<String>): Map<String, List<Double>> {
        val root = Jackson.MAPPER.readTree(source)
        require(root.isObject) { "Expected a Blockbench model for authored key capture" }
        val clips = root["animations"]
        require(clips == null || clips.isArray && clips.size() <= MAX_CLIPS) { "Invalid or oversized Blockbench animations" }
        val result = linkedMapOf<String, List<Double>>()
        var total = 0
        for (clip in (clips ?: emptyList<JsonNode>())) {
            val name = clip["name"]?.takeIf(JsonNode::isTextual)?.textValue()
            require(name in exportedClips && name !in result) { "Invalid, duplicate, or unexported Blockbench animation: $name" }
            val length = readSeconds(clip["length"])
            val times = sortedSetOf(0.0, length)
            val animators = clip["animators"]
            require(animators == null || animators.isObject) { "Expected Blockbench animation animators" }
            var framesSeen = 0
            for (animator in (animators ?: emptyList<JsonNode>())) {
                require(animator.isObject) { "Expected a Blockbench animator" }
                val frames = animator["keyframes"] ?: continue
                require(frames.isArray && frames.size() <= MAX_SOURCE_FRAMES_PER_CLIP - framesSeen) {
                    "Invalid or oversized Blockbench keyframes in $name"
                }
                framesSeen += frames.size()
                for (frame in frames) {
                    times += readSeconds(frame["time"])
                    require(times.size <= MAX_KEYS_PER_CLIP) { "$name exceeds $MAX_KEYS_PER_CLIP distinct authored times" }
                }
            }
            total += times.size
            require(total <= MAX_KEYS_PER_ACTOR) { "Candidate exceeds $MAX_KEYS_PER_ACTOR authored poses" }
            result[requireNotNull(name)] = times.toList()
        }
        require(result.keys == exportedClips) { "Exported clips differ from Blockbench animations" }
        return result
    }

    private fun readSeconds(node: JsonNode?): Double {
        val seconds = node?.takeIf(JsonNode::isNumber)?.doubleValue()
        require(seconds != null && seconds.isFinite() && seconds >= 0.0) { "Invalid Blockbench animation time" }
        return if (seconds == 0.0) 0.0 else seconds
    }
}
