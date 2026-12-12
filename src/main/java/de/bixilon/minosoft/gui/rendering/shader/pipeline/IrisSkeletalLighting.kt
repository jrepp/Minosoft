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

/** Shared skeletal lighting branches for the two entity vertex ABIs. */
internal object IrisSkeletalLighting {
    val modern = """
            #if defined(MINOSOFT_STATE_ABI_SKELETAL_LIGHTMAP)
            uint light = uLight & 0xFFu;
            tint *= minosoftEntityLightMap[light];
            light_levels = vec2(float(light & 0xFu), float(light >> 4u)) / 15.0;
            #else
            tint *= uTintColor;
            if (uOutlineColor.a > 0.0) tint = uOutlineColor;
            int light = minosoftSkeletalPackedLight & 0xFF;
            light_levels = vec2(float(light & 0xF), float(light >> 4)) / 15.0;
            #endif
    """.trimIndent().prependIndent("            ").trimStart()
    val legacy = """
            #if defined(MINOSOFT_STATE_ABI_SKELETAL_LIGHTMAP)
            minosoftLightIndex = uLight & 0xFFu;
            color = finTintColor * getLight(minosoftLightIndex);
            color.rgb = max(color.rgb, vec3(playerLightContribution(finFragmentPosition)));
            #else
            minosoftLightIndex = uint(minosoftSkeletalPackedLight) & 0xFFu;
            color = finTintColor * uTintColor;
            if (uOutlineColor.a > 0.0) color = uOutlineColor;
            #endif
    """.trimIndent().prependIndent("            ").trimStart()
}
