/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.gui.rendering.system.base.texture.array

/** Preserve resolution buckets while splitting their layers across bounded physical sampler pages. */
object StaticTextureArrayPaging {
    data class Page(val bucket: Int, val first: Int, val count: Int)
    fun plan(counts: IntArray, layers: Int, samplers: Int): List<Page> {
        require(layers in 1..65_536 && samplers in 1..16 && counts.size in 1..samplers && counts.all { it >= 0 })
        val pages = counts.sumOf { maxOf(1L, (it.toLong() + layers - 1L) / layers) }
        require(pages <= samplers) { "Static texture layers require $pages sampler pages, but only $samplers are available." }
        val result = counts.mapIndexed { bucket, count -> Page(bucket, 0, minOf(count, layers)) }.toMutableList()
        for ((bucket, count) in counts.withIndex()) {
            var first = layers
            while (first < count) {
                result += Page(bucket, first, minOf(count - first, layers))
                first = Math.addExact(first, layers)
            }
        }
        return result
    }
}
