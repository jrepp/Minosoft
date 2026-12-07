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

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationEvaluator
import de.bixilon.minosoft.util.json.Jackson

/** Identifies candidate constructs outside the currently verified export subset. */
internal object GeckoCandidateFeatureAudit {
    data class Finding(val path: String, val reason: String)
    data class Result(val features: List<String>, val findings: List<Finding>)

    fun inspect(source: ByteArray, geometry: ByteArray, animation: ByteArray, exportedTextureNames: List<String>): Result {
        val features = sortedSetOf<String>()
        val findings = mutableListOf<Finding>()
        fun boundedName(value: String): String {
            require(value.length <= MAX_NAME_LENGTH) { "Candidate contains an oversized feature name" }
            return value
        }
        fun finding(path: String, reason: String) {
            require(findings.size < MAX_FINDINGS) { "Candidate exceeds $MAX_FINDINGS feature findings" }
            findings += Finding(path, reason)
        }
        fun fields(node: JsonNode, path: String, known: Set<String>) {
            if (!node.isObject) return
            node.fieldNames().forEachRemaining { rawName ->
                val name = boundedName(rawName)
                if (name !in known) finding("$path.$name", "Field has no verified acceptance rule")
            }
        }
        val geo = Jackson.MAPPER.readTree(geometry)
        val exportedCubesForComparison = mutableListOf<List<Double>?>()
        val exportedCubeUvs = mutableListOf<List<Double>?>()
        val exportedCubeOwners = mutableListOf<String?>()
        val exportedBoneParents = mutableMapOf<String, String?>()
        val exportedBoneTransforms = mutableMapOf<String, List<Double>?>()
        var ambiguousExportedBones = false
        fields(geo, "geometry", setOf("format_version", "minecraft:geometry"))
        if (geo["format_version"]?.asText() != "1.12.0") finding("geometry.format_version", "Geometry version is not covered by the fixture")
        var exportedCubes = 0
        geo["minecraft:geometry"]?.forEachIndexed { modelIndex, model ->
            val path = "geometry.models[$modelIndex]"
            fields(model, path, setOf("description", "bones"))
            val description = model["description"]
            description?.let { fields(it, "$path.description", setOf("identifier", "texture_width", "texture_height", "visible_bounds_width", "visible_bounds_height", "visible_bounds_offset")) }
            for (name in listOf("texture_width", "texture_height")) {
                val dimension = description?.get(name)
                val value = dimension?.takeIf(JsonNode::isNumber)?.doubleValue()
                if (value == null || !value.isFinite() || value < 1.0 || value > Int.MAX_VALUE.toDouble() || value % 1.0 != 0.0) {
                    finding("$path.description.$name", "A positive integral texture dimension is required for verified rendering")
                }
            }
            model["bones"]?.forEachIndexed { boneIndex, bone ->
                val bonePath = "$path.bones[$boneIndex]"
                val boneName = bone["name"]?.takeIf(JsonNode::isTextual)?.textValue()
                val parent = bone["parent"]?.takeIf(JsonNode::isTextual)?.textValue()
                if (boneName == null || bone.has("parent") && parent == null || exportedBoneParents.containsKey(boneName)) ambiguousExportedBones = true
                else {
                    exportedBoneParents[boneName] = parent
                    val pivot = vector(bone["pivot"])
                    val rotation = bone["rotation"]?.let(::vector) ?: if (!bone.has("rotation")) listOf(0.0, 0.0, 0.0) else null
                    exportedBoneTransforms[boneName] = if (pivot != null && rotation != null) pivot + rotation else null
                }
                fields(bone, bonePath, setOf("name", "parent", "pivot", "rotation", "mirror", "inflate", "neverRender", "cubes"))
                features += "geometry.bones"
                if (bone.has("parent")) features += "geometry.hierarchy"
                if (bone.has("rotation")) features += "geometry.bone_rotation"
                bone["neverRender"]?.let { hidden ->
                    if (!hidden.isBoolean) finding("$bonePath.neverRender", "Expected a boolean visibility flag")
                    if (hidden.isBoolean && hidden.booleanValue()) features += "geometry.hidden_bones"
                }
                bone["mirror"]?.let { mirror ->
                    if (!mirror.isBoolean) finding("$bonePath.mirror", "Expected a boolean mirror flag")
                }
                if (bone["mirror"]?.asBoolean() == true) features += "geometry.mirrored_uv"
                bone["cubes"]?.forEachIndexed { cubeIndex, cube ->
                    val cubePath = "$bonePath.cubes[$cubeIndex]"
                    fields(cube, cubePath, setOf("origin", "size", "uv", "inflate", "rotation", "pivot", "mirror"))
                    cube["mirror"]?.let { mirror ->
                        if (!mirror.isBoolean) finding("$cubePath.mirror", "Expected a boolean mirror flag")
                    }
                    if (bone["mirror"]?.isBoolean == true && bone["mirror"].booleanValue() && !cube.has("mirror")) {
                        finding("$cubePath.mirror", "GeckoLib 4.4.4 does not inherit the bone mirror flag; verify the intended cube UV and facing")
                    }
                    features += "geometry.cubes"
                    exportedCubes++
                    exportedCubeOwners += bone["name"]?.takeIf(JsonNode::isTextual)?.textValue()
                    // GeckoLib 4.4.4 applies only the cube's own mirror flag.
                    val mirrorNode = cube["mirror"]
                    val mirror = if (mirrorNode == null) false else mirrorNode.takeIf(JsonNode::isBoolean)?.booleanValue()
                    exportedCubeUvs += exportedUvSignature(cube["uv"], mirror)
                    val origin = cube["origin"]?.let(::vector) ?: if (!cube.has("origin")) listOf(0.0, 0.0, 0.0) else null
                    val dimensions = cube["size"]?.let(::vector) ?: if (!cube.has("size")) listOf(0.0, 0.0, 0.0) else null
                    val rotation = cube["rotation"]?.let(::vector) ?: if (!cube.has("rotation")) listOf(0.0, 0.0, 0.0) else null
                    val pivot = if (rotation != null && rotation.all { it == 0.0 }) listOf(0.0, 0.0, 0.0) else vector(cube["pivot"])
                    val inflateNode = cube["inflate"] ?: bone["inflate"]
                    val inflate = if (inflateNode == null) 0.0 else inflateNode.takeIf(JsonNode::isNumber)?.doubleValue()?.takeIf(Double::isFinite)
                    exportedCubesForComparison += if (origin != null && dimensions != null && rotation != null && pivot != null && inflate != null) origin + dimensions + rotation + pivot + inflate else null
                    val size = cube["size"]
                    val zeroAxes = when {
                        size == null -> 3
                        size.isArray && size.size() == 3 && size.all(JsonNode::isNumber) -> size.count { it.doubleValue() == 0.0 }
                        else -> 0 // The parser reports malformed dimensions separately.
                    }
                    if (zeroAxes > 0) {
                        features += if (zeroAxes == 1) "geometry.flat_cubes" else "geometry.degenerate_cubes"
                        finding("$cubePath.size", "Zero source dimensions require visual review; shader-pack and full-game behavior are not verified")
                    }
                    if (cube.has("rotation")) features += "geometry.cube_rotation"
                    if (cube.has("inflate")) features += "geometry.inflation"
                    if (cube["mirror"]?.asBoolean() == true) features += "geometry.mirrored_uv"
                    val uv = cube["uv"]
                    if (uv?.isArray == true) features += "geometry.box_uv"
                    if (uv?.isObject == true) {
                        features += "geometry.face_uv"
                        fields(uv, "$cubePath.uv", setOf("north", "south", "east", "west", "up", "down"))
                        uv.properties().forEach { (face, value) -> fields(value, "$cubePath.uv.${boundedName(face)}", setOf("uv", "uv_size")) }
                    }
                }
            }
        }
        val anim = Jackson.MAPPER.readTree(animation)
        fields(anim, "animation", setOf("format_version", "animations"))
        if (anim["format_version"]?.asText() != "1.8.0") finding("animation.format_version", "Animation version is not covered by the fixture")
        anim["animations"]?.properties()?.forEach { (rawName, clip) ->
            val name = boundedName(rawName)
            val path = "animation.clips.$name"
            fields(clip, path, setOf("loop", "animation_length", "bones", "sound_effects", "particle_effects", "timeline"))
            if (!clip.has("animation_length")) {
                features += "animation.omitted_length"
                finding("$path.animation_length", "Omitted duration is inferred; GeckoLib controller behavior for inferred lengths requires review")
            }
            when (val loop = clip["loop"]) {
                null -> features += "animation.once"
                else -> when {
                    loop.isBoolean -> features += if (loop.asBoolean()) "animation.loop" else "animation.once"
                    loop.asText() == "hold_on_last_frame" -> features += "animation.hold"
                    else -> finding("$path.loop", "Custom or unverified loop type")
                }
            }
            for (event in listOf("sound_effects", "particle_effects", "timeline")) {
                if (clip.has(event)) {
                    features += "animation.$event"
                    finding("$path.$event", "Event delivery and timing have not been assessed for this candidate")
                }
            }
            clip["bones"]?.properties()?.forEach { (bone, channels) ->
                val bonePath = "$path.bones.${boundedName(bone)}"
                fields(channels, bonePath, setOf("rotation", "position", "scale"))
                channels.properties().forEach { (channel, value) ->
                    if (channel !in setOf("rotation", "position", "scale")) return@forEach
                    features += "animation.$channel"
                    fun inspectValue(node: JsonNode, valuePath: String) {
                        val vector = if (node.isObject) node["vector"] else node
                        if (vector?.isTextual == true || vector?.isArray == true && vector.any(JsonNode::isTextual)) {
                            features += "animation.expression"
                            finding(valuePath, "Expression support and query context have not been assessed")
                            val expressions = if (vector.isTextual) listOf(vector.asText()) else vector.filter(JsonNode::isTextual).map(JsonNode::asText)
                            val queryNames = expressions.flatMap { expression -> QUERY_NAME.findAll(expression).map { it.value }.toList() }.toSortedSet()
                            if (queryNames.isNotEmpty()) features += "animation.query"
                            queryNames.forEach { query ->
                                finding(valuePath, "Query '${boundedName(query)}' requires route-specific input review; unset Gecko query names may default to zero")
                            }
                            if (expressions.any { SkeletalAnimationEvaluator.geckoCompatibleExpression(it) != it }) {
                                features += "animation.leading_decimal_expression"
                                finding(valuePath, "GeckoLib 4.4.4 treats leading-decimal tokens in tested compound expressions as zero; use a leading zero if the fractional value is intended")
                            }
                        }
                        if (channel == "scale") {
                            val numbers = when {
                                vector == null -> emptyList()
                                vector.isNumber -> listOf(vector)
                                vector.isArray -> vector.filter(JsonNode::isNumber)
                                else -> emptyList()
                            }
                            if (numbers.any { it.doubleValue() <= 0.0 }) {
                                features += "animation.nonpositive_scale"
                                finding(valuePath, "Zero scale produces different normal behavior; negative scale can cross zero during interpolation")
                            }
                        }
                    }
                    fun inspectFrame(node: JsonNode, framePath: String) {
                        if (!node.isObject) { inspectValue(node, framePath); return }
                        fields(node, framePath, setOf("vector", "post", "pre", "lerp_mode", "easing", "easingArgs"))
                        if (node.has("pre") || node.has("post")) finding("$framePath.pre", "Pre/post boundaries require review; Gecko controller lifecycle timing is not verified")
                        node["vector"]?.let { inspectValue(it, "$framePath.vector") }
                        node["pre"]?.let { inspectValue(it, "$framePath.pre") }
                        node["post"]?.let { inspectValue(it, "$framePath.post") }
                        val interpolation = boundedName(node["lerp_mode"]?.asText() ?: "linear")
                        if (interpolation != "linear") {
                            features += "animation.interpolation.$interpolation"
                            finding("$framePath.lerp_mode", "GeckoLib 4.4.4 ignores lerp_mode; verify the authored curve in the target runtime")
                        }
                        if (node.has("easing") || node.has("easingArgs")) {
                            features += "animation.easing"
                            finding("$framePath.easing", "Easing and arguments are not verified for this candidate")
                        }
                    }
                    if (value.isObject && !value.has("vector") && !value.has("post") && !value.has("pre")) {
                        val times = value.properties().mapNotNull { it.key.toDoubleOrNull() }
                        if (times.zipWithNext().any { (left, right) -> left > right }) {
                            finding("$bonePath.$channel", "Keyframes are not in chronological export order; GeckoLib uses source order")
                        }
                        value.properties().forEach { (time, frame) -> inspectFrame(frame, "$bonePath.$channel.${boundedName(time)}") }
                    } else inspectFrame(value, "$bonePath.$channel")
                }
            }
        }
        val original = Jackson.MAPPER.readTree(source)
        val ownership = sourceOwnership(original)
        if (original["meta"]?.get("model_format")?.asText() != "bedrock") {
            finding("source.meta.model_format", "Source is not a verified Bedrock Entity project")
        }
        val sourceClips = original["animations"]?.map { boundedName(it["name"]?.asText().orEmpty()) } ?: emptyList()
        val exportedClips = anim["animations"]?.fieldNames()?.asSequence()?.map(::boundedName)?.toList() ?: emptyList()
        if (sourceClips.toSet() != exportedClips.toSet() || sourceClips.size != exportedClips.size) {
            finding("source.animations", "Exported animation names differ from source")
        }
        var sourceCubes = 0
        val sourceCubesForComparison = mutableListOf<List<Double>?>()
        val sourceCubeUvs = mutableListOf<List<Double>?>()
        val sourceCubeOwners = mutableListOf<String?>()
        val sourceCubeIds = mutableSetOf<String>()
        var ambiguousSourceCubeIds = false
        original["elements"]?.forEachIndexed { index, element ->
            if (element["export"]?.asBoolean() == false) return@forEachIndexed
            if (element["type"]?.asText() == "cube") {
                sourceCubes++
                val uuid = element["uuid"]?.takeIf(JsonNode::isTextual)?.textValue()
                if (uuid == null || !sourceCubeIds.add(uuid)) ambiguousSourceCubeIds = true
                sourceCubeOwners += uuid?.let { ownership?.elementOwners?.get(it) }
                sourceCubeUvs += sourceUvSignature(element)
                val from = vector(element["from"]); val to = vector(element["to"])
                val rotation = element["rotation"]?.let(::vector) ?: if (!element.has("rotation")) listOf(0.0, 0.0, 0.0) else null
                val pivot = if (rotation != null && rotation.all { it == 0.0 }) listOf(0.0, 0.0, 0.0) else vector(element["origin"])
                val inflate = element["inflate"]?.takeIf(JsonNode::isNumber)?.doubleValue()?.takeIf(Double::isFinite) ?: if (!element.has("inflate")) 0.0 else null
                // Blockbench's Bedrock exporter mirrors X in the origin and pivot,
                // and reverses X/Y rotation. An unrotated pivot is not exported.
                sourceCubesForComparison += if (from != null && to != null && rotation != null && pivot != null && inflate != null) {
                    listOf(-to[0], from[1], from[2]) + (0..2).map { to[it] - from[it] } +
                        listOf(-rotation[0], -rotation[1], rotation[2]) + listOf(-pivot[0], pivot[1], pivot[2]) + inflate
                } else null
            }
            else finding("source.elements[$index].type", "Non-cube source element is not verified by this exporter")
        }
        if (sourceCubes != exportedCubes) finding("source.elements", "Exported cube count differs from source; inspect group visibility and export loss")
        else if (sourceCubes > MAX_BOUND_COMPARISONS) finding("source.elements", "Cubes exceed the source-to-export comparison limit")
        else if (sourceCubesForComparison.any { it == null } || exportedCubesForComparison.any { it == null }) finding("source.elements", "Cube bounds, rotation, pivot or inflation could not be compared between source and export")
        else {
            if (ownership != null && (ambiguousSourceCubeIds || sourceCubeOwners.any { it == null } || exportedCubeOwners.any { it == null })) {
                finding("source.outliner", "Cube ownership could not be compared; inspect loose elements, duplicate groups or malformed hierarchy")
            }
            val compareOwners = !ambiguousSourceCubeIds && sourceCubeOwners.none { it == null } && exportedCubeOwners.none { it == null }
            when (matchCubes(sourceCubesForComparison.filterNotNull(), exportedCubesForComparison.filterNotNull(), if (compareOwners) sourceCubeOwners else null, if (compareOwners) exportedCubeOwners else null)) {
                false -> finding("source.elements", "Exported cube bounds, rotation or pivot differ from source, inflation differs, or the cube belongs to a different bone; inspect coordinate conversion and export loss")
                null -> finding("source.elements", "Cube pairing exceeded the comparison budget; inspect overlapping cubes")
                true -> Unit
            }
            if (sourceCubeUvs.any { it == null } || exportedCubeUvs.any { it == null }) {
                finding("source.elements", "UV mappings could not be compared; malformed or unsupported face properties require review")
            } else {
                val sourceWithUvs = sourceCubesForComparison.filterNotNull().zip(sourceCubeUvs.filterNotNull()) { cube, uv -> cube + uv }
                val exportedWithUvs = exportedCubesForComparison.filterNotNull().zip(exportedCubeUvs.filterNotNull()) { cube, uv -> cube + uv }
                when (matchCubes(sourceWithUvs, exportedWithUvs, if (compareOwners) sourceCubeOwners else null, if (compareOwners) exportedCubeOwners else null)) {
                    false -> finding("source.elements", "Exported UV mappings, box-UV offsets or mirror flags differ from source, or belong to a different cube")
                    null -> finding("source.elements", "UV pairing exceeded the comparison budget; inspect overlapping cubes")
                    true -> Unit
                }
            }
        }
        if (ownership == null) {
            finding("source.outliner", "Cube ownership could not be compared; inspect loose elements, duplicate groups or malformed hierarchy")
        } else {
            val relevant = ownership.groupParents.keys
            if (ambiguousExportedBones || relevant != exportedBoneParents.keys || relevant.any { exportedBoneParents[it] != ownership.groupParents[it] }) {
                finding("source.outliner", "Exported bone parentage differs from the source hierarchy or is ambiguous")
            }
            if (relevant.any { ownership.groupTransforms[it] == null || exportedBoneTransforms[it] == null }) {
                finding("source.outliner", "Bone pivot or rotation could not be compared between source and export")
            } else if (relevant.any { name ->
                val expected = requireNotNull(ownership.groupTransforms[name]); val actual = requireNotNull(exportedBoneTransforms[name])
                expected.indices.any { kotlin.math.abs(expected[it] - actual[it]) > 0.00001 }
            }) {
                finding("source.outliner", "Exported bone pivot or rotation differs from the source hierarchy")
            }
        }
        original["animations"]?.forEachIndexed { index, clip ->
            if (clip["override"]?.asBoolean() == true) finding("source.animations[$index].override", "Animation override behavior is not assessed")
            for (key in listOf("anim_time_update", "blend_weight", "start_delay", "loop_delay")) {
                if (clip[key]?.asText()?.isNotBlank() == true) finding("source.animations[$index].$key", "Animation timing or blending expression is not assessed")
            }
            val exported = clip["name"]?.takeIf(JsonNode::isTextual)?.textValue()?.let { anim["animations"]?.get(it) }
            when (compareAnimationPlayback(clip, exported)) {
                AnimationComparison.MATCH -> Unit
                AnimationComparison.DIFFERENT -> finding("source.animations[$index]", "Exported animation duration or loop behavior differs from the source")
                AnimationComparison.UNSUPPORTED -> finding("source.animations[$index]", "Source-to-export duration and loop comparison does not cover this animation")
            }
            when (compareLinearAnimation(original, clip, exported)) {
                AnimationComparison.MATCH -> Unit
                AnimationComparison.DIFFERENT -> finding("source.animations[$index].animators", "Exported bone channels or keyframes differ from the source")
                AnimationComparison.UNSUPPORTED -> finding("source.animations[$index].animators", "Source-to-export keyframe comparison does not cover this animation")
            }
        }
        val sourceTextureNames = original["textures"]?.map { it["name"]?.asText().orEmpty() } ?: emptyList()
        if (sourceTextureNames != exportedTextureNames) finding("source.textures", "Exported texture identities differ from source")
        if (sourceTextureNames.size > 1) finding("source.textures", "Selection among multiple exported textures is not represented in this preflight")
        original["textures"]?.forEachIndexed { index, texture ->
            val mode = boundedName(texture["render_mode"]?.asText() ?: "default")
            if (mode != "default") {
                features += "material.$mode"
                finding("source.textures[$index].render_mode", "Material render mode is not represented by this export")
            }
            val channel = boundedName(texture["pbr_channel"]?.asText() ?: "color")
            if (channel != "color") {
                features += "material.pbr_channel"
                finding("source.textures[$index].pbr_channel", "Material companion channel is not represented by this export")
            }
            val uvWidth = texture["uv_width"]?.asInt() ?: 0
            val uvHeight = texture["uv_height"]?.asInt() ?: 0
            val imageWidth = texture["width"]?.asInt() ?: 0
            val imageHeight = texture["height"]?.asInt() ?: 0
            // Blockbench compares the image and UV aspect ratios; a larger
            // square texture alone is not an animated sprite sheet.
            val frameCount = if (uvWidth > 0 && uvHeight > 0 && imageWidth > 0 && imageHeight > 0) {
                kotlin.math.ceil((uvWidth.toDouble() / uvHeight) / (imageWidth.toDouble() / imageHeight) - 0.05)
            } else 1.0
            if (texture["frame_interpolate"]?.asBoolean() == true || frameCount > 1.0) {
                features += "material.texture_animation"
                finding("source.textures[$index]", "Texture animation metadata is not represented by this export")
            }
            if (texture["render_sides"]?.asText()?.let { it != "auto" } == true) {
                finding("source.textures[$index].render_sides", "Texture side selection is not assessed")
            }
        }
        return Result(features.toList(), findings)
    }

