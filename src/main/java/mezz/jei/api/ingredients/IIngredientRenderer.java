/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package mezz.jei.api.ingredients;

import java.util.List;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiGraphics;
import de.bixilon.minosoft.modding.api.recipe.gui.JeiMinecraft.*;

/** Mapped GUI callbacks receive a bounded command buffer and host text values. */
public interface IIngredientRenderer<T> {
    default int getWidth() { return 16; }
    default int getHeight() { return 16; }
    default void render(JeiGraphics graphics, T ingredient) { throw new UnsupportedOperationException("Unmapped JEI renderer"); }
    default List<Component> getTooltip(T ingredient, Flag flag) { return List.of(); }
    default Font getFontRenderer(Client client, T ingredient) { return client.font; }
}
