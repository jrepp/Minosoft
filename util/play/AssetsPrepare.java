/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Offline asset-store provisioning for Minosoft (--no-eros).
 *
 * Downloads a Minecraft version's client jar + asset index + indexed objects
 * once from Mojang and writes them into Minosoft's store layout
 * (<assets>/{game,sounds}/<sha256[0..2]>/<sha256>, zstd-compressed), using
 * Minosoft's exact jar-assets tar format (sorted, generalized ustar headers,
 * minified JSONs) so JarAssetsManager accepts the bytes without hand synthesis.
 *
 * Self-contained: JDK + Jackson + the `zstd` CLI (no Minosoft module deps).
 *
 * Usage:
 *   AssetsPrepare --version 1.20.4 --assets <dir> [--index]
 */
public final class AssetsPrepare {
    private static final String MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(30))
        .build();
    private static final String[] JAR_ASSET_PREFIXES = {
        "blockstates/", "font/", "lang/", "models/", "particles/", "texts/", "textures/", "recipes/",
    };

    /** play.sh entry: `assets prepare --version MC --assets DIR [--index]`. */
    public static void run(List<String> args) {
        try {
            if (args.isEmpty() || !"prepare".equals(args.get(0))) {
                throw new IllegalArgumentException("Usage: ./play.sh assets prepare --version MC --assets DIR [--index]");
            }
            main(args.subList(1, args.size()).toArray(String[]::new));
        } catch (Exception error) {
            throw new RuntimeException(error.getMessage(), error);
        }
    }

    public static void main(String[] args) throws Exception {
        String version = null;
        Path assets = null;
        boolean withIndex = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--version" -> version = args[++i];
                case "--assets" -> assets = Path.of(args[++i]);
                case "--index" -> withIndex = true;
                default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
        }
        if (version == null || assets == null) {
            System.err.println("Usage: AssetsPrepare --version <mc> --assets <dir> [--index]");
            System.exit(2);
        }
        Files.createDirectories(assets.resolve("game"));

        JsonNode versionDoc = findVersion(version);
        JsonNode clientDownload = versionDoc.path("downloads").path("client");
        String clientUrl = clientDownload.path("url").asText();
        String clientSha1 = clientDownload.path("sha1").asText();
        if (clientUrl.isEmpty()) throw new IllegalStateException("No client download for " + version);

        byte[] clientJar = httpGet(clientUrl);
        String gotSha1 = sha1Hex(clientJar);
        if (!clientSha1.isEmpty() && !gotSha1.equals(clientSha1)) {
            throw new IllegalStateException("Client jar SHA-1 mismatch: got " + gotSha1 + ", want " + clientSha1);
        }
        // Minosoft pins the client jar and the index by Mojang's SHA-1.
        String storedClientHash = gotSha1;
        storeZstdNamed(assets, "game", storedClientHash, clientJar);
        System.out.println("client jar: sha1=" + storedClientHash + " (" + clientJar.length + " bytes)");

        byte[] tar = buildJarAssetsTar(clientJar);
        String jarAssetsHash = storeZstd(assets, "game", tar);
        System.out.println("jar assets: sha256=" + jarAssetsHash + " (" + tar.length + " bytes)");

        String indexHash = null;
        int objectCount = 0;
        if (withIndex) {
            JsonNode indexMeta = versionDoc.path("assetIndex");
            String indexUrl = indexMeta.path("url").asText();
            String indexSha1 = indexMeta.path("sha1").asText();
            byte[] indexBytes = httpGet(indexUrl);
            indexHash = sha1Hex(indexBytes);
            if (!indexSha1.isEmpty() && !indexHash.equals(indexSha1)) {
                throw new IllegalStateException("Asset index SHA-1 mismatch");
            }
            storeZstdNamed(assets, "game", indexHash, indexBytes);
            JsonNode objects = JSON.readTree(indexBytes).path("objects");
            Map<String, String> seen = new LinkedHashMap<>();
            for (var entry : objects.properties()) {
                JsonNode obj = entry.getValue();
                String objHash = obj.path("hash").asText();
                if (objHash.isEmpty() || seen.containsKey(objHash)) continue;
                seen.put(objHash, entry.getKey());
                // Minosoft stores indexed objects under their SHA-1 hash name
                // (FileAssetsUtil reads them by the index's hash field directly).
                String name = entry.getKey();
                String type = name.equals("minecraft/sounds.json") || name.startsWith("minecraft/sounds/") ? "sounds" : "game";
                Path dest = objectPath(assets, type, objHash);
                if (Files.exists(dest)) continue;
                byte[] data = httpGet("https://resources.download.minecraft.net/" + objHash.substring(0, 2) + "/" + objHash);
                if (!sha1Hex(data).equals(objHash)) {
                    throw new IllegalStateException("Object SHA-1 mismatch for " + objHash);
                }
                storeZstdNamed(assets, type, objHash, data);
                objectCount++;
            }
            System.out.println("asset index: sha1=" + indexHash + " (" + objectCount + " objects fetched)");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", version);
        out.put("assets", assets.toString());
        out.put("client_jar_hash", storedClientHash);
        out.put("jar_assets_hash", jarAssetsHash);
        out.put("jar_assets_tar_bytes", tar.length);
        if (indexHash != null) {
            out.put("index_hash", indexHash);
            out.put("indexed_objects_fetched", objectCount);
        }
        System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
    }

    private static JsonNode findVersion(String version) throws Exception {
        byte[] manifest = httpGet(MANIFEST_URL);
        for (JsonNode entry : JSON.readTree(manifest).path("versions")) {
            if (version.equals(entry.path("id").asText())) {
                return JSON.readTree(httpGet(entry.path("url").asText()));
            }
        }
        throw new IllegalArgumentException("Unknown Minecraft version: " + version);
    }

    private static byte[] buildJarAssetsTar(byte[] clientJar) throws IOException {
        Map<String, byte[]> map = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(clientJar))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String name = e.getName();
                if (!name.startsWith("assets/minecraft/")) continue;
                String cut = name.substring("assets/minecraft/".length());
                boolean required = false;
                for (String prefix : JAR_ASSET_PREFIXES) {
                    if (cut.startsWith(prefix)) { required = true; break; }
                }
                if (!required) continue;
                byte[] data = zip.readAllBytes();
                if (cut.endsWith(".json")) {
                    String min = JSON.readTree(data).toString();
                    // Jackson renders 1e-7 as 1.0E-7; Minosoft's JarAssetsManager minifier
                    // used Jackson 2.18 default (Double.toString inside node) — match pins.
                    data = min.getBytes(StandardCharsets.UTF_8);
                }
                map.put(cut, data);
            }
        }
        // Minosoft's JarAssetsManager iterates the client jar's zip entries in
        // archive order (LinkedHashMap preserves it) — do not sort.
        ByteArrayOutputStream out = new ByteArrayOutputStream(12_000_000);
        for (Map.Entry<String, byte[]> entry : map.entrySet()) {
            String filename = "assets/minecraft/" + entry.getKey();
            byte[] data = entry.getValue();
            writeUstar(out, filename, data);
        }
        // tar end-of-archive: two 512-byte zero blocks
        out.write(new byte[1024]);
        return out.toByteArray();
    }

    /** jtar TarHeader/TarEntry layout (verified byte-for-byte against jtar 2.3):
     *  space-padded octals for mode/uid/gid/mtime/dev fields, NUL-terminated
     *  octal size, NUL-terminated checksum + space, ustar\0\0\0 magic. */
    private static void writeUstar(ByteArrayOutputStream out, String name, byte[] data) throws IOException {
        byte[] header = new byte[512];
        byte[] nameBytes = name.getBytes(StandardCharsets.US_ASCII);
        byte[] prefix = new byte[0];
        if (nameBytes.length > 100) {
            int split = name.lastIndexOf('/', 155);
            if (split > 0) {
                prefix = name.substring(0, split).getBytes(StandardCharsets.US_ASCII);
                nameBytes = name.substring(split + 1).getBytes(StandardCharsets.US_ASCII);
            }
        }
        put(header, 0, nameBytes, 100);
        putJtarOctal(header, 100, 777, 8);            // mode (jtar stores decimal 777 -> octal 1411)
        putJtarOctal(header, 108, 0, 8);               // uid (generalized)
        putJtarOctal(header, 116, 0, 8);               // gid
        putJtarSize(header, 124, data.length, 12);     // size
        putJtarSize(header, 136, 0, 12);               // mtime (generalized, trailing space)
        for (int i = 148; i < 156; i++) header[i] = ' ';
        header[156] = '0';                             // regular file
        header[257] = 'u'; header[258] = 's'; header[259] = 't';
        header[260] = 'a'; header[261] = 'r';          // ustar\0\0\0
        put(header, 265, "nobody".getBytes(StandardCharsets.US_ASCII), 32);
        put(header, 297, "nobody".getBytes(StandardCharsets.US_ASCII), 32);
        putJtarOctal(header, 329, 0, 8);               // devmajor
        putJtarOctal(header, 337, 0, 8);               // devminor
        put(header, 345, prefix, 155);
        int sum = 0;
        for (byte b : header) sum += b & 0xFF;
        putJtarChecksum(header, 148, sum);
        out.write(header);
        out.write(data);
        int pad = (512 - (data.length % 512)) % 512;
        if (pad > 0) out.write(new byte[pad]);
    }

    private static void put(byte[] dst, int off, byte[] src, int len) {
        int n = Math.min(src.length, len);
        System.arraycopy(src, 0, dst, off, n);
    }