    private val QUERY_NAME = Regex("(?<![A-Za-z0-9_.])(?:query|q)\\.[A-Za-z_][A-Za-z0-9_]*")

    /** One-to-one matching avoids a greedy false mismatch for overlapping tolerances. */
    private fun matchCubes(source: List<List<Double>>, exported: List<List<Double>>, sourceOwners: List<String?>?, exportedOwners: List<String?>?): Boolean? {
        val candidates = source.mapIndexed { sourceIndex, cube ->
            exported.indices.filter { index -> (sourceOwners == null || sourceOwners[sourceIndex] == exportedOwners?.get(index)) && cube.indices.all { kotlin.math.abs(cube[it] - exported[index][it]) <= 0.00001 } }
        }
        if (candidates.any { it.isEmpty() }) return false
        val owners = IntArray(exported.size) { -1 }
        val matches = IntArray(source.size) { -1 }
        var steps = 0
        for (start in source.indices) {
            val queue = java.util.ArrayDeque<Int>()
            val seenSources = BooleanArray(source.size)
            val parent = IntArray(exported.size) { -1 }
            queue.add(start); seenSources[start] = true
            var free = -1
            while (queue.isNotEmpty() && free < 0) {
                val current = queue.removeFirst()
                for (candidate in candidates[current]) {
                    if (++steps > MAX_PAIRING_STEPS) return null
                    if (parent[candidate] >= 0) continue
                    parent[candidate] = current
                    val owner = owners[candidate]
                    if (owner < 0) { free = candidate; break }
                    if (!seenSources[owner]) { seenSources[owner] = true; queue.add(owner) }
                }
            }
            if (free < 0) return false
            while (free >= 0) {
                val sourceIndex = parent[free]
                val previous = matches[sourceIndex]
                owners[free] = sourceIndex; matches[sourceIndex] = free
                free = previous
            }
        }
        return true
    }

