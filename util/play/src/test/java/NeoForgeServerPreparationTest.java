/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NeoForgeServerPreparationTest {
    @TempDir Path temporary;

    @Test void stagesBothAndServerArtifactsWithoutResolvingClientOnlyFiles() throws Exception {
        Fixture fixture = fixture();
        installed(fixture.server());
        AtomicInteger resolved = new AtomicInteger();
        List<String> command = prepare(fixture, (metadata, kind) -> {
            assertFalse(metadata.getFileName().toString().startsWith("client"));
            resolved.incrementAndGet();
            return fixture.artifact();
        }, (uri, path) -> { throw new AssertionError("Unexpected installer download"); });
        assertEquals(2, resolved.get());
        assertEquals(List.of("@" + NeoForgeServerPreparation.argumentFile(fixture.server()).toAbsolutePath()), command);
        assertTrue(Files.isRegularFile(fixture.server().resolve("mods/both.jar")));
        assertTrue(Files.isRegularFile(fixture.server().resolve("mods/server.jar")));
        assertFalse(Files.exists(fixture.server().resolve("mods/client.jar")));
        assertFalse(Files.exists(fixture.server().resolve("eula.txt")));
        assertTrue(NeoForgeServerPreparation.ownsCommand(fixture.server(), "java " + command.getFirst() + " nogui"));
        assertFalse(NeoForgeServerPreparation.ownsCommand(fixture.server(), "java " + command.getFirst() + ".other"));
        assertFalse(NeoForgeServerPreparation.ownsCommand(fixture.server(), "java prefix" + command.getFirst()));
        assertFalse(NeoForgeServerPreparation.ownsCommand(temporary.resolve("other"), "java " + command.getFirst()));
    }

    @Test void loaderMismatchFailsBeforeResolvingOrCreatingServerState() throws Exception {
        Fixture fixture = fixture();
        Path manifest = fixture.definition().resolve("pack.toml");
        Files.writeString(manifest, Files.readString(manifest).replace("20.4.253", "20.4.254"));
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture,
            (metadata, kind) -> { throw new AssertionError("Unexpected resolution"); },
            (uri, path) -> { throw new AssertionError("Unexpected download"); }));
        assertFalse(Files.exists(fixture.server()));
    }

    @Test void corruptInstallerNeverRunsAndNeverPublishesMods() throws Exception {
        Fixture fixture = fixture();
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, (metadata, kind) -> fixture.artifact(),
            (uri, path) -> {
                assertEquals("https://maven.neoforged.net/releases/net/neoforged/neoforge/20.4.253/neoforge-20.4.253-installer.jar", uri.toString());
                Files.writeString(path, "corrupt installer");
            }));
        assertFalse(Files.exists(fixture.server().resolve("mods")));
        try (var paths = Files.walk(fixture.store())) {
            assertTrue(paths.noneMatch(path -> path.getFileName().toString().contains(".part.")));
        }
    }

    @Test void malformedInstalledArgumentsAndChangedArtifactsCannotReplaceMods() throws Exception {
        Fixture fixture = fixture();
        installed(fixture.server());
        Files.writeString(NeoForgeServerPreparation.argumentFile(fixture.server()), "wrong version");
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, (metadata, kind) -> fixture.artifact(),
            (uri, path) -> { throw new AssertionError("Unexpected download"); }));
        installed(fixture.server());
        Path args = NeoForgeServerPreparation.argumentFile(fixture.server());
        Files.writeString(args, Files.readString(args).replace("20.4.253", "20.4.2530"));
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, (metadata, kind) -> fixture.artifact(),
            (uri, path) -> { throw new AssertionError("Unexpected download"); }));
        installed(fixture.server());
        Files.writeString(fixture.artifact(), "modified");
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, (metadata, kind) -> fixture.artifact(),
            (uri, path) -> { throw new AssertionError("Unexpected download"); }));
        assertFalse(Files.exists(fixture.server().resolve("mods")));
    }

    @Test void eulaAcceptanceIsExplicitAndExistingAcceptanceIsPreserved() throws Exception {
        Path server = temporary.resolve("accepted");
        Files.createDirectories(server);
        assertThrows(IllegalArgumentException.class, () -> ServerEula.accept(server, Map.of()));
        assertFalse(Files.exists(server.resolve("eula.txt")));
        ServerEula.accept(server, Map.of("MINECRAFT_EULA_ACCEPTED", "true"));
        String accepted = Files.readString(server.resolve("eula.txt"));
        ServerEula.accept(server, Map.of());
        assertEquals(accepted, Files.readString(server.resolve("eula.txt")));
    }

    private List<String> prepare(Fixture fixture, NeoForgeServerPreparation.Resolver resolver,
                                 NeoForgeServerPreparation.Downloader downloader) throws Exception {
        return NeoForgeServerPreparation.prepare(fixture.server(), fixture.definition().getParent(), "pack", "1.20.4",
            fixture.store(), Path.of("java"), downloader,
            (command, directory) -> { throw new AssertionError("Unverified installer must not run"); }, resolver);
    }

    private void installed(Path server) throws Exception {
        Path args = NeoForgeServerPreparation.argumentFile(server);
        Files.createDirectories(args.getParent());
        Files.writeString(args, "cpw.mods.bootstraplauncher.BootstrapLauncher\n--fml.neoForgeVersion 20.4.253\n--fml.mcVersion 1.20.4\n");
        Files.writeString(server.resolve(".minosoft-neoforge-installer.sha256"), NeoForgeServerPreparation.INSTALLER_SHA256 + "\n");
    }

    private Fixture fixture() throws Exception {
        Path definition = temporary.resolve("definitions/pack");
        Files.createDirectories(definition.resolve("mods"));
        Path artifact = temporary.resolve("artifact.jar");
        Files.writeString(artifact, "pinned bytes");
        String hash = ManagedServerMods.hash(artifact, "sha256", 1024);
        StringBuilder index = new StringBuilder("hash-format = \"sha256\"\n");
        for (String side : List.of("both", "server", "client")) {
            String relative = "mods/" + side + ".pw.toml";
            Files.writeString(definition.resolve(relative), "name = \"" + side + "\"\nfilename = \"" + side + ".jar\"\nside = \"" + side
                + "\"\n[download]\nhash-format = \"sha256\"\nhash = \"" + hash + "\"\nurl = \"minosoft-cache:" + side + "\"\n");
            index.append("[[files]]\nfile = \"").append(relative).append("\"\nhash = \"")
                .append(ManagedServerMods.hash(definition.resolve(relative), "sha256", 4096)).append("\"\n");
        }
        Files.writeString(definition.resolve("index.toml"), index.toString());
        Files.writeString(definition.resolve("pack.toml"), "name = \"Test\"\npack-format = \"packwiz:1.1.0\"\n[index]\nfile = \"index.toml\"\nhash-format = \"sha256\"\nhash = \""
            + ManagedServerMods.hash(definition.resolve("index.toml"), "sha256", 4096)
            + "\"\n[versions]\nminecraft = \"1.20.4\"\nneoforge = \"20.4.253\"\n");
        return new Fixture(definition, temporary.resolve("server"), temporary.resolve("store"), artifact);
    }

    private record Fixture(Path definition, Path server, Path store, Path artifact) {}
}
