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
import kotlin.test.assertFalse

class IrisBlockAtlasShaderTest {
    @Test
    fun `source native block atlas retains face array and layer metadata`() {
        val transformed = IrisLegacyShaderTransformer.transformSourceNativeBlockAtlas(
            IrisLegacyShaderTransformer.Stages(
                vertex = """
                    #version 330 core
                    $FACE_DATA_SOURCE
                    uint minosoftTextureArray;
                    float minosoftTextureLayer;
                    vec4 glColor;
                    vec2 lmCoordM;
                    void store() {
                        vec2 origin = vec2(0.0);
                        float textureRad = 0.5;
                        uvec4 packed = packFaceData(faceData(
                            glColor.rgb,
                            vec2(lmCoordM.x * 0.99 + 0.001, lmCoordM.y),
                            vec3(origin, textureRad)
                        ));
                    }
                """.trimIndent(),
                fragment = """
                    #version 330 core
                    uniform sampler2D textureAtlas;
                    uniform ivec2 atlasSize;
                    $FACE_DATA_SOURCE
                    ivec2 minosoftSampleTextureArraySize(uint textureArray, int lod) {
                        return ivec2(16);
                    }
                    vec4 minosoftSampleTextureArrayLod(
                        uint textureArray,
                        float textureLayer,
                        vec2 uv,
                        float lod
                    ) {
                        return vec4(uv, textureLayer, lod);
                    }
                    vec4 reflectFace(ivec3 voxelPos, vec3 normal) {
                        faceData faceData = getFaceData(voxelPos, normal);
                        vec2 size = textureSize(textureAtlas, 0);
                        vec2 textureCoord = faceData.textureBounds.xy;
                        float lod = 0.0;
                        return texture2DLod(textureAtlas, textureCoord, lod) +
                            vec4(size + atlasSize, 0.0, 0.0);
                    }
                """.trimIndent(),
            ),
            "textureAtlas",
        )

        assertContains(transformed.vertex, "uint minosoftTextureArray;")
        assertContains(transformed.vertex, "uint minosoftTextureLayer;")
        assertContains(transformed.vertex, "(textureLayer << 16u) | uv.z")
        assertContains(transformed.vertex, "float(textureArray) / 255.0")
        assertContains(transformed.vertex, "minosoftTextureArray,")
        assertContains(transformed.vertex, "uint(minosoftTextureLayer)")
        assertFalse("uniform sampler2D textureAtlas" in transformed.fragment)
        assertContains(
            transformed.fragment,
            "minosoftSampleTextureArraySize(faceData.minosoftTextureArray, 0)",
        )
        assertFalse("uniform ivec2 atlasSize" in transformed.fragment)
        assertFalse(Regex("""\batlasSize\b""").containsMatchIn(transformed.fragment))
        assertContains(
            transformed.fragment,
            "minosoftSampleTextureArrayLod(" +
                "faceData.minosoftTextureArray, float(faceData.minosoftTextureLayer), textureCoord, lod)",
        )
        assertContains(transformed.fragment, "data.y >> 16u")
        assertContains(transformed.fragment, "data.y & 65535u")
    }

    @Test
    fun `source native block atlas injects compactable fullscreen array sampling`() {
        val transformed = IrisLegacyShaderTransformer.transformSourceNativeBlockAtlas(
            IrisLegacyShaderTransformer.Stages(
                vertex = """
                    #version 330 core
                    void main() { gl_Position = vec4(0.0); }
                """.trimIndent(),
                fragment = """
                    #version 330 core
                    uniform sampler2D textureAtlas;
                    uniform ivec2 atlasSize;
                    struct ReflectedFace {
                        uint minosoftTextureArray;
                        uint minosoftTextureLayer;
                    };
                    out vec4 color;
                    void main() {
                        ReflectedFace faceData = ReflectedFace(7u, 4u);
                        vec2 textureCoord = vec2(0.5);
                        float lod = 0.0;
                        color = texture2DLod(textureAtlas, textureCoord, lod) +
                            vec4(atlasSize, 0.0, 0.0);
                    }
                """.trimIndent(),
            ),
            "textureAtlas",
        )
        val specialized = IrisLegacyShaderTransformer.specializeTextureArrays(
            transformed.fragment,
            physicalSlots = listOf(3, 7),
            companionSlots = listOf(7),
        )

        assertContains(transformed.fragment, "uniform sampler2DArray uTextures[16];")
        assertContains(
            transformed.fragment,
            "minosoftSampleTextureArraySize(faceData.minosoftTextureArray, 0)",
        )
        assertContains(
            transformed.fragment,
            "minosoftSampleTextureArrayLod(" +
                "faceData.minosoftTextureArray, float(faceData.minosoftTextureLayer), textureCoord, lod)",
        )
        assertFalse(Regex("""\batlasSize\b""").containsMatchIn(transformed.fragment))
        assertContains(specialized, "uniform sampler2DArray uTextures[2];")
        assertContains(
            specialized,
            "case 7u: return textureLod(uTextures[1], minosoftStaticTextureCoordinate(coordinate), lod);",
        )
        assertContains(
            specialized,
            "case 7u: return minosoftStaticTextureSize(textureSize(uTextures[1], lod));",
        )
        assertFalse("case 0u:" in specialized)
    }

    private companion object {
        val FACE_DATA_SOURCE = """
            struct faceData {
                vec3 glColor;
                vec2 lightmap;
                vec3 textureBounds;
            };
            uvec4 blockData[1];
            int getFaceIndex(ivec3 voxelPos, vec3 normal) { return 0; }
            uvec4 packFaceData(faceData data) {
                uvec3 uv = uvec3(clamp(data.textureBounds * 65536.0, 0.0, 65535.0));
                uvec2 lightmap = uvec2(clamp(data.lightmap * 65536.0, 0.0, 65535.0));
                return uvec4(
                    (uv.x << 16u) | uv.y,
                    uv.z,
                    packUnorm4x8(vec4(data.glColor, 0.0)),
                    (lightmap.x << 16u) | lightmap.y
                );
            }
            faceData getFaceData(ivec3 voxelPos, vec3 normal) {
                uvec4 data = blockData[getFaceIndex(voxelPos, normal)];
                return faceData(
                    unpackUnorm4x8(data.z).xyz,
                    vec2(data.w >> 16u, data.w & 65535u) / 65536.0,
                    vec3(data.x >> 16u, data.x & 65535u, data.y) / 65536.0
                );
            }
        """.trimIndent()
    }
}