    /** Resolves retained outliner element UUIDs to unique exported group names. */
    private fun vector(node: JsonNode?): List<Double>? {
        if (node == null || !node.isArray || node.size() != 3 || !node.all(JsonNode::isNumber)) return null
        return node.map(JsonNode::doubleValue).takeIf { values -> values.all(Double::isFinite) }
    }

    private fun vector2(node: JsonNode?): List<Double>? {
        if (node == null || !node.isArray || node.size() != 2 || !node.all(JsonNode::isNumber)) return null
        return node.map(JsonNode::doubleValue).takeIf { values -> values.all(Double::isFinite) }
    }

    private enum class AnimationComparison { MATCH, DIFFERENT, UNSUPPORTED }
    private data class SourceFrame(val time: Double, val value: List<Double>)

    private fun compareAnimationPlayback(clip: JsonNode, exported: JsonNode?): AnimationComparison {
        if (exported == null || !exported.isObject) return AnimationComparison.DIFFERENT
        val loop = clip["loop"]?.takeIf(JsonNode::isTextual)?.textValue()?.takeIf { it in setOf("once", "loop", "hold") } ?: return AnimationComparison.UNSUPPORTED
        val length = clip["length"]?.takeIf(JsonNode::isNumber)?.doubleValue()?.takeIf { it.isFinite() && it >= 0.0 && it <= 10_000.0 } ?: return AnimationComparison.UNSUPPORTED
        val actualLength = exported["animation_length"]
        if (length == 0.0) {
            if (actualLength != null) return AnimationComparison.DIFFERENT
        } else {
            val rounded = kotlin.math.floor(length * 10_000.0 + 0.5) / 10_000.0
            if (actualLength == null || !actualLength.isNumber || !actualLength.doubleValue().isFinite() || kotlin.math.abs(actualLength.doubleValue() - rounded) > 0.0000001) return AnimationComparison.DIFFERENT
        }
        var maxTime = length
        if (loop == "once" && length == 0.0) {
            val animators = clip["animators"]?.takeIf(JsonNode::isObject) ?: return AnimationComparison.UNSUPPORTED
            var framesSeen = 0
            for ((_, animator) in animators.properties()) {
                val frames = animator["keyframes"] ?: continue
                if (!frames.isArray) return AnimationComparison.UNSUPPORTED
                for (frame in frames) {
                    if (++framesSeen > MAX_ANIMATION_FRAMES || frame["interpolation"]?.asText() == "catmullrom") return AnimationComparison.UNSUPPORTED
                    val time = frame["time"]?.takeIf(JsonNode::isNumber)?.doubleValue()?.takeIf { it.isFinite() && it >= 0.0 } ?: return AnimationComparison.UNSUPPORTED
                    maxTime = maxOf(maxTime, time)
                }
            }
        }
        val expectedLoop = when { loop == "hold" -> "hold"; loop == "loop" || maxTime == 0.0 -> "loop"; else -> "once" }
        val actualLoop = when (val value = exported["loop"]) {
            null -> "once"
            else -> when {
                value.isBoolean -> if (value.booleanValue()) "loop" else "once"
                value.isTextual && value.textValue() == "hold_on_last_frame" -> "hold"
                else -> return AnimationComparison.UNSUPPORTED
            }
        }
        return if (expectedLoop == actualLoop) AnimationComparison.MATCH else AnimationComparison.DIFFERENT
    }

