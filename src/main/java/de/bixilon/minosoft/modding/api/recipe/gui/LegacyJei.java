/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import java.util.*;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import de.bixilon.minosoft.modding.api.recipe.gui.LegacyApi.*;

/** Collect the two legacy phases, then use the same bounded native JEI page translator. */
public final class LegacyJei implements IModPlugin {
    private final Map<String, Page> pages = new LinkedHashMap<>();
    private final Thread owner = Thread.currentThread();
    private boolean open = true;
    private int remaining = 16384;
    private int calls = 1024;

    public LegacyJei(Plugin plugin, Collection<?> liveRecipes) {
        var registry = new Registry() {
            public void addRecipeCategories(Category... entries) {
                check();
                if (entries.length > 256) throw new IllegalArgumentException();
                for (var category : entries) {
                    var page = page(category.getUid());
                    if (page.category != null) throw new IllegalArgumentException("Duplicate legacy category");
                    page.category = category;
                }
            }
            public void handleRecipes(Class<?> type, Factory factory, String uid) {
                var page = page(uid);
                if (page.factories.putIfAbsent(type, factory) != null) throw new IllegalArgumentException("Duplicate legacy factory");
            }
            public void addRecipes(Collection<?> recipes, String uid) {
                var page = page(uid);
                if (recipes.size() > remaining) throw new IllegalArgumentException();
                for (var record : recipes) add(page, record);
            }
            public void addRecipeCatalyst(Object stack, String... categories) {
                check();
                if (categories.length > 256) throw new IllegalArgumentException();
                for (String uid : categories) {
                    var page = page(uid);
                    if (page.catalysts.size() >= 16) throw new IllegalArgumentException();
                    page.catalysts.add(stack);
                }
            }
        };
        try {
            if (liveRecipes.size() > 16384) throw new IllegalArgumentException();
            CraftingManager.register(plugin, registry, liveRecipes);
            int scans = 262144;
            for (var recipe : liveRecipes) {
                for (var page : pages.values()) {
                    if (--scans < 0) throw new IllegalArgumentException();
                    if (page.factory(recipe) != null) add(page, recipe);
                }
            }
        } finally { open = false; }
    }

    private void check() {
        if (!open || owner != Thread.currentThread()) throw new IllegalStateException("Legacy registration closed");
        if (--calls < 0) throw new IllegalArgumentException("Too many legacy registrations");
    }
    private Page page(String uid) {
        check();
        if (uid.isEmpty() || uid.length() > 240 || pages.size() >= 256 && !pages.containsKey(uid)) throw new IllegalArgumentException();
        return pages.computeIfAbsent(uid, Page::new);
    }
    private void add(Page page, Object value) {
        if (--remaining < 0) throw new IllegalArgumentException("Too many legacy records");
        if (page.seen.add(value)) page.records.add(value);
    }
    public void registerCategories(IRecipeCategoryRegistration registration) {
        for (var page : pages.values()) registration.addRecipeCategories(page);
    }
    public void registerRecipes(IRecipeRegistration registration) {
        for (var page : pages.values()) registration.addRecipes(page.type, page.records);
    }

    private static final class Page implements IRecipeCategory<Object> {
        private final RecipeType<Object> type;
        private Category category;
        private final List<Object> records = new ArrayList<>();
        private final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        private final List<Object> catalysts = new ArrayList<>();
        private final Map<Class<?>, Factory> factories = new LinkedHashMap<>();

        Page(String uid) {
            String key = uid.toLowerCase(Locale.ROOT);
            type = new RecipeType<>(new JeiMinecraft.Id(key.contains(":") ? key : "jei4:" + key), Object.class);
        }
        Factory factory(Object recipe) {
            for (var entry : factories.entrySet()) if (entry.getKey().isInstance(recipe)) return entry.getValue();
            return null;
        }
        public RecipeType<Object> getRecipeType() { return type; }
        public void setRecipe(IRecipeLayoutBuilder builder, Object recipe, IFocusGroup focuses) {
            var factory = factory(recipe);
            Wrapper wrapper = factory != null ? factory.getRecipeWrapper(recipe) : recipe instanceof Wrapper w ? w : null;
            if (wrapper == null) return;
            var ingredients = new Values();
            wrapper.getIngredients(ingredients);
            var layout = new LegacyLayout(builder, ingredients);
            if (category != null) category.setRecipe(layout, wrapper, ingredients);
            else layout.automatic();
            layout.publish();
            int n = 0;
            for (var catalyst : catalysts) {
                builder.addSlot(RecipeIngredientRole.CATALYST, 0, 1024 + n++).addIngredientsUnsafe(List.of(catalyst));
            }
        }
    }

    static final class Values implements Ingredients {
        record Key(Object type, boolean input) {}
        final Map<Key, List<List<?>>> groups = new LinkedHashMap<>();
        private int remaining = 262144;
        public void put(Object type, boolean input, List<? extends List<?>> choices) {
            if (choices.size() > 48 || groups.size() >= 48) throw new IllegalArgumentException();
            List<List<?>> copy = new ArrayList<>();
            for (var list : choices) {
                if (list.size() > 4096 || (remaining -= list.size()) < 0) throw new IllegalArgumentException();
                copy.add(List.copyOf(list));
            }
            groups.put(new Key(type, input), List.copyOf(copy));
        }
        public List<List<?>> get(Object type, boolean input) {
            return groups.getOrDefault(new Key(type, input), List.of());
        }
    }
}
