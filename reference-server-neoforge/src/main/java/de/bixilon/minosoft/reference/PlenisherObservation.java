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

/** Original plenisher traversal phase and activity are separate even after discovery finishes. */
final class PlenisherObservation {
    private PlenisherObservation() {}
    static JsonObject observe(MinecraftServer server,Path output) throws IOException {
        try {return ChemicalProcessingObservation.machine(server,output,"fluidic_plenisher",PlenisherObservation::seed,false);}
        catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original plenisher",failure);}
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Class<?> floating=Class.forName("mekanism.api.math.FloatingLong");Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);
        energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
        Field used=tile.getClass().getDeclaredField("usedEnergy");used.setAccessible(true);
        Field finished=tile.getClass().getField("finishedCalc");Object tank=tile.getClass().getField("fluidTank").get(tile);
        var water=new ResourceLocation("minecraft","water");var lava=new ResourceLocation("minecraft","lava");
        if(!BuiltInRegistries.FLUID.containsKey(water)||!BuiltInRegistries.FLUID.containsKey(lava))throw new IOException("Missing original plenisher fluids");
        tank.getClass().getMethod("setStack",FluidStack.class).invoke(tank,new FluidStack(BuiltInRegistries.FLUID.get(water),321));used.setBoolean(tile,true);
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
        finished.setBoolean(tile,true);used.setBoolean(tile,false);
        record.add("finished",FactoryMenuExport.packet(output,name+"-finished.bin",trackers,new JsonArray()));
        tank.getClass().getMethod("setStack",FluidStack.class).invoke(tank,new FluidStack(BuiltInRegistries.FLUID.get(lava),1234));used.setBoolean(tile,true);
        record.add("lava",FactoryMenuExport.packet(output,name+"-lava.bin",trackers,new JsonArray()));
        tile.getClass().getMethod("reset").invoke(tile);
        record.add("reset",FactoryMenuExport.packet(output,name+"-reset.bin",trackers,new JsonArray()));
    }
}
