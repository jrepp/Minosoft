/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.builder;

import mezz.jei.api.recipe.RecipeIngredientRole;

public interface IRecipeLayoutBuilder {
    IRecipeSlotBuilder addSlot(RecipeIngredientRole role, int x, int y);
    void setShapeless();
    default void setShapeless(int x, int y) { setShapeless(); }
}
