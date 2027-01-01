/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.reference;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;

/** Detached original two-item and food-driven fluid processors. */
final class FoodCombinerObservation {
    private FoodCombinerObservation() {}
    static JsonArray observe(MinecraftServer server,Path output) throws IOException {
        JsonArray records=new JsonArray();
        try {
            for(String name:List.of("combiner","nutritional_liquifier"))records.add(ChemicalProcessingObservation.machine(server,output,name,FoodCombinerObservation::seed));
        } catch(ReflectiveOperationException failure){throw new IOException("Cannot observe food/combiner processors",failure);}
        return records;
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Class<?> floating=Class.forName("mekanism.api.math.FloatingLong");Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);
        energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
        Field progress=Class.forName("mekanism.common.tile.prefab.TileEntityProgressMachine").getDeclaredField("operatingTicks");progress.setAccessible(true);progress.setInt(tile,17);
        if(name.equals("nutritional_liquifier")) {
            var key=new ResourceLocation("mekanism","nutritional_paste");if(!BuiltInRegistries.FLUID.containsKey(key))throw new IOException("Missing original paste fluid");
            Object tank=tile.getClass().getField("fluidTank").get(tile);tank.getClass().getMethod("setStack",FluidStack.class).invoke(tank,new FluidStack(BuiltInRegistries.FLUID.get(key),321));
            record.add("foodRecipes",foodRecipes(tile));
        }
        Field errors=Class.forName("mekanism.common.tile.prefab.TileEntityRecipeMachine").getDeclaredField("trackedErrors");errors.setAccessible(true);
        if(!(errors.get(tile) instanceof boolean[] values)||values.length>16)throw new IOException("Invalid processor errors");
        for(int index=0;index<values.length;index++)values[index]=index%2==0;
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
    }
    private static JsonArray foodRecipes(BlockEntity tile) throws ReflectiveOperationException,IOException {
        Field field=tile.getClass().getDeclaredField("inputSlot");field.setAccessible(true);Object slot=field.get(tile);JsonArray result=new JsonArray();
        try {
            for(String name:List.of("apple","bread","cooked_beef")) {
                var key=new ResourceLocation("minecraft",name);if(!BuiltInRegistries.ITEM.containsKey(key))throw new IOException("Missing food item");ItemStack stack=new ItemStack(BuiltInRegistries.ITEM.get(key));
                slot.getClass().getMethod("setStack",ItemStack.class).invoke(slot,stack);
                Object recipe=tile.getClass().getMethod("getRecipe",int.class).invoke(tile,0);
                if(recipe==null || !(recipe.getClass().getMethod("getOutputDefinition").invoke(recipe) instanceof List<?> outputs) || outputs.size()!=1 || !(outputs.getFirst() instanceof FluidStack output))throw new IOException("Invalid original food recipe");
                JsonObject row=new JsonObject();row.addProperty("item",key.toString());row.addProperty("fluid",BuiltInRegistries.FLUID.getKey(output.getFluid()).toString());row.addProperty("amount",output.getAmount());result.add(row);
            }
        } finally {slot.getClass().getMethod("setStack",ItemStack.class).invoke(slot,ItemStack.EMPTY);}
        ItemStack invalid=new ItemStack(net.minecraft.world.item.Items.COBBLESTONE);Object valid=tile.getClass().getMethod("isValidInput",ItemStack.class).invoke(null,invalid);if(!Boolean.FALSE.equals(valid))throw new IOException("Original nonfood unexpectedly valid");
        return result;
    }
}
