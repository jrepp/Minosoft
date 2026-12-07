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

/** Legacy particle geometry bridge shared with the shader transformer. */
internal object IrisParticleShaderSource {
    fun geometry(materialLogicalUvFunctions: String): String = """
        #version 330 core
        $materialLogicalUvFunctions
        layout (points) in;
        layout (triangle_strip, max_vertices = 4) out;

        uniform mat4 uViewProjectionMatrix;
        uniform mat4 gbufferModelView;
        uniform vec3 uCameraPosition;
        uniform vec3 uCameraRight;
        uniform vec3 uCameraUp;
        uniform vec3 sunPosition;

        in ParticleVertex {
            vec2 minUV;
            vec2 maxUV;
            flat uint textureArray;
            flat float textureLayer;
            float scale;
            vec4 color;
        } minosoftParticle[];

        out vec4 color;
        out vec2 coord0;
        out vec2 coord1;
        out vec2 uv;
        out vec2 texCoord;
        out vec2 lmCoord;
        out vec4 lmtexcoord;
        flat out float exposure;
        flat out float HELD_ITEM_BRIGHTNESS;
        flat out vec3 averageSkyCol_Clouds;
        flat out vec4 lightCol;
        flat out vec3 WsunVec;
        flat out vec4 dailyWeatherParams0;
        flat out vec4 dailyWeatherParams1;
        out vec3 position_view;
        out vec3 position_scene;
        out vec3 normal;
        out vec4 tint;
        flat out vec4 glColor;
        out vec2 light_levels;
        flat out uint material_mask;
        flat out mat3 tbn;
        flat out vec3 upVec;
        flat out vec3 sunVec;
        flat out vec3 northVec;
        flat out vec3 eastVec;
        flat out uint minosoftTextureArray;
        out float minosoftTextureLayer;
        flat out uint minosoftLightIndex;
        out float minosoftFogFragCoord;

        void minosoftEmitParticle(vec3 offset, vec2 particleUv) {
            vec3 position = gl_in[0].gl_Position.xyz + offset * minosoftParticle[0].scale;
            vec3 particleTangent = normalize(uCameraRight);
            vec3 particleBitangent = normalize(-uCameraUp);
            vec3 particleNormal = normalize(cross(uCameraRight, uCameraUp));
            minosoftTextureArray = minosoftParticle[0].textureArray;
            minosoftTextureLayer = minosoftParticle[0].textureLayer;
            vec2 logicalUv = minosoftMaterialLogicalUv(particleUv, minosoftTextureArray);
            gl_Position = uViewProjectionMatrix * vec4(position, 1.0);
            color = minosoftParticle[0].color;
            coord0 = logicalUv;
            coord1 = vec2(1.0);
            uv = logicalUv;
            texCoord = logicalUv;
            lmCoord = vec2(1.0);
            lmtexcoord = vec4(logicalUv, lmCoord);
            exposure = 0.0;
            HELD_ITEM_BRIGHTNESS = 0.0;
            averageSkyCol_Clouds = vec3(0.0);
            lightCol = vec4(0.0);
            WsunVec = vec3(0.0);
            dailyWeatherParams0 = vec4(0.0);
            dailyWeatherParams1 = vec4(0.0);
            position_scene = position - uCameraPosition;
            position_view = position_scene;
            normal = particleNormal;
            tint = minosoftParticle[0].color;
            glColor = tint;
            light_levels = vec2(1.0);
            material_mask = 0u;
            tbn = mat3(particleTangent, particleBitangent, particleNormal);
            upVec = normalize(gbufferModelView[1].xyz);
            sunVec = normalize(sunPosition);
            northVec = normalize(gbufferModelView[2].xyz);
            eastVec = normalize(gbufferModelView[0].xyz);
            minosoftLightIndex = 255u;
            minosoftFogFragCoord = length(position - uCameraPosition);
            EmitVertex();
        }
        void main() {
            minosoftEmitParticle(
                -(uCameraRight - uCameraUp),
                vec2(minosoftParticle[0].minUV.x, minosoftParticle[0].minUV.y)
            );
            minosoftEmitParticle(
                -(uCameraRight + uCameraUp),
                vec2(minosoftParticle[0].minUV.x, minosoftParticle[0].maxUV.y)
            );
            minosoftEmitParticle(
                uCameraRight + uCameraUp,
                vec2(minosoftParticle[0].maxUV.x, minosoftParticle[0].minUV.y)
            );
            minosoftEmitParticle(
                uCameraRight - uCameraUp,
                vec2(minosoftParticle[0].maxUV.x, minosoftParticle[0].maxUV.y)
            );
            EndPrimitive();
        }
    """.trimIndent()

}
