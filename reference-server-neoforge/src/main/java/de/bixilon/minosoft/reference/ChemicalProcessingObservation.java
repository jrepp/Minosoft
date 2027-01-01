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
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Detached original chemical processors: schema, resource snapshots and route serializers. */
final class ChemicalProcessingObservation {
    private ChemicalProcessingObservation() {}
    static JsonArray observe(MinecraftServer server, Path output) throws IOException {
        JsonArray records = new JsonArray();
        try {
            for (String name : List.of("chemical_oxidizer", "chemical_infuser")) records.add(machine(server, output, name, ChemicalProcessingObservation::seed));
        } catch (ReflectiveOperationException failure) { throw new IOException("Cannot observe original chemical processors", failure); }
        return records;
    }
    static JsonObject machine(MinecraftServer server, Path output, String name, Seed seed) throws ReflectiveOperationException, IOException {
        return machine(server,output,name,seed,true);
    }
    static JsonObject machine(MinecraftServer server,Path output,String name,Seed seed,boolean routes) throws ReflectiveOperationException,IOException {
        return machine(server,output,name,seed,routes,true);
    }
    static JsonObject machine(MinecraftServer server,Path output,String name,Seed seed,boolean routes,boolean electrical) throws ReflectiveOperationException,IOException {
        var id = new ResourceLocation("mekanism", name);
        var block = BuiltInRegistries.BLOCK.get(id);
        if (!BuiltInRegistries.BLOCK.containsKey(id) || !(block instanceof EntityBlock entityBlock)) throw new IOException("Missing chemical processor " + id);
        var tile = entityBlock.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        if (tile == null) throw new IOException("Missing chemical processor tile");
        tile.setLevel(server.overworld());
        var player = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"), "ChemicalFixture"));
        Object type = Class.forName("mekanism.common.registries.MekanismContainerTypes").getField(name.toUpperCase(Locale.ROOT)).get(null);
        var menu = Class.forName("mekanism.common.inventory.container.tile.MekanismTileContainer").asSubclass(AbstractContainerMenu.class)
            .getConstructor(Class.forName("mekanism.common.registration.impl.ContainerTypeRegistryObject"), int.class, Inventory.class, Class.forName("mekanism.common.tile.base.TileEntityMekanism"))
            .newInstance(type, 1, player.getInventory(), tile);
        try {
            JsonObject record = new JsonObject();record.addProperty("block", id.toString());
            if (menu.slots.size() > 128) throw new IOException("Too many chemical processor slots");
            JsonArray slots = new JsonArray();
            for (var slot : menu.slots) {
                JsonObject value = new JsonObject();value.addProperty("index",slot.index);value.addProperty("x",slot.x);value.addProperty("y",slot.y);slots.add(value);
            }
            record.add("slots",slots);
            Field field = Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");field.setAccessible(true);
            if (!(field.get(menu) instanceof List<?> trackers) || trackers.size() > 128) throw new IOException("Invalid chemical processor trackers");
            JsonArray schema = new JsonArray();record.add("initial",FactoryMenuExport.packet(output,name+"-initial.bin",trackers,schema));record.add("properties",schema);
            seed.observe(tile,name,output,trackers,record);
            if(routes && electrical)record.add("energyPorts",EnergyPortObservation.observe(tile,output,name));
            if(routes)record.add("itemPorts",PortRouteObservation.observe(tile,output,name,"ITEM"));
            if(routes)record.add("materialPorts",MaterialPortObservation.observe(tile,output,name));
            record.add("upgrades",UpgradeMenuObservation.observe(menu,tile,output,name,trackers));
            if(routes)record.add("ejection",EjectionMenuObservation.observe(menu,tile,output,name,trackers));
            return record;
        } finally { menu.removed(player); }
    }
    @FunctionalInterface interface Seed {
        void observe(BlockEntity tile, String name, Path output, List<?> trackers, JsonObject record) throws ReflectiveOperationException, IOException;
    }
    private static void seed(BlockEntity tile, String name, Path output, List<?> trackers, JsonObject record) throws ReflectiveOperationException, IOException {
        Class<?> floating = Class.forName("mekanism.api.math.FloatingLong");
        Object energy = tile.getClass().getMethod("getEnergyContainer").invoke(tile);
        energy.getClass().getMethod("setEnergy",floating).invoke(energy,floating.getMethod("create",long.class,short.class).invoke(null,1234L,(short)5678));
        if (name.equals("chemical_oxidizer")) {
            gas(tile,"gasTank","sulfur_dioxide",123L);
            Field progress = Class.forName("mekanism.common.tile.prefab.TileEntityProgressMachine").getDeclaredField("operatingTicks");progress.setAccessible(true);progress.setInt(tile,17);
        } else {
            gas(tile,"leftTank","sulfur_dioxide",111L);gas(tile,"rightTank","oxygen",222L);gas(tile,"centerTank","sulfur_trioxide",333L);
            Field used = tile.getClass().getDeclaredField("clientEnergyUsed");used.setAccessible(true);used.set(tile,floating.getMethod("create",long.class).invoke(null,7L));
        }
        Field errors = Class.forName("mekanism.common.tile.prefab.TileEntityRecipeMachine").getDeclaredField("trackedErrors");errors.setAccessible(true);
        if (!(errors.get(tile) instanceof boolean[] values) || values.length > 16) throw new IOException("Invalid chemical errors");
        for (int index = 0; index < values.length; index++) values[index] = index % 2 == 0;
        record.add("seeded",FactoryMenuExport.packet(output,name+"-seeded.bin",trackers,new JsonArray()));
    }
    private static void gas(BlockEntity tile, String field, String id, long amount) throws ReflectiveOperationException {
        Object registry = Class.forName("mekanism.api.MekanismAPI").getField("GAS_REGISTRY").get(null);
        Object gas = net.minecraft.core.Registry.class.getMethod("get",ResourceLocation.class).invoke(registry,new ResourceLocation("mekanism",id));
        Object stack = Class.forName("mekanism.api.chemical.gas.GasStack").getConstructor(Class.forName("mekanism.api.providers.IGasProvider"),long.class).newInstance(gas,amount);
        Object tank = tile.getClass().getField(field).get(tile);
        Class.forName("mekanism.api.chemical.IChemicalTank").getMethod("setStack",Class.forName("mekanism.api.chemical.ChemicalStack")).invoke(tank,stack);
    }
}
