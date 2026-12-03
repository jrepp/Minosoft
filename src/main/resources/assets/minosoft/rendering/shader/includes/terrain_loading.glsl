/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

// Zero is the default/unmodified state, including non-terrain program consumers.
uniform float minosoftTerrainLoading;
void minosoftApplyTerrainLoading() {
    if (minosoftTerrainLoading <= 0.0) return;
    const int thresholds[16] = int[16](0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5);
    ivec2 pixel = ivec2(gl_FragCoord.xy) & ivec2(3);
    float threshold = (float(thresholds[pixel.y * 4 + pixel.x]) + 0.5) / 16.0;
    if (threshold >= 1.0 - minosoftTerrainLoading) discard;
}
