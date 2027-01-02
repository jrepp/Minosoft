/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.recipe.category;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;

public interface IRecipeCategory<T> {
    RecipeType<T> getRecipeType();
    void setRecipe(IRecipeLayoutBuilder builder, T recipe, IFocusGroup focuses);
    default boolean isHandled(T recipe) { return true; }
    default IDrawable getBackground() { return null; }
    default void draw(T recipe, IRecipeSlotsView slots, JeiGraphics graphics, double mouseX, double mouseY) {}
}
