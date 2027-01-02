/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.ingredients;

import java.util.Optional;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.Stack;

public interface ITypedIngredient<T> {
    IIngredientType<T> getType();
    T getIngredient();
    default <V> Optional<V> getIngredient(IIngredientType<V> type) {
        return type == getType() ? type.castIngredient(getIngredient()) : Optional.empty();
    }
    default Optional<Stack> getItemStack() {
        return getIngredient() instanceof Stack stack ? Optional.of(stack) : Optional.empty();
    }
}
