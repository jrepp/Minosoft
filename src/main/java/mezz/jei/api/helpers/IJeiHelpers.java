/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.helpers;

public interface IJeiHelpers {
    IJeiHelpers INSTANCE = new IJeiHelpers() {};
    default IColorHelper getColorHelper() { return new IColorHelper() {}; }
    default IGuiHelper getGuiHelper() { return IGuiHelper.INSTANCE; }
    default IPlatformFluidHelper<?> getPlatformFluidHelper() { return IPlatformFluidHelper.MILLIBUCKETS; }
}
