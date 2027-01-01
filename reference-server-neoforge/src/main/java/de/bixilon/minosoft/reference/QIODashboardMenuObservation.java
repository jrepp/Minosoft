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
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.EntityBlock;

/** Original menu, catalog and request serializers; catalog entries are detached protocol fixtures. */
final class QIODashboardMenuObservation {
    private QIODashboardMenuObservation() {}
    static JsonObject observe(MinecraftServer server,Path output) throws IOException {
        try {return menu(server,output);}catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original Dashboard",failure);}
    }
    private static JsonObject menu(MinecraftServer server,Path output) throws ReflectiveOperationException,IOException {
        var id=new ResourceLocation("mekanism","qio_dashboard");var block=BuiltInRegistries.BLOCK.get(id);
        if(!(block instanceof EntityBlock entityBlock))throw new IOException("No original Dashboard block");
        var tile=entityBlock.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());if(tile==null)throw new IOException("No Dashboard tile");tile.setLevel(server.overworld());
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(),new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"),"FactoryFixture"));
        Object created=Class.forName("mekanism.common.inventory.container.type.MekanismContainerType").getMethod("create",int.class,Inventory.class,Object.class).invoke(BuiltInRegistries.MENU.get(id),1,player.getInventory(),tile);
        if(!(created instanceof AbstractContainerMenu menu))throw new IOException("No original Dashboard menu");
        try {
            var field=Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");field.setAccessible(true);
            if(!(field.get(menu) instanceof List<?> trackers)||trackers.size()>128||menu.slots.size()>128)throw new IOException("Unbounded original Dashboard menu");
            JsonObject result=new JsonObject();result.addProperty("block",id.toString());JsonArray slots=new JsonArray();
            for(var slot:menu.slots){JsonObject row=new JsonObject();row.addProperty("index",slot.index);row.addProperty("x",slot.x);row.addProperty("y",slot.y);row.addProperty("class",slot.getClass().getSimpleName());slots.add(row);}result.add("slots",slots);
            JsonArray schema=new JsonArray();result.add("initial",FactoryMenuExport.packet(output,"qio_dashboard-initial.bin",trackers,schema));result.add("properties",schema);
            tile.getClass().getMethod("toggleShiftClickDirection").invoke(tile);
            result.add("toggled",FactoryMenuExport.packet(output,"qio_dashboard-toggled.bin",trackers,new JsonArray()));
            Object2LongMap<Object> map=new Object2LongOpenHashMap<>();Class<?> hashed=Class.forName("mekanism.common.lib.inventory.HashedItem$UUIDAwareHashedItem");
            ItemStack named=new ItemStack(Items.STONE);named.setHoverName(Component.literal("QIO Browser Fixture"));named.getOrCreateTag().putIntArray("fixture",new int[]{1,2,3});
            ItemStack[] stacks={new ItemStack(Items.STONE),new ItemStack(Items.OAK_LOG),named,new ItemStack(Items.DIAMOND_PICKAXE)};
            long[] amounts={4096,64,17,1};Object[] keys=new Object[stacks.length];JsonArray items=new JsonArray();
            for(int index=0;index<stacks.length;index++) {
                UUID uuid=new UUID(0x1020304050607080L,0x1122334455667700L+index);keys[index]=hashed.getConstructor(ItemStack.class,UUID.class).newInstance(stacks[index],uuid);map.put(keys[index],amounts[index]);
                JsonObject row=new JsonObject();row.addProperty("key",uuid.toString());row.addProperty("item",BuiltInRegistries.ITEM.getKey(stacks[index].getItem()).toString());row.addProperty("count",amounts[index]);row.addProperty("maxStack",stacks[index].getMaxStackSize());items.add(row);
            }
            result.add("items",items);Class<?> batch=Class.forName("mekanism.common.network.to_client.qio.PacketBatchItemViewerSync");Class<?> update=Class.forName("mekanism.common.network.to_client.qio.PacketUpdateItemViewer");
            result.add("batch",FactoryMenuExport.writePayload(output,"qio_dashboard-batch.bin",(CustomPacketPayload)batch.getConstructor(long.class,int.class,Object2LongMap.class).newInstance(16000L,128,map)));
            Object2LongMap<Object> delta=new Object2LongOpenHashMap<>();delta.put(keys[0],4000);delta.put(keys[1],0);
            result.add("delta",FactoryMenuExport.writePayload(output,"qio_dashboard-delta.bin",(CustomPacketPayload)update.getConstructor(long.class,int.class,Object2LongMap.class).newInstance(16000L,128,delta)));
            Object2LongMap<Object> empty=new Object2LongOpenHashMap<>();result.add("capacityOnly",FactoryMenuExport.writePayload(output,"qio_dashboard-capacity.bin",(CustomPacketPayload)update.getConstructor(long.class,int.class,Object2LongMap.class).newInstance(32000L,256,empty)));
            result.add("empty",FactoryMenuExport.writePayload(output,"qio_dashboard-empty.bin",(CustomPacketPayload)batch.getConstructor(long.class,int.class,Object2LongMap.class).newInstance(0L,0,empty)));
            JsonArray requests=new JsonArray();
            for(int index=0;index<stacks.length;index++) {
                UUID uuid=UUID.fromString(items.get(index).getAsJsonObject().get("key").getAsString());JsonObject row=new JsonObject();
                row.add("takeOne",payload(output,"take-one-"+index,"qio.PacketQIOItemViewerSlotTake",new Class<?>[]{UUID.class,int.class},new Object[]{uuid,1}));
                row.add("takeStack",payload(output,"take-stack-"+index,"qio.PacketQIOItemViewerSlotTake",new Class<?>[]{UUID.class,int.class},new Object[]{uuid,stacks[index].getMaxStackSize()}));
                row.add("shiftTake",payload(output,"shift-take-"+index,"qio.PacketQIOItemViewerSlotShiftTake",new Class<?>[]{UUID.class},new Object[]{uuid}));requests.add(row);
            }
            result.add("itemRequests",requests);JsonArray places=new JsonArray();for(int count:new int[]{1,64})places.add(payload(output,"place-"+count,"qio.PacketQIOItemViewerSlotPlace",new Class<?>[]{int.class},new Object[]{count}));result.add("place",places);
            Class<?> selection=Class.forName("mekanism.common.inventory.container.SelectedWindowData");Class<?> kind=Class.forName("mekanism.common.inventory.container.SelectedWindowData$WindowType");Object crafting=null;
            for(Object value:kind.getEnumConstants())if(value instanceof Enum<?> e && e.name().equals("CRAFTING"))crafting=value;
            if(crafting==null)throw new IOException("Missing original crafting selection");JsonArray windows=new JsonArray();
            for(byte index=0;index<3;index++) {
                JsonObject row=new JsonObject();Object selected=selection.getConstructor(kind,byte.class).newInstance(crafting,index);
                row.add("select",payload(output,"select-"+index,"PacketWindowSelect",new Class<?>[]{selection},new Object[]{selected}));
                for(boolean toPlayer:new boolean[]{false,true})row.add(toPlayer?"clearPlayer":"clearStorage",payload(output,"clear-"+index+"-"+toPlayer,"qio.PacketQIOClearCraftingWindow",new Class<?>[]{byte.class,boolean.class},new Object[]{index,toPlayer}));windows.add(row);
            }
            result.add("windows",windows);result.add("closeWindow",payload(output,"close-window","PacketWindowSelect",new Class<?>[]{selection},new Object[]{null}));
            Class<?> interaction=Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction");
            for(Object value:interaction.getEnumConstants())if(value instanceof Enum<?> e && e.name().equals("TARGET_DIRECTION_BUTTON"))result.add("toggleTarget",payload(output,"toggle-target","PacketGuiInteract",new Class<?>[]{interaction,BlockPos.class,int.class},new Object[]{value,BlockPos.ZERO,0}));
            result.add("selection",selection(server,output));
            return result;
        } finally {menu.removed(player);}
    }
    private static JsonObject selection(MinecraftServer server,Path output) throws ReflectiveOperationException,IOException {
        var block=BuiltInRegistries.BLOCK.get(new ResourceLocation("mekanism","qio_dashboard"));
        if(!(block instanceof EntityBlock entityBlock))throw new IOException("No Dashboard selection host");
        var tile=entityBlock.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());if(tile==null)throw new IOException("No selection host tile");tile.setLevel(server.overworld());
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(),new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"),"FactoryFixture"));
        var id=new ResourceLocation("mekanism","qio_frequency_select_tile");
        Object created=Class.forName("mekanism.common.inventory.container.type.MekanismContainerType").getMethod("create",int.class,Inventory.class,Object.class).invoke(BuiltInRegistries.MENU.get(id),1,player.getInventory(),tile);
        if(!(created instanceof AbstractContainerMenu menu))throw new IOException("No original selection menu");
        try {
            if(!menu.slots.isEmpty())throw new IOException("Selection unexpectedly has inventory slots");
            var field=Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");field.setAccessible(true);
            if(!(field.get(menu) instanceof List<?> trackers)||trackers.size()>128)throw new IOException("Invalid selection trackers");
            JsonObject result=new JsonObject();result.addProperty("menu",id.toString());result.addProperty("slots",0);JsonArray schema=new JsonArray();result.add("initial",FactoryMenuExport.packet(output,"qio_dashboard-selection-initial.bin",trackers,schema));result.add("properties",schema);
            Class<?> kind=Class.forName("mekanism.common.network.to_server.button.PacketTileButtonPress$ClickedTileButton");
            for(Object value:kind.getEnumConstants())if(value instanceof Enum<?> e && List.of("BACK_BUTTON","QIO_FREQUENCY_SELECT").contains(e.name()))result.add(e.name(),payload(output,"navigation-"+e.name(),"button.PacketTileButtonPress",new Class<?>[]{kind,BlockPos.class},new Object[]{value,BlockPos.ZERO}));
            return result;
        } finally {menu.removed(player);}
    }
    private static JsonObject payload(Path output,String suffix,String type,Class<?>[] types,Object[] args) throws IOException,ReflectiveOperationException {
        Object packet=Class.forName("mekanism.common.network.to_server."+type).getConstructor(types).newInstance(args);
        return FactoryMenuExport.writePayload(output,"qio_dashboard-"+suffix+".bin",(CustomPacketPayload)packet);
    }
}
