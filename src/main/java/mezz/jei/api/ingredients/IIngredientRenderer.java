/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.ingredients;

/** Portable JEI dimensions. The native browser never invokes Minecraft drawing or tooltip callbacks. */
public interface IIngredientRenderer<T> {
    default int getWidth() { return 16; }
    default int getHeight() { return 16; }
}
