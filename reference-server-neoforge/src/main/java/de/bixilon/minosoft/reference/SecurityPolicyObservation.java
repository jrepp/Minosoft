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
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Observe the original effective-policy function, including disabled protection, without placing tiles. */
final class SecurityPolicyObservation {
    private SecurityPolicyObservation() {}
    static JsonArray observe(MinecraftServer server, BlockEntity tile, Path output, String prefix, List<?> trackers) throws ReflectiveOperationException, IOException {
        Class<?> mode = Class.forName("mekanism.api.security.SecurityMode");
        Object component = tile.getClass().getMethod("getSecurity").invoke(tile);
        Class<?> componentType = Class.forName("mekanism.common.tile.component.TileComponentSecurity");
        Object frequency = componentType.getMethod("getFrequency").invoke(component);
        Class<?> frequencyType = Class.forName("mekanism.common.lib.security.SecurityFrequency");
        Object general = Class.forName("mekanism.common.config.MekanismConfig").getField("general").get(null);
        Object protection = general.getClass().getField("allowProtection").get(general);
        var cached = protection.getClass().getDeclaredField("cachedValue");cached.setAccessible(true);
        var resolved = protection.getClass().getDeclaredField("resolved");resolved.setAccessible(true);
        boolean initialProtection = cached.getBoolean(protection);boolean initialResolved = resolved.getBoolean(protection);
        Object initialLocal = componentType.getMethod("getMode").invoke(component);
        Object initialPolicy = frequencyType.getMethod("getSecurity").invoke(frequency);
        boolean initialOverride = (boolean)frequencyType.getMethod("isOverridden").invoke(frequency);
        Class<?> blockSecurity = Class.forName("mekanism.api.security.IBlockSecurityUtils");Object blockUtils = blockSecurity.getField("INSTANCE").get(null);
        Object securityObject = blockSecurity.getMethod("securityCapability",Level.class,BlockPos.class,BlockState.class,BlockEntity.class).invoke(blockUtils,server.overworld(),BlockPos.ZERO,tile.getBlockState(),tile);
        if(securityObject == null)throw new IOException("Original security capability unavailable");
        Class<?> utilsType = Class.forName("mekanism.common.lib.security.SecurityUtils");Object utils = utilsType.getMethod("get").invoke(null);
        JsonArray samples = new JsonArray();int index=0;
        try {
            for(boolean enabled:new boolean[]{true,false}) for(Object local:mode.getEnumConstants()) for(Object policy:mode.getEnumConstants()) for(boolean overridden:new boolean[]{false,true}) {
                cached.setBoolean(protection,enabled);resolved.setBoolean(protection,true);
                componentType.getMethod("setMode",mode).invoke(component,local);
                frequencyType.getMethod("setSecurityMode",mode).invoke(frequency,policy);
                frequencyType.getMethod("setOverridden",boolean.class).invoke(frequency,overridden);
                Object finalData=utilsType.getMethod("getFinalData",Class.forName("mekanism.api.security.ISecurityObject"),boolean.class).invoke(utils,securityObject,false);
                JsonObject sample = new JsonObject();sample.addProperty("protection",enabled);sample.addProperty("local",((Enum<?>)local).name());sample.addProperty("policy",((Enum<?>)policy).name());sample.addProperty("requestedOverride",overridden);
                sample.addProperty("effective",((Enum<?>)finalData.getClass().getMethod("mode").invoke(finalData)).name());sample.addProperty("overridden",(boolean)finalData.getClass().getMethod("override").invoke(finalData));
                String file=prefix+"-policy-"+index+".bin";index++;
                sample.add("packet",FactoryMenuExport.packet(output,file,trackers,new JsonArray()));samples.add(sample);
            }
        } finally {
            cached.setBoolean(protection,initialProtection);resolved.setBoolean(protection,initialResolved);
            componentType.getMethod("setMode",mode).invoke(component,initialLocal);
            frequencyType.getMethod("setSecurityMode",mode).invoke(frequency,initialPolicy);
            frequencyType.getMethod("setOverridden",boolean.class).invoke(frequency,initialOverride);
        }
        return samples;
    }
}
