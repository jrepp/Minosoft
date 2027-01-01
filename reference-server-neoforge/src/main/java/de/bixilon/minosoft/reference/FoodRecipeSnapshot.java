/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.reference;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Actual default-stack food recipes, captured on the authoritative server thread. */
final class FoodRecipeSnapshot {
    private FoodRecipeSnapshot() {}
    static void register(IEventBus bus) {new ReferenceSnapshotSync("food_recipes",FoodRecipeSnapshot::capture).register(bus);}
    static void write() throws IOException {capture();}
    private static byte[][] capture() throws IOException {
        Path root=FMLPaths.GAMEDIR.get().resolve("minosoft");Path directory=Files.createTempDirectory(root,".food-recipes-");Path catalog=directory.resolve("catalog.json");
        try {
            RegistryExport.write(catalog);byte[] bytes;
            try(var input=Files.newInputStream(catalog)){bytes=input.readNBytes(32*1024*1024+1);}if(bytes.length>32*1024*1024)throw new IOException("Catalog too large");
            byte[] declarations=encode(bytes);Files.write(root.resolve("food-recipes.bin"),declarations);Files.write(root.resolve("food-recipes-catalog.json"),bytes);
            return new byte[][] {bytes,declarations};
        } finally {Files.deleteIfExists(catalog);Files.deleteIfExists(directory);}
    }
    private static byte[] encode(byte[] catalog) throws IOException {
        try {
            var key=new ResourceLocation("mekanism","nutritional_liquifier");Object block=BuiltInRegistries.BLOCK.get(key);
            if(!BuiltInRegistries.BLOCK.containsKey(key) || !(block instanceof EntityBlock entity))throw new IOException("Missing original Liquifier");
            var tile=entity.newBlockEntity(BlockPos.ZERO,BuiltInRegistries.BLOCK.get(key).defaultBlockState());if(tile==null)throw new IOException("Missing original tile");tile.setLevel(ServerLifecycleHooks.getCurrentServer().overworld());
            Field field=tile.getClass().getDeclaredField("inputSlot");field.setAccessible(true);Object slot=field.get(tile);Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);
            String rate=energy.getClass().getMethod("getEnergyPerTick").invoke(energy).toString();int ticks=tile.getClass().getField("BASE_TICKS_REQUIRED").getInt(null);
            List<byte[]> records=new ArrayList<>();int inspected=0,total=0;
            try {
                for(var item:BuiltInRegistries.ITEM) {
                    if(++inspected>65536)throw new IOException("Too many source items");ItemStack stack=new ItemStack(item);
                    if(!Boolean.TRUE.equals(tile.getClass().getMethod("isValidInput",ItemStack.class).invoke(null,stack)))continue;
                    // These declarations deliberately cover untagged defaults, never arbitrary NBT variants.
                    if(stack.hasTag())throw new IOException("Tagged default food requires a richer declaration");
                    slot.getClass().getMethod("setStack",ItemStack.class).invoke(slot,stack);Object recipe=tile.getClass().getMethod("getRecipe",int.class).invoke(tile,0);
                    if(recipe==null || !(recipe.getClass().getMethod("getOutputDefinition").invoke(recipe) instanceof List<?> outputs) || outputs.size()!=1 || !(outputs.getFirst() instanceof FluidStack output) || output.isEmpty())throw new IOException("Invalid generated food recipe");
                    String itemName=BuiltInRegistries.ITEM.getKey(item).toString(),fluidName=BuiltInRegistries.FLUID.getKey(output.getFluid()).toString();if(itemName.length()>256 || fluidName.length()>256)throw new IOException("Food identifiers exceed budget");
                    var data=new ByteArrayOutputStream();try(var writer=new DataOutputStream(data)){writer.writeUTF(itemName);writer.writeUTF(fluidName);writer.writeInt(output.getAmount());}
                    byte[] record=data.toByteArray();if(records.size()>=4096 || (total+=record.length)>1024*1024)throw new IOException("Food declarations exceed budget");records.add(record);
                }
            } finally {slot.getClass().getMethod("setStack",ItemStack.class).invoke(slot,ItemStack.EMPTY);}
            var data=new ByteArrayOutputStream();try(var writer=new DataOutputStream(data)){writer.writeInt(1);writer.write(MessageDigest.getInstance("SHA-256").digest(catalog));writer.writeInt(ticks);writer.writeUTF(rate);writer.writeInt(records.size());for(byte[] record:records)writer.write(record);}return data.toByteArray();
        } catch(ReflectiveOperationException|NoSuchAlgorithmException failure){throw new IOException("Cannot capture original food recipes",failure);}
    }
}
