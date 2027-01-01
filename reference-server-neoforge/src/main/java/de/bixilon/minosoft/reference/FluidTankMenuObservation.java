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
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.nbt.CompoundTag;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.fluids.FluidStack;

/** Opt-in original storage schemas, slots and edit-mode numbers; never a gameplay adapter. */
final class FluidTankMenuObservation {
    private FluidTankMenuObservation() {}
    static JsonArray observe(MinecraftServer server, Path output) throws IOException {
        JsonArray records = new JsonArray();
        try {
            for (String tier : List.of("basic", "advanced", "elite", "ultimate", "creative")) records.add(tank(server, output, tier));
        } catch (ReflectiveOperationException error) {
            throw new IOException("Cannot observe original fluid tank menus", error);
        }
        return records;
    }
    private static JsonObject tank(MinecraftServer server, Path output, String tier) throws ReflectiveOperationException, IOException {
        String name = tier + "_fluid_tank";
        var id = new ResourceLocation("mekanism", name);
        var block = BuiltInRegistries.BLOCK.get(id);
        if (!(block instanceof EntityBlock entityBlock)) throw new IOException("Missing original fluid tank");
        var tile = entityBlock.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        if (tile == null) throw new IOException("Missing original tank entity");
        tile.setLevel(server.overworld());
        var player = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"), "FactoryFixture"));
        Object type = Class.forName("mekanism.common.registries.MekanismContainerTypes").getField("FLUID_TANK").get(null);
        Object nativeType = type.getClass().getMethod("get").invoke(type);
        Object created = Class.forName("mekanism.common.inventory.container.type.MekanismContainerType")
            .getMethod("create", int.class, Inventory.class, Object.class).invoke(nativeType, 1, player.getInventory(), tile);
        if (!(created instanceof AbstractContainerMenu menu)) throw new IOException("Original tank factory rejected its tile");
        try {
            var tracked = Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");
            tracked.setAccessible(true);
            if (!(tracked.get(menu) instanceof List<?> trackers) || trackers.size() > 128 || menu.slots.size() > 64) throw new IOException("Unbounded original storage menu");
            JsonObject record = new JsonObject();record.addProperty("block", id.toString());
            JsonArray slots = new JsonArray();
            for (var slot : menu.slots) {
                JsonObject value = new JsonObject();value.addProperty("index", slot.index);value.addProperty("x", slot.x);value.addProperty("y", slot.y);value.addProperty("class", slot.getClass().getSimpleName());slots.add(value);
            }
            record.add("slots", slots);
            JsonArray schema = new JsonArray();
            record.add("initial", FactoryMenuExport.packet(output, name + "-initial.bin", trackers, schema));record.add("properties", schema);
            Object tank = tile.getClass().getField("fluidTank").get(tile);
            Class<?> fluidTank = Class.forName("mekanism.api.fluid.IExtendedFluidTank");
            fluidTank.getMethod("setStack", FluidStack.class).invoke(tank, new FluidStack(Fluids.WATER, 1000));
            record.add("seeded", FactoryMenuExport.packet(output, name + "-seeded.bin", trackers, new JsonArray()));
            tile.getClass().getMethod("nextMode").invoke(tile);
            record.add("nextMode", FactoryMenuExport.packet(output, name + "-next-mode.bin", trackers, new JsonArray()));
            JsonObject commands = new JsonObject();
            Object[] interactions = Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction").getEnumConstants();
            for (int index = 0; index < interactions.length; index++) {
                if (interactions[index] instanceof Enum<?> command && List.of("NEXT_MODE", "PREVIOUS_MODE").contains(command.name())) commands.addProperty(command.name(), index);
            }
            record.add("commands", commands);
            JsonArray world = new JsonArray();
            for (String sample : List.of("empty", "low", "half", "full", "valve", "lava", "steam")) {
                var fluidId = new ResourceLocation(sample.equals("steam") ? "mekanism" : "minecraft", sample.equals("steam") ? "steam" : sample.equals("lava") ? "lava" : "water");
                var fluid = BuiltInRegistries.FLUID.get(fluidId);
                if (!BuiltInRegistries.FLUID.containsKey(fluidId)) throw new IOException("Missing source fluid");
                int amount = switch (sample) { case "empty" -> 0; case "low" -> 1000; case "full" -> 32000; default -> 16000; };
                float scale = switch (sample) { case "empty" -> 0f; case "low" -> .03125f; case "full" -> 1f; default -> .5f; };
                fluidTank.getMethod("setStack", FluidStack.class).invoke(tank, new FluidStack(fluid, amount));
                tile.getClass().getField("prevScale").setFloat(tile, scale);
                tile.getClass().getField("valveFluid").set(tile, sample.equals("valve") ? new FluidStack(Fluids.WATER, 1000) : FluidStack.EMPTY);
                CompoundTag tag = (CompoundTag) tile.getClass().getMethod("getReducedUpdateTag").invoke(tile);
                var packet = Class.forName("mekanism.common.network.to_client.PacketUpdateTile").getConstructor(BlockPos.class, CompoundTag.class).newInstance(BlockPos.ZERO, tag);
                if (!(packet instanceof CustomPacketPayload payload)) throw new IOException("Invalid original tile payload");
                JsonObject observation = new JsonObject();observation.addProperty("sample", sample);observation.addProperty("scale", scale);
                observation.add("packet", FactoryMenuExport.writePayload(output, name + "-world-" + sample + ".bin", payload));
                world.add(observation);
            }
            record.add("world", world);
            return record;
        } finally { menu.removed(player); }
    }
}
