/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import java.util.function.BiFunction;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;

/** Value types at the remapped 1.20.4 GUI boundary. */
public final class JeiMinecraft {
    private JeiMinecraft() {}

    public record Id(String namespace, String path) {
        private static final Pattern NAME = Pattern.compile("[a-z0-9_.-]+");
        private static final Pattern PATH = Pattern.compile("[a-z0-9_./-]+");
        public Id {
            if (namespace.length() + path.length() > 255 || !NAME.matcher(namespace).matches()
                    || !PATH.matcher(path).matches() || path.contains("..") || path.startsWith("/")) {
                throw new IllegalArgumentException("Invalid GUI resource");
            }
        }
        public Id(String name) {
            this(name.contains(":") ? name.substring(0, name.indexOf(':')) : "minecraft", name.substring(name.indexOf(':') + 1));
        }
        public String getNamespace() { return namespace; }
        public String getPath() { return path; }
        @Override public String toString() { return namespace + ":" + path; }
    }

    public interface Flag {
        boolean isAdvanced();
        Flag NORMAL = () -> false;
        Flag ADVANCED = () -> true;
    }

    public enum Formatting {
        BLACK, DARK_BLUE, DARK_GREEN, DARK_AQUA, DARK_RED, DARK_PURPLE, GOLD, GRAY,
        DARK_GRAY, BLUE, GREEN, AQUA, RED, LIGHT_PURPLE, YELLOW, WHITE,
        OBFUSCATED, BOLD, STRIKETHROUGH, UNDERLINE, ITALIC, RESET;
        @Override public String toString() { return "§" + "0123456789abcdefklmnor".charAt(ordinal()); }
    }

    public interface Component {
        String getString();
        static Mutable literal(String text) { return new Mutable(text); }
        static Mutable empty() { return literal(""); }
        static Mutable translatable(String key) { return translatable(key, new Object[0]); }
        static Mutable translatable(String key, Object... args) {
            if (key.length() > 256 || args.length > 32) throw new IllegalArgumentException();
            return literal(current().translate.apply(key, args));
        }
    }

    public static final class Mutable implements Component {
        private String value;
        public Mutable(String value) { this.value = bounded(value); }
        public Mutable append(Component text) { return append(text.getString()); }
        public Mutable append(String text) { value = bounded(value + bounded(text)); return this; }
        public Mutable withStyle(Formatting style) { value = bounded(style + value + "§r"); return this; }
        public Mutable withStyle(Formatting... styles) {
            if (styles.length > 22) throw new IllegalArgumentException();
            for (var style : styles) withStyle(style);
            return this;
        }
        @Override public String getString() { return value; }
        @Override public String toString() { return value; }
    }

    public static String bounded(String value) {
        if (value.length() > 2048) throw new IllegalArgumentException("JEI text too long");
        return value;
    }

    public record Stack(Id id, int count) {
        public int getCount() { return count; }
        public boolean isEmpty() { return count <= 0; }
        public Stack copy() { return this; }
        public Component getHoverName() { return Component.literal(id.toString()); }
    }

    public record Fluid(Id id) {}
    public record FluidStack(Fluid fluid, int amount) {
        public Fluid getFluid() { return fluid; }
        public int getAmount() { return amount; }
        public boolean isEmpty() { return amount <= 0; }
        public FluidStack copy() { return this; }
    }

    public record Sprite(Id id) {}
    public static final class Font {
        public final int lineHeight = 9;
        public int width(String value) { return current().measure.applyAsInt(bounded(value)); }
        public int width(Component value) { return width(value.getString()); }
    }

    public static final class Client {
        private static final Client INSTANCE = new Client();
        public final Font font = new Font();
        public static Client getInstance() { return INSTANCE; }
    }

    public record Context(BiFunction<String, Object[], String> translate, ToIntFunction<String> measure) {}
    private static final ThreadLocal<Context> CONTEXT = new ThreadLocal<>();
    private static final Context FALLBACK = new Context((key, args) -> key, text -> text.length() * 6);
    private static Context current() { return CONTEXT.get() == null ? FALLBACK : CONTEXT.get(); }
    public static <T> T with(Context context, java.util.function.Supplier<T> action) {
        var old = CONTEXT.get();
        CONTEXT.set(context);
        try { return action.get(); }
        finally { if (old == null) CONTEXT.remove(); else CONTEXT.set(old); }
    }
}
