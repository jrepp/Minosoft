/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.ingredient;

import java.util.List;
import java.util.Optional;
import mezz.jei.api.recipe.RecipeIngredientRole;

public interface IRecipeSlotsView {
    List<IRecipeSlotView> getSlotViews();
    default List<IRecipeSlotView> getSlotViews(RecipeIngredientRole role) {
        return getSlotViews().stream().filter(slot -> slot.getRole() == role).toList();
    }
    default Optional<IRecipeSlotView> findSlotByName(String name) {
        return getSlotViews().stream().filter(slot -> slot.getSlotName().filter(name::equals).isPresent()).findFirst();
    }
}