    /** Compare bounded numeric linear keyframes, including Blockbench's axis flips and snapped times. */
    private fun compareLinearAnimation(source: JsonNode, clip: JsonNode, exported: JsonNode?): AnimationComparison {
        if (exported == null || !exported.isObject) return AnimationComparison.DIFFERENT
        val animators = clip["animators"]?.takeIf(JsonNode::isObject) ?: return AnimationComparison.UNSUPPORTED
        val snapping = clip["snapping"]?.takeIf(JsonNode::isNumber)?.doubleValue()?.takeIf { it.isFinite() && it in 1.0..120.0 } ?: return AnimationComparison.UNSUPPORTED
        val groups = source["groups"]?.takeIf(JsonNode::isArray) ?: return AnimationComparison.UNSUPPORTED
        val groupNames = mutableMapOf<String, String>()
        for (group in groups) {
            val uuid = group["uuid"]?.takeIf(JsonNode::isTextual)?.textValue() ?: return AnimationComparison.UNSUPPORTED
            val name = group["name"]?.takeIf(JsonNode::isTextual)?.textValue() ?: return AnimationComparison.UNSUPPORTED
            if (groupNames.put(uuid, name) != null) return AnimationComparison.UNSUPPORTED
        }
        val expected = linkedMapOf<Pair<String, String>, MutableList<SourceFrame>>()
        val seenBones = mutableSetOf<String>()
        var frameCount = 0
        for ((uuid, animator) in animators.properties()) {
            if (!animator.isObject || animator["type"]?.asText() != "bone" || animator["rotation_global"]?.asBoolean() == true || animator["quaternion_interpolation"]?.asBoolean() == true) return AnimationComparison.UNSUPPORTED
            val keyframes = animator["keyframes"] ?: continue
            if (!keyframes.isArray) return AnimationComparison.UNSUPPORTED
            if (keyframes.isEmpty) continue
            val bone = groupNames[uuid] ?: animator["name"]?.takeIf(JsonNode::isTextual)?.textValue() ?: return AnimationComparison.UNSUPPORTED
            if (!seenBones.add(bone)) return AnimationComparison.UNSUPPORTED
            for (frame in keyframes) {
                if (++frameCount > MAX_ANIMATION_FRAMES) return AnimationComparison.UNSUPPORTED
                val channel = frame["channel"]?.asText()?.takeIf { it in setOf("rotation", "position", "scale") } ?: return AnimationComparison.UNSUPPORTED
                if (frame["interpolation"]?.asText()?.let { it != "linear" } == true) return AnimationComparison.UNSUPPORTED
                val time = frame["time"]?.takeIf(JsonNode::isNumber)?.doubleValue()?.takeIf { it.isFinite() && it >= 0.0 } ?: return AnimationComparison.UNSUPPORTED
                val points = frame["data_points"]?.takeIf { it.isArray && it.size() == 1 } ?: return AnimationComparison.UNSUPPORTED
                val point = points[0]
                val values = listOf("x", "y", "z").map { axis -> numericValue(point[axis]) ?: return AnimationComparison.UNSUPPORTED }.toMutableList()
                if (channel == "position" || channel == "rotation") values[0] = -values[0]
                if (channel == "rotation") values[1] = -values[1]
                val snapped = kotlin.math.floor(time * snapping + 0.5) / snapping
                if (!snapped.isFinite()) return AnimationComparison.UNSUPPORTED
                val frames = expected.getOrPut(bone to channel) { mutableListOf() }
                if (frames.any { kotlin.math.abs(it.time - snapped) < 0.00001 }) return AnimationComparison.UNSUPPORTED
                frames += SourceFrame(snapped, values)
            }
        }
        val bones = exported["bones"]?.takeIf(JsonNode::isObject) ?: if (expected.isEmpty()) return AnimationComparison.MATCH else return AnimationComparison.DIFFERENT
        val actualKeys = mutableSetOf<Pair<String, String>>()
        for ((bone, channels) in bones.properties()) {
            if (!channels.isObject) return AnimationComparison.UNSUPPORTED
            for ((channel, value) in channels.properties()) {
                if (channel !in setOf("rotation", "position", "scale")) return AnimationComparison.UNSUPPORTED
                actualKeys += bone to channel
                val frames = expected[bone to channel] ?: return AnimationComparison.DIFFERENT
                if (value.isObject) {
                    if (value.size() != frames.size) return AnimationComparison.DIFFERENT
                    val remaining = frames.toMutableList()
                    for ((key, frame) in value.properties()) {
                        val time = key.toDoubleOrNull()?.takeIf(Double::isFinite) ?: return AnimationComparison.UNSUPPORTED
                        val vector = animationVector(frame, channel) ?: return AnimationComparison.UNSUPPORTED
                        val index = remaining.indexOfFirst { kotlin.math.abs(it.time - time) <= 0.000051 && sameNumbers(it.value, vector) }
                        if (index < 0) return AnimationComparison.DIFFERENT
                        remaining.removeAt(index)
                    }
                } else {
                    val vector = animationVector(value, channel) ?: return AnimationComparison.UNSUPPORTED
                    if (frames.size != 1 || !sameNumbers(frames[0].value, vector)) return AnimationComparison.DIFFERENT
                }
            }
        }
        return if (actualKeys == expected.keys) AnimationComparison.MATCH else AnimationComparison.DIFFERENT
    }

