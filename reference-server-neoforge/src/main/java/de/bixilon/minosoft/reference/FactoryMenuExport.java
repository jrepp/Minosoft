/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.reference;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EntityBlock;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Opt-in observation of original containers, without placing blocks or joining a player. */
final class FactoryMenuExport {
    private static final String SOURCE_SHA = "f2a02e3c57dc22f3cbbdb9cd437ac168d23b5d673d61a0555c97f44a4e64da32";
    private static final String[] TIERS = {"basic", "advanced", "elite", "ultimate"};
    private static final String[] TYPES = {"smelting", "enriching", "crushing", "compressing", "combining", "purifying", "injecting", "infusing", "sawing"};
    private FactoryMenuExport() {}

    @SuppressWarnings("EnumOrdinal") // Observe the original protocol ordinal; never expose it to native UI.
    static void write(MinecraftServer server, Path root) throws IOException {
        var mod = ModList.get().getModContainerById("mekanism").orElseThrow();
        if (!mod.getModInfo().getVersion().toString().equals("10.5.20")) throw new IOException("Unsupported factory version");
        Path source = ModList.get().getModFileById("mekanism").getFile().getFilePath();
        if (Files.size(source) > 32_000_000 || !sha(Files.readAllBytes(source)).equals(SOURCE_SHA)) throw new IOException("Factory source artifact differs");
        Files.createDirectories(root);
        Path output = Files.createTempDirectory(root, "factory-menus-");
        JsonObject manifest = new JsonObject();
        manifest.addProperty("schema", 1);
        manifest.addProperty("sourceSha256", SOURCE_SHA);
        manifest.addProperty("menu", "mekanism:factory");
        JsonArray factories = new JsonArray();
        try {
            Object[] interactions = Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction").getEnumConstants();
            for (Object interaction : interactions) {
                if (interaction instanceof Enum<?> value && value.name().equals("AUTO_SORT_BUTTON")) manifest.addProperty("sortingInteraction", value.ordinal());
            }
            for (String tier : TIERS) for (String type : TYPES) {
                factories.add(observe(server, output, tier + "_" + type + "_factory"));
            }
        } catch (ReflectiveOperationException error) {
            throw new IOException("Cannot observe pinned original factory containers", error);
        }
        manifest.add("factories", factories);
        UpgradeMenuObservation.singleMachines(server, output, manifest);
        manifest.add("fluidTanks", FluidTankMenuObservation.observe(server, output));
        manifest.add("chemicalTanks", ChemicalTankMenuObservation.observe(server, output));
        manifest.add("modelLighting", ModelLightingObservation.observe());
        manifest.add("security", SecurityMenuObservation.observe(server, output));
        manifest.add("securityDesk",SecurityDeskObservation.observe(server, output));
        manifest.add("chemicalProcessors",ChemicalProcessingObservation.observe(server,output));
        manifest.add("oreRefining",OreRefiningObservation.observe(server,output));
        manifest.add("conversionReaction",ConversionReactionObservation.observe(server,output));
        manifest.add("pigmentProcessing",PigmentProcessingObservation.observe(server,output));
        manifest.add("foodCombiner",FoodCombinerObservation.observe(server,output));
        manifest.add("heaters",HeaterObservation.observe(server,output));
        manifest.add("pump",PumpObservation.observe(server,output));
        manifest.add("plenisher",PlenisherObservation.observe(server,output));
        manifest.add("solarActivation",SolarActivationObservation.observe(server,output));
        manifest.add("centrifuge",CentrifugeObservation.observe(server,output));
        manifest.add("robitRegistries",RobitSkinObservation.observe(server,output));
        manifest.add("qioVisuals",QIOVisualObservation.observe(server,output));
        manifest.add("qioDriveMenu",QIODriveMenuObservation.observe(server,output));
        manifest.add("qioTransferMenus",QIOTransferMenuObservation.observe(server,output));
        manifest.add("qioDashboardMenu",QIODashboardMenuObservation.observe(server,output));
        Path temporary = output.resolve("manifest.tmp");
        Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(manifest));
        Files.move(temporary, output.resolve("manifest.json"), StandardCopyOption.ATOMIC_MOVE);
    }

    @SuppressWarnings("ReferenceEquality") // Inventory ownership is identity, not content equality.
    private static JsonObject observe(MinecraftServer server, Path output, String name) throws ReflectiveOperationException, IOException {
        var id = new ResourceLocation("mekanism", name);
        var block = BuiltInRegistries.BLOCK.get(id);
        if (!BuiltInRegistries.BLOCK.containsKey(id) || !(block instanceof EntityBlock entityBlock)) throw new IOException("Missing factory " + id);
        var tile = entityBlock.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        if (tile == null) throw new IOException("Missing original factory entity");
        tile.setLevel(server.overworld());
        var player = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"), "FactoryFixture"));
        Class<?> factoryClass = Class.forName("mekanism.common.tile.factory.TileEntityFactory");
        Class<?> menuClass = Class.forName("mekanism.common.inventory.container.tile.FactoryContainer");
        var menu = (AbstractContainerMenu) menuClass.getConstructor(int.class, Inventory.class, factoryClass).newInstance(1, player.getInventory(), tile);
        try {
            JsonObject record = new JsonObject();
            record.addProperty("block", id.toString());
            JsonArray slots = new JsonArray();
            if (menu.slots.size() > 128) throw new IOException("Too many factory slots");
            for (var slot : menu.slots) {
                JsonObject item = new JsonObject();
                item.addProperty("index", slot.index);
                item.addProperty("x", slot.x);
                item.addProperty("y", slot.y);
                item.addProperty("class", slot.getClass().getSimpleName());
                item.addProperty("player", slot.container == player.getInventory());
                if (slot.getClass().getSimpleName().equals("InventoryContainerSlot")) {
                    Object inventorySlot = slot.getClass().getMethod("getInventorySlot").invoke(slot);
                    item.addProperty("inventorySlot", inventorySlot.getClass().getSimpleName());
                }
                slots.add(item);
            }
            record.add("slots", slots);
            Field tracked = Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");
            tracked.setAccessible(true);
            Object data = tracked.get(menu);
            if (!(data instanceof List<?> trackers) || trackers.size() > 1_024) throw new IOException("Invalid original factory trackers");
            JsonArray schema = new JsonArray();
            record.add("initial", packet(output, name + "-initial.bin", trackers, schema));
            record.add("properties", schema);
            record.add("energyPorts", EnergyPortObservation.observe(tile, output, name));
            record.add("itemPorts", PortRouteObservation.observe(tile, output, name, "ITEM"));
            record.add("materialPorts", MaterialPortObservation.observe(tile, output, name));
            Field progress = factoryClass.getDeclaredField("progress");
            progress.setAccessible(true);
            int[] lanes = (int[]) progress.get(tile);
            if (lanes.length > 16) throw new IOException("Too many factory processes");
            for (int index = 0; index < lanes.length; index++) lanes[index] = index + 1;
            Field sorting = factoryClass.getDeclaredField("sorting");
            sorting.setAccessible(true);
            sorting.setBoolean(tile, true);
            Class<?> floating = Class.forName("mekanism.api.math.FloatingLong");
            Object energy = factoryClass.getMethod("getEnergyContainer").invoke(tile);
            energy.getClass().getMethod("setEnergy", floating).invoke(energy, floating.getMethod("create", long.class, short.class).invoke(null, 1234L, (short) 5678));
            Field errorField = factoryClass.getDeclaredField("errorTracker");
            errorField.setAccessible(true);
            Object errorTracker = errorField.get(tile);
            Field trackedErrors = errorTracker.getClass().getDeclaredField("trackedErrors");
            trackedErrors.setAccessible(true);
            boolean[][] errors = (boolean[][]) trackedErrors.get(errorTracker);
            for (int lane = 0; lane < errors.length; lane++) errors[lane][lane % errors[lane].length] = true;
            record.add("seeded", packet(output, name + "-seeded.bin", trackers, new JsonArray()));
            record.addProperty("processes", lanes.length);
            record.add("upgrades", UpgradeMenuObservation.observe(menu, tile, output, name, trackers));
            record.add("ejection", EjectionMenuObservation.observe(menu, tile, output, name, trackers));
            return record;
        } finally {
            menu.removed(player);
        }
    }

    static JsonObject packet(Path output, String name, List<?> trackers, JsonArray schema) throws ReflectiveOperationException, IOException {
        return packet(output, name, trackers, schema, 0);
    }

    static JsonObject packet(Path output, String name, List<?> trackers, JsonArray schema, int start) throws ReflectiveOperationException, IOException {
        Class<?> syncable = Class.forName("mekanism.common.inventory.container.sync.ISyncableData");
        Class<?> dirtyClass = Class.forName("mekanism.common.inventory.container.sync.ISyncableData$DirtyType");
        Object dirty = dirtyClass.getField("DIRTY").get(null);
        Class<?> propertyClass = Class.forName("mekanism.common.network.to_client.container.property.PropertyData");
        List<Object> properties = new ArrayList<>();
        for (int index = 0; index < trackers.size(); index++) {
            short wireIndex = (short) Math.addExact(start, index);
            if (wireIndex < 0 || wireIndex >= 1_024) throw new IOException("Invalid tracker index");
            Object property = syncable.getMethod("getPropertyData", short.class, dirtyClass).invoke(trackers.get(index), wireIndex, dirty);
            properties.add(property);
            JsonObject definition = new JsonObject();
            definition.addProperty("index", wireIndex);
            definition.addProperty("type", propertyClass.getMethod("getType").invoke(property).toString());
            definition.addProperty("tracker", trackers.get(index).getClass().getSimpleName());
            schema.add(definition);
        }
        var message = Class.forName("mekanism.common.network.to_client.container.PacketUpdateContainer").getConstructor(short.class, List.class).newInstance((short) 1, properties);
        if (!(message instanceof CustomPacketPayload payload) || !payload.id().equals(new ResourceLocation("mekanism", "update_container"))) throw new IOException("Original factory payload differs");
        var buffer = new FriendlyByteBuf(Unpooled.buffer(4096, 65_536));
        try {
            payload.write(buffer);
            byte[] bytes = ByteBufUtil.getBytes(buffer);
            Files.write(output.resolve(name), bytes);
            JsonObject receipt = new JsonObject();
            receipt.addProperty("file", name);
            receipt.addProperty("bytes", bytes.length);
            receipt.addProperty("sha256", sha(bytes));
            return receipt;
        } finally { buffer.release(); }
    }

    static JsonObject writePayload(Path output, String name, CustomPacketPayload payload) throws IOException {
        var buffer = new FriendlyByteBuf(Unpooled.buffer(1024, 65536));
        try {
            payload.write(buffer);
            byte[] bytes = ByteBufUtil.getBytes(buffer);
            Files.write(output.resolve(name), bytes);
            JsonObject receipt = new JsonObject();receipt.addProperty("file", name);receipt.addProperty("bytes", bytes.length);receipt.addProperty("sha256", sha(bytes));
            return receipt;
        } finally { buffer.release(); }
    }

    private static String sha(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
}
