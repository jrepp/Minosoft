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

import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Source-format preparation edge. Artifacts/catalogs stay out of source; publication is immutable and atomic. */
final class ExternalPackPreparation {
    private static final int MAX_REGISTRY_BYTES = 32 * 1024 * 1024;
    private static final int MAX_VIEW_FILES = 2 * PackwizManifest.MAX_MODS + 16;
    private static final long MAX_VIEW_BYTES = 4L * 1024 * 1024 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    static {
        JSON.getFactory().setStreamReadConstraints(StreamReadConstraints.builder()
            .maxNestingDepth(32).maxStringLength(65_536).maxNumberLength(128).build());
    }
    @FunctionalInterface interface Resolver { Path resolve(Path metadata, String kind) throws Exception; }
    @FunctionalInterface interface Fingerprint { String get() throws Exception; }
    record Prepared(Path view, Path instance, Path assets) {}
    private ExternalPackPreparation() {}

    static Prepared prepare(Path definition, Path store, String trajectory, String minecraft,
                            Fingerprint fingerprint, Resolver resolver) throws Exception {
        Path descriptor = definition.resolve("external-modpack.json");
        if (!Files.exists(descriptor)) return null;
        require(!Files.exists(definition.resolve("fabric.mod.json")), "Ambiguous Fabric and external pack descriptors");
        require(trajectory.matches("[A-Za-z0-9][A-Za-z0-9._-]*"), "Invalid trajectory identity");
        String name = definition.getFileName().toString();
        PackwizManifest.Pack pack = PackwizManifest.readPack(definition.getParent(), name);
        require(pack.loader().equals("neoforge"), "External preparation currently supports a NeoForge loader pin");
        require(pack.minecraft().equals(minecraft), "Pack Minecraft version differs from the launcher");
        validateIndex(definition, pack);
        JsonNode manifest = json(descriptor, PackwizManifest.MAX_METADATA_BYTES);
        require(manifest.isObject() && manifest.path("schema").isIntegralNumber() && manifest.path("schema").canConvertToInt() && manifest.path("schema").intValue() == 1
            && manifest.path("format").asText().equals("neoforge"), "Unsupported external pack descriptor");
        require(manifest.path("id").asText().matches("[a-z][a-z0-9_-]{1,63}"), "Invalid external pack id");
        String registryHash = manifest.path("registrySha256").asText();
        require(registryHash.matches("[a-f0-9]{64}"), "Invalid authoritative registry hash");
        Path registryMetadata = definition.resolve("registry-snapshot.pw.toml");
        Map<String, String> registryPin = PackwizManifest.readTables(registryMetadata);
        require("sha256".equals(registryPin.get("download.hash-format")) && registryHash.equals(registryPin.get("download.hash"))
            && "registry-snapshot.json".equals(registryPin.get("filename"))
            && Set.of("client", "both").contains(registryPin.getOrDefault("side", "")), "Registry artifact pin disagrees with the external descriptor");
        Path registry = resolver.resolve(registryMetadata, "registry snapshot");
        require(registry != null && sha256(registry, MAX_REGISTRY_BYTES).equals(registryHash), "Registry artifact hash mismatch");
        Path loaderAssets = null;
        String loaderHash = manifest.path("loaderAssetsSha256").asText("");
        boolean loaderPin = Files.exists(definition.resolve("loader-assets.pw.toml"));
        require(loaderPin == manifest.has("loaderAssetsSha256"), "Loader asset descriptor and pin must be declared together");
        if (loaderPin) {
            require(loaderHash.matches("[a-f0-9]{64}") && pack.loaderVersion().matches("[0-9]+[.][0-9]+[.][0-9]+"), "Invalid loader asset identity");
            Path pin = definition.resolve("loader-assets.pw.toml");
            Map<String, String> values = PackwizManifest.readTables(pin);
            require("sha256".equals(values.get("download.hash-format")) && loaderHash.equals(values.get("download.hash"))
                && ("neoforge-" + pack.loaderVersion() + "-universal.jar").equals(values.get("filename"))
                && Set.of("client", "both").contains(values.getOrDefault("side", "")), "Loader asset pin disagrees with descriptor");
            loaderAssets = resolver.resolve(pin, "loader assets");
            require(loaderAssets != null && sha256(loaderAssets, 32 * 1024 * 1024).equals(loaderHash), "Loader asset artifact hash mismatch");
        }
        JsonNode catalog = json(registry, MAX_REGISTRY_BYTES);
        require(catalog.path("schema").isIntegralNumber() && catalog.path("schema").canConvertToInt() && catalog.path("schema").intValue() == 1
            && catalog.path("minecraft").asText().equals(pack.minecraft()) && catalog.path("loader").asText().equals(pack.loader())
            && catalog.path("loaderVersion").asText().equals(pack.loaderVersion()), "Registry catalog does not describe the pinned server environment");
        String identity = fingerprint.get();
        require(identity.matches("[a-f0-9]{64}"), "Invalid prepared-pack fingerprint");
        Path views = store.resolve("packs").resolve(name);
        Files.createDirectories(views);
        Path view = views.resolve(identity);
        Path candidate = Files.createTempDirectory(views, "." + identity + ".candidate-");
        try {
            Path metadata = candidate.resolve("metadata");
            Files.createDirectories(metadata);
            Files.createDirectories(candidate.resolve("mods"));
            for (String file : List.of("pack.toml", "index.toml", "external-modpack.json", "registry-snapshot.pw.toml", "ladder.tsv")) {
                Files.copy(definition.resolve(file), metadata.resolve(file));
            }
            Files.copy(registry, metadata.resolve("registry-snapshot.json"));
            if (loaderAssets != null) {
                Files.createDirectories(candidate.resolve("loader"));
                Path stagedLoader = candidate.resolve("loader/neoforge-" + pack.loaderVersion() + "-universal.jar");
                Files.copy(loaderAssets, stagedLoader);
                require(sha256(stagedLoader, 32 * 1024 * 1024).equals(loaderHash), "Staged loader asset hash mismatch");
                Files.copy(definition.resolve("loader-assets.pw.toml"), metadata.resolve("loader-assets.pw.toml"));
            }
            int mods = 0;
            long bytes = Math.addExact(Files.size(registry), loaderAssets == null ? 0 : Files.size(loaderAssets));
            for (PackwizManifest.Artifact artifact : pack.mods().values()) {
                if (!artifact.inClientView()) continue;
                require(artifact.filename().endsWith(".jar"), "A mod artifact must be a JAR");
                Path pin = definition.resolve("mods").resolve(artifact.key() + ".pw.toml");
                Path source = resolver.resolve(pin, "mod");
                require(source != null, "Missing client mod artifact");
                bytes = Math.addExact(bytes, Files.size(source));
                require(bytes <= MAX_VIEW_BYTES, "External pack exceeds the four GiB staging budget");
                Path target = candidate.resolve("mods").resolve(artifact.filename());
                require(!Files.exists(target), "Duplicate staged mod filename");
                try { Files.createLink(target, source); }
                catch (IOException | UnsupportedOperationException ignored) { Files.copy(source, target); }
                require(hash(target, artifact.hashFormat(), MAX_VIEW_BYTES).equals(artifact.hash()), "Staged mod artifact hash mismatch");
                Files.copy(pin, metadata.resolve(pin.getFileName()));
                mods++;
            }
            require(mods > 0, "The external pack has no client-side mods");
            tree(candidate);
            require(pack.equals(PackwizManifest.readPack(definition.getParent(), name)), "Pack metadata changed while preparing the candidate");
            validateIndex(definition, pack);
            require(identity.equals(fingerprint.get()), "Pack definition changed while preparing the candidate");
            publish(candidate, view);
        } catch (Throwable error) {
            try { deleteTree(candidate); }
            catch (Throwable cleanup) { error.addSuppressed(cleanup); }
            throw error;
        }
        deleteTree(candidate);
        Path instance = store.resolve("trajectories").resolve(trajectory).resolve(name);
        Path assets = store.resolve("shared/assets");
        Files.createDirectories(instance.resolve("home"));
        Files.createDirectories(instance.resolve("profiles"));
        Files.createDirectories(assets);
        System.out.printf("Prepared %s pack %s (Minecraft %s, loader %s).%n  immutable view: %s%n  trajectory: %s%n",
            pack.loader(), name, pack.minecraft(), pack.loaderVersion(), view, instance);
        return new Prepared(view, instance, assets);
    }

