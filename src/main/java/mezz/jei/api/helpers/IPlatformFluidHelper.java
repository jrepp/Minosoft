/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.helpers;

import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.*;
import mezz.jei.api.ingredients.IIngredientTypeWithSubtypes;

public interface IPlatformFluidHelper<T> {
    IIngredientTypeWithSubtypes<Fluid, T> getFluidIngredientType();
    T create(Fluid fluid, long amount);
    long bucketVolume();

    IIngredientTypeWithSubtypes<Fluid, FluidStack> FLUID = new IIngredientTypeWithSubtypes<>() {
        public Class<FluidStack> getIngredientClass() { return FluidStack.class; }
        public Class<Fluid> getIngredientBaseClass() { return Fluid.class; }
        public Fluid getBase(FluidStack stack) { return stack.fluid(); }
    };
    IPlatformFluidHelper<FluidStack> MILLIBUCKETS = new IPlatformFluidHelper<>() {
        public IIngredientTypeWithSubtypes<Fluid, FluidStack> getFluidIngredientType() { return FLUID; }
        public FluidStack create(Fluid fluid, long amount) {
            if (amount < 1) throw new IllegalArgumentException();
            return new FluidStack(fluid, Math.toIntExact(amount));
        }
        public long bucketVolume() { return 1000L; }
    };
}
