/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.recipe;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.Id;

import java.util.Objects;
import java.util.regex.Pattern;

/** Binary subset for portable JEI declarations that use the string factory. */
public final class RecipeType<T> {
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH = Pattern.compile("[a-z0-9_./-]+");
    private final String namespace;
    private final String path;
    private final Class<? extends T> recipeClass;

    private RecipeType(String namespace, String path, Class<? extends T> recipeClass) {
        if (namespace.length() > 128 || path.length() > 255 - namespace.length()
                || !NAMESPACE.matcher(namespace).matches() || !PATH.matcher(path).matches()) {
            throw new IllegalArgumentException("Invalid JEI recipe type");
        }
        this.namespace = namespace;
        this.path = path;
        this.recipeClass = Objects.requireNonNull(recipeClass);
    }

    public static <T> RecipeType<T> create(String namespace, String path, Class<? extends T> recipeClass) {
        return new RecipeType<>(namespace, path, recipeClass);
    }

    public Class<? extends T> getRecipeClass() { return recipeClass; }
    public String namespace() { return namespace; }
    public String path() { return path; }

    @Override
    public boolean equals(Object other) {
        return other instanceof RecipeType<?> type && recipeClass == type.recipeClass
                && namespace.equals(type.namespace) && path.equals(type.path);
    }

    @Override
    public int hashCode() { return Objects.hash(namespace, path, recipeClass); }
    public RecipeType(Id id, Class<? extends T> recipeClass) { this(id.namespace(), id.path(), recipeClass); }
    public Id getUid() { return new Id(namespace, path); }
}
