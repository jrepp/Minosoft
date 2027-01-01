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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Original local access tracker, owner frequency and both original commands across supported machines. */
final class SecurityMenuObservation {
    private SecurityMenuObservation() {}
    static JsonArray observe(MinecraftServer server, Path output) throws IOException {
        List<String> names = new ArrayList<>();
        for(String machine:List.of("energized_smelter","crusher","enrichment_chamber","precision_sawmill","metallurgic_infuser","osmium_compressor","purification_chamber","chemical_injection_chamber","electrolytic_separator")) names.add("mekanism:"+machine);
        for(String tier:List.of("basic","advanced","elite","ultimate")) for(String type:List.of("smelting","enriching","crushing","compressing","combining","purifying","injecting","infusing","sawing")) names.add("mekanism:"+tier+"_"+type+"_factory");
        for(String tier:List.of("basic","advanced","elite","ultimate","creative")) for(String type:List.of("energy_cube","fluid_tank","chemical_tank")) names.add("mekanism:"+tier+"_"+type);
        for(String name:List.of("solar_generator","advanced_solar_generator","wind_generator","heat_generator","gas_burning_generator","bio_generator")) names.add("mekanismgenerators:"+name);
        JsonArray records = new JsonArray();
        try { for(String name:names) records.add(machine(server,output,name)); }
        catch(ReflectiveOperationException failure) { throw new IOException("Cannot observe original security",failure); }
        return records;
    }
    private static JsonObject machine(MinecraftServer server, Path output, String name) throws ReflectiveOperationException, IOException {
        var id = new ResourceLocation(name);var block = BuiltInRegistries.BLOCK.get(id);
        if(!(block instanceof EntityBlock entityBlock))throw new IOException("Missing original block "+name);
        var tile = entityBlock.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());if(tile==null)throw new IOException("Missing original tile");tile.setLevel(server.overworld());
        String type = id.getPath();
        for(String suffix:List.of("energy_cube","fluid_tank","chemical_tank","factory")) if(type.endsWith(suffix)) {type=suffix;break;}
        var menuId = new ResourceLocation(id.getNamespace(),type);Object nativeType = BuiltInRegistries.MENU.get(menuId);
        var owner = net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(),new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"),"FactoryFixture"));
        Object created = Class.forName("mekanism.common.inventory.container.type.MekanismContainerType").getMethod("create",int.class,Inventory.class,Object.class).invoke(nativeType,1,owner.getInventory(),tile);
        if(!(created instanceof AbstractContainerMenu menu))throw new IOException("Missing original menu "+menuId);
        try {
            Object component = tile.getClass().getMethod("getSecurity").invoke(tile);Class<?> security = Class.forName("mekanism.common.tile.component.TileComponentSecurity");
            var tracked = Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");tracked.setAccessible(true);
            if(!(tracked.get(menu) instanceof List<?> trackers) || trackers.size()>128)throw new IOException("Unbounded original trackers");
            JsonObject result = new JsonObject();result.addProperty("block",name);result.addProperty("menu",menuId.toString());result.addProperty("owner",owner.getUUID().toString());
            String prefix="security-"+id.getNamespace()+"-"+id.getPath();
            result.add("unowned",FactoryMenuExport.packet(output,prefix+"-unowned.bin",trackers,new JsonArray()));
            security.getMethod("setOwnerUUID",UUID.class).invoke(component,owner.getUUID());
            Class<?> mode = Class.forName("mekanism.api.security.SecurityMode");JsonArray states = new JsonArray();
            for(Object value:mode.getEnumConstants()) {
                security.getMethod("setMode",mode).invoke(component,value);
                JsonObject state = new JsonObject();state.addProperty("mode",((Enum<?>)value).name());
                state.add("packet",FactoryMenuExport.packet(output,prefix+"-"+((Enum<?>)value).name()+".bin",trackers,new JsonArray()));states.add(state);
            }
            result.add("states",states);
            result.add("policies",SecurityPolicyObservation.observe(server,tile,output,prefix,trackers));
            Class<?> interaction = Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction");
            for(Object value:interaction.getEnumConstants()) if(value instanceof Enum<?> command && (command.name().equals("NEXT_SECURITY_MODE") || command.name().equals("PREVIOUS_SECURITY_MODE"))) {
                Object request = Class.forName("mekanism.common.network.to_server.PacketGuiInteract").getConstructor(interaction,BlockPos.class,int.class).newInstance(value,BlockPos.ZERO,0);
                if(!(request instanceof CustomPacketPayload payload))throw new IOException("Invalid original access command");
                result.add(command.name(),FactoryMenuExport.writePayload(output,prefix+"-"+command.name()+".bin",payload));
            }
            return result;
        } finally {menu.removed(owner);}
    }
}