    private fun numericValue(node: JsonNode?): Double? {
        val value = when {
            node?.isNumber == true -> node.doubleValue()
            node?.isTextual == true -> node.textValue().toDoubleOrNull()
            else -> null
        }
        return value?.takeIf(Double::isFinite)
    }

    private fun animationVector(node: JsonNode, channel: String): List<Double>? {
        if (channel == "scale" && (node.isNumber || node.isTextual)) return numericValue(node)?.let { listOf(it, it, it) }
        if (!node.isArray || node.size() != 3) return null
        return node.map { numericValue(it) ?: return null }
    }

    private fun sameNumbers(a: List<Double>, b: List<Double>) = a.size == b.size && a.indices.all { kotlin.math.abs(a[it] - b[it]) <= 0.00001 }

    private fun sourceUvSignature(element: JsonNode): List<Double>? {
        val mode = element["box_uv"]?.takeIf(JsonNode::isBoolean)?.booleanValue() ?: return null
        val mirrorNode = element["mirror_uv"]
        val mirror = if (mirrorNode == null) false else mirrorNode.takeIf(JsonNode::isBoolean)?.booleanValue() ?: return null
        if (mode) {
            val offset = element["uv_offset"]?.let(::vector2) ?: if (!element.has("uv_offset")) listOf(0.0, 0.0) else return null
            return listOf(0.0) + offset + (if (mirror) 1.0 else 0.0) + List(33) { 0.0 }
        }
        if (mirror) return null // Per-face mirroring depends on editor/project settings.
        val faces = element["faces"]?.takeIf(JsonNode::isObject) ?: return null
        val result = mutableListOf(1.0)
        for (name in FACE_NAMES) {
            val face = faces[name]?.takeIf(JsonNode::isObject) ?: return null
            if (face.fieldNames().asSequence().any { it !in setOf("uv", "texture", "rotation", "material_name") }) return null
            val texture = face["texture"]
            if (texture != null && !texture.isNull && !texture.isTextual && !texture.isIntegralNumber && !(texture.isBoolean && !texture.booleanValue())) return null
            if (face["texture"]?.isNull == true) { result.addAll(List(6) { 0.0 }); continue }
            val material = face["material_name"]
            if (material != null && (!material.isTextual || material.textValue().isNotEmpty())) return null
            val uv = face["uv"]?.takeIf { it.isArray && it.size() == 4 && it.all(JsonNode::isNumber) }?.map(JsonNode::doubleValue)?.takeIf { it.all(Double::isFinite) } ?: return null
            val rotation = face["rotation"]?.takeIf(JsonNode::isNumber)?.doubleValue() ?: if (!face.has("rotation")) 0.0 else return null
            if (!rotation.isFinite()) return null
            val dx = uv[2] - uv[0]; val dy = uv[3] - uv[1]
            result.addAll(if (name == "up" || name == "down") listOf(1.0, uv[2], uv[3], -dx, -dy, rotation) else listOf(1.0, uv[0], uv[1], dx, dy, rotation))
        }
        return result
    }

