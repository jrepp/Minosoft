/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

#version 330 core

in vec4 finColor;
in float finHorizontalDistance;
in float finDistance;
in vec3 finFragmentPosition;
flat in uint finSurfaceFlags;
out vec4 foutColor;

uniform bool uDistantFogEnabled;
uniform bool uDistantSharedFog;
uniform vec3 uCameraPosition;
uniform bool uDistantEnvironmentFog;
uniform bool uDistantWater;
uniform vec4 uDistantFogColor;
uniform float uDistantNearFadeStart;
uniform float uDistantNearFadeEnd;
uniform float uDistantFarFogStart;
uniform float uDistantFarFogEnd;

const uint DISTANT_SURFACE_BASE_PAGE = 0x2u;

#include "minosoft:terrain_loading"

void main() {
    minosoftApplyTerrainLoading();
    if ((finSurfaceFlags & 0x1u) != 0u) discard;
    foutColor = finColor;
    bool basePage = (finSurfaceFlags & DISTANT_SURFACE_BASE_PAGE) != 0u;
    if (uDistantWater) {
        if (!basePage) {
            foutColor.a *= smoothstep(uDistantNearFadeStart, uDistantNearFadeEnd, finHorizontalDistance);
        }
    } else if (
        !basePage &&
        finHorizontalDistance < uDistantNearFadeStart
    ) {
        // CPU coverage ownership is page-granular. Its partial-page refinement can remain
        // conservative while children are unavailable, so retain the radial overlap guard for
        // coarse pages. Exact base pages are already masked against native ownership on the CPU.
        discard;
    }
    if (!uDistantFogEnabled) return;

    if (uDistantSharedFog) {
        // Native terrain, objects and distant geometry share one fog snapshot and
        // the host's squared, vertically weighted metric. Use fragment position,
        // rather than interpolating distances computed at coarse page vertices.
        vec3 relative = finFragmentPosition - uCameraPosition;
        relative.y *= 0.7;
        float start2 = uDistantFarFogStart * uDistantFarFogStart;
        float end2 = uDistantFarFogEnd * uDistantFarFogEnd;
        float remain = 1.0 - clamp((dot(relative, relative) - start2) / max(end2 - start2, 0.000001), 0.0, 1.0);
        float fog = 1.0 - remain * remain;
        foutColor.rgb = mix(foutColor.rgb, uDistantFogColor.rgb, fog);
        foutColor.a = mix(foutColor.a, 1.0, fog);
        return;
    }
    float fogDistance = uDistantEnvironmentFog ? finDistance : finHorizontalDistance;
    float farFog = smoothstep(uDistantFarFogStart, uDistantFarFogEnd, fogDistance);
    foutColor.rgb = mix(foutColor.rgb, uDistantFogColor.rgb, farFog);
    foutColor.a = mix(foutColor.a, 1.0, farFog);
}
