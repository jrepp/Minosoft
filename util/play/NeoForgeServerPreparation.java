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
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Loader-owned provisioning edge; the client still receives normalized native content. */
final class NeoForgeServerPreparation {
    private record Release(String minecraft, String loader, String installerSha256) {
        String installerName() {
            return "neoforge-" + loader + "-installer.jar";
        }

        String libraryPath() {
            return "net/neoforged/neoforge/" + loader + "/";
        }
    }

    private static final List<Release> RELEASES = List.of(
        new Release("1.20.4", "20.4.253", "8f1413379067059acc0151444b17536cfad97756d99fc70e45587bf229c986fa"),
        new Release("1.21.1", "21.1.200", "3c4c909f6f6340ad77939d75e85d0e46323ea4bf1a8acdd7c85bfc0862c3492a")
    );
    private static final long MAX_MOD_BYTES = 1024L * 1024 * 1024;
    private static final long MAX_PACK_BYTES = 4 * MAX_MOD_BYTES;
    private static final int MAX_ARGUMENT_BYTES = 256 * 1024;
    private static final String INSTALL_RECEIPT = ".minosoft-neoforge-installer.sha256";

    @FunctionalInterface interface Downloader { void download(URI source, Path destination) throws Exception; }
    @FunctionalInterface interface Runner { void run(List<String> command, Path directory) throws Exception; }
    @FunctionalInterface interface Resolver { Path resolve(Path metadata, String kind) throws Exception; }

    private NeoForgeServerPreparation() {}

    static List<String> prepare(Path server, Path definitions, String name, String minecraft, Path store, Path java,
                                Downloader download, Runner runner, Resolver resolver) throws Exception {
        PackwizManifest.Pack pack = PackwizManifest.readPack(definitions, name);
        require(pack.loader().equals("neoforge"), "The selected server pack must declare NeoForge");
        require(minecraft.equals(pack.minecraft()), "The selected NeoForge server pack must target Minecraft " + minecraft);
        Release release = RELEASES.stream().filter(pin -> pin.minecraft().equals(minecraft) && pin.loader().equals(pack.neoforge()))
            .findFirst().orElseThrow(() -> new IllegalArgumentException(
                "Unsupported managed NeoForge server pair: Minecraft " + minecraft + " / NeoForge " + pack.neoforge()));
        Map<String, ManagedServerMods.Artifact> mods = resolveMods(definitions.resolve(name), pack, resolver);
        require(pack.equals(PackwizManifest.readPack(definitions, name)), "Server pack changed during artifact resolution");
        Files.createDirectories(server);
        Path arguments = argumentFile(server, release);
        Path receipt = server.resolve(INSTALL_RECEIPT);
        if (!Files.isRegularFile(receipt) || Files.size(receipt) > 128
            || !Files.readString(receipt).trim().equals(release.installerSha256()) || !Files.isRegularFile(arguments)) {
            Path installer = installer(store, download, release);
            runner.run(List.of(java.toString(), "-jar", installer.toString(), "--installServer"), server);
            validateArguments(arguments, release);
            Files.writeString(receipt, release.installerSha256() + "\n", StandardCharsets.US_ASCII);
        }
        validateArguments(arguments, release);
        require(pack.equals(PackwizManifest.readPack(definitions, name)), "Server pack changed during loader installation");
        ManagedServerMods.publish(server, mods);
        System.out.printf("Prepared NeoForge %s server with %d managed mod(s).%n", release.loader(), mods.size());
        return List.of("@" + arguments.toAbsolutePath().normalize());
    }

