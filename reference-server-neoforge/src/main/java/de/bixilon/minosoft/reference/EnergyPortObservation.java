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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Original configurable processor sides and serializers, confined to opt-in reference observation. */
final class EnergyPortObservation {
    private EnergyPortObservation() {}
    static JsonObject observe(BlockEntity tile, Path output, String name) throws ReflectiveOperationException, IOException {
        Class<?> transmission = Class.forName("mekanism.common.lib.transmitter.TransmissionType");
        Class<?> side = Class.forName("mekanism.api.RelativeSide");
        Class<?> click = Class.forName("mekanism.common.network.MekClickType");
        Object energy = constant(transmission, "ENERGY");
        Object bottom = constant(side, "BOTTOM");
        Object config = Class.forName("mekanism.common.tile.interfaces.ISideConfiguration").getMethod("getConfig").invoke(tile);
        Object info = config.getClass().getMethod("getConfig", transmission).invoke(config, energy);
        if (info == null) throw new IOException("Missing original processor energy policy");
        JsonObject result = new JsonObject();
        for (String sample : new String[]{"initial", "disabled", "restored"}) {
            if (sample.equals("disabled")) info.getClass().getMethod("incrementDataType", side).invoke(info, bottom);
            if (sample.equals("restored")) info.getClass().getMethod("decrementDataType", side).invoke(info, bottom);
            CompoundTag tag = (CompoundTag) tile.getClass().getMethod("getReducedUpdateTag").invoke(tile);
            Object raw = Class.forName("mekanism.common.network.to_client.PacketUpdateTile")
                .getConstructor(BlockPos.class, CompoundTag.class).newInstance(BlockPos.ZERO, tag);
            if (!(raw instanceof CustomPacketPayload payload)) throw new IOException("Invalid original tile payload");
            result.add(sample, FactoryMenuExport.writePayload(output, name + "-energy-ports-" + sample + ".bin", payload));
        }
        JsonArray commands = new JsonArray();
        for (String action : new String[]{"LEFT", "RIGHT", "SHIFT_LEFT"}) {
            Object raw = Class.forName("mekanism.common.network.to_server.configuration_update.PacketSideData")
                .getConstructor(BlockPos.class, click, side, transmission).newInstance(BlockPos.ZERO, constant(click, action), bottom, energy);
            if (!(raw instanceof CustomPacketPayload payload)) throw new IOException("Invalid original side command");
            JsonObject command = new JsonObject();command.addProperty("action", action);
            command.add("packet", FactoryMenuExport.writePayload(output, name + "-energy-command-" + action.toLowerCase(java.util.Locale.ROOT) + ".bin", payload));commands.add(command);
        }
        result.add("commands", commands);
        return result;
    }
    private static Object constant(Class<?> type, String name) throws IOException {
        for (Object raw : type.getEnumConstants()) if (raw instanceof Enum<?> value && value.name().equals(name)) return raw;
        throw new IOException("Missing original enum constant " + name);
    }
}
