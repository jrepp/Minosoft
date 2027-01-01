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
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;

/** Original Rotary/PRC serializers, resource state and conversion commands, in detached fixture tiles only. */
final class ConversionReactionObservation {
    private ConversionReactionObservation() {}
    static JsonArray observe(MinecraftServer server,Path output) throws IOException {
        JsonArray records=new JsonArray();
        try {
            for(String name:List.of("rotary_condensentrator","pressurized_reaction_chamber"))records.add(ChemicalProcessingObservation.machine(server,output,name,ConversionReactionObservation::seed));
        } catch(ReflectiveOperationException failure){throw new IOException("Cannot observe conversion/reaction machines",failure);}
        return records;
    }
    private static void seed(BlockEntity tile,String name,Path output,List<?> trackers,JsonObject record) throws ReflectiveOperationException,IOException {
        Class<?> floating=Class.forName("mekanism.api.math.FloatingLong");
        Object energy=tile.getClass().getMethod("getEnergyContainer").invoke(tile);
        energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
        boolean rotary=name.equals("rotary_condensentrator");
        if(rotary){gas(tile,"gasTank","water_vapor",111L);fluid(tile,"fluidTank",222);Field used=tile.getClass().getDeclaredField("clientEnergyUsed");used.setAccessible(true);used.set(tile,floating.getMethod("create",long.class).invoke(null,7L));}
        else {
            gas(tile,"inputGasTank","hydrogen",111L);gas(tile,"outputGasTank","ethene",222L);fluid(tile,"inputFluidTank",333);
            Field progress=Class.forName("mekanism.common.tile.prefab.TileEntityProgressMachine").getDeclaredField("operatingTicks");progress.setAccessible(true);progress.setInt(tile,17);
        }
        Field errors=Class.forName("mekanism.common.tile.prefab.TileEntityRecipeMachine").getDeclaredField("trackedErrors");errors.setAccessible(true);
        if(!(errors.get(tile) instanceof boolean[] values)||values.length>16)throw new IOException("Invalid conversion/reaction errors");
        for(int index=0;index<values.length;index++)values[index]=index%2==0;
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
        if(rotary) {
            JsonArray modes=new JsonArray();
            for(int step=0;step<2;step++) {
                JsonObject mode=new JsonObject();mode.addProperty("fluidToGas",(boolean)tile.getClass().getMethod("getMode").invoke(tile));
                mode.add("packet",FactoryMenuExport.packet(output,name+"-mode-"+step+".bin",trackers,new JsonArray()));modes.add(mode);tile.getClass().getMethod("nextMode").invoke(tile);
            }
            record.add("modes",modes);
            Class<?> interaction=Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction");
            Object next=null;for(Object value:interaction.getEnumConstants())if(value instanceof Enum<?> e&&e.name().equals("NEXT_MODE"))next=value;
            if(next==null)throw new IOException("Missing original conversion request");
            Object raw=Class.forName("mekanism.common.network.to_server.PacketGuiInteract").getConstructor(interaction,BlockPos.class,int.class).newInstance(next,BlockPos.ZERO,0);
            if(!(raw instanceof net.minecraft.network.protocol.common.custom.CustomPacketPayload payload))throw new IOException("Invalid original conversion request");
            record.add("conversionCommand",FactoryMenuExport.writePayload(output,name+"-conversion-command.bin",payload));
        } else {
            tile.getClass().getField("ticksRequired").setInt(tile,60);
            energy.getClass().getMethod("setEnergyPerTick",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,123L,(short)4567));
            record.add("variableRecipeState",FactoryMenuExport.packet(output,name+"-variable-recipe.bin",trackers,new JsonArray()));
        }
    }
    private static void gas(BlockEntity tile,String field,String id,long amount) throws ReflectiveOperationException,IOException {
        Object raw=Class.forName("mekanism.api.MekanismAPI").getField("GAS_REGISTRY").get(null);
        if(!(raw instanceof Registry<?> registry))throw new IOException("Missing source gas registry");
        var key=new ResourceLocation("mekanism",id);if(!registry.containsKey(key))throw new IOException("Missing source gas: "+key);Object value=registry.get(key);
        Object stack=Class.forName("mekanism.api.chemical.gas.GasStack").getConstructor(Class.forName("mekanism.api.providers.IGasProvider"),long.class).newInstance(value,amount);
        Class.forName("mekanism.api.chemical.IChemicalTank").getMethod("setStack",Class.forName("mekanism.api.chemical.ChemicalStack")).invoke(tile.getClass().getField(field).get(tile),stack);
    }
    private static void fluid(BlockEntity tile,String field,int amount) throws ReflectiveOperationException {
        Object tank=tile.getClass().getField(field).get(tile);
        tank.getClass().getMethod("setStack",FluidStack.class).invoke(tank,new FluidStack(net.minecraft.world.level.material.Fluids.WATER,amount));
    }
}
