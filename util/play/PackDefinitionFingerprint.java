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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** Definition fingerprinting preserves Fabric identities and includes external-format pins. */
final class PackDefinitionFingerprint {
    @FunctionalInterface interface Hasher { String hash(Path file) throws Exception; }
    private PackDefinitionFingerprint() {}
    static String compute(Path packDirectory, Hasher hasher) throws Exception {
        List<Path> files = new ArrayList<>(List.of(
            packDirectory.resolve("pack.toml"),
            packDirectory.resolve("index.toml"),
            packDirectory.resolve("fabric.mod.json"),
            packDirectory.resolve("ladder.tsv"),
            packDirectory.resolve("external-modpack.json"),
            packDirectory.resolve("registry-snapshot.pw.toml"),
            packDirectory.resolve("loader-assets.pw.toml")
        ));
        Path mods = packDirectory.resolve("mods");
        if (Files.isDirectory(mods)) {
            try (var entries = Files.list(mods)) {
                entries.filter(path -> path.getFileName().toString().endsWith(".pw.toml")).sorted().forEach(files::add);
            }
        }
        Path resourcePacks = packDirectory.resolve("resourcepacks");
        if (Files.isDirectory(resourcePacks)) {
            try (var entries = Files.list(resourcePacks)) {
                entries.filter(path -> path.getFileName().toString().endsWith(".pw.toml")).sorted().forEach(files::add);
            }
        }
        Path shaderPacks = packDirectory.resolve("shaderpacks");
        if (Files.isDirectory(shaderPacks)) {
            try (var entries = Files.list(shaderPacks)) {
                entries.filter(path -> path.getFileName().toString().endsWith(".pw.toml")).sorted().forEach(files::add);
            }
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (Path file : files) {
            if (!Files.isRegularFile(file)) continue;
            String relative = packDirectory.relativize(file).toString().replace('\\', '/');
            String line = hasher.hash(file) + "  " + relative + "\n";
            digest.update(line.getBytes(StandardCharsets.UTF_8));
        }
        return HexFormat.of().formatHex(digest.digest());
    }

}
