/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.gui.rendering.shader.pipeline

/** Local textured-geometry inputs shared by flame and RGBA model scene routes. */
internal object IrisTexturedModelInputs {
    val source = """
        #elif defined(MINOSOFT_STATE_ABI_ENTITY_FLAME) || defined(MINOSOFT_STATE_ABI_TEXTURED_MODEL)
        layout (location = 0) in vec3 vinPosition;
        layout (location = 1) in vec2 vinUV;
        layout (location = 2) in float vinTexture;
        layout (location = 4) in vec3 vinNormal;
        layout (location = 5) in vec4 vinTangent;
        layout (location = 6) in vec2 vinMidUV;
        #ifdef MINOSOFT_STATE_ABI_TEXTURED_MODEL
        layout (location = 3) in float vinTintColor;
        uniform float uOpacity;
        #endif
        uniform mat4 uMatrix;
        void main() {
            vec4 worldPosition = uMatrix * vec4(vinPosition, 1.0);
            vec3 minosoftNormal = normalize((uMatrix * vec4(vinNormal, 0.0)).xyz);
            vec3 minosoftTangent = normalize((uMatrix * vec4(vinTangent.xyz, 0.0)).xyz);
            uint packedTexture = floatBitsToUint(vinTexture);
            minosoftSceneTextureArray = packedTexture >> 28u;
            minosoftSceneTextureLayer = float((packedTexture >> 12u) & 0xFFFFu);
            minosoftPrepareEntityUv(vinUV, vinMidUV);
            lmCoord = vec2(1.0);
            scene_pos = worldPosition.xyz;
            normal = minosoftNormal;
            #ifdef MINOSOFT_STATE_ABI_TEXTURED_MODEL
            uint packedColor = floatBitsToUint(vinTintColor);
            tint = vec4(float((packedColor >> 24u) & 255u), float((packedColor >> 16u) & 255u), float((packedColor >> 8u) & 255u), float(packedColor & 255u)) / 255.0;
            tint.a *= uOpacity;
            #else
            tint = vec4(1.0);
            #endif
            glColor = tint;
            light_levels = vec2(1.0);
            material_mask = uint(max(entityId - 10000, 0));
            tbn = mat3(1.0);
            upVec = normalize(gbufferModelView[1].xyz);
            sunVec = normalize(sunPosition);
            northVec = normalize(gbufferModelView[2].xyz);
            eastVec = normalize(gbufferModelView[0].xyz);
            minosoftPrepareEntityPbr(
                scene_pos,
                normal,
                vec4(minosoftTangent, vinTangent.w)
            );
            gl_Position = uViewProjectionMatrix * worldPosition;
        }
    """.trimIndent()
}
