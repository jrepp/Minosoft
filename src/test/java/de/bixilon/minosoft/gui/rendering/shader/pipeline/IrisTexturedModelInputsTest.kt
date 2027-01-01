/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.shader.pipeline

import de.bixilon.minosoft.gui.rendering.shader.SceneStateAbi
import kotlin.test.*

class IrisTexturedModelInputsTest {
    @Test
    fun `model bridge retains matrix RGBA and opacity while flame remains independent`() {
        val result = IrisLegacyShaderTransformer.transform("gbuffers_entities", ShaderProgramPhase.ENTITY,
            "#version 330 compatibility\nvoid main() { gl_Position = ftransform(); }",
            "#version 330 compatibility\nuniform sampler2D gtexture; void main() { gl_FragData[0] = texture(gtexture, vec2(0)); }")
        assertContains(result.vertex,"minosoft:scene_bridge POSITION_TEXTURE TEXTURED_MODEL")
        assertContains(result.vertex,"tint.a *= uOpacity;")
        assertContains(result.vertex,"worldPosition = uMatrix * vec4(vinPosition, 1.0)")
        assertContains(result.vertex,"float(packedColor & 255u)")
        assertContains(result.vertex,"tint = vec4(1.0);")
        val uniforms = requireNotNull(IrisSceneUniforms.supported[SceneStateAbi.TEXTURED_MODEL])
        assertTrue(uniforms.containsAll(setOf("uMatrix","uOpacity","uTextures","fog")))
        assertFalse(requireNotNull(IrisSceneUniforms.supported[SceneStateAbi.ENTITY_FLAME]).contains("uOpacity"))
        assertTrue(SceneStateAbi.entries.all { it in IrisSceneUniforms.supported })
    }
}
