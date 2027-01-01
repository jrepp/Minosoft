/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.reference;

import java.io.IOException;
import java.io.UncheckedIOException;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@Mod("minosoft_reference")
public final class ReferenceExportMod {
    // Server lifecycle/tick callbacks run on the same server thread. Reset on
    // stop so a later server in the same JVM receives a fresh export.
    private boolean exported;

    public ReferenceExportMod(IEventBus modBus) {
        RecipeDeclarationSync.register(modBus);
        FoodRecipeSnapshot.register(modBus);
        NeoForge.EVENT_BUS.addListener(SecurityPolicyFixtureCommand::register);
        NeoForge.EVENT_BUS.addListener(QIOVisualFixtureCommand::register);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener(this::stopped);
    }

    private void stopped(ServerStoppedEvent event) {
        exported = false;
    }

    private void tick(TickEvent.ServerTickEvent event) {
        // Some recipe lists initialize in ServerStarted or the first server
        // tick. Observe their completed lifecycle instead of listener order.
        if (event.phase != TickEvent.Phase.END || exported) return;
        try {
            RegistryExport.write(FMLPaths.GAMEDIR.get().resolve("minosoft/registry-snapshot.json"));
            if(net.neoforged.fml.ModList.get().isLoaded("mekanism"))FoodRecipeSnapshot.write();
            RecipeWireExport.write(event.getServer(), FMLPaths.GAMEDIR.get().resolve("minosoft/recipes.bin"));
            IngredientDeclarationExport.write(event.getServer(), FMLPaths.GAMEDIR.get().resolve("minosoft/ingredient-declarations.bin"));
            RecipeDeclarationExport.write(event.getServer(), FMLPaths.GAMEDIR.get().resolve("minosoft/recipe-declarations.bin"), FMLPaths.GAMEDIR.get().resolve("minosoft/registry-snapshot.json"));
            StructureWireExport.write(event.getServer(), FMLPaths.GAMEDIR.get().resolve("minosoft/multiblock-sync.bin"));
            if (Boolean.getBoolean("minosoft.reference.exportFactoryMenus")) {
                FactoryMenuExport.write(event.getServer(), FMLPaths.GAMEDIR.get().resolve("minosoft"));
            }
            exported = true;
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot publish authoritative Minosoft registry snapshot", error);
        }
    }
}
