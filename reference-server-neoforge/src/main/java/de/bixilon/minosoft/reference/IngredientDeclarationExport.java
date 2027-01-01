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
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.server.MinecraftServer;

/** Original ingredient-codec declarations, not the possibly expanded network ingredient projection. */
final class IngredientDeclarationExport {
    private static final class Captured {
        private final String recipe;
        private final int slot;
        private final byte[] payload;
        private Captured(String recipe, int slot, byte[] payload) {
            this.recipe = recipe;
            this.slot = slot;
            this.payload = payload;
        }
    }

    private IngredientDeclarationExport() {}

    static void write(MinecraftServer server, Path output) throws IOException {
        var recipes = server.getRecipeManager().getRecipes();
        if (recipes.size() > 65_536) throw new IOException("Too many reference recipes");
        var records = new ArrayList<Captured>();
        var seen = new HashSet<String>();
        int inspected = 0;
        long bytes = 0;
        final MessageDigest hash;
        try { hash = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
        for (var recipe : recipes) {
            String id = recipe.id().toString();
            if (id.length() > 256) throw new IOException("Recipe identifier exceeds its budget");
            var ingredients = recipe.value().getIngredients();
            if (ingredients.size() > 4096 || ingredients.size() > 250_000 - inspected) {
                throw new IOException("Reference ingredient inventory exceeds its budget");
            }
            inspected += ingredients.size();
            for (int slot = 0; slot < ingredients.size(); slot++) {
                FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(256, 1_048_576));
                try {
                    var encoded = Ingredient.CODEC.encodeStart(NbtOps.INSTANCE, ingredients.get(slot)).result().orElseThrow();
                    if (!(encoded instanceof CompoundTag compound) || !compound.contains("type", 8)) continue;
                    // A codec-test envelope: the real IE packet chooses expanded
                    // display contents. Keep this declaration fixture distinct.
                    buffer.writeVarInt(-1);
                    buffer.writeNbt(compound);
                    byte[] payload = ByteBufUtil.getBytes(buffer, 0, buffer.writerIndex());
                    String digest = HexFormat.of().formatHex(hash.digest(payload));
                    if (!seen.add(digest)) continue;
                    if (records.size() >= 4096 || payload.length > 8_388_608 - bytes) {
                        throw new IOException("Custom ingredient fixture exceeds its budget");
                    }
                    bytes += payload.length;
                    records.add(new Captured(id, slot, payload));
                } finally { buffer.release(); }
            }
        }
        Files.createDirectories(output.getParent());
        Path temporary = Files.createTempFile(output.getParent(), ".ingredients-", ".bin");
        try {
            try (var writer = new DataOutputStream(Files.newOutputStream(temporary))) {
                writer.writeInt(1);
                writer.writeInt(records.size());
                for (var record : records) {
                    writer.writeUTF(record.recipe);
                    writer.writeInt(record.slot);
                    writer.writeInt(record.payload.length);
                    writer.write(record.payload);
                }
            }
            Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }
}
