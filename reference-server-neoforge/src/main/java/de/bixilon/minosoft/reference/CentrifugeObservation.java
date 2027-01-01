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

/** Original powered gas conversion: bounded source snapshots, upgrades and fixed top-side routes. */
final class CentrifugeObservation {
    private CentrifugeObservation() {}
    static JsonObject observe(MinecraftServer server,Path output) throws IOException {
        try {return ChemicalProcessingObservation.machine(server,output,"isotopic_centrifuge",CentrifugeObservation::seed,true,true);}
        catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original isotopic centrifuge",failure);}
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Class<?> floating=Class.forName("mekanism.api.math.FloatingLong");
        Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);
        energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
        gas(tile,"inputTank","mekanism:uranium_hexafluoride",111);gas(tile,"outputTank","mekanism:fissile_fuel",222);
        Field used=tile.getClass().getDeclaredField("clientEnergyUsed");used.setAccessible(true);used.set(tile,floating.getMethod("create",long.class).invoke(null,7L));
        Field errors=Class.forName("mekanism.common.tile.prefab.TileEntityRecipeMachine").getDeclaredField("trackedErrors");errors.setAccessible(true);
        if(!(errors.get(tile) instanceof boolean[] values)||values.length!=5)throw new IOException("Unexpected centrifuge errors");
        for(int i=0;i<values.length;i++)values[i]=i%2==0;
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));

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
