/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import java.util.List;
import java.util.Locale;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.*;

/** Dependencies used by the isolated Mekanism 10.5 chemical renderer. */
public final class MekanismGui {
    private MekanismGui() {}
    public record Chemical(Id id, Id icon, int rgb, String name) {
        public boolean isEmptyType() { return id.path().equals("empty"); }
        public boolean isHidden() { return false; }
        public Id getIcon() { return icon; }
        @Override public String toString() { return name; }
    }
    public record Quantity(Chemical type, long amount) {
        public boolean isEmpty() { return amount <= 0 || type.isEmptyType(); }
        public Chemical getType() { return type; }
        public long getAmount() { return amount; }
    }
    public enum Direction { UP_RIGHT }
    public enum Color { GRAY }
    public enum Language {
        GENERIC_MB, JEI_AMOUNT_WITH_CAPACITY;
        public Mutable translateColored(Color color, Object... args) {
            return Component.literal(String.join(" / ", java.util.Arrays.stream(args).map(Object::toString).toList()) + " mB")
                    .withStyle(Formatting.GRAY);
        }
    }
    public static void checkArgument(boolean valid, Object message) {
        if (!valid) throw new IllegalArgumentException(String.valueOf(message));
    }
    public static Quantity withAmount(Chemical chemical, long amount) { return new Quantity(chemical, amount); }
    public static int clampToInt(double d) { return (int)d; }
    public static String format(long amount) { return String.format(Locale.ROOT, "%,d", amount); }
    public static Mutable build(Object... parts) {
        var text = Component.empty();
        for (var part : parts) text.append(part.toString());
        return text;
    }
    public static void addChemicalDataToTooltip(List<Component> lines, Chemical chemical, boolean advanced) {
        if (advanced) lines.add(Component.literal(chemical.id.toString()).withStyle(Formatting.DARK_GRAY));
    }
    public static void color(JeiGraphics g, Chemical chemical) {
        int rgb = chemical.rgb;
        g.setColor((rgb >> 16 & 255)/255f, (rgb >> 8 & 255)/255f, (rgb & 255)/255f, 1);
    }
    public static void resetColor(JeiGraphics g) { g.setColor(1,1,1,1); }
    public static Sprite getSprite(Id id) { return new Sprite(id); }
    public static void drawTiledSprite(JeiGraphics g, int x, int y, int height, int width, int fill,
                                       Sprite sprite, int tw, int th, int depth, Direction direction) {
        if (tw <= 0 || th <= 0 || width > 4096 || fill > 4096 || direction != Direction.UP_RIGHT)
            throw new IllegalArgumentException();
        for (int dx = 0; dx < width; dx += tw) {
            for (int dy = 0; dy < fill; dy += th) {
                int h = Math.min(th, fill - dy);
                g.blit(sprite.id(), x + dx, y + height - dy - h, 0, th - h, Math.min(tw,width - dx), h, tw, th);
            }
        }
    }
}
