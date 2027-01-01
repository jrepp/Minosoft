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

#ifndef INCLUDE_MINOSOFT_ANIMATION
#define INCLUDE_MINOSOFT_ANIMATION

/*
* Available defines:
* - FIXED_MIPMAP_LEVEL
* - TRANSPARENT
* - FOG
*/

// in/out

#ifdef SHADER_TYPE_VERTEX
uint textureArray;
float textureLayer;

#ifndef HAS_GEOMETRY_SHADER
flat out uint finTextureArray;
flat out float finTextureLayer;
out mediump vec2 finTextureUV;
#endif

#elif defined SHADER_TYPE_GEOMETRY
 flat out uint finTextureArray;
flat out float finTextureLayer;
out mediump vec2 finTextureUV;

#elif defined SHADER_TYPE_FRAGMENT
 flat in uint finTextureArray;
flat in float finTextureLayer;
in mediump vec2 finTextureUV;
#endif



#ifdef SHADER_TYPE_FRAGMENT
#include "minosoft:texture"
#include "minosoft:alpha"

#ifdef SKELETAL_ALPHA_CUTOFF
uniform float uAlphaCutoff;
uniform bool uPreserveZeroAlpha;
uniform bool uSkeletalEyesFog;
uniform bool uSkeletalLinearFog;
#endif

void applyTexel() {
vec2 textureUV = finTextureUV;
    #ifdef CLAMP_TEXTURE_UV
    textureUV = clamp(textureUV, vec2(0.0f), vec2(1.0f));
    #endif
#ifdef ENTITY_SHADOW_MASK
vec4 texel = getShadowMaskTexture(finTextureArray, vec3(textureUV, finTextureLayer));
#else
vec4 texel = getTexture(finTextureArray, vec3(textureUV, finTextureLayer));
#endif
#ifdef SKELETAL_ALPHA_CUTOFF
if (!uPreserveZeroAlpha) discard_if_0(texel.a);
#else
discard_if_0(texel.a);
#endif
#if defined(SKELETAL_ALPHA_CUTOFF) && !defined(DISABLE_ALPHA_DISCARD)
if (texel.a < uAlphaCutoff) discard;
#endif

foutColor *= texel;

    #ifdef FOG
    #ifdef MATERIAL_ALPHA_FOG
    fog_set_translucent();
    #elif defined(SKELETAL_ALPHA_CUTOFF)
    if (uSkeletalEyesFog) {
        if ((uFogFlags & FOG_ENABLE) != 0u) foutColor *= fog_calculate_eyes_alpha();
    } else if (uSkeletalLinearFog) {
        fog_set_skeletal_linear();
    } else {
        fog_set();
    }
    #else
    fog_set();
    #endif
    #endif
}

#endif

#ifdef SHADER_TYPE_VERTEX

uint animation_extractArray(uint animation) {
    return animation >> 28u;
}
uint animation_extractLayer(uint animation) {
    return (animation >> 12) & 0xFFFFu;
}
void setTexture(uint animation) {
textureArray = animation_extractArray(animation);
textureLayer = animation_extractLayer(animation);
}

void setTexture(float animation) {
    setTexture(floatBitsToUint(animation));
}

#ifndef HAS_GEOMETRY_SHADER
void setTexture(vec2 uv, uint animation) {
    setTexture(animation);
    finTextureUV = uv;

    finTextureArray = textureArray;
finTextureLayer = textureLayer;
}

void setTexture(vec2 uv, float animation) {
    setTexture(uv, floatBitsToUint(animation));
}
#endif
#endif

#endif
