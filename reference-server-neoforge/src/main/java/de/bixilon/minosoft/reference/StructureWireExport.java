/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.reference;

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.fml.ModList;

/** Invoke the optional original IE template API and serializer without bundling its implementation. */
final class StructureWireExport {
    private StructureWireExport() {}

    static void write(MinecraftServer server,Path output) throws IOException {
        var mod=ModList.get().getModContainerById("immersiveengineering");
        if (mod.isEmpty()) return;
        if (!mod.get().getModInfo().getVersion().toString().equals("11.7.0-184")) throw new IOException("Unsupported IE structure fixture version");
        try {
            String api="blusunrize.immersiveengineering.api.multiblocks.";
            Class<?> handler=Class.forName(api+"MultiblockHandler");
            Class<?> templateClass=Class.forName(api+"TemplateMultiblock");
            String wire="blusunrize.immersiveengineering.common.network.MessageMultiblockSync";
            Class<?> messageClass=Class.forName(wire);
            Class<?> syncedClass=Class.forName(wire+"$SyncedTemplate");
            Object registered=handler.getMethod("getMultiblocks").invoke(null);
            if (!(registered instanceof List<?> multiblocks) || multiblocks.size()>256) throw new IOException("Invalid original multiblock inventory");
            var synced=new ArrayList<Object>();
            for (Object multiblock:multiblocks) {
                if (!templateClass.isInstance(multiblock)) continue;
                Object data=templateClass.getMethod("getTemplate",Level.class).invoke(multiblock,server.overworld());
                Object template=data.getClass().getMethod("template").invoke(data);
                Object id=templateClass.getMethod("getTemplateLocation").invoke(multiblock);
                synced.add(syncedClass.getConstructor(StructureTemplate.class,ResourceLocation.class).newInstance(template,id));
            }
            Object message=messageClass.getConstructor(List.class).newInstance(synced);
            if (!(message instanceof CustomPacketPayload payload) || !payload.id().equals(new ResourceLocation("immersiveengineering","multiblock_sync"))) {
                throw new IOException("Original structure payload identity differs");
            }
            var buffer=new FriendlyByteBuf(Unpooled.buffer(8192,1_048_576));
            try {
                payload.write(buffer);
                Files.createDirectories(output.getParent());
                Path temporary=Files.createTempFile(output.getParent(),".structures-",".bin");
                try {
                    Files.write(temporary,ByteBufUtil.getBytes(buffer));
                    Files.move(temporary,output,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(temporary); }
            } finally { buffer.release(); }
        } catch (ReflectiveOperationException error) {
            throw new IOException("Cannot serialize the pinned original IE structure inventory",error);
        }
    }
}
