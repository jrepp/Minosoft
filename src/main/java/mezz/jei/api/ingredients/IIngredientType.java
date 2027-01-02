/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.ingredients;

import java.util.Optional;

public interface IIngredientType<T> {
    Class<? extends T> getIngredientClass();

    default Optional<T> castIngredient(Object value) {
        Class<? extends T> type = getIngredientClass();
        return type.isInstance(value) ? Optional.of(type.cast(value)) : Optional.empty();
    }
}
