/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.builder;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.*;

import java.util.List;
import mezz.jei.api.ingredients.IIngredientType;

public interface IIngredientAcceptor<S extends IIngredientAcceptor<S>> {
    <T> S addIngredient(IIngredientType<T> type, T ingredient);
    <T> S addIngredients(IIngredientType<T> type, List<T> ingredients);
    default S addItemStacks(List<?> stacks) { return addIngredientsUnsafe(stacks); }
    S addIngredientsUnsafe(List<?> ingredients);
    default S addItemStack(Stack stack) { return addItemStacks(List.of(stack)); }
    default S addFluidStack(Fluid fluid, long amount) {
        if (amount <= 0) throw new IllegalArgumentException();
        return addIngredientsUnsafe(List.of(new FluidStack(fluid, Math.toIntExact(amount))));
    }
}
