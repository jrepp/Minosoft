/*
 * Minosoft
 * Copyright (C) 2020 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
#ifndef INCLUDE_MINOSOFT_TEXTURE
#define INCLUDE_MINOSOFT_TEXTURE

#ifdef DISABLE_MIPMAPS
#define FIXED_MIPMAP_LEVEL 0
#endif

uniform sampler2DArray uTextures[16];

// TODO: This is dumb (and probably slow), use bindless textures and remove all the array crap


lowp vec4 getTexture(uint textureId, vec3 uv, uint mipmapLevel) {
    float lod = float(mipmapLevel);
    #ifdef UNIFORM_ARRAY_AS_ARRAY
    return textureLod(uTextures[textureId], uv, lod);
    #else
    switch (textureId) {
        case 0u: return textureLod(uTextures[0], uv, lod);
        case 1u: return textureLod(uTextures[1], uv, lod);
        case 2u: return textureLod(uTextures[2], uv, lod);
        case 3u: return textureLod(uTextures[3], uv, lod);
        case 4u: return textureLod(uTextures[4], uv, lod);
        case 5u: return textureLod(uTextures[5], uv, lod);
        case 6u: return textureLod(uTextures[6], uv, lod);
        case 7u: return textureLod(uTextures[7], uv, lod);
        case 8u: return textureLod(uTextures[8], uv, lod);
        case 9u: return textureLod(uTextures[9], uv, lod);
        case 10u: return textureLod(uTextures[10], uv, lod);
        case 11u: return textureLod(uTextures[11], uv, lod);
        case 12u: return textureLod(uTextures[12], uv, lod);
        case 13u: return textureLod(uTextures[13], uv, lod);
        case 14u: return textureLod(uTextures[14], uv, lod);
        case 15u: return textureLod(uTextures[15], uv, lod);
        default: return vec4(1.0f);
    }
    return vec4(1.0f);
    #endif
}

lowp vec4 getTexture(uint textureId, vec3 uv, int mipmapLevel) {
    return getTexture(textureId, uv, uint(mipmapLevel));
}

lowp vec4 getTexture(uint textureId, vec3 uv) {
    #ifdef FIXED_MIPMAP_LEVEL
    return getTexture(textureId, uv, FIXED_MIPMAP_LEVEL);
    #else
    #ifdef UNIFORM_ARRAY_AS_ARRAY
    return texture(uTextures[textureId], uv);
    #else
    switch (textureId) {
        case 0u: return texture(uTextures[0], uv);
        case 1u: return texture(uTextures[1], uv);
        case 2u: return texture(uTextures[2], uv);
        case 3u: return texture(uTextures[3], uv);
        case 4u: return texture(uTextures[4], uv);
        case 5u: return texture(uTextures[5], uv);
        case 6u: return texture(uTextures[6], uv);
        case 7u: return texture(uTextures[7], uv);
        case 8u: return texture(uTextures[8], uv);
        case 9u: return texture(uTextures[9], uv);
        case 10u: return texture(uTextures[10], uv);
        case 11u: return texture(uTextures[11], uv);
        case 12u: return texture(uTextures[12], uv);
        case 13u: return texture(uTextures[13], uv);
        case 14u: return texture(uTextures[14], uv);
        case 15u: return texture(uTextures[15], uv);
        default: return vec4(1.0f);
    }
    return vec4(1.0f);
    #endif
    #endif
}

#ifdef ENTITY_SHADOW_MASK
// Static textures use three material planes. Clamp inside diffuse at level zero.
vec4 sampleShadowMask(sampler2DArray mask, vec3 uv) {
    vec2 halfTexel = 0.5 / vec2(textureSize(mask, 0).xy);
    uv.xy = clamp(uv.xy, halfTexel, vec2(1.0, 1.0 / 3.0) - halfTexel);
    return textureLod(mask, uv, 0.0);
}
vec4 getShadowMaskTexture(uint textureId, vec3 uv) {
    switch (textureId) {
        case 0u: return sampleShadowMask(uTextures[0], uv);
        case 1u: return sampleShadowMask(uTextures[1], uv);
        case 2u: return sampleShadowMask(uTextures[2], uv);
        case 3u: return sampleShadowMask(uTextures[3], uv);
        case 4u: return sampleShadowMask(uTextures[4], uv);
        case 5u: return sampleShadowMask(uTextures[5], uv);
        case 6u: return sampleShadowMask(uTextures[6], uv);
        case 7u: return sampleShadowMask(uTextures[7], uv);
        case 8u: return sampleShadowMask(uTextures[8], uv);
        case 9u: return sampleShadowMask(uTextures[9], uv);
        case 10u: return sampleShadowMask(uTextures[10], uv);
        case 11u: return sampleShadowMask(uTextures[11], uv);
        case 12u: return sampleShadowMask(uTextures[12], uv);
        case 13u: return sampleShadowMask(uTextures[13], uv);
        case 14u: return sampleShadowMask(uTextures[14], uv);
        case 15u: return sampleShadowMask(uTextures[15], uv);
        default: return vec4(0.0);
    }
}
#endif

void applyDefaults() {
    foutColor = vec4(1.0f);
}

#endif