    private static Map<String, ManagedServerMods.Artifact> resolveMods(Path definition, PackwizManifest.Pack pack, Resolver resolver) throws Exception {
        Map<String, ManagedServerMods.Artifact> mods = new LinkedHashMap<>();
        long total = 0;
        for (PackwizManifest.Artifact artifact : pack.mods().values()) {
            if (!artifact.inServerView()) continue;
            Path source = resolver.resolve(definition.resolve("mods/" + artifact.key() + ".pw.toml"), "server mod");
            require(source != null && Files.isRegularFile(source), "Missing server mod: " + artifact.filename());
            require(ManagedServerMods.hash(source, artifact.hashFormat(), MAX_MOD_BYTES).equals(artifact.hash()), "Server mod hash mismatch: " + artifact.filename());
            total = Math.addExact(total, Files.size(source));
            require(total <= MAX_PACK_BYTES, "Server mods exceed the four GiB budget");
            require(!mods.containsKey(artifact.filename()), "Duplicate server mod filename: " + artifact.filename());
            mods.put(artifact.filename(), new ManagedServerMods.Artifact(source, artifact.hashFormat(), artifact.hash()));
        }
        require(!mods.isEmpty(), "The selected NeoForge pack has no server-side mods");
        return mods;
    }

    private static Path installer(Path store, Downloader download, Release release) throws Exception {
        String filename = release.installerName();
        Path target = store.resolve("artifacts/sha256").resolve(release.installerSha256()).resolve(filename);
        if (!Files.isRegularFile(target)) {
            Files.createDirectories(target.getParent());
            Path candidate = target.resolveSibling("." + filename + ".part." + UUID.randomUUID());
            try {
                URI source = URI.create("https://maven.neoforged.net/releases/" + release.libraryPath() + filename);
                download.download(source, candidate);
                require(ManagedServerMods.hash(candidate, "sha256", 64L * 1024 * 1024).equals(release.installerSha256()), "NeoForge installer hash mismatch");
                Files.move(candidate, target, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(candidate);
            }
        }
        require(ManagedServerMods.hash(target, "sha256", 64L * 1024 * 1024).equals(release.installerSha256()), "Cached NeoForge installer hash mismatch");
        return target;
    }

    private static Path argumentFile(Path server, Release release) {
        String platform = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows") ? "win" : "unix";
        return server.resolve("libraries/" + release.libraryPath() + platform + "_args.txt");
    }

    private static void validateArguments(Path path, Release release) throws IOException {
        require(Files.isRegularFile(path) && Files.size(path) > 0 && Files.size(path) <= MAX_ARGUMENT_BYTES,
            "NeoForge installation did not produce a bounded server argument file: " + path);
        String text = Files.readString(path, StandardCharsets.UTF_8);
        require(hasLine(text, "cpw.mods.bootstraplauncher.BootstrapLauncher")
            && hasLine(text, "--fml.neoForgeVersion " + release.loader()) && hasLine(text, "--fml.mcVersion " + release.minecraft()),
            "NeoForge server argument file does not match the pinned loader and Minecraft versions");
    }

    private static boolean hasLine(String text, String expected) {
        return text.lines().anyMatch(line -> line.trim().equals(expected));
    }

    static boolean ownsCommand(Path server, String command) {
        return RELEASES.stream().anyMatch(release -> {
            String argument = "@" + argumentFile(server, release).toAbsolutePath().normalize();
            return Pattern.compile("(?:^|\\s|[\"'])" + Pattern.quote(argument) + "(?:$|\\s|[\"'])").matcher(command).find();
        });
    }

    /** The installer has a finite budget and never leaves an owned child after failure/interruption. */
    static void install(List<String> command, Path directory) throws Exception {
        Process process = new ProcessBuilder(new ArrayList<>(command)).directory(directory.toFile()).inheritIO().start();
        Thread shutdown = new Thread(() -> terminate(process), "minosoft-neoforge-installer-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdown);
        try {
            require(process.waitFor(10, TimeUnit.MINUTES), "NeoForge installer exceeded ten minutes");
            require(process.exitValue() == 0, "NeoForge installer exited with status " + process.exitValue());
        } finally {
            terminate(process);
            Runtime.getRuntime().removeShutdownHook(shutdown);
        }
    }

    private static void terminate(Process process) {
        if (!process.isAlive()) return;
        process.descendants().forEach(child -> child.destroyForcibly());
        process.destroyForcibly();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
