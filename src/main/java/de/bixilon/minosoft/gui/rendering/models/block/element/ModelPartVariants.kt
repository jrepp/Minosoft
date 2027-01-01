/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.models.block.element

import java.util.Collections

/** Bounded native alternatives; source adapters translate their model data before rendering. */
class ModelPartVariants(groups: List<List<List<ModelQuad>>>, defaults: List<Int>) {
    val groups: List<List<List<ModelQuad>>> = Collections.unmodifiableList(groups.map { group ->
        Collections.unmodifiableList(group.map { Collections.unmodifiableList(ArrayList(it)) })
    })
    val defaults: List<Int> = Collections.unmodifiableList(ArrayList(defaults))
    init {
        require(groups.size in 1..64 && groups.all { it.size in 1..16 })
        require(groups.sumOf { group -> group.sumOf { it.size } } <= 4096)
        require(defaults.size == groups.size && defaults.indices.all { defaults[it] in groups[it].indices })
    }
    fun defaultQuads(): List<ModelQuad> = groups.indices.flatMap { groups[it][defaults[it]] }
    fun json(): Map<String, Any> = mapOf("groups" to groups.map { group -> group.map { it.map(ModelQuad::json) } }, "defaults" to defaults)
    companion object {
        const val FIELD = "minosoft:parts"
        fun read(value: Any): ModelPartVariants {
            require(value is Map<*, *> && value.keys == setOf("groups", "defaults"))
            val groups = value["groups"]; require(groups is List<*> && groups.size in 1..64)
            var count = 0
            val parsed = groups.map { group ->
                require(group is List<*> && group.size in 1..16)
                group.map { alternative ->
                    require(alternative is List<*>); count += alternative.size; require(count <= 4096)
                    ModelQuad.read(alternative)
                }
            }
            val defaults = value["defaults"]; require(defaults is List<*> && defaults.size == groups.size)
            return ModelPartVariants(parsed, defaults.map { require(it is Number && it.toDouble() == it.toInt().toDouble()); it.toInt() })
        }
    }
}

/** Implemented by native state holders; callers receive a detached selection. */
interface ModelPartVariantState {
    fun modelPartSelection(): IntArray
}

/** Optional replicated material colors; the returned array is detached from mutable entity state. */
interface ModelTintState {
    fun modelTints(): de.bixilon.minosoft.data.text.formatting.color.RGBArray
}
