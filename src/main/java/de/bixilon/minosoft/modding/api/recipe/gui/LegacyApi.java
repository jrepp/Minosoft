/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.api.recipe.gui;

import java.util.Collection;
import java.util.List;
import mezz.jei.api.ingredients.IIngredientType;

/** JEI 4.16 callback descriptors after mapping. Kept apart from the 17.x namespace. */
public final class LegacyApi {
    private LegacyApi() {}
    public interface Recipe {}
    public record MultiRecipe(List<Wrapper> recipes) implements Recipe {
        public MultiRecipe {
            if (recipes.size() > 16384) throw new IllegalArgumentException();
            recipes = List.copyOf(recipes);
        }
        public List<Wrapper> getRecipes() { return recipes; }
    }

    /** Forge 1.12 CraftingManager view for the duration of the registration callbacks. */
    public static final class CraftingManager implements Iterable<Recipe> {
        public static final CraftingManager field_193380_a = new CraftingManager();
        private static final ThreadLocal<List<Recipe>> current = new ThreadLocal<>();

        private CraftingManager() {}
        public java.util.Iterator<Recipe> iterator() {
            var recipes = current.get();
            if (recipes == null) throw new IllegalStateException("Outside JEI registration");
            return recipes.iterator();
        }
        static void register(Plugin plugin, Registry registry, Collection<?> records) {
            var previous = current.get();
            current.set(records.stream().filter(Recipe.class::isInstance).map(Recipe.class::cast).toList());
            try {
                plugin.registerCategories(registry);
                plugin.register(registry);
            } finally {
                if (previous == null) current.remove();
                else current.set(previous);
            }
        }
    }
    public interface Plugin {
        default void registerCategories(Categories registration) {}
        default void register(Registry registration) {}
    }
    public interface Categories {
        void addRecipeCategories(Category... categories);
    }
    public interface Category {
        String getUid();
        void setRecipe(Layout layout, Wrapper recipe, Ingredients ingredients);
    }
    public interface Wrapper {
        void getIngredients(Ingredients ingredients);
    }
    public interface Factory {
        Wrapper getRecipeWrapper(Object recipe);
    }
    public interface Registry extends Categories {
        void addRecipes(Collection<?> recipes, String uid);
        void handleRecipes(Class<?> type, Factory factory, String uid);
        void addRecipeCatalyst(Object stack, String... categories);
    }
    public interface Layout {
        Items getItemStacks();
        Fluids getFluidStacks();
        Group getIngredientsGroup(IIngredientType<?> type);
        Group getIngredientsGroup(Class<?> type);
        void setShapeless();
    }
    public interface Group {
        void init(int slot, boolean input, int x, int y);
        void set(Ingredients ingredients);
        void set(int slot, List<?> choices);
        void set(int slot, Object value);
        void addTooltipCallback(Tooltip tooltip);
    }
    public interface Items extends Group {
        default void set(int slot, JeiMinecraft.Stack stack) { set(slot, (Object)stack); }
    }
    public interface Fluids extends Group {
        default void set(int slot, JeiMinecraft.FluidStack stack) { set(slot, (Object)stack); }
        void init(int slot, boolean input, int x, int y, int width, int height, int capacity, boolean show, Drawable image);
    }
    public interface Drawable {
        int getWidth();
        int getHeight();
    }
    public interface Tooltip {
        void onTooltip(int slot, boolean input, Object value, List<String> lines);
    }
    public static final class Vanilla {
        private Vanilla() {}
        public static final IIngredientType<JeiMinecraft.Stack> ITEM = mezz.jei.api.constants.VanillaTypes.ITEM_STACK;
        public static final IIngredientType<JeiMinecraft.FluidStack> FLUID = mezz.jei.api.helpers.IPlatformFluidHelper.FLUID;
    }
    public interface Ingredients {
        void put(Object key, boolean input, List<? extends List<?>> choices);
        List<List<?>> get(Object key, boolean input);
        default void setInput(IIngredientType<?> key, Object value) { put(key,true,List.of(List.of(value))); }
        default void setInputs(IIngredientType<?> key, List<?> values) {
            if (values.size() > 48) throw new IllegalArgumentException();
            put(key,true,values.stream().map(List::of).toList());
        }
        default void setInputLists(IIngredientType<?> key, List<? extends List<?>> choices) { put(key,true,choices); }
        default List<List<?>> getInputs(IIngredientType<?> key) { return get(key,true); }
        default void setOutput(IIngredientType<?> key, Object value) { put(key,false,List.of(List.of(value))); }
        default void setOutputs(IIngredientType<?> key, List<?> values) {
            if (values.size() > 48) throw new IllegalArgumentException();
            put(key,false,values.stream().map(List::of).toList());
        }
        default void setOutputLists(IIngredientType<?> key, List<? extends List<?>> choices) { put(key,false,choices); }
        default List<List<?>> getOutputs(IIngredientType<?> key) { return get(key,false); }
        default void setInput(Class<?> key, Object value) { put(key,true,List.of(List.of(value))); }
        default void setInputs(Class<?> key, List<?> values) {
            if (values.size() > 48) throw new IllegalArgumentException();
            put(key,true,values.stream().map(List::of).toList());
        }
        default void setInputLists(Class<?> key, List<? extends List<?>> choices) { put(key,true,choices); }
        default List<List<?>> getInputs(Class<?> key) { return get(key,true); }
        default void setOutput(Class<?> key, Object value) { put(key,false,List.of(List.of(value))); }
        default void setOutputs(Class<?> key, List<?> values) {
            if (values.size() > 48) throw new IllegalArgumentException();
            put(key,false,values.stream().map(List::of).toList());
        }
        default void setOutputLists(Class<?> key, List<? extends List<?>> choices) { put(key,false,choices); }
        default List<List<?>> getOutputs(Class<?> key) { return get(key,false); }
    }
}