    private fun exportedUvSignature(uv: JsonNode?, mirror: Boolean?): List<Double>? {
        if (mirror == null || uv == null) return null
        if (uv.isArray) return vector2(uv)?.let { listOf(0.0) + it + (if (mirror) 1.0 else 0.0) + List(33) { 0.0 } }
        if (!uv.isObject || mirror) return null
        val result = mutableListOf(1.0)
        for (name in FACE_NAMES) {
            val face = uv[name]
            if (face == null) { result.addAll(List(6) { 0.0 }); continue }
            if (!face.isObject || face["material_instance"]?.asText()?.isNotEmpty() == true) return null
            val offset = vector2(face["uv"]) ?: return null
            val size = vector2(face["uv_size"]) ?: return null
            val rotation = face["uv_rotation"]?.takeIf(JsonNode::isNumber)?.doubleValue() ?: if (!face.has("uv_rotation")) 0.0 else return null
            if (!rotation.isFinite()) return null
            result.addAll(listOf(1.0) + offset + size + rotation)
        }
        return result
    }

    private data class SourceOwnership(val elementOwners: Map<String, String>, val groupParents: Map<String, String?>, val groupTransforms: Map<String, List<Double>?>)

    private fun sourceOwnership(source: JsonNode): SourceOwnership? {
        val groups = source["groups"]?.takeIf(JsonNode::isArray) ?: return null
        val roots = source["outliner"]?.takeIf(JsonNode::isArray) ?: return null
        if (groups.size() > MAX_HIERARCHY_NODES) return null
        val names = mutableMapOf<String, String>()
        val transforms = mutableMapOf<String, List<Double>?>()
        val uniqueNames = mutableSetOf<String>()
        for (group in groups) {
            val uuid = group["uuid"]?.takeIf(JsonNode::isTextual)?.textValue() ?: return null
            val name = group["name"]?.takeIf(JsonNode::isTextual)?.textValue() ?: return null
            if (uuid.length > MAX_NAME_LENGTH || name.length > MAX_NAME_LENGTH || names.put(uuid, name) != null || !uniqueNames.add(name)) return null
            val pivot = vector(group["origin"])
            val rotation = group["rotation"]?.let(::vector) ?: if (!group.has("rotation")) listOf(0.0, 0.0, 0.0) else null
            transforms[name] = if (pivot != null && rotation != null) listOf(-pivot[0], pivot[1], pivot[2], -rotation[0], -rotation[1], rotation[2]) else null
        }
        val owners = mutableMapOf<String, String>()
        val parents = mutableMapOf<String, String?>()
        val visitedGroups = mutableSetOf<String>()
        val pending = java.util.ArrayDeque<Pair<JsonNode, String?>>()
        roots.forEach { pending.add(it to null) }
        var nodes = 0
        while (pending.isNotEmpty()) {
            if (++nodes > MAX_HIERARCHY_NODES) return null
            val (node, owner) = pending.removeFirst()
            if (node.isTextual) {
                val id = node.textValue()
                if (id.length > MAX_NAME_LENGTH || owner == null || owners.put(id, owner) != null) return null
            } else if (node.isObject) {
                val uuid = node["uuid"]?.takeIf(JsonNode::isTextual)?.textValue() ?: return null
                val name = names[uuid] ?: return null
                if (!visitedGroups.add(uuid)) return null
                parents[name] = owner
                val children = node["children"]?.takeIf(JsonNode::isArray) ?: return null
                children.forEach { pending.add(it to name) }
            } else return null
        }
        return SourceOwnership(owners, parents, transforms)
    }

    private const val MAX_FINDINGS = 1_024
    private const val MAX_NAME_LENGTH = 256
    private const val MAX_BOUND_COMPARISONS = 2_048
    private const val MAX_PAIRING_STEPS = 8_000_000
    private const val MAX_HIERARCHY_NODES = 20_000
    private const val MAX_ANIMATION_FRAMES = 10_000
    private val FACE_NAMES = listOf("north", "south", "east", "west", "up", "down")
}
