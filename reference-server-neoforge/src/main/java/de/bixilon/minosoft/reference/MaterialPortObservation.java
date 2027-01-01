/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.reference;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Enumerates original supported material families without assuming every processor supports each family. */
final class MaterialPortObservation {
    private MaterialPortObservation() {}
    static JsonObject observe(BlockEntity tile, Path output, String name) throws ReflectiveOperationException, IOException {
        JsonObject result = new JsonObject();
        for (String family : List.of("FLUID","GAS","INFUSION","PIGMENT","SLURRY")) {
            JsonObject value = PortRouteObservation.observe(tile,output,name,family);
            if (value != null) result.add(family.toLowerCase(java.util.Locale.ROOT),value);
        }
        return result;
    }
}
