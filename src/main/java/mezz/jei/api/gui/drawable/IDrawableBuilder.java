/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.drawable;

import mezz.jei.api.gui.ITickTimer;
import mezz.jei.api.gui.drawable.IDrawableAnimated.StartDirection;

public interface IDrawableBuilder {
    IDrawableBuilder setTextureSize(int width, int height);
    IDrawableBuilder addPadding(int top, int bottom, int left, int right);
    IDrawableBuilder trim(int top, int bottom, int left, int right);
    IDrawableStatic build();
    IDrawableAnimated buildAnimated(int ticks, StartDirection direction, boolean inverted);
    IDrawableAnimated buildAnimated(ITickTimer timer, StartDirection direction);
}
