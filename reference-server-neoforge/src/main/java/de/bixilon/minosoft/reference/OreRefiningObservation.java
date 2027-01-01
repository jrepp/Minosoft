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

/** Exact original ore-refining declarations; detached seeded states never stand in for gameplay. */
final class OreRefiningObservation {
    private OreRefiningObservation() {}
    static JsonArray observe(MinecraftServer server, Path output) throws IOException {
        JsonArray result = new JsonArray();
        try {
            for (String name : List.of("chemical_dissolution_chamber","chemical_washer","chemical_crystallizer")) {
                result.add(ChemicalProcessingObservation.machine(server,output,name,OreRefiningObservation::seed));
            }
        } catch (ReflectiveOperationException failure) { throw new IOException("Cannot observe original ore refining",failure); }
        return result;
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Class<?> floating = Class.forName("mekanism.api.math.FloatingLong");
        Object energy = tile.getClass().getMethod("getEnergyContainer").invoke(tile);
        energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
        if (name.equals("chemical_washer")) {
            chemical(tile.getClass().getField("inputTank").get(tile),"slurry","Slurry","Slurry","SLURRY_REGISTRY","dirty_iron",111L);
            chemical(tile.getClass().getField("outputTank").get(tile),"slurry","Slurry","Slurry","SLURRY_REGISTRY","clean_iron",222L);
            Object fluid = tile.getClass().getField("fluidTank").get(tile);
            fluid.getClass().getMethod("setStack",net.neoforged.neoforge.fluids.FluidStack.class).invoke(fluid,new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000));
            Field used = tile.getClass().getDeclaredField("clientEnergyUsed");used.setAccessible(true);used.set(tile,floating.getMethod("create",long.class).invoke(null,7L));
        } else {
            Field progress = Class.forName("mekanism.common.tile.prefab.TileEntityProgressMachine").getDeclaredField("operatingTicks");progress.setAccessible(true);progress.setInt(tile,17);
            if (name.equals("chemical_dissolution_chamber")) chemical(tile.getClass().getField("injectTank").get(tile),"gas","Gas","Gas","GAS_REGISTRY","sulfuric_acid",1024L);
            Object merged = tile.getClass().getField(name.equals("chemical_crystallizer")?"inputTank":"outputTank").get(tile);
            mergedSamples(merged,name,output,trackers,record);
        }
        Field errors = Class.forName("mekanism.common.tile.prefab.TileEntityRecipeMachine").getDeclaredField("trackedErrors");errors.setAccessible(true);
        if (!(errors.get(tile) instanceof boolean[] values) || values.length>16) throw new IOException("Invalid refining errors");
        for (int index=0;index<values.length;index++) values[index]=index%2==0;
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
    }
    private static void mergedSamples(Object merged,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        String[][] families={{"gas","Gas","Gas","GAS_REGISTRY","hydrogen"},{"infuse","Infusion","InfuseType","INFUSE_TYPE_REGISTRY","carbon"},{"pigment","Pigment","Pigment","PIGMENT_REGISTRY","blue"},{"slurry","Slurry","Slurry","SLURRY_REGISTRY","dirty_iron"}};
        Object[] tanks=new Object[4];Class<?> api=Class.forName("mekanism.api.chemical.IChemicalTank");
        for(int i=0;i<4;i++)tanks[i]=merged.getClass().getMethod("get"+families[i][1]+"Tank").invoke(merged);
        JsonArray samples=new JsonArray();
        for(int i=0;i<4;i++)for(long amount:new long[]{64L,10000L}) {
            for(Object tank:tanks)api.getMethod("setEmpty").invoke(tank);
            String[] f=families[i];chemical(tanks[i],f[0],f[1],f[2],f[3],f[4],amount);
            JsonObject sample=new JsonObject();sample.addProperty("family",i);sample.addProperty("chemical","mekanism:"+f[4]);sample.addProperty("amount",amount);
            sample.add("packet",FactoryMenuExport.packet(output,name+"-merged-"+i+"-"+amount+".bin",trackers,new JsonArray()));samples.add(sample);
        }
        record.add("mergedSamples",samples);record.addProperty("fixtureUsesUncheckedStackSeed",true);
        for(Object tank:tanks)api.getMethod("setEmpty").invoke(tank);
        chemical(tanks[3],"slurry","Slurry","Slurry","SLURRY_REGISTRY","dirty_iron",333L);
    }
    private static void chemical(Object tank,String pkg,String stackName,String provider,String registryField,String id,long amount) throws ReflectiveOperationException,IOException {
        Object raw=Class.forName("mekanism.api.MekanismAPI").getField(registryField).get(null);
        if(!(raw instanceof Registry<?> registry))throw new IOException("Missing refining chemical registry");
        Object value=registry.get(new ResourceLocation("mekanism",id));if(value==null)throw new IOException("Missing refining chemical");
        Object stack=Class.forName("mekanism.api.chemical."+pkg+"."+stackName+"Stack").getConstructor(Class.forName("mekanism.api.providers.I"+provider+"Provider"),long.class).newInstance(value,amount);
        Class.forName("mekanism.api.chemical.IChemicalTank").getMethod("setStackUnchecked",Class.forName("mekanism.api.chemical.ChemicalStack")).invoke(tank,stack);
    }
}
