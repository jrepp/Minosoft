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
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Original item route permissions, selected sides and serializers; no source code runs in the consumer. */
final class PortRouteObservation {
    private PortRouteObservation() {}
    static JsonObject observe(BlockEntity tile, Path output, String name, String family) throws ReflectiveOperationException, IOException {
        Class<?> transmission = Class.forName("mekanism.common.lib.transmitter.TransmissionType");
        Class<?> side = Class.forName("mekanism.api.RelativeSide");
        Class<?> click = Class.forName("mekanism.common.network.MekClickType");
        Class<?> dataType = Class.forName("mekanism.common.tile.component.config.DataType");
        Object item = constant(transmission,family);
        Object component = Class.forName("mekanism.common.tile.interfaces.ISideConfiguration").getMethod("getConfig").invoke(tile);
        Object info = component.getClass().getMethod("getConfig",transmission).invoke(component,item);
        if (info == null) return null;
        String suffix = family.toLowerCase(java.util.Locale.ROOT);
        Object rawSupported = info.getClass().getMethod("getSupportedDataTypes").invoke(info);
        if (!(rawSupported instanceof Collection<?> supported) || supported.size() > 16) throw new IOException("Invalid original item route inventory");
        Object[] sides = side.getEnumConstants();
        if (sides.length != 6) throw new IOException("Original relative side count differs");
        Object[] original = new Object[6];
        for (int i = 0; i < 6; i++) original[i] = info.getClass().getMethod("getDataType",side).invoke(info,sides[i]);
        JsonObject result = new JsonObject();
        try {
            result.add("initial",tilePacket(tile,output,name + "-" + suffix + "-ports-initial.bin"));
            JsonArray states = new JsonArray();
            for (Object type : dataType.getEnumConstants()) {
                if (!supported.contains(type) || !(type instanceof Enum<?> value)) continue;
                JsonObject state = new JsonObject();state.addProperty("name",value.name());
                Object slot = info.getClass().getMethod("getSlotInfo",dataType).invoke(info,type);
                Class<?> slotInfo = Class.forName("mekanism.common.tile.component.config.slot.ISlotInfo");
                state.addProperty("canInput",slot != null && (boolean) slotInfo.getMethod("canInput").invoke(slot));
                state.addProperty("canOutput",slot != null && (boolean) slotInfo.getMethod("canOutput").invoke(slot));
                for (Object relative : sides) info.getClass().getMethod("setDataType",dataType,side).invoke(info,type,relative);
                state.add("packet",tilePacket(tile,output,name + "-" + suffix + "-ports-" + value.name().toLowerCase(java.util.Locale.ROOT) + ".bin"));
                states.add(state);
            }
            result.add("states",states);
            JsonArray commands = new JsonArray();
            for (Object relative : sides) for (String action : new String[]{"LEFT","RIGHT","SHIFT_LEFT"}) {
                if (!(relative instanceof Enum<?> relativeEnum)) throw new IOException("Invalid source side");
                Object raw = Class.forName("mekanism.common.network.to_server.configuration_update.PacketSideData")
                    .getConstructor(BlockPos.class,click,side,transmission).newInstance(BlockPos.ZERO,constant(click,action),relative,item);
                if (!(raw instanceof CustomPacketPayload payload)) throw new IOException("Invalid original item-side command");
                JsonObject command = new JsonObject();command.addProperty("action",action);command.addProperty("side",relativeEnum.name());
                command.add("packet",FactoryMenuExport.writePayload(output,name + "-" + suffix + "-command-" + relativeEnum.name().toLowerCase(java.util.Locale.ROOT) + "-" + action.toLowerCase(java.util.Locale.ROOT) + ".bin",payload));commands.add(command);
            }
            result.add("commands",commands);
        } finally {
            for (int i = 0; i < 6; i++) info.getClass().getMethod("setDataType",dataType,side).invoke(info,original[i],sides[i]);
        }
        result.add("restored",tilePacket(tile,output,name + "-" + suffix + "-ports-restored.bin"));
        return result;
    }
    private static JsonObject tilePacket(BlockEntity tile, Path output, String name) throws ReflectiveOperationException, IOException {
        CompoundTag tag = (CompoundTag) tile.getClass().getMethod("getReducedUpdateTag").invoke(tile);
        Object raw = Class.forName("mekanism.common.network.to_client.PacketUpdateTile").getConstructor(BlockPos.class,CompoundTag.class).newInstance(BlockPos.ZERO,tag);
        if (!(raw instanceof CustomPacketPayload payload)) throw new IOException("Invalid original item tile packet");
        return FactoryMenuExport.writePayload(output,name,payload);
    }
    private static Object constant(Class<?> type, String name) throws IOException {
        for (Object raw : type.getEnumConstants()) if (raw instanceof Enum<?> value && value.name().equals(name)) return raw;
        throw new IOException("Missing original enum constant " + name);
    }
}
