/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.drawable;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics;

public interface IDrawableStatic extends IDrawable {
    default void draw(JeiGraphics graphics, int x, int y, int top, int bottom, int left, int right) {
        graphics.enableScissor(x + left, y + top, x + getWidth() - right, y + getHeight() - bottom);
        try { draw(graphics, x, y); } finally { graphics.disableScissor(); }
    }
}
