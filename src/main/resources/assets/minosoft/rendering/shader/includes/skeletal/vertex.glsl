/*
 * Minosoft
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

uniform mat4 uViewProjectionMatrix;
uniform bool uSkeletalUnshaded;
uniform bool uGeckoBlockLighting;
uniform uint uGeckoReconstructableScaleLow;
uniform uint uGeckoReconstructableScaleHigh;
uniform mat4 uGeckoViewMatrix;
#ifdef MINOSOFT_GECKO_FACE_STREAM
uniform bool uGeckoUseFaceNormals;
uniform int uGeckoFaceNormalBase;
layout (std140) uniform uGeckoFaceNormalBuffer {
    vec4 uGeckoFaceNormals[1024];
};
#endif
#ifdef MINOSOFT_SKELETAL_FULL_NORMAL
layout (location = 6) in vec3 vinSkeletalNormal;
uniform vec3 uCameraPosition;
uniform int uFogShape;
out float finEyesFogDistance;
#endif

#include "minosoft:skeletal/buffer"
#include "minosoft:skeletal/shade"


void run_skeletal(uint inTransformNormal, vec3 inPosition) {
    uint transformIndex = (inTransformNormal >> 12u) & 0x7Fu;
    mat4 transform = uSkeletalTransforms[transformIndex];
    vec4 position = transform * vec4(inPosition, 1.0f);
    gl_Position = uViewProjectionMatrix * position;
    #ifdef MINOSOFT_SKELETAL_FULL_NORMAL
    vec3 localNormal = vinSkeletalNormal;
    #else
    vec3 localNormal = decodeNormal(inTransformNormal & 0xFFFu);
    #endif
    vec3 normal = applyFlatNormalCorrection(transformNormal(localNormal, transform), inTransformNormal);

    uint scaleMask = transformIndex < 32u ? uGeckoReconstructableScaleLow : uGeckoReconstructableScaleHigh;
    bool reconstructableScale = transformIndex < 64u && ((scaleMask >> (transformIndex & 31u)) & 1u) != 0u;
    float shade;
    #ifdef MINOSOFT_GECKO_FACE_STREAM
    if (uGeckoBlockLighting && uGeckoUseFaceNormals) {
        vec3 packedNormal = uGeckoFaceNormals[gl_VertexID / 4 - uGeckoFaceNormalBase].xyz;
        shade = getGeckoPackedEntityShade(packedNormal, mat3(uGeckoViewMatrix));
    } else
    #endif
    {
        shade = uGeckoBlockLighting && reconstructableScale ? getGeckoEntityShade(localNormal, transform, mat3(uGeckoViewMatrix), inTransformNormal) : getShade(normal);
    }
    finTintColor = vec4(vec3(uSkeletalUnshaded ? 1.0f : shade), 1.0f);
    finFragmentPosition = position.xyz;
    #ifdef MINOSOFT_SKELETAL_FULL_NORMAL
    vec3 fogDelta = position.xyz - uCameraPosition;
    finEyesFogDistance = uFogShape == 1 ? max(length(fogDelta.xz), abs(fogDelta.y)) : length(fogDelta);
    #endif
}