/** jtar Octal: space-padded digits + NUL + trailing space (total width). */
    private static void putJtarOctal(byte[] dst, int off, long value, int width) {
        String s = Long.toOctalString(value);
        int lead = width - s.length() - 2;
        for (int i = 0; i < lead; i++) dst[off + i] = ' ';
        for (int i = 0; i < s.length(); i++) dst[off + lead + i] = (byte) s.charAt(i);
        dst[off + width - 2] = ' ';
        dst[off + width - 1] = 0;
    }

    /** jtar size: space-padded digits + NUL (no trailing space). */
    private static void putJtarSize(byte[] dst, int off, long value, int width) {
        String s = Long.toOctalString(value);
        int lead = width - s.length() - 1;
        for (int i = 0; i < lead; i++) dst[off + i] = ' ';
        for (int i = 0; i < s.length(); i++) dst[off + lead + i] = (byte) s.charAt(i);
        dst[off + width - 1] = ' ';
    }

    /** jtar checksum: 6-wide space-padded octal + NUL + space. */
    private static void putJtarChecksum(byte[] dst, int off, long value) {
        String s = Long.toOctalString(value);
        int lead = 6 - s.length();
        for (int i = 0; i < lead; i++) dst[off + i] = ' ';
        for (int i = 0; i < s.length(); i++) dst[off + lead + i] = (byte) s.charAt(i);
        dst[off + 6] = 0;
        dst[off + 7] = ' ';
    }

    private static String storeZstd(Path assets, String type, byte[] data) throws Exception {
        String hash = sha256Hex(data);
        storeZstdNamed(assets, type, hash, data);
        return hash;
    }

    private static void storeZstdNamed(Path assets, String type, String hash, byte[] data) throws Exception {
        Path dest = objectPath(assets, type, hash);
        if (Files.exists(dest)) return;
        Files.createDirectories(dest.getParent());
        Path tmpIn = Files.createTempFile("minosoft-asset-", ".raw");
        Path tmpOut = Files.createTempFile("minosoft-asset-", ".zst");
        try {
            Files.write(tmpIn, data);
            Process p = new ProcessBuilder("zstd", "-f", "-q", "-19", tmpIn.toString(), "-o", tmpOut.toString())
                .redirectErrorStream(true).start();
            String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (p.waitFor() != 0) throw new IOException("zstd failed: " + output);
            Files.move(tmpOut, dest, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmpIn);
            Files.deleteIfExists(tmpOut);
        }
    }

    private static Path objectPath(Path assets, String type, String hash) {
        return assets.resolve(type).resolve(hash.substring(0, 2)).resolve(hash);
    }

    private static byte[] httpGet(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(120)).GET().build();
        HttpResponse<byte[]> response = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " for " + url);
        }
        return response.body();
    }

    private static String sha1Hex(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
    }

    private static String sha256Hex(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private AssetsPrepare() {}
}
