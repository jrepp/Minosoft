/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.drawable;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics;

public interface IDrawable {
    int getWidth();
    int getHeight();
    default void draw(JeiGraphics graphics) { draw(graphics, 0, 0); }
    void draw(JeiGraphics graphics, int x, int y);
}
