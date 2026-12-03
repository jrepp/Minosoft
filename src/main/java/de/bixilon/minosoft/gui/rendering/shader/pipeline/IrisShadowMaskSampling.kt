/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.gui.rendering.shader.pipeline

/** Specializes the retained static shadow mask, independently of pack LOD or wrap choices. */
internal object IrisShadowMaskSampling {
    private val SAMPLE = Regex(
        """\bvec4\s+(minosoftSampleSceneTexture(?:Lod|Grad)?|minosoftSampleTexture(?:Lod|Grad)?|minosoftTextureArraySample)\s*\(\s*vec2\s+uv\b[^)]*\)\s*\{""",
    )

    fun transform(source: String): String {
        val first = SAMPLE.find(source) ?: return source
        val scene = "minosoftSceneTextureArray" in source
        val array = if (scene) "minosoftSceneTextureArray" else "minosoftTextureArray"
        val layer = if (scene) "minosoftSceneTextureLayer" else "minosoftTextureLayer"
        val functions = buildString {
            appendLine("vec3 minosoftShadowMaskCoordinate(vec2 uv, float layer, ivec3 size) {")
            appendLine("    vec2 halfTexel = 0.5 / vec2(size.xy);")
            // Static material layers contain diffuse, normal and specular vertical thirds.
            appendLine("    vec2 coordinate = clamp(vec2(uv.x, uv.y / 3.0), halfTexel, vec2(1.0, 1.0 / 3.0) - halfTexel);")
            appendLine("    return vec3(coordinate, layer);")
            appendLine("}")
            appendLine("vec4 minosoftSampleShadowMask(vec2 uv) {")
            appendLine("    switch ($array) {")
            for (slot in 0 until 16) {
                appendLine("        case ${slot}u: return textureLod(uTextures[$slot], minosoftShadowMaskCoordinate(uv, $layer, textureSize(uTextures[$slot], 0)), 0.0);")
            }
            appendLine("        default: return vec4(0.0);")
            appendLine("    }")
            appendLine("}")
        }
        val rewritten = SAMPLE.replace(source) { "${it.value}\n    return minosoftSampleShadowMask(uv);" }
        return rewritten.substring(0, first.range.first) + functions + rewritten.substring(first.range.first)
    }
}
