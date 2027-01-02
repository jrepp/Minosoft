/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.ingredients;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.Id;
import mezz.jei.api.ingredients.subtypes.UidContext;

public interface IIngredientHelper<T> {
    IIngredientType<T> getIngredientType();
    String getDisplayName(T value);
    String getUniqueId(T value, UidContext context);
    Id getResourceLocation(T value);
    T copyIngredient(T value);
    String getErrorInfo(T value);
    default String getWildcardId(T value) { return getUniqueId(value, UidContext.Ingredient); }
    default String getDisplayModId(T value) { return getResourceLocation(value).namespace(); }
    default T normalizeIngredient(T value) { return copyIngredient(value); }
    default boolean isValidIngredient(T value) { return value != null; }
    default boolean isIngredientOnServer(T value) { return isValidIngredient(value); }
    default Iterable<Integer> getColors(T value) { return java.util.List.of(); }
}
