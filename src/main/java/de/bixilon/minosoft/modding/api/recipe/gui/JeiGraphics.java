/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.*;

/** Per-callback command buffer. Crop geometry and UVs together before native replay. */
public final class JeiGraphics {
    public record Draw(float x, float y, float right, float bottom, int argb, Id texture,
                       float u, float v, float u2, float v2, String text, Stack stack) {}
    private record Rect(float x, float y, float right, float bottom) {
        Rect intersect(Rect other) {
            return new Rect(Math.max(x, other.x), Math.max(y, other.y),
                    Math.min(right, other.right), Math.min(bottom, other.bottom));
        }
    }
    private record Matrix(float x, float y, float sx, float sy) {
        Matrix {
            if (!(Math.abs(x) <= 65536 && Math.abs(y) <= 65536 && sx > 0 && sy > 0 && sx <= 256 && sy <= 256))
                throw new IllegalArgumentException("Invalid GUI transform");
        }
        Rect rect(float left, float top, float right, float bottom) {
            return new Rect(x + sx * left, y + sy * top, x + sx * right, y + sy * bottom);
        }
    }
    public static final class Pose {
        private final ArrayDeque<Matrix> poses = new ArrayDeque<>();
        private Matrix transform = new Matrix(0, 0, 1, 1);
        public void pushPose() {
            if (poses.size() >= 32) throw new IllegalArgumentException();
            poses.push(transform);
        }
        public void popPose() { transform = poses.pop(); }
        public void translate(double x, double y, double z) { translate((float)x, (float)y, (float)z); }
        public void translate(float x, float y, float z) {
            var m = transform;
            transform = new Matrix(m.x + x*m.sx, m.y + y*m.sy, m.sx, m.sy);
        }
        public void scale(float x, float y, float z) {
            var m = transform;
            transform = new Matrix(m.x, m.y, m.sx*x, m.sy*y);
        }
    }
    private final Pose pose = new Pose();
    private final ArrayDeque<Rect> clips = new ArrayDeque<>();
    private final List<Draw> draws = new ArrayList<>();
    private int tint = -1;
    private int budget = 512;
    public JeiGraphics(int width, int height) {
        if (width < 1 || height < 1 || width > 4096 || height > 4096) throw new IllegalArgumentException();
        clips.push(new Rect(0, 0, width, height));
    }
    public List<Draw> finish() {
        if (!pose.poses.isEmpty() || clips.size() != 1) throw new IllegalStateException("Unbalanced GUI state");
        return List.copyOf(draws);
    }
    public Pose pose() { return pose; }
    public void enableScissor(int x, int y, int right, int bottom) {
        if (clips.size() >= 32) throw new IllegalArgumentException();
        clips.push(clips.element().intersect(pose.transform.rect(x, y, right, bottom)));
    }
    public void disableScissor() {
        if (clips.size() == 1) throw new IllegalStateException();
        clips.pop();
    }
    private static int channel(float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException();
        return Math.round(Math.clamp(value, 0f, 1f)*255);
    }
    public void setColor(float r, float g, float b, float a) {
        tint = channel(a)<<24 | channel(r)<<16 | channel(g)<<8 | channel(b);
    }
    private void emit(Rect raw, int color, Id texture, float u, float v, float du, float dv, String text, Stack item) {
        if (--budget < 0) throw new IllegalArgumentException("Too many JEI commands");
        var r = raw.intersect(clips.element());
        if (r.right <= r.x || r.bottom <= r.y) return;
        if ((text != null || item != null) && !raw.equals(r)) return;
        float sx = du / (raw.right - raw.x), sy = dv / (raw.bottom - raw.y);
        draws.add(new Draw(r.x, r.y, r.right, r.bottom, color, texture,
                u + (r.x-raw.x)*sx, v + (r.y-raw.y)*sy, u + (r.right-raw.x)*sx, v + (r.bottom-raw.y)*sy, text, item));
    }
    public void fill(int x, int y, int right, int bottom, int color) {
        emit(pose.transform.rect(Math.min(x,right), Math.min(y,bottom), Math.max(x,right), Math.max(y,bottom)), color, null, 0,0,1,1,null,null);
    }
    public void fill(int x, int y, int right, int bottom, int z, int color) { fill(x,y,right,bottom,color); }
    public void blit(Id id, int x, int y, int u, int v, int w, int h) { blit(id,x,y,u,v,w,h,256,256); }
    public void blit(Id id, int x, int y, float u, float v, int w, int h, int tw, int th) {
        blit(id,x,y,w,h,u,v,w,h,tw,th);
    }
    public void blit(Id id, int x, int y, int z, float u, float v, int w, int h, int tw, int th) {
        blit(id,x,y,u,v,w,h,tw,th);
    }
    public void blit(Id id, int x, int y, int w, int h, float u, float v, int sw, int sh, int tw, int th) {
        if (tw <= 0 || th <= 0 || !Float.isFinite(u) || !Float.isFinite(v) || u < 0 || v < 0 ||
                sw <= 0 || sh <= 0 || u+sw > tw || v+sh > th) throw new IllegalArgumentException("Invalid GUI texture region");
        emit(pose.transform.rect(x,y,x+(float)w,y+(float)h), tint,id,u/tw,v/th,(float)sw/tw,(float)sh/th,null,null);
    }
    public void blit(int x,int y,int z,int w,int h,Sprite sprite) { blit(sprite.id(),x,y,0,0,w,h,w,h); }
    public void renderItem(Stack stack, int x, int y) {
        emit(pose.transform.rect(x,y,x+16f,y+16f),tint,null,0,0,1,1,null,stack);
    }
    public int drawString(Font font, Component text, int x, int y, int color, boolean shadow) {
        return drawString(font,text.getString(),x,y,color,shadow);
    }
    public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
        int width = font.width(text);
        if ((color >>> 24) == 0) color |= 0xff000000;
        if (shadow) emit(pose.transform.rect(x+1f,y+1f,x+1f+width,y+10f),0xff333333,null,0,0,1,1,text,null);
        emit(pose.transform.rect(x,y,x+(float)width,y+9f),color,null,0,0,1,1,text,null);
        return x + width;
    }
}
