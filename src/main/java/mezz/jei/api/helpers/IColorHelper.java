/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.helpers;

import java.util.List;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.Sprite;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.Stack;

public interface IColorHelper {
    default List<Integer> getColors(Sprite sprite, int tint, int count) {
        return count <= 0 || tint == -1 ? List.of() : List.of(tint & 0xffffff);
    }
    default List<Integer> getColors(Stack stack, int count) { return List.of(); }
    default String getClosestColorName(int color) {
        int[] palette = {0,0xaa,0xaa00,0xaaaa,0xaa0000,0xaa00aa,0xffaa00,0xaaaaaa,
                0x555555,0x5555ff,0x55ff55,0x55ffff,0xff5555,0xff55ff,0xffff55,0xffffff};
        int nearest = 0, distance = Integer.MAX_VALUE;
        for (int i = 0; i < palette.length; i++) {
            int d = 0;
            for (int shift = 0; shift < 24; shift += 8) {
                int delta = (color >> shift & 255) - (palette[i] >> shift & 255);
                d += delta * delta;
            }
            if (d < distance) { nearest = i; distance = d; }
        }
        return de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.Formatting.values()[nearest].name().toLowerCase(java.util.Locale.ROOT);
    }
}
