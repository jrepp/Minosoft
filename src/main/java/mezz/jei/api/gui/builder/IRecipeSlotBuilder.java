/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.gui.builder;

public interface IRecipeSlotBuilder extends IIngredientAcceptor<IRecipeSlotBuilder> {
    IRecipeSlotBuilder setFluidRenderer(long capacity, boolean showCapacity, int width, int height);
    IRecipeSlotBuilder setSlotName(String name);
}
