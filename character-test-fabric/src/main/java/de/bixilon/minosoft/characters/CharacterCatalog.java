/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */
package de.bixilon.minosoft.characters;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Validated, bounded export data. Frames are precomputed; the server executes no expressions. */
public final class CharacterCatalog {
    public static final int MAX_BYTES = 32 * 1024 * 1024;
    public record Part(String name, int customModelData, String material) { }
    public record Definition(String id, String sourceSha256, List<Part> parts, Map<String, float[][][]> clips) { }

    private CharacterCatalog() { }

    public static Definition read(Path path) throws IOException {
        try (var input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            require(bytes.length <= MAX_BYTES, "Character catalog exceeds 32 MiB");
            return parse(new String(bytes, StandardCharsets.UTF_8));
        }
    }

    static Definition parse(String text) {
        require(text.length() <= MAX_BYTES, "Character catalog exceeds size limit");
        // Bound nesting before Gson builds its tree, including malicious unused fields.
        int depth = 0;
        boolean string = false, escape = false;
        for (int index = 0; index < text.length(); index++) {
            char c = text.charAt(index);
            if (string) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == '"') string = false;
            } else if (c == '"') string = true;
            else if (c == '[' || c == '{') require(++depth <= 16, "Character catalog nesting exceeds 16");
            else if (c == ']' || c == '}') depth--;
        }
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        require(root.get("schema").getAsInt() == 1 && root.get("tickRate").getAsInt() == 20, "Unsupported character schema/tick rate");
        String id = root.get("id").getAsString(), hash = root.get("sourceSha256").getAsString();
        require(id.matches("[a-z][a-z0-9_]{0,47}") && hash.matches("[0-9a-f]{64}"), "Invalid character identity");
        JsonArray rawParts = root.getAsJsonArray("parts");
        require(!rawParts.isEmpty() && rawParts.size() <= 128, "Expected 1..128 character parts");
        var parts = new ArrayList<Part>();
        var modelIds = new java.util.HashSet<Integer>();
        for (var raw : rawParts) {
            JsonObject part = raw.getAsJsonObject();
            String name = part.get("name").getAsString(), material = part.get("material").getAsString();
            double rawModel = part.get("customModelData").getAsDouble();
            int model = (int) rawModel;
            require(model == rawModel && model > 0 && model < 16_000_128 && modelIds.add(model), "Invalid/duplicate model data");
            require(!name.isBlank() && name.length() <= 128 && List.of("default", "emissive", "additive").contains(material), "Invalid part metadata");
            parts.add(new Part(name, model, material));
        }
        JsonObject rawClips = root.getAsJsonObject("clips");
        require(!rawClips.isEmpty() && rawClips.size() <= 20, "Expected 1..20 clips");
        Map<String, float[][][]> clips = new LinkedHashMap<>();
        int totalFrames = 0;
        for (var entry : rawClips.entrySet()) {
            require(entry.getKey().matches("[a-z][a-z0-9_]{0,47}"), "Invalid clip name");
            JsonArray rawFrames = entry.getValue().getAsJsonObject().getAsJsonArray("frames");
            totalFrames += rawFrames.size();
            require(!rawFrames.isEmpty() && rawFrames.size() <= 200 && totalFrames <= 1200, "Animation exceeds frame budget");
            float[][][] frames = new float[rawFrames.size()][parts.size()][16];
            for (int frame = 0; frame < frames.length; frame++) {
                JsonArray rawFrame = rawFrames.get(frame).getAsJsonArray();
                require(rawFrame.size() == parts.size(), "Frame part count mismatch");
                for (int part = 0; part < parts.size(); part++) {
                    JsonArray matrix = rawFrame.get(part).getAsJsonArray();
                    require(matrix.size() == 16, "Expected 4x4 matrix");
                    for (int n = 0; n < 16; n++) {
                        float value = matrix.get(n).getAsFloat();
                        require(Float.isFinite(value) && Math.abs(value) <= 4096, "Non-finite or out-of-bounds matrix");
                        frames[frame][part][n] = value;
                    }
                    require(frames[frame][part][12] == 0 && frames[frame][part][13] == 0 && frames[frame][part][14] == 0 && frames[frame][part][15] == 1, "Expected affine matrix");
                }
            }
            clips.put(entry.getKey(), frames);
        }
        return new Definition(id, hash, List.copyOf(parts), Collections.unmodifiableMap(clips));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
