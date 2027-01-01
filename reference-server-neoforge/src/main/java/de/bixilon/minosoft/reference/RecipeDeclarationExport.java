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
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.neoforged.neoforge.common.crafting.IShapedRecipe;

/** Per-slot declarations from the running recipe manager, including datapack overrides. */
final class RecipeDeclarationExport {
    private static final class Slot {
        private final int index;
        private final byte[] bytes;
        private Slot(int index,byte[] bytes) { this.index=index;this.bytes=bytes; }
    }
    private RecipeDeclarationExport() {}

    static void write(MinecraftServer server, Path output, Path catalog) throws IOException {
        var recipes=server.getRecipeManager().getRecipes();
        if (recipes.size()>65_536) throw new IOException("Too many reference recipes");
        var records=new ArrayList<byte[]>();
        int inspected=0;
        long total=0;
        for (var holder:recipes) {
            var recipe=holder.value();
            if (!(recipe instanceof CraftingRecipe)) continue;
            var ingredients=recipe.getIngredients();
            if (ingredients.size()>4096 || ingredients.size()>250_000-inspected) throw new IOException("Ingredient inventory exceeds its budget");
            inspected+=ingredients.size();
            var slots=new ArrayList<Slot>();
            long slotBytes=0;
            for (int index=0;index<ingredients.size();index++) {
                var encoded=Ingredient.CODEC.encodeStart(NbtOps.INSTANCE,ingredients.get(index)).result().orElseThrow();
                if (!(encoded instanceof CompoundTag compound) || !compound.contains("type",8)) continue;
                var buffer=new FriendlyByteBuf(Unpooled.buffer(256,1_048_576));
                try {
                    buffer.writeVarInt(-1);
                    buffer.writeNbt(compound);
                    byte[] payload=ByteBufUtil.getBytes(buffer);
                    slotBytes+=payload.length;
                    if (slotBytes>8_388_608-total) throw new IOException("Recipe declarations exceed their budget");
                    slots.add(new Slot(index,payload));
                } finally { buffer.release(); }
            }
            if (slots.isEmpty()) continue;
            int width=0;
            int height=0;
            if (recipe instanceof ShapedRecipe shaped) { width=shaped.getWidth();height=shaped.getHeight(); }
            else if (recipe instanceof IShapedRecipe<?> shaped) { width=shaped.getRecipeWidth();height=shaped.getRecipeHeight(); }
            var stack=recipe.getResultItem(server.registryAccess());
            if (stack.isEmpty()) throw new IOException("Custom crafting declaration lacks a result");
            var recordBytes=new ByteArrayOutputStream();
            try (var writer=new DataOutputStream(recordBytes)) {
                writeId(writer,holder.id().toString());
                writeId(writer,BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer()).toString());
                writer.writeInt(width);writer.writeInt(height);writer.writeInt(ingredients.size());
                writeId(writer,BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                writer.writeInt(stack.getCount());
                var wire=new FriendlyByteBuf(Unpooled.buffer(8192,16*1024*1024));
                try {
                    new ClientboundUpdateRecipesPacket(List.of(holder)).write(wire);
                    writer.write(sha256(ByteBufUtil.getBytes(wire)));
                } finally { wire.release(); }
                writer.writeInt(slots.size());
                for (var slot:slots) {
                    writer.writeInt(slot.index);writer.writeInt(slot.bytes.length);writer.write(slot.bytes);
                }
            }
            byte[] record=recordBytes.toByteArray();
            if (records.size()>=4096 || record.length>8_388_608-total) throw new IOException("Recipe declarations exceed their budget");
            total+=record.length;records.add(record);
        }
        final byte[] catalogBytes;
        try (var input=Files.newInputStream(catalog)) { catalogBytes=input.readNBytes(32*1024*1024+1); }
        if (catalogBytes.length>32*1024*1024) throw new IOException("Catalog exceeds its budget");
        Files.createDirectories(output.getParent());
        Path temporary=Files.createTempFile(output.getParent(),".recipe-declarations-",".bin");
        try {
            try (var writer=new DataOutputStream(Files.newOutputStream(temporary))) {
                writer.writeInt(1);writer.write(sha256(catalogBytes));writer.writeInt(records.size());
                for (byte[] record:records) writer.write(record);
            }
            Files.move(temporary,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }

    private static void writeId(DataOutputStream writer,String value) throws IOException {
        if (value.length()>256) throw new IOException("Identifier exceeds its budget");
        writer.writeUTF(value);
    }

    private static byte[] sha256(byte[] value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
}
