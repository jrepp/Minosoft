/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.builder;

import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback;

import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;

public interface IRecipeSlotBuilder extends IIngredientAcceptor<IRecipeSlotBuilder> {
    <T> IRecipeSlotBuilder setCustomRenderer(IIngredientType<T> type, IIngredientRenderer<T> renderer);
    IRecipeSlotBuilder setFluidRenderer(long capacity, boolean showCapacity, int width, int height);
    IRecipeSlotBuilder setSlotName(String name);
    IRecipeSlotBuilder setBackground(IDrawable drawable, int x, int y);
    IRecipeSlotBuilder setOverlay(IDrawable drawable, int x, int y);
    IRecipeSlotBuilder addTooltipCallback(IRecipeSlotTooltipCallback callback);
}
