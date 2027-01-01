/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.reference;

import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Detached source menu/frequency codec observations; no frequency is registered with a world manager. */
final class QIODriveMenuObservation {
    private QIODriveMenuObservation() {}
    static JsonObject observe(MinecraftServer server,Path output) throws IOException {
        try {return menu(server,output);}catch(ReflectiveOperationException failure){throw new IOException("Cannot observe QIO drive menu",failure);}
    }
    private static JsonObject menu(MinecraftServer server,Path output) throws ReflectiveOperationException,IOException {
        var id=new ResourceLocation("mekanism","qio_drive_array");var block=BuiltInRegistries.BLOCK.get(id);
        if(!(block instanceof EntityBlock entityBlock))throw new IOException("No QIO Drive Array");
        var tile=entityBlock.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());if(tile==null)throw new IOException("No QIO Drive Array tile");tile.setLevel(server.overworld());
        UUID ownerId=UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1");
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(),new GameProfile(ownerId,"FactoryFixture"));
        Object created=Class.forName("mekanism.common.inventory.container.type.MekanismContainerType").getMethod("create",int.class,Inventory.class,Object.class).invoke(BuiltInRegistries.MENU.get(id),1,player.getInventory(),tile);
        if(!(created instanceof AbstractContainerMenu menu))throw new IOException("No QIO drive menu");
        try {
            var field=Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");field.setAccessible(true);
            if(!(field.get(menu) instanceof List<?> trackers)||trackers.size()>128||menu.slots.size()>128)throw new IOException("Unbounded QIO menu");
            JsonObject record=new JsonObject();record.addProperty("block",id.toString());record.addProperty("owner",ownerId.toString());JsonArray slots=new JsonArray();
            for(var slot:menu.slots){JsonObject row=new JsonObject();row.addProperty("index",slot.index);row.addProperty("x",slot.x);row.addProperty("y",slot.y);row.addProperty("class",slot.getClass().getSimpleName());slots.add(row);}record.add("slots",slots);
            JsonArray schema=new JsonArray();record.add("initial",FactoryMenuExport.packet(output,"qio-drive-initial.bin",trackers,schema));record.add("properties",schema);
            var modes=Class.forName("mekanism.api.security.SecurityMode");var color=Class.forName("mekanism.api.text.EnumColor");var frequency=Class.forName("mekanism.common.content.qio.QIOFrequency");var type=Class.forName("mekanism.common.lib.frequency.FrequencyType");Object qio=type.getField("QIO").get(null);
            Object[] values=new Object[3];JsonArray frequencies=new JsonArray();
            for(int index=0;index<3;index++) {
                Object value=frequency.getConstructor(String.class,UUID.class).newInstance("CF_QIO_"+index,ownerId);values[index]=value;
                frequency.getMethod("setSecurityMode",modes).invoke(value,modes.getEnumConstants()[index]);frequency.getMethod("setColor",color).invoke(value,color.getEnumConstants()[17-index]);
                for(String name:List.of("totalCount","totalCountCapacity","totalTypeCapacity")){var f=frequency.getDeclaredField(name);f.setAccessible(true);if(name.equals("totalTypeCapacity"))f.setInt(value,128);else f.setLong(value,name.equals("totalCount")?0:16000);}
                JsonObject row=new JsonObject();row.addProperty("name","CF_QIO_"+index);row.addProperty("mode",((Enum<?>)modes.getEnumConstants()[index]).name());row.addProperty("color",17-index);
                row.add("selected",property(output,"qio-drive-selected-"+index+".bin",1,frequency,value,false));
                row.add("list",property(output,"qio-drive-list-"+index+".bin",2+index,frequency,value,true));frequencies.add(row);
            }
            record.add("frequencies",frequencies);record.add("cleared",property(output,"qio-drive-selected-cleared.bin",1,frequency,null,false));
            JsonArray commands=new JsonArray();var identityClass=Class.forName("mekanism.common.lib.frequency.Frequency$FrequencyIdentity");
            for(int index=0;index<3;index++) {
                Object identity=frequency.getMethod("getIdentity").invoke(values[index]);
                for(boolean set:new boolean[]{false,true}) {
                    Object raw=Class.forName("mekanism.common.network.to_server.frequency.PacketSetTileFrequency").getConstructor(boolean.class,type,identityClass,BlockPos.class).newInstance(set,qio,identity,BlockPos.ZERO);
                    JsonObject row=new JsonObject();row.addProperty("mode",index);row.addProperty("set",set);row.add("packet",FactoryMenuExport.writePayload(output,"qio-drive-command-"+index+"-"+set+".bin",(CustomPacketPayload)raw));commands.add(row);
                }
                for(boolean next:new boolean[]{false,true}) {
                    Object raw=Class.forName("mekanism.common.network.to_server.frequency.PacketSetFrequencyColor").getConstructor(Class.forName("mekanism.common.lib.frequency.Frequency"),boolean.class).newInstance(values[index],next);
                    JsonObject row=new JsonObject();row.addProperty("mode",index);row.addProperty("next",next);row.add("packet",FactoryMenuExport.writePayload(output,"qio-drive-color-"+index+"-"+next+".bin",(CustomPacketPayload)raw));commands.add(row);
                }
            }
            record.add("commands",commands);return record;
        } finally {menu.removed(player);}
    }
    private static JsonObject property(Path output,String name,int index,Class<?> frequency,Object value,boolean list) throws ReflectiveOperationException,IOException {
        var buffer=new FriendlyByteBuf(Unpooled.buffer());byte[] bytes;
        try {
            if(list){buffer.writeVarInt(1);frequency.getMethod("write",FriendlyByteBuf.class).invoke(value,buffer);}
            else {buffer.writeBoolean(value!=null);if(value!=null)frequency.getMethod("write",FriendlyByteBuf.class).invoke(value,buffer);}
            bytes=new byte[buffer.readableBytes()];buffer.readBytes(bytes);
        } finally {buffer.release();}
        Object property=Class.forName("mekanism.common.network.to_client.container.property.ByteArrayPropertyData").getConstructor(short.class,byte[].class).newInstance((short)index,bytes);
        Object packet=Class.forName("mekanism.common.network.to_client.container.PacketUpdateContainer").getConstructor(short.class,List.class).newInstance((short)1,List.of(property));
        return FactoryMenuExport.writePayload(output,name,(CustomPacketPayload)packet);
    }
}
