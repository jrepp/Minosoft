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

/** Keeps Bliss hand lighting and history in the current hand's depth space. */
internal object IrisBlissHandTransformer {
    fun transform(
        name: String,
        phase: ShaderProgramPhase,
        stages: IrisLegacyShaderTransformer.Stages,
    ): IrisLegacyShaderTransformer.Stages {
        if (phase != ShaderProgramPhase.COMPOSITE) return stages

        val fragment = stages.fragment.replace("\r\n", "\n").replace('\r', '\n')
        return when (name) {
            "composite1" -> stages.copy(fragment = correctLightingInputs(fragment))
            "composite2" -> stages.copy(fragment = correctForwardLighting(fragment))
            "composite6" -> stages.copy(fragment = rejectTemporalHistory(fragment))
            else -> stages
        }
    }

    private fun correctLightingInputs(fragment: String): String {
        if (
            "/* RENDERTARGETS:3,14,12*/" !in fragment ||
            "bool hand = abs(dataUnpacked1.w-0.75) < 0.01;" !in fragment ||
            "vec3 viewPos = toScreenSpace_DH" !in fragment
        ) {
            return fragment
        }
        val authored = "if(hand){\n\t\tconvertHandDepth(z);\n\t}"
        val corrected =
            "if(hand){\n\t\tz = texture2D(depthtex0,texcoord).x;\n\t\tconvertHandDepth(z);\n\t}"
        return replaceUnique(fragment, authored, corrected, "Bliss hand lighting-depth rule changed")
    }

    private fun correctForwardLighting(fragment: String): String {
        if (
            "void BilateralUpscale_REUSE_Z" !in fragment ||
            "float DH_mixedLinearZ = sqrt(texture2D(colortex12,texcoord).a/65000.0);" !in fragment ||
            "/* DRAWBUFFERS:3 */" !in fragment
        ) {
            return fragment
        }
        val classifier = "bool hand = abs(opaqueMasks-0.75) < 0.01 && z < 1.0;"
        var corrected = replaceUnique(
            fragment,
            classifier,
            "bool hand = abs(opaqueMasks-0.75) < 0.01 && z0 < 1.0;" +
                " // minosoft: validate the current hand depth before DH background selection",
            "Bliss forward hand classifier changed",
        )
        val authoredDepth =
            "if(hand){\n\t\t\tconvertHandDepth(z);\n\t\t\tconvertHandDepth(z0);\n\t\t}"
        val currentDepth = """
            if(hand){
                        z = z0;
                        swappedDepth = z0;
                        isDHrange = false;
                        normal = decode(dataUnpacked0.yw);
                        FlatNormals = normalAndAO.rgb * 2.0 - 1.0;
                        slopednormal = normal;
                        vanilla_AO = clamp(texture2D(colortex15,texcoord).a,0.0,1.0);
                        convertHandDepth(z);
                        convertHandDepth(z0);
                    }
        """.trimIndent()
        corrected = replaceUnique(
            corrected,
            authoredDepth,
            currentDepth,
            "Bliss forward hand depth selection changed",
        )
        return corrected
    }

    private fun rejectTemporalHistory(fragment: String): String {
        if (
            "vec4 computeTAA(vec2 texcoord, bool hand){" !in fragment ||
            "bool hand = abs(dataUnpacked-0.75) < 0.01" !in fragment ||
            "const bool colortex5Clear = false;" !in fragment
        ) {
            return fragment
        }

        val authoredClassifier =
            "bool hand = abs(dataUnpacked-0.75) < 0.01 && texture2D(depthtex1,taauTC).x < 1.0;"
        val classifierStart = fragment.indexOf(authoredClassifier)
        require(classifierStart >= 0) { "Bliss hand current-depth rule changed before rejection correction" }
        require(fragment.indexOf(authoredClassifier, classifierStart + authoredClassifier.length) < 0) {
            "Bliss hand current-depth rule changed before rejection correction: duplicate source block"
        }
        val currentDepthClassifier =
            "bool hand = abs(dataUnpacked-0.75) < 0.01 && texture2D(depthtex0,taauTC).x < 1.0;" +
                " // minosoft: validate the current hand draw, not pre-hand background depth"
        val correctedClassifier = fragment.replaceRange(
            classifierStart,
            classifierStart + authoredClassifier.length,
            currentDepthClassifier,
        )

        val authoredHistory =
            "if(hand) blendingFactor = clamp(length(velocity/texelSize),blendingFactor,1.0);"
        val historyStart = correctedClassifier.indexOf(authoredHistory)
        require(historyStart >= 0) { "Bliss hand TAA history rule changed before rejection correction" }
        require(correctedClassifier.indexOf(authoredHistory, historyStart + authoredHistory.length) < 0) {
            "Bliss hand TAA history rule changed before rejection correction: duplicate source block"
        }
        return correctedClassifier.replaceRange(
            historyStart,
            historyStart + authoredHistory.length,
            "if(hand) blendingFactor = 1.0; // minosoft: reject world history on the hand",
        )
    }

    private fun replaceUnique(fragment: String, authored: String, corrected: String, message: String): String {
        val start = fragment.indexOf(authored)
        require(start >= 0) { "$message before correction" }
        require(fragment.indexOf(authored, start + authored.length) < 0) { "$message: duplicate source block" }
        return fragment.replaceRange(start, start + authored.length, corrected)
    }
}