    private static void validateIndex(Path definition, PackwizManifest.Pack pack) throws Exception {
        List<PackwizManifest.IndexEntry> entries = PackwizManifest.readIndex(definition.resolve("index.toml"), IllegalArgumentException::new);
        require(entries.size() <= PackwizManifest.MAX_MODS + 5, "Too many external definition files");
        Set<String> fixed = Set.of("external-modpack.json", "registry-snapshot.pw.toml", "ladder.tsv");
        var seen = new java.util.HashSet<String>();
        for (PackwizManifest.IndexEntry entry : entries) {
            String relative = entry.file();
            require(fixed.contains(relative) || relative.equals("loader-assets.pw.toml") || relative.matches("mods/[A-Za-z0-9][A-Za-z0-9._-]*\\.pw\\.toml"),
                "Unsupported external pack index entry: " + relative);
            require(seen.add(relative), "Duplicate external pack index path");
            Path file = definition.resolve(relative);
            require(!Files.isSymbolicLink(file) && file.toRealPath().startsWith(definition.toRealPath()), "External definition escapes its root");
            require(hash(file, pack.indexHashFormat(), PackwizManifest.MAX_METADATA_BYTES).equals(entry.hash()), "External definition index hash mismatch: " + relative);
        }
        require(seen.containsAll(fixed), "External definition index is missing a required descriptor");
        require(seen.contains("loader-assets.pw.toml") == Files.exists(definition.resolve("loader-assets.pw.toml")),
            "Loader asset metadata must be indexed");
    }

