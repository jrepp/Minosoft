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
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Original upgrade tracker extension and menu metadata, confined to the opt-in factory fixture export. */
final class UpgradeMenuObservation {
    private static final String[] MACHINES = {"energized_smelter", "crusher", "enrichment_chamber", "precision_sawmill", "metallurgic_infuser", "osmium_compressor", "purification_chamber", "chemical_injection_chamber", "electrolytic_separator"};
    private UpgradeMenuObservation() {}

    @SuppressWarnings("EnumOrdinal") // Capture upstream protocol numbers without depending on them in native UI.
    static JsonObject observe(AbstractContainerMenu menu, BlockEntity tile, Path output, String name, List<?> trackers) throws ReflectiveOperationException, IOException {
        Class<?> tileClass = Class.forName("mekanism.common.tile.base.TileEntityMekanism");
        JsonObject result = new JsonObject();
        boolean supported = (boolean) tileClass.getMethod("supportsUpgrades").invoke(tile);
        result.addProperty("supported", supported);
        if (!supported) return result;
        Class<?> upgradeClass = Class.forName("mekanism.api.Upgrade");
        Object component = tileClass.getMethod("getComponent").invoke(tile);
        Class<?> componentClass = Class.forName("mekanism.common.tile.component.TileComponentUpgrade");
        JsonArray types = new JsonArray();
        for (Object type : upgradeClass.getEnumConstants()) {
            if (!(boolean) componentClass.getMethod("supports", upgradeClass).invoke(component, type)) continue;
            JsonObject definition = new JsonObject();
            definition.addProperty("name", (String) upgradeClass.getMethod("getRawName").invoke(type));
            definition.addProperty("ordinal", ((Enum<?>) type).ordinal());
            definition.addProperty("maximum", (int) upgradeClass.getMethod("getMax").invoke(type));
            types.add(definition);
        }
        if (types.isEmpty() || types.size() > 16) throw new IOException("Invalid original upgrade support");
        result.add("types", types);
        int start = trackers.size();
        Object tracked = Class.forName("mekanism.common.inventory.container.MekanismContainer")
            .getMethod("startTracking", Object.class, Class.forName("mekanism.common.inventory.container.MekanismContainer$ISpecificContainerTracker"))
            .invoke(menu, 2, component);
        if (!(tracked instanceof List<?> extension) || extension.size() != types.size() + 1 || trackers.size() != start + extension.size()) throw new IOException("Original upgrade extension differs");
        result.addProperty("startIndex", start);
        JsonArray schema = new JsonArray();
        result.add("initial", FactoryMenuExport.packet(output, name + "-upgrades-initial.bin", extension, schema, start));
        result.add("properties", schema);
        for (Object type : upgradeClass.getEnumConstants()) {
            if ((boolean) componentClass.getMethod("supports", upgradeClass).invoke(component, type)) {
                int maximum = (int) upgradeClass.getMethod("getMax").invoke(type);
                int count = Math.min(maximum, ((Enum<?>) type).ordinal() + 1);
                componentClass.getMethod("addUpgrades", upgradeClass, int.class).invoke(component, type, count);
            }
        }
        Field ticks = componentClass.getDeclaredField("upgradeTicks");
        ticks.setAccessible(true);
        ticks.setInt(component, 5);
        result.add("seeded", FactoryMenuExport.packet(output, name + "-upgrades-seeded.bin", extension, new JsonArray(), start));
        result.add("combined", FactoryMenuExport.packet(output, name + "-upgrades-combined.bin", trackers, new JsonArray()));
        return result;
    }

    static void singleMachines(MinecraftServer server, Path output, JsonObject manifest) throws IOException {
        try {
            JsonArray machines = new JsonArray();
            for (String name : MACHINES) machines.add(single(server, output, "mekanism", name));
            if (ModList.get().isLoaded("mekanismgenerators")) {
                Path source = ModList.get().getModFileById("mekanismgenerators").getFile().getFilePath();
                if (Files.size(source) > 4_000_000) throw new IOException("Original Generators artifact is too large");
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(source)));
                if (!hash.equals("5c6fd7349fde737544a3db6b1ed2ac1e9b768e5c849ac60b75655cf823cfbf30")) throw new IOException("Original Generators artifact differs");
                for (String name : List.of("solar_generator", "advanced_solar_generator", "wind_generator", "heat_generator", "gas_burning_generator", "bio_generator")) machines.add(single(server, output, "mekanismgenerators", name));
                manifest.addProperty("generatorsSha256", hash);
            }
            manifest.add("machines", machines);
        } catch (ReflectiveOperationException | NoSuchAlgorithmException error) {
            throw new IOException("Cannot observe original single-machine upgrade menus", error);
        }
    }

    @SuppressWarnings("EnumOrdinal") // Observe every source interaction needed by the upgrade window.
    private static JsonObject single(MinecraftServer server, Path output, String namespace, String name) throws ReflectiveOperationException, IOException {
        var id = new ResourceLocation(namespace, name);
        var block = BuiltInRegistries.BLOCK.get(id);
        if (!BuiltInRegistries.BLOCK.containsKey(id) || !(block instanceof EntityBlock entityBlock)) throw new IOException("Missing original machine " + id);
        var tile = entityBlock.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        if (tile == null) throw new IOException("Missing original machine entity");
        tile.setLevel(server.overworld());
        var player = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"), "FactoryFixture"));
        String registry = namespace.equals("mekanism") ? "mekanism.common.registries.MekanismContainerTypes" : "mekanism.generators.common.registries.GeneratorsContainerTypes";
        Object type = Class.forName(registry).getField(name.toUpperCase(java.util.Locale.ROOT)).get(null);
        var menu = Class.forName("mekanism.common.inventory.container.tile.MekanismTileContainer").asSubclass(AbstractContainerMenu.class)
            .getConstructor(Class.forName("mekanism.common.registration.impl.ContainerTypeRegistryObject"), int.class, Inventory.class, Class.forName("mekanism.common.tile.base.TileEntityMekanism"))
            .newInstance(type, 1, player.getInventory(), tile);
        try {
            Field tracked = Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");
            tracked.setAccessible(true);
            if (!(tracked.get(menu) instanceof List<?> trackers) || trackers.size() > 128) throw new IOException("Invalid original machine trackers");
            JsonObject record = new JsonObject();
            record.addProperty("block", id.toString());
            JsonArray schema = new JsonArray();
            record.add("initial", FactoryMenuExport.packet(output, name + "-initial.bin", trackers, schema));
            record.add("properties", schema);
            if (namespace.equals("mekanism")) record.add("energyPorts", EnergyPortObservation.observe(tile, output, name));
            if (namespace.equals("mekanism")) record.add("itemPorts", PortRouteObservation.observe(tile, output, name, "ITEM"));
            if (namespace.equals("mekanism")) record.add("materialPorts", MaterialPortObservation.observe(tile, output, name));
            record.add("upgrades", observe(menu, tile, output, name, trackers));
            if (namespace.equals("mekanism")) record.add("ejection", EjectionMenuObservation.observe(menu, tile, output, name, trackers));
            JsonObject commands = new JsonObject();
            for (Object value : Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction").getEnumConstants()) {
                Enum<?> interaction = (Enum<?>) value;
                if (List.of("CONTAINER_TRACK_UPGRADES", "CONTAINER_STOP_TRACKING", "REMOVE_UPGRADE", "REMOVE_ALL_UPGRADE").contains(interaction.name())) commands.addProperty(interaction.name(), interaction.ordinal());
            }
            record.add("commands", commands);
            return record;
        } finally { menu.removed(player); }
    }
}
