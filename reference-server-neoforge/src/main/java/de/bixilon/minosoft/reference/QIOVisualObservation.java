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
import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Detached original visual snapshots do not create or modify any persistent QIO frequency. */
final class QIOVisualObservation {
    private QIOVisualObservation() {}
    static JsonArray observe(MinecraftServer server,Path output) throws IOException {
        try {
            JsonArray records=new JsonArray();
            Class<?> component=Class.forName("mekanism.common.tile.qio.TileEntityQIOComponent");
            var colorField=component.getDeclaredField("lastColor");colorField.setAccessible(true);
            var emitting=Class.forName("mekanism.common.tile.qio.TileEntityQIORedstoneAdapter").getDeclaredField("isEmitting");emitting.setAccessible(true);
            Class<?> colors=Class.forName("mekanism.api.text.EnumColor");Object[] values=colors.getEnumConstants();
            if(values.length!=18)throw new IOException("Unexpected source color count");
            for(String name:new String[]{"qio_drive_array","qio_dashboard","qio_importer","qio_exporter","qio_redstone_adapter"}) {
                var id=new ResourceLocation("mekanism",name);var block=BuiltInRegistries.BLOCK.get(id);
                if(!BuiltInRegistries.BLOCK.containsKey(id) || !(block instanceof EntityBlock factory))throw new IOException("Missing original QIO block");
                var tile=factory.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());if(tile==null)throw new IOException("Missing source QIO tile");tile.setLevel(server.overworld());
                JsonObject record=new JsonObject();record.addProperty("block",id.toString());record.add("initial",packet(tile,output,name+"-initial"));JsonArray samples=new JsonArray();
                for(int index=0;index<values.length;index++) {
                    colorField.set(tile,values[index]);int[] rgb=(int[])colors.getMethod("getRgbCode").invoke(values[index]);
                    for(int active=0;active<(name.equals("qio_redstone_adapter")?2:1);active++) {
                        if(name.equals("qio_redstone_adapter"))emitting.setBoolean(tile,active==1);
                        JsonObject sample=new JsonObject();sample.addProperty("color",index);sample.addProperty("rgb",rgb[0]<<16|rgb[1]<<8|rgb[2]);sample.addProperty("emitting",active==1);
                        sample.add("packet",packet(tile,output,name+"-"+index+"-"+active));samples.add(sample);
                    }
                }
                colorField.set(tile,null);if(name.equals("qio_redstone_adapter"))emitting.setBoolean(tile,false);
                record.add("samples",samples);record.add("reset",packet(tile,output,name+"-reset"));records.add(record);
            }
            return records;
        } catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original QIO visuals",failure);}
    }
    private static JsonObject packet(BlockEntity tile,Path output,String name) throws ReflectiveOperationException,IOException {
        var tag=(CompoundTag)tile.getClass().getMethod("getReducedUpdateTag").invoke(tile);
        Object raw=Class.forName("mekanism.common.network.to_client.PacketUpdateTile").getConstructor(BlockPos.class,CompoundTag.class).newInstance(BlockPos.ZERO,tag);
        if(!(raw instanceof CustomPacketPayload payload))throw new IOException("Invalid original QIO payload");
        return FactoryMenuExport.writePayload(output,name+".bin",payload);
    }
}
