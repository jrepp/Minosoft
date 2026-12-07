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

/** Adapts retained caster geometry to the pack's unmodified shadow vertex body. */
internal object IrisShadowVertexInputs {
    val SOURCE = """
        // minosoft:scene_bridge SKELETAL SKELETAL_TINTED uTextures,uSkeletalBuffer
        // minosoft:scene_bridge SKELETAL SKELETAL_LIGHTMAP uTextures,uSkeletalBuffer
        // minosoft:scene_bridge PLAYER_SKELETAL PLAYER uTextures,uSkeletalBuffer,uIndexLayer,uSkinParts,uInflate,uHideBase,uFeaturePart
        // minosoft:scene_bridge BLOCK_FEATURE BLOCK uTextures,uMatrix
        // minosoft:scene_bridge BLOCK_FEATURE FLASHING_BLOCK uTextures,uMatrix
        // minosoft:scene_bridge POSITION_TEXTURE ENTITY_FLAME uTextures,uMatrix
        // minosoft:texture_array_index minosoftTextureArray
        flat out uint minosoftTextureArray;
        out float minosoftTextureLayer;
        uniform mat4 gbufferModelView;

        vec3 vinPosition;
        float vinTexture;
        vec3 vaNormal;
        vec4 at_tangent;
        vec2 minosoftMcEntity = vec2(-1.0, 0.0);
        vec4 minosoftMidBlock = vec4(0.0);
        vec2 minosoftCasterUv;
        vec2 minosoftCasterMidUv;
        vec2 minosoftTerrainUv() {
            return minosoftMaterialLogicalUv(minosoftCasterUv, minosoftTextureArray);
        }
        #define mc_midTexCoord minosoftMaterialLogicalUv(minosoftCasterMidUv, minosoftTextureArray)
        vec2 minosoftTerrainLightUv() { return vec2(240.0); }
        vec4 minosoftTerrainColor() { return vec4(1.0); }

        layout (location = 0) in vec3 minosoftCasterPosition;
        #if defined(MINOSOFT_STATE_ABI_SKELETAL_TINTED) || defined(MINOSOFT_STATE_ABI_SKELETAL_LIGHTMAP) || defined(MINOSOFT_STATE_ABI_PLAYER)
        layout (location = 1) in vec2 minosoftCasterPhysicalUv;
        layout (location = 2) in float minosoftCasterPackedNormal;
        #include "minosoft:skeletal/buffer"
        #include "minosoft:skeletal/shade"
        #if defined(MINOSOFT_STATE_ABI_PLAYER)
        layout (location = 3) in vec2 minosoftCasterPhysicalMidUv;
        layout (location = 4) in vec4 minosoftCasterTangent;
        uniform uint uIndexLayer;
        uniform uint uSkinParts;
        uniform float uInflate;
        uniform bool uHideBase;
        uniform uint uFeaturePart;
        #else
        layout (location = 3) in float minosoftCasterTexture;
        layout (location = 4) in vec2 minosoftCasterPhysicalMidUv;
        layout (location = 5) in vec4 minosoftCasterTangent;
        layout (location = 6) in vec3 minosoftCasterNormal;
        #endif
        bool minosoftPrepareShadowInputs() {
            uint packed = floatBitsToUint(minosoftCasterPackedNormal);
            vec3 localPosition = minosoftCasterPosition;
            #if defined(MINOSOFT_STATE_ABI_PLAYER)
            vec3 localNormal = decodeNormal(packed & 0xFFFu);
            #else
            vec3 localNormal = minosoftCasterNormal;
            #endif
            #if defined(MINOSOFT_STATE_ABI_PLAYER)
            uint skinPart = (packed >> 19u) & 0xFFu;
            if ((skinPart >= 0xF0u && skinPart != uFeaturePart) ||
                (skinPart == 0u && uHideBase) ||
                (skinPart > 0u && skinPart < 0xF0u && ((1u << (skinPart - 1u)) & uSkinParts) == 0u)) return false;
            localPosition += localNormal * uInflate;
            vinTexture = uintBitsToFloat(uIndexLayer);
            #else
            vinTexture = minosoftCasterTexture;
            #endif
            mat4 transform = uSkeletalTransforms[(packed >> 12u) & 0x7Fu];
            vinPosition = (transform * vec4(localPosition, 1.0)).xyz;
            vaNormal = applyFlatNormalCorrection(transformNormal(localNormal, transform), packed);
            at_tangent = vec4(normalize(mat3(transform) * minosoftCasterTangent.xyz), minosoftCasterTangent.w);
            minosoftCasterUv = minosoftCasterPhysicalUv;
            minosoftCasterMidUv = minosoftCasterPhysicalMidUv;
            return true;
        }
        #else
        uniform mat4 uMatrix;
        layout (location = 2) in float minosoftCasterTexture;
        #if defined(MINOSOFT_STATE_ABI_BLOCK) || defined(MINOSOFT_STATE_ABI_FLASHING_BLOCK)
        layout (location = 1) in float minosoftCasterPackedUv;
        layout (location = 4) in vec2 minosoftCasterPhysicalMidUv;
        layout (location = 5) in vec3 minosoftCasterNormal;
        layout (location = 6) in vec4 minosoftCasterTangent;
        #else
        layout (location = 1) in vec2 minosoftCasterPhysicalUv;
        layout (location = 4) in vec3 minosoftCasterNormal;
        layout (location = 5) in vec4 minosoftCasterTangent;
        layout (location = 6) in vec2 minosoftCasterPhysicalMidUv;
        #endif
        bool minosoftPrepareShadowInputs() {
            vinPosition = (uMatrix * vec4(minosoftCasterPosition, 1.0)).xyz;
            vaNormal = normalize(mat3(uMatrix) * minosoftCasterNormal);
            at_tangent = vec4(normalize(mat3(uMatrix) * minosoftCasterTangent.xyz), minosoftCasterTangent.w);
            vinTexture = minosoftCasterTexture;
            #if defined(MINOSOFT_STATE_ABI_BLOCK) || defined(MINOSOFT_STATE_ABI_FLASHING_BLOCK)
            uint uv = floatBitsToUint(minosoftCasterPackedUv);
            minosoftCasterUv = vec2(float((uv >> 12u) & 0xFFFu), float(uv & 0xFFFu)) / 4095.0;
            #else
            minosoftCasterUv = minosoftCasterPhysicalUv;
            #endif
            minosoftCasterMidUv = minosoftCasterPhysicalMidUv;
            return true;
        }
        #endif
    """.trimIndent()
}
