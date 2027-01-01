/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.reference;

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.server.MinecraftServer;

/** Original server serialization supplies a bounded offline decoder fixture. */
final class RecipeWireExport {
    private RecipeWireExport() {}

    static void write(MinecraftServer server, Path output) throws IOException {
        var recipes = server.getRecipeManager().getRecipes();
        if (recipes.size() > 65_536) throw new IOException("Too many reference recipes");
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(8192, 16 * 1024 * 1024));
        try {
            new ClientboundUpdateRecipesPacket(recipes).write(buffer);
            Files.createDirectories(output.getParent());
            Path temporary = Files.createTempFile(output.getParent(), ".recipes-", ".bin");
            try {
                Files.write(temporary, ByteBufUtil.getBytes(buffer));
                Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } finally {
            buffer.release();
        }
    }
}
