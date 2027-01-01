/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.content

data class ContentDefinition(
    val id: String,
    val hasBlockState: Boolean,
    val hasItemModel: Boolean,
    val blockProperties: Map<String, List<String>> = emptyMap(),
    val nonOpaque: Boolean = false,
    val luminance: Int = 0,
    val defaultProperties: Map<String, String>? = null,
    val consumesInteraction: Boolean = false,
    val mining: ContentMiningProperties? = null,
) {
    // Retain the original positional and Kotlin default-argument constructor ABI.
    constructor(id: String, hasBlockState: Boolean, hasItemModel: Boolean,
        blockProperties: Map<String, List<String>> = emptyMap(), nonOpaque: Boolean = false, luminance: Int = 0,
        defaultProperties: Map<String, String>? = null, consumesInteraction: Boolean = false,
    ) : this(id, hasBlockState, hasItemModel, blockProperties, nonOpaque, luminance, defaultProperties, consumesInteraction, null)

    init {
        require(mining == null || hasBlockState) { "Only blocks may declare mining properties." }
        require(luminance in 0..15) { "Content block luminance must be in 0..15." }
        require(blockProperties.size <= 32 && blockProperties.all { (name, values) ->
            name.length in 1..64 && values.size in 1..256 && values.distinct().size == values.size && values.all { it.length in 1..64 }
        }) { "Invalid content block property schema." }
        require(defaultProperties == null || defaultProperties.keys == blockProperties.keys &&
            defaultProperties.all { (name, value) -> value in blockProperties.getValue(name) }) { "Invalid default content block state." }
    }
}

enum class HeightAnchorType {
    ABSOLUTE,
    ABOVE_BOTTOM,
    BELOW_TOP,
}

data class HeightAnchor(
    val type: HeightAnchorType,
    val value: Int,
) {
    fun resolve(minY: Int, maxY: Int): Int = when (type) {
        HeightAnchorType.ABSOLUTE -> value.toLong()
        HeightAnchorType.ABOVE_BOTTOM -> minY.toLong() + value
        HeightAnchorType.BELOW_TOP -> maxY.toLong() - 1 - value
    }.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
}

data class OreTarget(
    val state: String,
    val block: String?,
    val tag: String?,
)

data class OreFeature(
    val id: String,
    val size: Int,
    val count: Int,
    val minHeight: HeightAnchor,
    val maxHeight: HeightAnchor,
    val targets: List<OreTarget>,
)

data class WorldContent(
    val namespace: String,
    val content: List<ContentDefinition>,
    val ores: List<OreFeature>,
    val fingerprint: String,
) {
    val blocks get() = content.filter(ContentDefinition::hasBlockState)
    val items get() = content.filter(ContentDefinition::hasItemModel)
}

