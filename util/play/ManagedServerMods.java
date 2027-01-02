/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Stopped-server publication: stage first, retain unmanaged files, restore the previous set on failure. */
final class ManagedServerMods {
    private static final int MAX_LEDGER_BYTES = 256 * 1024;
    private static final long MAX_MOD_BYTES = 1024L * 1024 * 1024;
    record Artifact(Path source, String hashFormat, String hash) {}
    @FunctionalInterface interface Commit { void replace(Path candidate, Path ledger) throws IOException; }
    private ManagedServerMods() {}

    static void publish(Path server, Map<String, Artifact> artifacts) throws Exception {
        publish(server, artifacts, (candidate, ledger) -> Files.move(candidate, ledger, StandardCopyOption.REPLACE_EXISTING));
    }

    static void publish(Path server, Map<String, Artifact> artifacts, Commit commit) throws Exception {
        Path mods = server.resolve("mods");
        Path ledger = server.resolve(".minosoft-managed-mods");
        Set<String> previous = previous(ledger);
        require(artifacts.size() <= PackwizManifest.MAX_MODS, "Too many managed server mods");
        Set<String> touched = new HashSet<>(previous);
        touched.addAll(artifacts.keySet());
        long previousBytes = 0;
        for (String name : touched) {
            safeName(name);
            Path target = mods.resolve(name);
            require(!Files.exists(target, LinkOption.NOFOLLOW_LINKS) || Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS),
                "Managed server mod target is not a regular file: " + name);
            require(previous.contains(name) || !Files.exists(target), "Refusing to overwrite unmanaged server mod: " + name);
            if (Files.isRegularFile(target)) {
                require(Files.size(target) <= MAX_MOD_BYTES, "Previous server mod exceeds one GiB: " + name);
                previousBytes = Math.addExact(previousBytes, Files.size(target));
                require(previousBytes <= 4 * MAX_MOD_BYTES, "Previous server mods exceed four GiB");
            }
        }
        Files.createDirectories(mods);
        Path candidate = Files.createTempDirectory(server, ".minosoft-mods-");
        boolean retainBackup = false;
        Throwable failure = null;
        try {
            Path staged = Files.createDirectory(candidate.resolve("next"));
            Path backup = Files.createDirectory(candidate.resolve("previous"));
            long candidateBytes = 0;
            for (var entry : artifacts.entrySet()) {
                Artifact artifact = entry.getValue();
                candidateBytes = Math.addExact(candidateBytes, Files.size(artifact.source()));
                require(candidateBytes <= 4 * MAX_MOD_BYTES, "Candidate server mods exceed four GiB");
                require(artifact.hash().equals(hash(artifact.source(), artifact.hashFormat(), MAX_MOD_BYTES)), "Server mod changed before staging: " + entry.getKey());
                Path target = staged.resolve(entry.getKey());
                Files.copy(artifact.source(), target);
                require(artifact.hash().equals(hash(target, artifact.hashFormat(), MAX_MOD_BYTES)), "Staged server mod changed: " + entry.getKey());
            }
            for (String name : previous) {
                if (Files.isRegularFile(mods.resolve(name))) Files.copy(mods.resolve(name), backup.resolve(name));
            }
            Path oldLedger = candidate.resolve("old-ledger");
            if (Files.exists(ledger)) Files.copy(ledger, oldLedger);
            Path nextLedger = candidate.resolve("ledger");
            Files.write(nextLedger, artifacts.keySet().stream().sorted().toList(), StandardCharsets.UTF_8);
            try {
                for (String name : previous) Files.deleteIfExists(mods.resolve(name));
                for (String name : artifacts.keySet()) Files.copy(staged.resolve(name), mods.resolve(name));
                commit.replace(nextLedger, ledger);
            } catch (Exception error) {
                for (String name : touched) {
                    try {
                        Path old = backup.resolve(name);
                        if (Files.isRegularFile(old)) Files.copy(old, mods.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                        else Files.deleteIfExists(mods.resolve(name));
                    } catch (Exception rollback) {
                        retainBackup = true;
                        error.addSuppressed(rollback);
                    }
                }
                try {
                    if (Files.isRegularFile(oldLedger)) Files.copy(oldLedger, ledger, StandardCopyOption.REPLACE_EXISTING);
                    else Files.deleteIfExists(ledger);
                } catch (Exception rollback) {
                    retainBackup = true;
                    error.addSuppressed(rollback);
                }
                if (retainBackup) error.addSuppressed(new IOException("Server mod recovery files retained at " + candidate));
                throw error;
            }
        } catch (Throwable error) {
            failure = error;
            throw error;
        } finally {
            if (!retainBackup) {
                try (var paths = Files.walk(candidate)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
                } catch (Exception cleanup) {
                    if (failure == null) throw cleanup;
                    failure.addSuppressed(cleanup);
                }
            }
        }
    }

    private static Set<String> previous(Path ledger) throws IOException {
        if (!Files.exists(ledger)) return Set.of();
        require(Files.isRegularFile(ledger, LinkOption.NOFOLLOW_LINKS) && Files.size(ledger) <= MAX_LEDGER_BYTES,
            "Invalid managed server mod ledger");
        List<String> lines = new ArrayList<>(Files.readAllLines(ledger, StandardCharsets.UTF_8));
        require(lines.size() <= PackwizManifest.MAX_MODS, "Too many previous managed server mods");
        Set<String> names = new HashSet<>();
        for (String name : lines) {
            safeName(name);
            require(names.add(name), "Duplicate managed server mod filename: " + name);
        }
        return Set.copyOf(names);
    }

    private static void safeName(String name) {
        require(name.matches("[A-Za-z0-9][A-Za-z0-9._+-]{0,239}\\.jar"), "Unsafe managed server mod filename: " + name);
    }

    static String hash(Path path, String format, long limit) throws Exception {
        require(Files.size(path) <= limit, "Server artifact exceeds its byte budget: " + path);
        String algorithm = switch (format) {
            case "sha256" -> "SHA-256";
            case "sha512" -> "SHA-512";
            case "sha1" -> "SHA-1";
            default -> throw new IllegalArgumentException("Unsupported server artifact hash: " + format);
        };
        MessageDigest digest = MessageDigest.getInstance(algorithm);
        try (var input = Files.newInputStream(path)) {
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            for (int count; (count = input.read(buffer)) != -1;) {
                total = Math.addExact(total, count);
                require(total <= limit, "Server artifact grew beyond its byte budget: " + path);
                digest.update(buffer, 0, count);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
