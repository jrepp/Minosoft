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
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import java.util.function.Supplier;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.server.MinecraftServer;

/** Capture the original full configuration registry packet, including synchronized Robit skin declarations. */
final class RobitSkinObservation {
    private RobitSkinObservation() {}
    static JsonObject observe(MinecraftServer server,Path output) throws IOException {
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try {
            new ClientboundRegistryDataPacket(server.registryAccess()).write(buffer);
            int length=buffer.readableBytes();
            if(length<1 || length>1_048_576)throw new IOException("Original registry packet exceeds budget");
            byte[] bytes=new byte[length];buffer.readBytes(bytes);
            String name="robit-original-registry-data.bin";Files.write(output.resolve(name),bytes);
            JsonObject result=new JsonObject();result.addProperty("file",name);result.addProperty("bytes",length);
            try {result.addProperty("sha256",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));}
            catch(NoSuchAlgorithmException failure){throw new IOException(failure);}
            result.add("stacks",stacks(server));
            return result;
        } finally {buffer.release();}
    }
    private static JsonObject stacks(MinecraftServer server) throws IOException {
        try {
            Object registryKey=Class.forName("mekanism.api.MekanismAPI").getField("ROBIT_SKIN_REGISTRY_NAME").get(null);
            Object raw=net.minecraft.core.RegistryAccess.class.getMethod("registryOrThrow",ResourceKey.class).invoke(server.registryAccess(),registryKey);
            if(!(raw instanceof Registry<?> registry) || registry.keySet().size()>128)throw new IOException("Invalid source Robit skins");
            Object attachment=Class.forName("mekanism.common.registries.MekanismAttachmentTypes").getField("ROBIT_SKIN").get(null);
            var itemKey=new ResourceLocation("mekanism","robit");
            if(!BuiltInRegistries.ITEM.containsKey(itemKey))throw new IOException("Missing original Robit item");
            var item=BuiltInRegistries.ITEM.get(itemKey);
            JsonObject stacks=new JsonObject();
            for(ResourceLocation id:registry.keySet().stream().sorted().toList()) {
                Object key=ResourceKey.class.getMethod("create",ResourceKey.class,ResourceLocation.class).invoke(null,registryKey,id);
                ItemStack stack=new ItemStack(item);
                IAttachmentHolder.class.getMethod("setData",Supplier.class,Object.class).invoke(stack,attachment,key);
                if(!key.equals(IAttachmentHolder.class.getMethod("getData",Supplier.class).invoke(stack,attachment)))throw new IOException("Original skin attachment did not round trip");
                String snbt=stack.save(new CompoundTag()).toString();
                if(snbt.length()>16384)throw new IOException("Original skin stack exceeds bound");
                stacks.addProperty(id.toString(),snbt);
            }
            return stacks;
        } catch(ReflectiveOperationException failure){throw new IOException("Cannot observe original Robit item attachments",failure);}
    }

}
