/*
 * Minosoft
 * Copyright (C) 2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
#define DEGREE_90 1.5707964f
#include "minosoft:tint"

float decodeNormalPart(uint data) {
    if (data < 8u) return (data / 8.0f) - 1.0f;
    return (data - 8u) / 7.0f;
}

vec3 decodeNormal(uint normal) {
    uint x = normal & 0x0Fu;
    uint y = normal >> 8u & 0x0Fu;
    uint z = normal >> 4u & 0x0Fu;
    return vec3(decodeNormalPart(x), decodeNormalPart(y), decodeNormalPart(z));
}

vec3 transformNormal(vec3 normal, mat4 transform) {
    mat3 linear = mat3(transform);
    float matrixMaximum = max(max(max(abs(linear[0].x), abs(linear[0].y)), abs(linear[0].z)),
        max(max(max(abs(linear[1].x), abs(linear[1].y)), abs(linear[1].z)),
            max(max(abs(linear[2].x), abs(linear[2].y)), abs(linear[2].z))));
    // A uniform matrix factor does not change the normal direction. Rescale
    // extreme transforms before forming cofactors to avoid overflow/underflow.
    mat3 safeLinear = matrixMaximum > 1e10 || (matrixMaximum > 0.0 && matrixMaximum < 1e-10)
        ? linear / matrixMaximum : linear;
    float determinantValue = determinant(safeLinear);
    // A zero scale has no inverse; preserve the prior bounded fallback.
    mat3 cofactors = mat3(cross(safeLinear[1], safeLinear[2]), cross(safeLinear[2], safeLinear[0]), cross(safeLinear[0], safeLinear[1]));
    float normalMaximum = max(abs(normal.x), max(abs(normal.y), abs(normal.z)));
    vec3 safeNormal = normalMaximum > 1e10 || (normalMaximum > 0.0 && normalMaximum < 1e-10)
        ? normal / normalMaximum : normal;
    vec3 transformed = determinantValue != 0.0
        ? (cofactors * safeNormal) * sign(determinantValue)
        : determinant(linear) != 0.0 ? transpose(inverse(linear)) * safeNormal : safeLinear * safeNormal;
    // Scale first: GeckoLib/Minecraft may emit very large finite normals for
    // reflected scales, and dot(v, v) can overflow or underflow.
    float maximum = max(abs(transformed.x), max(abs(transformed.y), abs(transformed.z)));
    return maximum > 0.0 ? normalize(transformed / maximum) : vec3(0.0);
}

// Bits 27..29 encode GeckoLib's post-transform flat-cube correction.
vec3 applyFlatNormalCorrection(vec3 normal, uint packed) {
    uint mask = (packed >> 27u) & 0x7u;
    if ((mask & 1u) != 0u) normal.x = abs(normal.x);
    if ((mask & 2u) != 0u) normal.y = abs(normal.y);
    if ((mask & 4u) != 0u) normal.z = abs(normal.z);
    return normal;
}

float interpolateShade(float normal, float max) {
    float delta = abs(normal);
    if (delta <= 0.003f) return 0.0f;
    if (delta >= 1.0f) return max;
    delta = asin(delta) / DEGREE_90;  // asin is just defined in |x| <= 1

    return delta * max;
}

float getShade(vec3 normal) {
    float x = interpolateShade(normal.x, 0.6f);

    float yShade;
    if (normal.y < 0.0f) {
        yShade = 0.5f;
    } else {
        yShade = 1.0f;
    }
    float y = interpolateShade(normal.y, yShade);
    float z = interpolateShade(normal.z, 0.8f);

    return (x + y + z);
}

// Minecraft entity lighting for Gecko block poses with reconstructable scale history. The caller
// supplies the view rotation so byte packing happens in the same basis as the
// entity shader. Singular and odd-determinant scale operations use the existing path.
float getGeckoPackedEntityShade(vec3 packedNormal, mat3 view) {
    vec3 light0 = normalize(view * vec3(0.2, 1.0, -0.7));
    vec3 light1 = normalize(view * vec3(-0.2, 1.0, 0.7));
    return min(1.0, 0.4 + 0.6 * (max(0.0, dot(light0, packedNormal)) + max(0.0, dot(light1, packedNormal))));
}

float getGeckoEntityShade(vec3 localNormal, mat4 transform, mat3 view, uint packed) {
    mat3 linear = mat3(transform);
    float det = determinant(linear);
    if (det <= 1e-12) return getShade(applyFlatNormalCorrection(transformNormal(localNormal, transform), packed));
    vec3 viewNormal = view * (transpose(inverse(linear)) * localNormal * pow(det, 1.0 / 3.0));
    viewNormal = applyFlatNormalCorrection(viewNormal, packed);
    vec3 packedNormal = trunc(clamp(viewNormal, -1.0, 1.0) * 127.0) / 127.0;
    vec3 light0 = normalize(view * vec3(0.2, 1.0, -0.7));
    vec3 light1 = normalize(view * vec3(-0.2, 1.0, 0.7));
    return min(1.0, 0.4 + 0.6 * (max(0.0, dot(light0, packedNormal)) + max(0.0, dot(light1, packedNormal))));
}
