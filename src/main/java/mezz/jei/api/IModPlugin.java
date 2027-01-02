/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api;

import mezz.jei.api.registration.IModInfoRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;

/** Host subset for trusted mods compiled against JEI 17. The owning mod supplies the plugin ID. */
public interface IModPlugin {
    default void registerModInfo(IModInfoRegistration registration) {}
    default void registerIngredients(mezz.jei.api.registration.IModIngredientRegistration registration) {}
    default void registerCategories(IRecipeCategoryRegistration registration) {}
    default void registerRecipes(IRecipeRegistration registration) {}
}
