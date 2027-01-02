/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import de.bixilon.minosoft.util.RenderAnimationClock;
import mezz.jei.api.gui.ITickTimer;
import mezz.jei.api.gui.drawable.*;
import mezz.jei.api.gui.drawable.IDrawableAnimated.StartDirection;

public final class JeiDrawables implements IDrawableBuilder {
    private final JeiMinecraft.Id id;
    private int u, v, width, height, left, top, right, bottom;
    private int tw = 256, th = 256;

    public JeiDrawables(JeiMinecraft.Id id, int u, int v, int width, int height) {
        this.id = id;
        this.u = size(u);
        this.v = size(v);
        this.width = size(width);
        this.height = size(height);
    }
    private static int size(int n) {
        if (n < 0 || n > 4096) throw new IllegalArgumentException();
        return n;
    }
    public IDrawableBuilder setTextureSize(int w, int h) {
        tw = size(w);
        th = size(h);
        return this;
    }
    public IDrawableBuilder addPadding(int t, int b, int l, int r) {
        top = size(top + size(t));
        bottom = size(bottom + size(b));
        left = size(left + size(l));
        right = size(right + size(r));
        return this;
    }
    public IDrawableBuilder trim(int t, int b, int l, int r) {
        width = size(width - size(l) - size(r));
        height = size(height - size(t) - size(b));
        u += l;
        v += t;
        return this;
    }
    public IDrawableStatic build() {
        if (id != null && (u + width > tw || v + height > th)) throw new IllegalArgumentException();
        return new Image(id,u,v,width,height,tw,th,left,top,size(width+left+right),size(height+top+bottom));
    }
    private record Image(JeiMinecraft.Id id, int u, int v, int w, int h, int tw, int th, int left, int top,
                         int getWidth, int getHeight) implements IDrawableStatic {
        public void draw(JeiGraphics g, int x, int y) {
            if (id != null) g.blit(id,x+left,y+top,u,v,w,h,tw,th);
        }
    }
    public IDrawableAnimated buildAnimated(int ticks, StartDirection direction, boolean inverted) {
        return animate(build(), timer(ticks,4096,inverted), direction);
    }
    public IDrawableAnimated buildAnimated(ITickTimer timer, StartDirection direction) {
        return animate(build(), timer, direction);
    }
    public static ITickTimer timer(int ticks, int maximum, boolean down) {
        if (ticks <= 0 || maximum <= 0) throw new IllegalArgumentException();
        return new ITickTimer() {
            public int getMaxValue() { return maximum; }
            public int getValue() {
                int step = (int)(RenderAnimationClock.INSTANCE.ticks() % ticks * maximum / ticks);
                return down ? maximum - step : step;
            }
        };
    }
    public static IDrawableAnimated animate(IDrawableStatic image, ITickTimer timer, StartDirection direction) {
        return new IDrawableAnimated() {
            public int getWidth() { return image.getWidth(); }
            public int getHeight() { return image.getHeight(); }
            public void draw(JeiGraphics g, int x, int y) {
                int max = timer.getMaxValue();
                if (max <= 0) throw new IllegalArgumentException();
                double hidden = 1.0 - Math.clamp(timer.getValue(),0,max)/(double)max;
                int w = (int)(size(getWidth()) * hidden), h = (int)(size(getHeight()) * hidden);
                image.draw(g,x,y,direction == StartDirection.BOTTOM ? h : 0, direction == StartDirection.TOP ? h : 0,
                        direction == StartDirection.RIGHT ? w : 0, direction == StartDirection.LEFT ? w : 0);
            }
        };
    }
}
