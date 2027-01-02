/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.registration;

import mezz.jei.api.helpers.IJeiHelpers;

import java.util.List;
import mezz.jei.api.recipe.RecipeType;

/** Portable registration surface. Minecraft-dependent descriptors intentionally stay absent. */
public interface IRecipeRegistration {
    default IJeiHelpers getJeiHelpers() { return IJeiHelpers.INSTANCE; }
    <T> void addRecipes(RecipeType<T> type, List<T> recipes);
}
