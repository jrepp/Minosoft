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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Original transfer menus, detached filter codecs and commands; no world frequency or inventory is mutated. */
final class QIOTransferMenuObservation {
    private QIOTransferMenuObservation() {}
    static JsonArray observe(MinecraftServer server,Path output) throws IOException {
        try {JsonArray result=new JsonArray();for(String name:List.of("qio_importer","qio_exporter"))result.add(machine(server,output,name));return result;}
        catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original QIO transfer menus",failure);}
    }
    private static JsonObject machine(MinecraftServer server,Path output,String name) throws ReflectiveOperationException,IOException {
        var id=new ResourceLocation("mekanism",name);var block=BuiltInRegistries.BLOCK.get(id);
        if(!(block instanceof EntityBlock entityBlock))throw new IOException("No original transfer block");
        var tile=entityBlock.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());if(tile==null)throw new IOException("No transfer tile");tile.setLevel(server.overworld());
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(),new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"),"FactoryFixture"));
        Object created=Class.forName("mekanism.common.inventory.container.type.MekanismContainerType").getMethod("create",int.class,Inventory.class,Object.class).invoke(BuiltInRegistries.MENU.get(id),1,player.getInventory(),tile);
        if(!(created instanceof AbstractContainerMenu menu))throw new IOException("No original transfer menu");
        try {
            var field=Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");field.setAccessible(true);
            if(!(field.get(menu) instanceof List<?> trackers)||trackers.size()>128||menu.slots.size()>128)throw new IOException("Unbounded original transfer menu");
            JsonObject result=new JsonObject();result.addProperty("block",id.toString());JsonArray slots=new JsonArray();
            for(var slot:menu.slots){JsonObject row=new JsonObject();row.addProperty("index",slot.index);row.addProperty("x",slot.x);row.addProperty("y",slot.y);row.addProperty("class",slot.getClass().getSimpleName());slots.add(row);}result.add("slots",slots);
            JsonArray schema=new JsonArray();result.add("initial",FactoryMenuExport.packet(output,name+"-initial.bin",trackers,schema));result.add("properties",schema);
            Object manager=tile.getClass().getMethod("getFilterManager").invoke(tile);Class<?> base=Class.forName("mekanism.common.content.filter.IFilter");
            Object stackFilter=Class.forName("mekanism.common.content.qio.filter.QIOItemStackFilter").getConstructor().newInstance();
            ItemStack target=new ItemStack(Items.STONE);target.setHoverName(Component.literal("QIO Fixture"));stackFilter.getClass().getMethod("setItemStack",ItemStack.class).invoke(stackFilter,target);
            Object tag=Class.forName("mekanism.common.content.qio.filter.QIOTagFilter").getConstructor().newInstance();tag.getClass().getMethod("setTagName",String.class).invoke(tag,"minecraft:log*");
            Object mod=Class.forName("mekanism.common.content.qio.filter.QIOModIDFilter").getConstructor().newInstance();mod.getClass().getMethod("setModID",String.class).invoke(mod,"mine*");
            Object[] filters={stackFilter,tag,mod};
            for(Object filter:filters)manager.getClass().getMethod("addFilter",base).invoke(manager,filter);
            result.add("filtered",FactoryMenuExport.packet(output,name+"-filtered.bin",trackers,new JsonArray()));
            JsonArray requests=new JsonArray();Class<?> edit=Class.forName("mekanism.common.network.to_server.filter.PacketEditFilter");Class<?> add=Class.forName("mekanism.common.network.to_server.filter.PacketNewFilter");
            for(int index=0;index<filters.length;index++) {
                Object filter=filters[index];JsonObject row=new JsonObject();row.addProperty("kind",index==0?"ITEM":index==1?"TAG":"NAMESPACE");
                row.add("add",FactoryMenuExport.writePayload(output,name+"-add-"+index+".bin",(CustomPacketPayload)add.getConstructor(BlockPos.class,base).newInstance(BlockPos.ZERO,filter)));
                row.add("remove",FactoryMenuExport.writePayload(output,name+"-remove-"+index+".bin",(CustomPacketPayload)edit.getConstructor(BlockPos.class,base,base).newInstance(BlockPos.ZERO,filter,null)));
                Object changed=filter.getClass().getMethod("clone").invoke(filter);changed.getClass().getMethod("setEnabled",boolean.class).invoke(changed,false);
                row.add("disable",FactoryMenuExport.writePayload(output,name+"-disable-"+index+".bin",(CustomPacketPayload)edit.getConstructor(BlockPos.class,base,base).newInstance(BlockPos.ZERO,filter,changed)));
                if(index==0){Object fuzzy=filter.getClass().getMethod("clone").invoke(filter);fuzzy.getClass().getField("fuzzyMode").setBoolean(fuzzy,true);row.add("fuzzy",FactoryMenuExport.writePayload(output,name+"-fuzzy.bin",(CustomPacketPayload)edit.getConstructor(BlockPos.class,base,base).newInstance(BlockPos.ZERO,filter,fuzzy)));}
                requests.add(row);
            }
            result.add("filterRequests",requests);JsonObject commands=new JsonObject();Class<?> interaction=Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction");
            for(Object value:interaction.getEnumConstants())if(value instanceof Enum<?> command && List.of("QIO_TOGGLE_IMPORT_WITHOUT_FILTER","QIO_TOGGLE_EXPORT_WITHOUT_FILTER","ROUND_ROBIN_BUTTON","MOVE_FILTER_UP","MOVE_FILTER_DOWN","MOVE_FILTER_TO_TOP","MOVE_FILTER_TO_BOTTOM","NEXT_REDSTONE_CONTROL","PREVIOUS_REDSTONE_CONTROL").contains(command.name())) {
                JsonArray cases=new JsonArray();for(int index=0;index<(command.name().startsWith("MOVE_")?3:1);index++) {
                    Object raw=Class.forName("mekanism.common.network.to_server.PacketGuiInteract").getConstructor(interaction,BlockPos.class,int.class).newInstance(value,BlockPos.ZERO,index);
                    cases.add(FactoryMenuExport.writePayload(output,name+"-command-"+command.name()+"-"+index+".bin",(CustomPacketPayload)raw));
                }commands.add(command.name(),cases);
            }
            result.add("commands",commands);
            tile.getClass().getMethod(name.equals("qio_importer")?"toggleImportWithoutFilter":"toggleExportWithoutFilter").invoke(tile);
            if(name.equals("qio_exporter"))tile.getClass().getMethod("toggleRoundRobin").invoke(tile);
            result.add("toggled",FactoryMenuExport.packet(output,name+"-toggled.bin",trackers,new JsonArray()));
            result.add("upgrades",UpgradeMenuObservation.observe(menu,tile,output,name,trackers));return result;
        } finally {menu.removed(player);}
    }
}
