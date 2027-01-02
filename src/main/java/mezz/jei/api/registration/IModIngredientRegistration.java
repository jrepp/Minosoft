/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.registration;

import java.util.Collection;
import mezz.jei.api.helpers.IColorHelper;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;

public interface IModIngredientRegistration {
    <T> void register(IIngredientType<T> type, Collection<T> values, IIngredientHelper<T> helper, IIngredientRenderer<T> renderer);
    default IColorHelper getColorHelper() { return new IColorHelper() {}; }
}
