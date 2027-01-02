/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.helpers;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.*;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiDrawables;
import mezz.jei.api.gui.ITickTimer;
import mezz.jei.api.gui.drawable.*;
import mezz.jei.api.gui.drawable.IDrawableAnimated.StartDirection;

public interface IGuiHelper {
    IGuiHelper INSTANCE = new IGuiHelper() {};
    default IDrawableStatic createDrawable(Id id, int u, int v, int w, int h) {
        return drawableBuilder(id,u,v,w,h).build();
    }
    default IDrawableBuilder drawableBuilder(Id id, int u, int v, int w, int h) {
        return new JeiDrawables(id,u,v,w,h);
    }
    default IDrawableStatic createBlankDrawable(int width, int height) {
        return new JeiDrawables(null,0,0,width,height).build();
    }
    default IDrawableStatic getSlotDrawable() {
        return new IDrawableStatic() {
            public int getWidth() { return 18; }
            public int getHeight() { return 18; }
            public void draw(JeiGraphics g, int x, int y) {
                g.fill(x,y,x+18,y+18,0xff373737);
                g.fill(x+1,y+1,x+17,y+17,0xff8b8b8b);
            }
        };
    }
    default IDrawable createDrawableItemStack(Stack item) {
        return new IDrawable() {
            public int getWidth() { return 16; }
            public int getHeight() { return 16; }
            public void draw(JeiGraphics g, int x, int y) { g.renderItem(item,x,y); }
        };
    }
    default ITickTimer createTickTimer(int ticks, int maximum, boolean down) {
        return JeiDrawables.timer(ticks, maximum, down);
    }
    default IDrawableAnimated createAnimatedDrawable(IDrawableStatic image, int ticks, StartDirection direction, boolean inverted) {
        return JeiDrawables.animate(image, createTickTimer(ticks, 4096, inverted), direction);
    }
}
