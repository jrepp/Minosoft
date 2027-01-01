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
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Observes original side-config subscriptions in both orders relative to upgrades. */
final class EjectionMenuObservation {
    private EjectionMenuObservation() {}
    static JsonObject observe(AbstractContainerMenu menu, BlockEntity tile, Path output, String name, List<?> trackers) throws ReflectiveOperationException, IOException {
        Class<?> container = Class.forName("mekanism.common.inventory.container.MekanismContainer");
        Object component = Class.forName("mekanism.common.tile.interfaces.ISideConfiguration").getMethod("getConfig").invoke(tile);
        JsonObject result = new JsonObject();
        result.add("afterUpgrades", sample(menu,tile,component,output,name + "-after-upgrades",trackers,false));
        container.getMethod("stopTracking",Object.class).invoke(menu,2);
        result.add("beforeUpgrades", sample(menu,tile,component,output,name + "-before-upgrades",trackers,true));
        return result;
    }
    private static JsonObject sample(AbstractContainerMenu menu, BlockEntity tile, Object component, Path output, String name, List<?> trackers, boolean upgrades) throws ReflectiveOperationException, IOException {
        Class<?> container = Class.forName("mekanism.common.inventory.container.MekanismContainer");
        Class<?> transmission = Class.forName("mekanism.common.lib.transmitter.TransmissionType");
        Object raw = component.getClass().getMethod("getTransmissions").invoke(component);
        if (!(raw instanceof List<?> families) || families.isEmpty() || families.size()>8) throw new IOException("Invalid original ejection families");
        JsonObject result = new JsonObject();JsonArray definitions = new JsonArray();boolean[] previous = new boolean[families.size()];
        for(int index=0;index<families.size();index++) {
            Object family = families.get(index);
            if (!(family instanceof Enum<?> value)) throw new IOException("Invalid original ejection family");
            Object info = component.getClass().getMethod("getConfig",transmission).invoke(component,family);
            previous[index] = (boolean) info.getClass().getMethod("isEjecting").invoke(info);
            JsonObject definition = new JsonObject();definition.addProperty("family",value.name());definition.addProperty("canEject",(boolean) info.getClass().getMethod("canEject").invoke(info));definition.addProperty("initial",previous[index]);
            Object command = Class.forName("mekanism.common.network.to_server.configuration_update.PacketEjectConfiguration").getConstructor(BlockPos.class,transmission).newInstance(BlockPos.ZERO,family);
            if (!(command instanceof CustomPacketPayload payload)) throw new IOException("Invalid eject command");
            definition.add("command",FactoryMenuExport.writePayload(output,name + "-" + value.name().toLowerCase(java.util.Locale.ROOT) + "-toggle.bin",payload));definitions.add(definition);
        }
        result.add("domains",definitions);int start=trackers.size();result.addProperty("startIndex",start);
        Object tracked = container.getMethod("startTracking",Object.class,Class.forName("mekanism.common.inventory.container.MekanismContainer$ISpecificContainerTracker")).invoke(menu,1,component);
        if (!(tracked instanceof List<?> extension) || extension.size()!=families.size()) throw new IOException("Invalid eject extension");
        try {
            result.add("initial",FactoryMenuExport.packet(output,name + "-initial.bin",extension,new JsonArray(),start));
            for(boolean enabled:new boolean[]{false,true}) {
                for(Object family:families) {
                    Object info=component.getClass().getMethod("getConfig",transmission).invoke(component,family);
                    info.getClass().getMethod("setEjecting",boolean.class).invoke(info,enabled);
                }
                result.add(enabled?"enabled":"disabled",FactoryMenuExport.packet(output,name + (enabled?"-enabled.bin":"-disabled.bin"),extension,new JsonArray(),start));
            }
            if(upgrades) result.add("upgrades",UpgradeMenuObservation.observe(menu,tile,output,name,trackers));
            result.add("combined",FactoryMenuExport.packet(output,name + "-combined.bin",trackers,new JsonArray()));
        } finally {
            for(int index=0;index<families.size();index++) {
                Object info=component.getClass().getMethod("getConfig",transmission).invoke(component,families.get(index));
                info.getClass().getMethod("setEjecting",boolean.class).invoke(info,previous[index]);
            }
            container.getMethod("stopTracking",Object.class).invoke(menu,1);
        }
        return result;
    }
}
