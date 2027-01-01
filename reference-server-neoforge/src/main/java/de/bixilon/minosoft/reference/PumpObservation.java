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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;

/** Detached original pump trackers: selected resource is distinct from buffered fluid. */
final class PumpObservation {
    private PumpObservation() {}
    static JsonObject observe(MinecraftServer server,Path output) throws IOException {
        try {return ChemicalProcessingObservation.machine(server,output,"electric_pump",PumpObservation::seed,false);}
        catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original pump",failure);}
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Class<?> floating=Class.forName("mekanism.api.math.FloatingLong");Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);
        energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
        Field active=tile.getClass().getDeclaredField("activeType");active.setAccessible(true);
        Field used=tile.getClass().getDeclaredField("usedEnergy");used.setAccessible(true);
        Object tank=tile.getClass().getField("fluidTank").get(tile);
        var water=new ResourceLocation("minecraft","water");var heavy=new ResourceLocation("mekanism","heavy_water");
        if(!BuiltInRegistries.FLUID.containsKey(water)||!BuiltInRegistries.FLUID.containsKey(heavy))throw new IOException("Missing original pump fluids");
        tank.getClass().getMethod("setStack",FluidStack.class).invoke(tank,new FluidStack(BuiltInRegistries.FLUID.get(water),321));
        active.set(tile,new FluidStack(BuiltInRegistries.FLUID.get(water),1));used.setBoolean(tile,true);
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
        tank.getClass().getMethod("setStack",FluidStack.class).invoke(tank,FluidStack.EMPTY);used.setBoolean(tile,false);
        record.add("emptySelected",FactoryMenuExport.packet(output,name+"-empty-selected.bin",trackers,new JsonArray()));
        active.set(tile,new FluidStack(BuiltInRegistries.FLUID.get(heavy),1));
        tank.getClass().getMethod("setStack",FluidStack.class).invoke(tank,new FluidStack(BuiltInRegistries.FLUID.get(heavy),10));
        record.add("filtered",FactoryMenuExport.packet(output,name+"-filtered.bin",trackers,new JsonArray()));
        tile.getClass().getMethod("reset").invoke(tile);
        record.add("reset",FactoryMenuExport.packet(output,name+"-reset.bin",trackers,new JsonArray()));
    }
}
