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

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class IrisBlissSnowTransformerTest {
    private val output = "gl_FragData[0].rgb = (Indirect_lighting + Direct_lighting) * albedo;"
    private val source = """
        /* DRAWBUFFERS:3 */
        bool hand; vec4 SpecularTex; vec3 WsunVec, unsigned_WsunVec, slopednormal, feetPlayerPos_normalized;
        vec3 DirectLightColor; float Shadows, NdotL, rainStrength;
        $output
    """.trimIndent()

    @Test
    fun daylightHighlightIsShadowedAndIdempotent() {
        val result = IrisBlissSnowTransformer.inject(source)
        assertContains(result, "DirectLightColor * Shadows * NdotL")
        assertContains(result, "unsigned_WsunVec.y")
        assertContains(result, "minosoftSnowProfile")
        assertEquals(result, IrisBlissSnowTransformer.inject(result))
    }

    @Test
    fun unrelatedOrAmbiguousSourcesPassThrough() {
        for (text in listOf(output, source + output, source.replace("rainStrength", "other"))) {
            assertEquals(text, IrisBlissSnowTransformer.inject(text))
        }
    }
}
