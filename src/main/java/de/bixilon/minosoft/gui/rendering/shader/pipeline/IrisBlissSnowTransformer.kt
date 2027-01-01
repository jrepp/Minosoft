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

/** LANTERN-1 opt-in for the Forge snow LabPBR profile in Bliss 2.1. */
internal object IrisBlissSnowTransformer {
    private val enabled = System.getenv("MINOSOFT_BLISS_SNOW") == "1"
    private const val ANCHOR = "gl_FragData[0].rgb = (Indirect_lighting + Direct_lighting) * albedo;"

    fun transform(
        name: String,
        phase: ShaderProgramPhase,
        stages: IrisLegacyShaderTransformer.Stages,
    ): IrisLegacyShaderTransformer.Stages {
        if (!enabled || phase != ShaderProgramPhase.COMPOSITE || !name.startsWith("composite")) return stages
        return stages.copy(fragment = inject(stages.fragment))
    }

    internal fun inject(source: String): String {
        if ("minosoftSnowSun" in source || "/* DRAWBUFFERS:3 */" !in source) return source
        if (source.indexOf(ANCHOR) < 0 || source.indexOf(ANCHOR) != source.lastIndexOf(ANCHOR)) return source
        if (!listOf("SpecularTex", "WsunVec", "unsigned_WsunVec", "slopednormal", "feetPlayerPos_normalized",
                "DirectLightColor", "Shadows", "NdotL", "rainStrength", "bool hand").all { it in source }) return source
        return source.replace(ANCHOR, ANCHOR + HIGHLIGHT)
    }

    // The two bytes are the Forge snow smoothness and dielectric F0. Restrict
    // the response to neutral bright surfaces and let Bliss handle HDR bloom.
    private val HIGHLIGHT = """
        #ifdef OVERWORLD_SHADER
        vec2 minosoftSnowProfile = abs(SpecularTex.rg * 255.0 - vec2(70.0, 6.0));
        if (!hand && max(minosoftSnowProfile.x, minosoftSnowProfile.y) < 0.55) {
            float minosoftSnowSun = smoothstep(0.04, 0.42, unsigned_WsunVec.y) * (1.0 - rainStrength);
            float snowWhite = smoothstep(0.34, 0.76, min(albedo.r, min(albedo.g, albedo.b)));
            vec3 snowHalf = WsunVec - feetPlayerPos_normalized;
            snowHalf *= inversesqrt(max(0.0001, dot(snowHalf, snowHalf)));
            float snowLobe = pow(clamp(dot(slopednormal, snowHalf), 0.0, 1.0), 12.0);
            gl_FragData[0].rgb += DirectLightColor * Shadows * NdotL *
                (minosoftSnowSun * snowWhite * (0.44 + 1.15 * snowLobe));
        }
        #endif

    """
}
