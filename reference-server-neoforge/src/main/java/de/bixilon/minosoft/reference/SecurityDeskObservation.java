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

/** Exact original owner-policy desk slots, trackers, policy/trust updates and request payloads. */
final class SecurityDeskObservation {
    private SecurityDeskObservation() {}
    static JsonObject observe(MinecraftServer server, Path output) throws IOException {
        try { return desk(server,output); }
        catch(ReflectiveOperationException failure) {throw new IOException("Cannot observe original Security Desk",failure);}
    }
    private static JsonObject desk(MinecraftServer server, Path output) throws ReflectiveOperationException, IOException {
        var id=new ResourceLocation("mekanism","security_desk");var block=BuiltInRegistries.BLOCK.get(id);
        if(!(block instanceof EntityBlock entityBlock))throw new IOException("Missing original desk");
        var tile=entityBlock.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());if(tile==null)throw new IOException("Missing desk tile");tile.setLevel(server.overworld());
        var owner=net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(),new GameProfile(UUID.fromString("a2449f29-b706-439e-9adc-1576958cddc1"),"FactoryFixture"));
        Object type=BuiltInRegistries.MENU.get(id);Object created=Class.forName("mekanism.common.inventory.container.type.MekanismContainerType").getMethod("create",int.class,Inventory.class,Object.class).invoke(type,1,owner.getInventory(),tile);
        if(!(created instanceof AbstractContainerMenu menu))throw new IOException("Original desk menu unavailable");
        try {
            var tracked=Class.forName("mekanism.common.inventory.container.MekanismContainer").getDeclaredField("trackedData");tracked.setAccessible(true);
            if(!(tracked.get(menu) instanceof List<?> trackers) || trackers.size()>128 || menu.slots.size()>128)throw new IOException("Unbounded desk menu");
            JsonObject record=new JsonObject();record.addProperty("block",id.toString());record.addProperty("owner",owner.getUUID().toString());JsonArray slots=new JsonArray();
            for(var slot:menu.slots){JsonObject value=new JsonObject();value.addProperty("index",slot.index);value.addProperty("x",slot.x);value.addProperty("y",slot.y);slots.add(value);}record.add("slots",slots);
            JsonArray schema=new JsonArray();record.add("unowned",FactoryMenuExport.packet(output,"desk-unowned.bin",trackers,schema));record.add("properties",schema);
            Object component=tile.getClass().getMethod("getSecurity").invoke(tile);component.getClass().getMethod("setOwnerUUID",UUID.class).invoke(component,owner.getUUID());
            Object frequency=component.getClass().getMethod("getFrequency").invoke(component);Class<?> frequencyClass=frequency.getClass();
            Class<?> mode=Class.forName("mekanism.api.security.SecurityMode");Object initialMode=frequencyClass.getMethod("getSecurity").invoke(frequency);boolean initialOverride=(boolean)frequencyClass.getMethod("isOverridden").invoke(frequency);
            if(!(frequencyClass.getMethod("getTrustedUsernameCache").invoke(frequency) instanceof List<?> initialTrusted) || !initialTrusted.isEmpty())throw new IOException("Desk fixture owner already has trusted rows");
            JsonArray states=new JsonArray();int sampleIndex=0;
            try(Restore restore=new Restore(frequency,mode,initialMode,initialOverride)) {
                for(Object value:mode.getEnumConstants())for(boolean override:new boolean[]{false,true}) {
                    frequencyClass.getMethod("setSecurityMode",mode).invoke(frequency,value);frequencyClass.getMethod("setOverridden",boolean.class).invoke(frequency,override);
                    JsonObject state=new JsonObject();state.addProperty("mode",((Enum<?>)value).name());state.addProperty("override",override);
                    String file="desk-policy-"+sampleIndex+".bin";sampleIndex++;state.add("packet",FactoryMenuExport.packet(output,file,trackers,new JsonArray()));states.add(state);
                }
                UUID visitor=UUID.fromString("b4b9af72-0560-3a52-951f-a8bb9cf7f133");
                frequencyClass.getMethod("addTrusted",UUID.class,String.class).invoke(frequency,visitor,"AccessVisitor");restore.added++;
                record.add("trusted",FactoryMenuExport.packet(output,"desk-trusted.bin",trackers,new JsonArray()));
                for(int i=1;i<9;i++) {
                    UUID subject=UUID.nameUUIDFromBytes(("MinosoftDeskVisitor"+i).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    frequencyClass.getMethod("addTrusted",UUID.class,String.class).invoke(frequency,subject,"Visitor"+i);restore.added++;
                }
                record.add("paged",FactoryMenuExport.packet(output,"desk-paged.bin",trackers,new JsonArray()));
                while(restore.added>0){frequencyClass.getMethod("removeTrusted",int.class).invoke(frequency,restore.added-1);restore.added--;}
                record.add("removed",FactoryMenuExport.packet(output,"desk-removed.bin",trackers,new JsonArray()));
            }
            record.add("states",states);
            JsonObject commands=new JsonObject();Class<?> interaction=Class.forName("mekanism.common.network.to_server.PacketGuiInteract$GuiInteraction");
            for(Object value:interaction.getEnumConstants())if(value instanceof Enum<?> command && List.of("SECURITY_DESK_MODE","OVERRIDE_BUTTON","REMOVE_TRUSTED").contains(command.name())) {
                int limit=command.name().equals("SECURITY_DESK_MODE")?3:command.name().equals("REMOVE_TRUSTED")?9:1;JsonArray cases=new JsonArray();
                for(int argument=0;argument<limit;argument++) {
                    Object raw=Class.forName("mekanism.common.network.to_server.PacketGuiInteract").getConstructor(interaction,BlockPos.class,int.class).newInstance(value,BlockPos.ZERO,argument);
                    if(!(raw instanceof CustomPacketPayload payload))throw new IOException("Invalid desk request");
                    cases.add(FactoryMenuExport.writePayload(output,"desk-command-"+command.name()+"-"+argument+".bin",payload));
                }
                commands.add(command.name(),cases);
            }
            Object add=Class.forName("mekanism.common.network.to_server.PacketAddTrusted").getConstructor(BlockPos.class,String.class).newInstance(BlockPos.ZERO,"AccessVisitor");
            if(!(add instanceof CustomPacketPayload addPayload))throw new IOException("Invalid add-trusted request");commands.add("ADD_TRUSTED",FactoryMenuExport.writePayload(output,"desk-add-trusted.bin",addPayload));record.add("commands",commands);
            return record;
        } finally {menu.removed(owner);}
    }
    private static final class Restore implements AutoCloseable {
        private final Object frequency;
        private final Class<?> mode;
        private final Object initialMode;
        private final boolean initialOverride;
        private int added;
        private Restore(Object frequency,Class<?> mode,Object initialMode,boolean initialOverride){this.frequency=frequency;this.mode=mode;this.initialMode=initialMode;this.initialOverride=initialOverride;}
        @Override public void close() throws ReflectiveOperationException {
            ReflectiveOperationException failure=null;Class<?> type=frequency.getClass();
            try {while(added>0){type.getMethod("removeTrusted",int.class).invoke(frequency,added-1);added--;}}catch(ReflectiveOperationException error){failure=error;}
            try {type.getMethod("setSecurityMode",mode).invoke(frequency,initialMode);}catch(ReflectiveOperationException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
            try {type.getMethod("setOverridden",boolean.class).invoke(frequency,initialOverride);}catch(ReflectiveOperationException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
            if(failure!=null)throw failure;
        }
    }

}
