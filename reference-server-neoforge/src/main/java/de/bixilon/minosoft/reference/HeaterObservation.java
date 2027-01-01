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
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Detached original thermal heaters, including zero capacity and exact adjustable-demand commands. */
final class HeaterObservation {
    private HeaterObservation() {}
    static JsonArray observe(MinecraftServer server,Path output) throws IOException {
        JsonArray result=new JsonArray();
        try {for(String name:List.of("fuelwood_heater","resistive_heater"))result.add(ChemicalProcessingObservation.machine(server,output,name,HeaterObservation::seed,false));}
        catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original heaters",failure);}return result;
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Field heat=tile.getClass().getDeclaredField("heatCapacitor");heat.setAccessible(true);Object capacitor=heat.get(tile);capacitor.getClass().getMethod("setHeat",double.class).invoke(capacitor,12345.67);
        for(String field:List.of("lastTransferLoss","lastEnvironmentLoss")){Field f=tile.getClass().getDeclaredField(field);f.setAccessible(true);f.setDouble(tile,field.equals("lastTransferLoss")?-1.25:2.5);}
        if(name.equals("fuelwood_heater")){tile.getClass().getField("burnTime").setInt(tile,100);tile.getClass().getField("maxBurnTime").setInt(tile,1600);}
        else {
            Class<?> floating=Class.forName("mekanism.api.math.FloatingLong");Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
            Field used=tile.getClass().getDeclaredField("clientEnergyUsed");used.setAccessible(true);used.set(tile,floating.getMethod("create",long.class).invoke(null,7L));
        }
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
        if(!name.equals("resistive_heater"))return;
        Class<?> floating=Class.forName("mekanism.api.math.FloatingLong");Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);Object original=energy.getClass().getMethod("getEnergyPerTick").invoke(energy);
        Class<?> interaction=Class.forName("mekanism.common.network.to_server.PacketGuiSetEnergy$GuiEnergyValue");Object usage=null;for(Object value:interaction.getEnumConstants())if(value instanceof Enum<?> e&&e.name().equals("ENERGY_USAGE"))usage=value;if(usage==null)throw new IOException("Missing source energy demand command");
        JsonArray rates=new JsonArray();
        try {
            for(String amount:List.of("0","0.0001","1.2345","125.5001","18446744073709551615.9999")){
                Object value=floating.getMethod("parseFloatingLong",String.class).invoke(null,amount);tile.getClass().getMethod("setEnergyUsageFromPacket",floating).invoke(tile,value);
                JsonObject sample=new JsonObject();sample.addProperty("value",amount);sample.add("packet",FactoryMenuExport.packet(output,name+"-demand-"+rates.size()+".bin",trackers,new JsonArray()));
                Object raw=Class.forName("mekanism.common.network.to_server.PacketGuiSetEnergy").getConstructor(interaction,BlockPos.class,floating).newInstance(usage,BlockPos.ZERO,value);
                if(!(raw instanceof net.minecraft.network.protocol.common.custom.CustomPacketPayload payload))throw new IOException("Missing source demand payload");sample.add("command",FactoryMenuExport.writePayload(output,name+"-demand-command-"+rates.size()+".bin",payload));rates.add(sample);
            }
        } finally {tile.getClass().getMethod("setEnergyUsageFromPacket",floating).invoke(tile,original);}
        record.add("demands",rates);
    }
}