    private static JsonNode json(Path file, int maximum) throws IOException {
        require(Files.size(file) <= maximum, "External JSON exceeds its byte budget");
        try (var input = Files.newInputStream(file)) {
            byte[] bytes = input.readNBytes(maximum + 1);
            require(bytes.length <= maximum, "External JSON exceeds its byte budget");
            JsonNode node = JSON.readTree(bytes);
            require(node != null, "Empty external JSON");
            return node;
        }
    }

    private static void publish(Path candidate, Path view) throws Exception {
        if (Files.exists(view)) {
            require(tree(candidate).equals(tree(view)), "Existing immutable pack view differs from its definition");
            return;
        }
        try {
            try { Files.move(candidate, view, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(candidate, view); }
        } catch (FileAlreadyExistsException ignored) {
            require(tree(candidate).equals(tree(view)), "Concurrent immutable pack view differs from its definition");
        }
    }

    private static Map<String, String> tree(Path root) throws Exception {
        require(!Files.isSymbolicLink(root), "Immutable pack view must not be a symlink");
        Map<String, String> hashes = new LinkedHashMap<>();
        long bytes = 0;
        try (var stream = Files.walk(root)) {
            List<Path> paths = stream.limit(MAX_VIEW_FILES + 1L).sorted().toList();
            require(paths.size() <= MAX_VIEW_FILES, "Immutable pack view exceeds its file budget");
            for (Path path : paths) {
                require(!Files.isSymbolicLink(path), "Immutable pack view contains a symlink");
                if (Files.isDirectory(path)) continue;
                require(Files.isRegularFile(path), "Unsupported immutable pack entry");
                bytes = Math.addExact(bytes, Files.size(path));
                require(bytes <= MAX_VIEW_BYTES, "Immutable pack view exceeds its byte budget");
                hashes.put(root.relativize(path).toString().replace('\\', '/'), sha256(path, MAX_VIEW_BYTES));
            }
        }
        return hashes;
    }

    private static String sha256(Path file, long maximum) throws Exception { return hash(file, "sha256", maximum); }
    private static String hash(Path file, String format, long maximum) throws Exception {
        require(Files.size(file) <= maximum, "External file exceeds its byte budget");
        MessageDigest digest = MessageDigest.getInstance(switch (format) {
            case "sha256" -> "SHA-256";
            case "sha512" -> "SHA-512";
            default -> throw new IllegalArgumentException("Unsupported external hash format");
        });
        try (var input = Files.newInputStream(file)) {
            byte[] buffer = new byte[65_536];
            long total = 0;
            for (int count; (count = input.read(buffer)) != -1;) {
                total = Math.addExact(total, count);
                require(total <= maximum, "External file exceeds its byte budget");
                digest.update(buffer, 0, count);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var stream = Files.walk(root)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
