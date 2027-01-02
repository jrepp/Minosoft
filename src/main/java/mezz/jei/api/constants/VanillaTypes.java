/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.constants;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.*;
import mezz.jei.api.ingredients.IIngredientTypeWithSubtypes;

public final class VanillaTypes {
    private VanillaTypes() {}
    public static final IIngredientTypeWithSubtypes<Id, Stack> ITEM_STACK = new IIngredientTypeWithSubtypes<>() {
        public Class<Stack> getIngredientClass() { return Stack.class; }
        public Class<Id> getIngredientBaseClass() { return Id.class; }
        public Id getBase(Stack stack) { return stack.id(); }
    };
}
