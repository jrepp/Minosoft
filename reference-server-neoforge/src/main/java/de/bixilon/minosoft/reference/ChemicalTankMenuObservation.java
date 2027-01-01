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
import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EntityBlock;

/** Exact original merged chemical storage menus, quantities and side policies for every tier. */
final class ChemicalTankMenuObservation {
    private ChemicalTankMenuObservation() {}
    static JsonArray observe(MinecraftServer server, Path output) throws IOException {
        JsonArray result = new JsonArray();
        try {
            for(String tier:List.of("basic","advanced","elite","ultimate","creative")) result.add(tank(server,output,tier));
        } catch(ReflectiveOperationException error) { throw new IOException("Cannot observe original chemical tanks",error); }
        return result;
    }
    private static JsonObject tank(MinecraftServer server, Path output, String tier) throws ReflectiveOperationException, IOException {
        String name = tier + "_chemical_tank";var id = new ResourceLocation("mekanism",name);var block = BuiltInRegistries.BLOCK.get(id);
        if(!(block instanceof EntityBlock entityBlock)) throw new IOException("Missing original chemical tank");
        var tile = entityBlock.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());if(tile==null) throw new IOException("Missing source chemical tile");tile.setLevel(server.overworld());
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(),new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"),"FactoryFixture"));
        Object type=Class.forName("mekanism.common.registries.MekanismContainerTypes").getField("CHEMICAL_TANK").get(null);
        Object nativeType=type.getClass().getMethod("get").invoke(type);
        Object created=Class.forName("mekanism.common.inventory.container.type.MekanismContainerType").getMethod("create",int.class,Inventory.class,Object.class).invoke(nativeType,1,player.getInventory(),tile);
        if(!(created instanceof AbstractContainerMenu menu)) throw new IOException("Original chemical menu rejected tile");
        try {
            var tracked=Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");tracked.setAccessible(true);
            if(!(tracked.get(menu) instanceof List<?> trackers) || trackers.size()>128 || menu.slots.size()>64) throw new IOException("Unbounded original chemical menu");
            JsonObject record=new JsonObject();record.addProperty("block",id.toString());JsonArray slots=new JsonArray();
            for(var slot:menu.slots) {JsonObject s=new JsonObject();s.addProperty("index",slot.index);s.addProperty("x",slot.x);s.addProperty("y",slot.y);s.addProperty("class",slot.getClass().getSimpleName());slots.add(s);}record.add("slots",slots);
            JsonArray schema=new JsonArray();record.add("initial",FactoryMenuExport.packet(output,name + "-initial.bin",trackers,schema));record.add("properties",schema);
            Class<?> tankApi=Class.forName("mekanism.api.chemical.IChemicalTank");Class<?> stackApi=Class.forName("mekanism.api.chemical.ChemicalStack");
            String[][] families={{"gas","Gas","gas","Gas","GAS_REGISTRY","hydrogen"},{"infusion","Infusion","infuse","InfuseType","INFUSE_TYPE_REGISTRY","carbon"},{"pigment","Pigment","pigment","Pigment","PIGMENT_REGISTRY","blue"},{"slurry","Slurry","slurry","Slurry","SLURRY_REGISTRY","dirty_iron"}};
            Object[] tanks=new Object[4];for(int i=0;i<4;i++) tanks[i]=tile.getClass().getMethod("get"+families[i][1]+"Tank").invoke(tile);
            long capacity=(long)tankApi.getMethod("getCapacity").invoke(tanks[0]);record.addProperty("capacity",capacity);JsonArray samples=new JsonArray();
            for(int i=0;i<4;i++) {
                for(Object tank:tanks)tankApi.getMethod("setEmpty").invoke(tank);
                String[] f=families[i];Class<?> stackClass=Class.forName("mekanism.api.chemical."+f[2]+"."+f[1]+"Stack");
                Object rawRegistry=Class.forName("mekanism.api.MekanismAPI").getField(f[4]).get(null);
                if(!(rawRegistry instanceof Registry<?> registry))throw new IOException("Missing source chemical registry");
                Object chemical=registry.get(new ResourceLocation("mekanism",f[5]));if(chemical==null)throw new IOException("Missing original chemical");
                for(long amount:new long[]{64,capacity}) {
                    Object stack=stackClass.getConstructor(Class.forName("mekanism.api.providers.I"+f[3]+"Provider"),long.class).newInstance(chemical,amount);
                    tankApi.getMethod("setStack",stackApi).invoke(tanks[i],stack);
                    JsonObject sample=new JsonObject();sample.addProperty("family",f[0]);sample.addProperty("chemical","mekanism:"+f[5]);sample.addProperty("amount",amount);
                    sample.add("packet",FactoryMenuExport.packet(output,name+"-"+f[0]+"-"+amount+".bin",trackers,new JsonArray()));samples.add(sample);
                }
            }
            for(Object tank:tanks)tankApi.getMethod("setEmpty").invoke(tank);
            JsonArray modes = new JsonArray();
            for(int step=0;step<3;step++) {
                tile.getClass().getMethod("nextMode",int.class).invoke(tile,0);
                JsonObject mode = new JsonObject();mode.addProperty("value",tier.equals("creative")?0:(step+1)%3);
                mode.add("packet",FactoryMenuExport.packet(output,name+"-mode-"+step+".bin",trackers,new JsonArray()));modes.add(mode);
            }
            record.add("modes",modes);
            Class<?> interaction = Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction");
            for(Object value:interaction.getEnumConstants()) {
                if(value instanceof Enum<?> command && command.name().equals("GAS_MODE_BUTTON")) {
                    Object raw = Class.forName("mekanism.common.network.to_server.PacketGuiInteract").getConstructor(interaction,BlockPos.class,int.class).newInstance(value,BlockPos.ZERO,0);
                    if(!(raw instanceof net.minecraft.network.protocol.common.custom.CustomPacketPayload payload))throw new IOException("Invalid original disposal request");
                    record.add("disposalCommand",FactoryMenuExport.writePayload(output,name+"-disposal-command.bin",payload));
                }
            }
            record.add("samples",samples);record.add("emptied",FactoryMenuExport.packet(output,name+"-emptied.bin",trackers,new JsonArray()));
            record.add("itemPorts",PortRouteObservation.observe(tile,output,name,"ITEM"));record.add("materialPorts",MaterialPortObservation.observe(tile,output,name));
            record.add("ejection",EjectionMenuObservation.observe(menu,tile,output,name,trackers));
            return record;
        } finally {menu.removed(player);}
    }
}
