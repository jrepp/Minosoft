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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IrisBlissHandTransformerTest {
    @Test
    fun `Bliss forward lighting selects current hand depth over DH background`() {
        val transformedSetup = IrisBlissHandTransformer.transform(
            "composite1",
            ShaderProgramPhase.COMPOSITE,
            stages(blissLightingSetupFragment()),
        )
        assertContains(
            transformedSetup.fragment,
            "z = texture2D(depthtex0,texcoord).x;",
        )
        assertContains(transformedSetup.fragment, "convertHandDepth(z);")

        val transformedLighting = IrisBlissHandTransformer.transform(
            "composite2",
            ShaderProgramPhase.COMPOSITE,
            stages(blissForwardLightingFragment()),
        )
        assertContains(
            transformedLighting.fragment,
            "bool hand = abs(opaqueMasks-0.75) < 0.01 && z0 < 1.0;",
        )
        assertContains(transformedLighting.fragment, "z = z0;")
        assertContains(transformedLighting.fragment, "swappedDepth = z0;")
        assertContains(transformedLighting.fragment, "isDHrange = false;")
        assertContains(transformedLighting.fragment, "normal = decode(dataUnpacked0.yw);")
        assertContains(
            transformedLighting.fragment,
            "vec3 viewPos = toScreenSpace_DH(texcoord, z, DH_depth1);",
        )
    }

    @Test
    fun `Bliss hand pixels reject temporal world history`() {
        val transformed = IrisBlissHandTransformer.transform(
            "composite6",
            ShaderProgramPhase.COMPOSITE,
            stages(blissFragment()),
        )

        assertContains(
            transformed.fragment,
            "if(hand) blendingFactor = 1.0; // minosoft: reject world history on the hand",
        )
    }

    @Test
    fun `DH-only background validates the current hand depth and preserves stale marker rejection`() {
        val transformed = IrisBlissHandTransformer.transform(
            "composite6",
            ShaderProgramPhase.COMPOSITE,
            stages(blissFragment()),
        )

        assertContains(
            transformed.fragment,
            "bool hand = abs(dataUnpacked-0.75) < 0.01 && texture2D(depthtex0,taauTC).x < 1.0;",
        )
        assertFalse("texture2D(depthtex1,taauTC).x < 1.0" in transformed.fragment)

        fun classifiedAsHand(marker: Double, sampledDepth: Double): Boolean =
            kotlin.math.abs(marker - 0.75) < 0.01 && sampledDepth < 1.0

        val nativeBackgroundDepth = 1.0
        val currentHandDepth = 0.2
        assertFalse(classifiedAsHand(0.75, nativeBackgroundDepth))
        assertTrue(classifiedAsHand(0.75, currentHandDepth))
        assertFalse(classifiedAsHand(0.55, currentHandDepth))
        assertFalse(classifiedAsHand(0.75, 1.0))
    }

    @Test
    fun `changed Bliss hand history rule fails closed`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            IrisBlissHandTransformer.transform(
                "composite6",
                ShaderProgramPhase.COMPOSITE,
                stages(blissFragment().replace("clamp(length(velocity/texelSize),blendingFactor,1.0)", "0.5")),
            )
        }

        assertContains(failure.message.orEmpty(), "Bliss hand TAA history rule changed")
    }

    @Test
    fun `changed Bliss hand depth rule fails closed`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            IrisBlissHandTransformer.transform(
                "composite6",
                ShaderProgramPhase.COMPOSITE,
                stages(blissFragment().replace("depthtex1", "dhDepthTex1")),
            )
        }

        assertContains(failure.message.orEmpty(), "Bliss hand current-depth rule changed")
    }

    @Test
    fun `changed Bliss forward hand depth rule fails closed`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            IrisBlissHandTransformer.transform(
                "composite2",
                ShaderProgramPhase.COMPOSITE,
                stages(blissForwardLightingFragment().replace("z < 1.0", "z <= 1.0")),
            )
        }

        assertContains(failure.message.orEmpty(), "Bliss forward hand classifier changed")
    }

    @Test
    fun `unrelated composite is unchanged`() {
        val original = stages("void main() { gl_FragData[0] = vec4(1.0); }")
        assertEquals(
            original,
            IrisBlissHandTransformer.transform(
                "composite6",
                ShaderProgramPhase.COMPOSITE,
                original,
            ),
        )
    }

    private fun blissFragment() = """
        const bool colortex5Clear = false;
        vec4 computeTAA(vec2 texcoord, bool hand){
            float blendingFactor = BLEND_FACTOR;
            if(hand) blendingFactor = clamp(length(velocity/texelSize),blendingFactor,1.0);
            return vec4(blendingFactor);
        }
        void main() {
            bool hand = abs(dataUnpacked-0.75) < 0.01 && texture2D(depthtex1,taauTC).x < 1.0;
        }
    """.trimIndent()

    private fun blissLightingSetupFragment() =
        """
            /* RENDERTARGETS:3,14,12*/
            void main() {
                float z = texture2D(depthtex1,texcoord).x;
                bool hand = abs(dataUnpacked1.w-0.75) < 0.01;
        """.trimIndent() +
            "\nif(hand){\n\t\tconvertHandDepth(z);\n\t}\n" +
            """
                vec3 viewPos = toScreenSpace_DH(texcoord, z, DH_depth1);
            }
            """.trimIndent()

    private fun blissForwardLightingFragment() =
        """
            void BilateralUpscale_REUSE_Z() {}
            void main() {
                /* DRAWBUFFERS:3 */
                float z0 = texture2D(depthtex0,texcoord).x;
                float z = texture2D(depthtex1,texcoord).x;
                float swappedDepth = z;
                bool isDHrange = z >= 1.0;
                float DH_mixedLinearZ = sqrt(texture2D(colortex12,texcoord).a/65000.0);
                vec4 dataUnpacked0 = vec4(0.0);
                vec4 normalAndAO = vec4(0.0);
                vec3 normal = vec3(0.0);
                vec3 FlatNormals = vec3(0.0);
                vec3 slopednormal = normal;
                float vanilla_AO = 0.0;
                float opaqueMasks = 0.75;
                bool hand = abs(opaqueMasks-0.75) < 0.01 && z < 1.0;
        """.trimIndent() +
            "\nif(hand){\n\t\t\tconvertHandDepth(z);\n\t\t\tconvertHandDepth(z0);\n\t\t}\n" +
            """
                vec3 viewPos = toScreenSpace_DH(texcoord, z, DH_depth1);
            }
            """.trimIndent()

    private fun stages(fragment: String) = IrisLegacyShaderTransformer.Stages(
        vertex = "#version 330 compatibility\nvoid main() { gl_Position = ftransform(); }",
        fragment = fragment,
    )
}
