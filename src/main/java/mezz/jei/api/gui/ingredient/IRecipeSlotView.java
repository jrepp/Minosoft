/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.ingredient;

import java.util.Optional;
import java.util.stream.Stream;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.Stack;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.RecipeIngredientRole;

public interface IRecipeSlotView {
    Stream<ITypedIngredient<?>> getAllIngredients();
    Optional<ITypedIngredient<?>> getDisplayedIngredient();
    Optional<String> getSlotName();
    RecipeIngredientRole getRole();
    default boolean isEmpty() { return getAllIngredients().findAny().isEmpty(); }
    default <T> Stream<T> getIngredients(IIngredientType<T> type) {
        return getAllIngredients().flatMap(it -> it.getIngredient(type).stream());
    }
    default <T> Optional<T> getDisplayedIngredient(IIngredientType<T> type) {
        return getDisplayedIngredient().flatMap(it -> it.getIngredient(type));
    }
    default Stream<Stack> getItemStacks() { return getAllIngredients().flatMap(it -> it.getItemStack().stream()); }
    default Optional<Stack> getDisplayedItemStack() { return getDisplayedIngredient().flatMap(ITypedIngredient::getItemStack); }
    default void drawHighlight(JeiGraphics graphics, int color) { graphics.fill(0,0,16,16,color); }
}
