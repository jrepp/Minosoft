/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline reader for the Packwiz 1.1 subset used by the packs under {@code modpacks/}.
 *
 * <p>Reading a pack never touches the network, the artifact store or trajectory state. It checks the definition only:
 * {@code pack.toml}, the integrity index, and each {@code mods/*.pw.toml}. Every file is size-bounded before it is
 * read and every unsupported construct is rejected rather than skipped.</p>
 *
 * <p><strong>Artifact identity.</strong> An artifact's key is the stem of its metadata file
 * ({@code mods/fabric-api.pw.toml} has key {@code fabric-api}). The stem is the only identity every artifact has:
 * locally built and cache-only artifacts carry no {@code [update]} section, so an upstream project id cannot be the
 * key. When a project id is present it is kept as a cross-check, so the same project filed under two different stems
 * is reported instead of being treated as two artifacts.</p>
 */
final class PackwizManifest {
    static final int MAX_INDEX_BYTES = 4 * 1024 * 1024;
    static final int MAX_METADATA_BYTES = 64 * 1024;
    static final int MAX_METADATA_KEYS = 256;
    static final int MAX_MODS = 1024;

    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final Pattern TABLE = Pattern.compile("\\[([A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*)]");
    private static final Pattern ASSIGNMENT = Pattern.compile("([A-Za-z0-9_-]+)\\s*=\\s*(.+)");
    private static final Pattern STRING = Pattern.compile("\"([^\"\\\\]*)\"");
    private static final Pattern BARE_SCALAR = Pattern.compile("true|false|-?[0-9]+");
    private static final Pattern MOD_METADATA = Pattern.compile("mods/([^/]+)\\.pw\\.toml");
    private static final Set<String> SIDES = Set.of("client", "server", "both");

    private PackwizManifest() {}

    /** One {@code [[files]]} entry of a pack index. */
    record IndexEntry(String file, String hash) {}

    /** One {@code mods/*.pw.toml} artifact. {@code project} is empty when the manifest names no upstream project. */
    record Artifact(String key, String name, String filename, String side, String hashFormat, String hash, String project) {
        boolean inClientView() {
            return !side.equals("server");
        }

        boolean inServerView() {
            return !side.equals("client");
        }
    }

    /** A pack definition. {@code mods} is keyed by artifact key in sorted order. */
    record Pack(
        String id,
        String name,
        String version,
        String minecraft,
        String fabric,
        String neoforge,
        String indexHashFormat,
        String indexHash,
        Map<String, Artifact> mods
    ) {
        String loader() { return !neoforge.isEmpty() ? "neoforge" : (!fabric.isEmpty() ? "fabric" : "none"); }
        String loaderVersion() { return !neoforge.isEmpty() ? neoforge : fabric; }
        boolean requiresMatchingLoader() { return !neoforge.isEmpty(); }
    }

    /**
     * Reads the {@code [[files]]} entries of a pack index. Failures are raised through {@code failure} so that each
     * caller keeps its own error type.
     */
    static List<IndexEntry> readIndex(Path indexFile, Function<String, ? extends RuntimeException> failure) throws IOException {
        if (Files.size(indexFile) > MAX_INDEX_BYTES) throw failure.apply("Pack index exceeds the 4 MiB limit: " + indexFile);
        List<IndexEntry> entries = new ArrayList<>();
        String file = null;
        String hash = null;
        boolean inFile = false;
        try (var reader = Files.newBufferedReader(indexFile, StandardCharsets.UTF_8)) {
            for (String line; (line = reader.readLine()) != null;) {
                if (line.trim().equals("[[files]]")) {
                    if (inFile) entries.add(new IndexEntry(file, hash));
                    file = null;
                    hash = null;
                    inFile = true;
                } else if (inFile && line.trim().startsWith("file")) {
                    file = quotedValue(line);
                } else if (inFile && line.trim().startsWith("hash")) {
                    hash = quotedValue(line);
                }
            }
        }
        if (inFile) entries.add(new IndexEntry(file, hash));
        for (IndexEntry entry : entries) {
            if (entry.file() == null || entry.hash() == null) throw failure.apply("Pack index has an incomplete file entry: " + indexFile);
        }
        return entries;
    }

    /** Reads and checks the definition of pack {@code id} under {@code modpacksDirectory}. */
    static Pack readPack(Path modpacksDirectory, String id) throws IOException {
        require(SAFE_NAME.matcher(id).matches(), "Invalid modpack '" + id + "'; use letters, digits, dot, underscore, or hyphen.");
        Path packDirectory = modpacksDirectory.resolve(id);
        Path packFile = packDirectory.resolve("pack.toml");
        require(Files.isRegularFile(packFile), "Unknown modpack '" + id + "' (expected " + packFile + ").");

        Map<String, String> pack = readTables(packFile);
        String format = required(pack, "pack-format", packFile);
        require(format.startsWith("packwiz:1."), "Unsupported pack format '" + format + "' in " + packFile + "; expected packwiz:1.x.");
        String indexName = required(pack, "index.file", packFile);
        require(!indexName.contains("/") && !indexName.contains("\\") && !indexName.startsWith("."), "Pack '" + id + "' has an unsafe index path.");
        String indexFormat = required(pack, "index.hash-format", packFile);
        String indexHash = normalizedHash(indexFormat, required(pack, "index.hash", packFile), packFile);
        Path indexFile = packDirectory.resolve(indexName);
        require(Files.isRegularFile(indexFile), "Pack '" + id + "' index not found: " + indexFile);
        require(digest(indexFormat, indexFile, MAX_INDEX_BYTES).equals(indexHash), "Pack '" + id + "' index hash does not match pack.toml. Run packwiz refresh.");

        // The launcher applies the pack.toml index hash format to every index entry; this reader does the same.
        Map<String, String> indexedMods = new LinkedHashMap<>();
        for (IndexEntry entry : readIndex(indexFile, IllegalArgumentException::new)) {
            Matcher matcher = MOD_METADATA.matcher(entry.file());
            if (!matcher.matches()) continue;
            require(SAFE_NAME.matcher(matcher.group(1)).matches(), "Pack '" + id + "' has an unsafe mod metadata path: " + entry.file());
            require(indexedMods.size() < MAX_MODS, "Pack '" + id + "' indexes more than " + MAX_MODS + " mods.");
            require(indexedMods.put(matcher.group(1), normalizedHash(indexFormat, entry.hash(), indexFile)) == null,
                "Pack '" + id + "' indexes " + entry.file() + " more than once.");
        }
        requireEveryModIndexed(id, packDirectory.resolve("mods"), indexedMods.keySet());
        require(!indexedMods.isEmpty(), "Pack '" + id + "' has no mods/*.pw.toml entries.");

        Map<String, Artifact> mods = new TreeMap<>();
        Map<String, String> projects = new HashMap<>();
        for (Map.Entry<String, String> indexed : indexedMods.entrySet()) {
            Path metadataFile = packDirectory.resolve("mods").resolve(indexed.getKey() + ".pw.toml");
            require(Files.isRegularFile(metadataFile), "Pack '" + id + "' index entry is missing: " + metadataFile);
            require(digest(indexFormat, metadataFile, MAX_METADATA_BYTES).equals(indexed.getValue()),
                "Pack '" + id + "' index hash does not match mods/" + metadataFile.getFileName() + ". Run packwiz refresh.");
            Artifact artifact = readArtifact(indexed.getKey(), metadataFile);
            if (!artifact.project().isEmpty()) {
                String other = projects.put(artifact.project(), artifact.key());
                require(other == null, "Pack '" + id + "' declares project " + artifact.project() + " twice: " + other + " and " + artifact.key() + ".");
            }
            mods.put(artifact.key(), artifact);
        }
        require(pack.getOrDefault("versions.fabric", "").isEmpty() || pack.getOrDefault("versions.neoforge", "").isEmpty(),
            "A pack must select one loader, not both Fabric and NeoForge.");
        return new Pack(
            id,
            required(pack, "name", packFile),
            pack.getOrDefault("version", ""),
            required(pack, "versions.minecraft", packFile),
            pack.getOrDefault("versions.fabric", ""),
            pack.getOrDefault("versions.neoforge", ""),
            indexFormat,
            indexHash,
            Collections.unmodifiableMap(mods)
        );
    }

    private static void requireEveryModIndexed(String id, Path modsDirectory, Set<String> indexed) throws IOException {
        if (!Files.isDirectory(modsDirectory)) return;
        Set<String> seen = new HashSet<>();
        try (var files = Files.newDirectoryStream(modsDirectory, "*.pw.toml")) {
            for (Path file : files) {
                require(seen.size() < MAX_MODS, "Pack '" + id + "' contains more than " + MAX_MODS + " mods.");
                String filename = file.getFileName().toString();
                String key = filename.substring(0, filename.length() - ".pw.toml".length());
                seen.add(key);
                require(indexed.contains(key), "Pack '" + id + "' index does not include mods/" + filename + ".");
            }
        }
    }

    private static Artifact readArtifact(String key, Path metadataFile) throws IOException {
        Map<String, String> metadata = readTables(metadataFile);
        String filename = required(metadata, "filename", metadataFile);
        require(!filename.isEmpty() && !filename.startsWith(".") && !filename.contains("/") && !filename.contains("\\"),
            "Unsafe mod filename in " + metadataFile + ": " + filename);
        String side = required(metadata, "side", metadataFile);
        require(SIDES.contains(side), "Invalid side '" + side + "' in " + metadataFile);
        String hashFormat = required(metadata, "download.hash-format", metadataFile);
        String hash = normalizedHash(hashFormat, required(metadata, "download.hash", metadataFile), metadataFile);
        String project = "";
        if (metadata.containsKey("update.modrinth.mod-id")) project = "modrinth:" + metadata.get("update.modrinth.mod-id");
        else if (metadata.containsKey("update.curseforge.project-id")) project = "curseforge:" + metadata.get("update.curseforge.project-id");
        return new Artifact(key, required(metadata, "name", metadataFile), filename, side, hashFormat, hash, project);
    }

    /**
     * Parses the TOML subset the packs use: comments, {@code [table]} headers and single-line {@code key = "string"},
     * boolean or integer assignments. Keys are returned as {@code table.key}. Anything else is rejected.
     */
    static Map<String, String> readTables(Path file) throws IOException {
        Map<String, String> values = new HashMap<>();
        String table = "";
        int lineNumber = 0;
        for (String raw : new String(boundedBytes(file, MAX_METADATA_BYTES), StandardCharsets.UTF_8).split("\n", -1)) {
            lineNumber++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String location = file + ":" + lineNumber;
            Matcher header = TABLE.matcher(line);
            if (header.matches()) {
                table = header.group(1) + ".";
                continue;
            }
            Matcher assignment = ASSIGNMENT.matcher(line);
            require(assignment.matches(), "Unsupported TOML syntax at " + location + ": " + line);
            String value = assignment.group(2).strip();
            Matcher string = STRING.matcher(value);
            if (string.matches()) value = string.group(1);
            else require(BARE_SCALAR.matcher(value).matches(), "Unsupported TOML value at " + location + ": " + value);
            require(values.size() < MAX_METADATA_KEYS, "More than " + MAX_METADATA_KEYS + " keys in " + file + ".");
            require(values.put(table + assignment.group(1), value) == null, "Duplicate key '" + table + assignment.group(1) + "' at " + location + ".");
        }
        return values;
    }

    private static byte[] boundedBytes(Path file, int maxBytes) throws IOException {
        require(Files.size(file) <= maxBytes, "Pack file exceeds the " + maxBytes + " byte limit: " + file);
        try (InputStream input = Files.newInputStream(file)) {
            byte[] bytes = input.readNBytes(maxBytes + 1);
            require(bytes.length <= maxBytes, "Pack file exceeds the " + maxBytes + " byte limit: " + file);
            return bytes;
        }
    }

    private static String digest(String format, Path file, int maxBytes) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance(format.equals("sha256") ? "SHA-256" : "SHA-512");
            return HexFormat.of().formatHex(digest.digest(boundedBytes(file, maxBytes)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static String normalizedHash(String format, String value, Path source) {
        int length = switch (format) {
            case "sha256" -> 64;
            case "sha512" -> 128;
            default -> throw new IllegalArgumentException("Unsupported pack hash format '" + format + "' in " + source + ".");
        };
        String normalized = value.toLowerCase(Locale.ROOT);
        require(normalized.length() == length && normalized.matches("[0-9a-f]+"), "Invalid " + format + " hash in " + source + ": " + value);
        return normalized;
    }

    private static String required(Map<String, String> values, String key, Path source) {
        String value = values.get(key);
        require(value != null && !value.isEmpty(), "Missing '" + key + "' in " + source + ".");
        return value;
    }

    private static String quotedValue(String line) {
        int first = line.indexOf('"');
        int last = line.lastIndexOf('"');
        return first >= 0 && last > first ? line.substring(first + 1, last) : null;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
