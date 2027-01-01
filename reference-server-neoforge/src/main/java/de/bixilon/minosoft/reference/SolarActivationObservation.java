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
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Original sunlight-driven chemical processing has no electrical storage or upgrade slots. */
final class SolarActivationObservation {
    private SolarActivationObservation() {}
    static JsonObject observe(MinecraftServer server,Path output) throws IOException {
        try {return ChemicalProcessingObservation.machine(server,output,"solar_neutron_activator",SolarActivationObservation::seed,true,false);}
        catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original solar activator",failure);}
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Object energy=tile.getClass().getMethod("getEnergyContainers",Direction.class).invoke(tile,new Object[]{null});
        if(!(energy instanceof List<?> containers) || !containers.isEmpty())throw new IOException("Solar activator unexpectedly has energy storage");
        gas(tile,"inputTank","mekanism:lithium",111);gas(tile,"outputTank","mekanismgenerators:tritium",222);
        Field errors=Class.forName("mekanism.common.tile.prefab.TileEntityRecipeMachine").getDeclaredField("trackedErrors");errors.setAccessible(true);
        if(!(errors.get(tile) instanceof boolean[] values)||values.length!=3)throw new IOException("Unexpected solar activator errors");
        for(int i=0;i<values.length;i++)values[i]=i%2==0;
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
        var settings=tile.getClass().getDeclaredMethod("recheckSettings");settings.setAccessible(true);settings.invoke(tile);
        Field peak=tile.getClass().getDeclaredField("peakProductionRate");peak.setAccessible(true);float rate=peak.getFloat(tile);
        if(!Float.isFinite(rate)||rate<1||rate>1_000_000)throw new IOException("Unexpected original noon rate");
        record.addProperty("peakProductionRate",rate);record.addProperty("noonOperations",(int)rate);
        record.addProperty("electricalContainers",0);
    }
    private static void gas(BlockEntity tile,String field,String name,long amount) throws ReflectiveOperationException,IOException {
        Object registry=Class.forName("mekanism.api.MekanismAPI").getField("GAS_REGISTRY").get(null);
        var key=new ResourceLocation(name);
        if(!Boolean.TRUE.equals(net.minecraft.core.Registry.class.getMethod("containsKey",ResourceLocation.class).invoke(registry,key)))throw new IOException("Missing original gas "+key);
        Object chemical=net.minecraft.core.Registry.class.getMethod("get",ResourceLocation.class).invoke(registry,key);
        Object stack=Class.forName("mekanism.api.chemical.gas.GasStack").getConstructor(Class.forName("mekanism.api.providers.IGasProvider"),long.class).newInstance(chemical,amount);
        Object tank=tile.getClass().getField(field).get(tile);
        Class.forName("mekanism.api.chemical.IChemicalTank").getMethod("setStack",Class.forName("mekanism.api.chemical.ChemicalStack")).invoke(tank,stack);
    }
}
