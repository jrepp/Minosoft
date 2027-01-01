/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.reference;

import com.google.gson.stream.JsonWriter;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.internal.versions.neoforge.NeoForgeVersion;

/** Streaming export contains identities and states only, never player/account data. */
final class RegistryExport {
    private static final int MAX_ENTRIES = 1_000_000;
    private static final long MAX_BYTES = 32L * 1024 * 1024;

    private RegistryExport() {}

    static void write(Path output) throws IOException {
        Files.createDirectories(output.getParent());
        Path temporary = Files.createTempFile(output.getParent(), ".registry-", ".json");
        try {
            try (JsonWriter writer = new JsonWriter(new OutputStreamWriter(
                new LimitedOutput(Files.newOutputStream(temporary)), StandardCharsets.UTF_8))) {
                writer.beginObject();
                writer.name("schema").value(1);
                writer.name("minecraft").value(SharedConstants.getCurrentVersion().getName());
                writer.name("loader").value("neoforge");
                writer.name("loaderVersion").value(NeoForgeVersion.getVersion());
                writer.name("mods").beginObject();
                for (var mod : ModList.get().getMods()) writer.name(mod.getModId()).value(mod.getVersion().toString());
                writer.endObject();
                writer.name("registries").beginObject();
                for (var registry : BuiltInRegistries.REGISTRY) writeRegistry(writer, registry);
                writer.endObject();
                writer.name("blocks").beginArray();
                int states = 0;
                for (Block block : BuiltInRegistries.BLOCK) {
                    writer.beginObject();
                    writer.name("id").value(BuiltInRegistries.BLOCK.getKey(block).toString());
                    writer.name("defaultState").value(Block.getId(block.defaultBlockState()));
                    writer.name("states").beginArray();
                    for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                        if (++states > MAX_ENTRIES) throw new IOException("Too many registry block states");
                        writer.beginObject();
                        writer.name("networkId").value(Block.getId(state));
                        writer.name("properties").beginObject();
                        for (Property<?> property : state.getProperties()) writer.name(property.getName()).value(propertyValue(state, property));
                        writer.endObject();
                        writer.endObject();
                    }
                    writer.endArray();
                    writer.endObject();
                }
                writer.endArray();
                writer.endObject();
            }
            Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static <T extends Comparable<T>> String propertyValue(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static <T> void writeRegistry(JsonWriter writer, Registry<T> registry) throws IOException {
        writer.name(registry.key().location().toString()).beginObject();
        int entries = 0;
        for (T value : registry) {
            if (++entries > MAX_ENTRIES) throw new IOException("Too many registry entries");
            writer.name(registry.getKey(value).toString()).value(registry.getId(value));
        }
        writer.endObject();
    }

    private static final class LimitedOutput extends FilterOutputStream {
        private long written;

        LimitedOutput(OutputStream output) {
            super(output);
        }

        private void reserve(int count) throws IOException {
            if (count > MAX_BYTES - written) throw new IOException("Registry export exceeds " + MAX_BYTES + " bytes");
            written += count;
        }

        @Override
        public void write(int value) throws IOException {
            reserve(1);
            out.write(value);
        }

        @Override
        public void write(byte[] bytes, int offset, int count) throws IOException {
            reserve(count);
            out.write(bytes, offset, count);
        }
    }
}
