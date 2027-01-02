// Copyright (C) 2027 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
package forge.registryexport;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.TreeMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.registries.NewRegistryEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Exports the live server registries in Minosoft's RemoteRegistryCatalog schema
 *  so the client can pin the exact environment before joining. */
@Mod("registry_export")
public final class RegistryExportMod {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public RegistryExportMod(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
    }

    private void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", 1);
        Map<String, String> mods = new LinkedHashMap<>();
        for (var mod : net.neoforged.fml.ModList.get().getMods()) {
            // The client never installs this exporter.
            if (!mod.getModId().equals("registry_export")) mods.put(mod.getModId(), mod.getVersion().toString());
        }
        root.put("minecraft", mods.get("minecraft"));
        root.put("loader", "neoforge");
        root.put("loaderVersion", mods.get("neoforge"));
        root.put("mods", mods);

        Map<String, Map<String, Integer>> registries = new TreeMap<>();
        // Export exactly the registries the server advertises in its FML sync,
        // resolved from either vanilla or NeoForge's registry manager.
        // Vanilla built-ins (frozen registries tracked for sync by NeoForge)
        for (var key : net.neoforged.neoforge.registries.RegistryManager.getRegistryNamesForSyncToClient()) {
            Registry<?> reg = BuiltInRegistries.REGISTRY.get(key);
            if (reg == null) continue;
            registries.put(key.toString(), ids(reg));
        }
        registries.putIfAbsent("minecraft:block", ids(BuiltInRegistries.BLOCK));
        registries.putIfAbsent("minecraft:item", ids(BuiltInRegistries.ITEM));
        root.put("registries", registries);

        List<Map<String, Object>> blocks = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            Map<String, Object> def = new LinkedHashMap<>();
            def.put("id", BuiltInRegistries.BLOCK.getKey(block).toString());
            StateDefinition<Block, BlockState> defn = block.getStateDefinition();
            def.put("defaultState", Block.getId(block.defaultBlockState()));
            List<Map<String, Object>> states = new ArrayList<>();
            for (BlockState state : defn.getPossibleStates()) {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("networkId", Block.getId(state));
                Map<String, String> props = new LinkedHashMap<>();
                for (Property<?> p : state.getProperties()) {
                    props.put(p.getName(), propertyName(state, p));
                }
                s.put("properties", props);
                states.add(s);
            }
            def.put("states", states);
            blocks.add(def);
        }
        root.put("blocks", blocks);

        try {
            Path out = Path.of("registry-snapshot.json");
            Files.writeString(out, GSON.toJson(root));
            System.out.println("[registry_export] wrote " + out.toAbsolutePath()
                + " (" + blocks.size() + " blocks, " + mods.size() + " mods)");
            NetworkExport.write(Path.of("network-channels.json"), GSON, mods);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        // Export complete: stop the server cleanly when requested via property.
        if ("true".equals(System.getProperty("registry.export.exit"))) {
            server.halt(false);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> Map<String, Integer> ids(Registry<T> registry) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (T value : registry) {
            map.put(registry.getKey(value).toString(), registry.getId(value));
        }
        return map;
    }

    /** The name in block state files. It can differ from the enum constant: a piston's DEFAULT is "normal". */
    private static <T extends Comparable<T>> String propertyName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
