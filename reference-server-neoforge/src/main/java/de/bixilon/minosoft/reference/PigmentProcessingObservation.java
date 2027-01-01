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
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Detached original pigment menus and checked registered resource fixtures. */
final class PigmentProcessingObservation {
    private PigmentProcessingObservation() {}
    static JsonArray observe(MinecraftServer server,Path output) throws IOException {
        JsonArray records=new JsonArray();
        try {
            for(String name:List.of("pigment_extractor","pigment_mixer","painting_machine")) records.add(ChemicalProcessingObservation.machine(server,output,name,PigmentProcessingObservation::seed));
        } catch(ReflectiveOperationException failure){throw new IOException("Cannot observe pigment processors",failure);}
        return records;
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Class<?> floating=Class.forName("mekanism.api.math.FloatingLong");
        Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);
        energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
        if(name.equals("pigment_mixer")) {
            pigment(tile,"leftInputTank","red",111L);pigment(tile,"rightInputTank","blue",222L);pigment(tile,"outputTank","purple",333L);
            Field used=tile.getClass().getDeclaredField("clientEnergyUsed");used.setAccessible(true);used.set(tile,floating.getMethod("create",long.class).invoke(null,7L));
        } else {
            pigment(tile,"pigmentTank",name.equals("painting_machine")?"purple":"red",123L);
            Field progress=Class.forName("mekanism.common.tile.prefab.TileEntityProgressMachine").getDeclaredField("operatingTicks");progress.setAccessible(true);progress.setInt(tile,17);
        }
        Field errors=Class.forName("mekanism.common.tile.prefab.TileEntityRecipeMachine").getDeclaredField("trackedErrors");errors.setAccessible(true);
        if(!(errors.get(tile) instanceof boolean[] values)||values.length>16)throw new IOException("Invalid pigment errors");
        for(int index=0;index<values.length;index++)values[index]=index%2==0;
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
    }
    private static void pigment(BlockEntity tile,String field,String id,long amount) throws ReflectiveOperationException,IOException {
        Object raw=Class.forName("mekanism.api.MekanismAPI").getField("PIGMENT_REGISTRY").get(null);
        if(!(raw instanceof Registry<?> registry))throw new IOException("Missing original pigment registry");
        var key=new ResourceLocation("mekanism",id);if(!registry.containsKey(key))throw new IOException("Missing source pigment: "+key);
        Object stack=Class.forName("mekanism.api.chemical.pigment.PigmentStack").getConstructor(Class.forName("mekanism.api.providers.IPigmentProvider"),long.class).newInstance(registry.get(key),amount);
        Class.forName("mekanism.api.chemical.IChemicalTank").getMethod("setStack",Class.forName("mekanism.api.chemical.ChemicalStack")).invoke(tile.getClass().getField(field).get(tile),stack);
    }
}
