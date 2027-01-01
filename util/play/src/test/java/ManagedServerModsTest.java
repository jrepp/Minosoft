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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ManagedServerModsTest {
    @TempDir Path temporary;

    @Test void changesOnlyPreviouslyOwnedModsAndLeavesOtherFilesUntouched() throws Exception {
        Path server = server();
        Files.writeString(server.resolve("mods/user.jar"), "user bytes");
        ManagedServerMods.publish(server, Map.of("old.jar", artifact("old", "old bytes")));
        ManagedServerMods.publish(server, Map.of("new+1.jar", artifact("new", "new bytes")));
        assertFalse(Files.exists(server.resolve("mods/old.jar")));
        assertEquals("new bytes", Files.readString(server.resolve("mods/new+1.jar")));
        assertEquals("user bytes", Files.readString(server.resolve("mods/user.jar")));
        assertEquals("new+1.jar\n", Files.readString(server.resolve(".minosoft-managed-mods")));
        assertNoCandidates(server);
    }

    @Test void commitFailureAfterReplacementRestoresAllOldBytesAndLedger() throws Exception {
        Path server = server();
        ManagedServerMods.publish(server, Map.of("old.jar", artifact("old", "original")));
        IOException failure = assertThrows(IOException.class, () -> ManagedServerMods.publish(server,
            Map.of("new.jar", artifact("new", "candidate")), (candidate, ledger) -> {
                assertFalse(Files.exists(server.resolve("mods/old.jar")));
                assertEquals("candidate", Files.readString(server.resolve("mods/new.jar")));
                Files.copy(candidate, ledger, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                throw new IOException("injected publication failure");
            }));
        assertEquals("injected publication failure", failure.getMessage());
        assertEquals("original", Files.readString(server.resolve("mods/old.jar")));
        assertFalse(Files.exists(server.resolve("mods/new.jar")));
        assertEquals("old.jar\n", Files.readString(server.resolve(".minosoft-managed-mods")));
        assertNoCandidates(server);
    }

    @Test void changedArtifactIsRejectedBeforeRemovingPreviousMods() throws Exception {
        Path server = server();
        ManagedServerMods.publish(server, Map.of("old.jar", artifact("old", "original")));
        ManagedServerMods.Artifact candidate = artifact("candidate", "pinned");
        Files.writeString(candidate.source(), "changed after resolution");
        assertThrows(IllegalArgumentException.class, () -> ManagedServerMods.publish(server, Map.of("new.jar", candidate)));
        assertEquals("original", Files.readString(server.resolve("mods/old.jar")));
        assertEquals("old.jar\n", Files.readString(server.resolve(".minosoft-managed-mods")));
        assertNoCandidates(server);
    }

    @Test void rollbackFailureRetainsRecoveryBytesAndAttemptsOtherRestorations() throws Exception {
        Path server = server();
        ManagedServerMods.publish(server, Map.of("old.jar", artifact("old", "recoverable")));
        IOException failure = assertThrows(IOException.class, () -> ManagedServerMods.publish(server,
            Map.of("new.jar", artifact("new", "candidate")), (candidate, ledger) -> {
                Files.createDirectory(server.resolve("mods/old.jar"));
                Files.writeString(server.resolve("mods/old.jar/blocker"), "injected concurrent conflict");
                throw new IOException("injected commit failure");
            }));
        assertEquals("injected commit failure", failure.getMessage());
        assertTrue(failure.getSuppressed().length >= 2);
        assertFalse(Files.exists(server.resolve("mods/new.jar")));
        assertEquals("old.jar\n", Files.readString(server.resolve(".minosoft-managed-mods")));
        try (var paths = Files.list(server)) {
            Path retained = paths.filter(path -> path.getFileName().toString().startsWith(".minosoft-mods-")).findFirst().orElseThrow();
            assertEquals("recoverable", Files.readString(retained.resolve("previous/old.jar")));
        }
    }

    @Test void rejectsUnmanagedCollisionsUnsafeLedgerAndOversizedInputs() throws Exception {
        Path server = server();
        Files.writeString(server.resolve("mods/user.jar"), "user");
        ManagedServerMods.Artifact artifact = artifact("replacement", "replacement");
        assertThrows(IllegalArgumentException.class, () -> ManagedServerMods.publish(server, Map.of("user.jar", artifact)));
        assertEquals("user", Files.readString(server.resolve("mods/user.jar")));
        Files.writeString(server.resolve(".minosoft-managed-mods"), "../outside.jar\n");
        assertThrows(IllegalArgumentException.class, () -> ManagedServerMods.publish(server, Map.of("next.jar", artifact)));
        Files.delete(server.resolve(".minosoft-managed-mods"));
        try (var file = new java.io.RandomAccessFile(artifact.source().toFile(), "rw")) {
            file.setLength(1024L * 1024 * 1024 + 1);
        }
        assertThrows(IllegalArgumentException.class, () -> ManagedServerMods.publish(server, Map.of("next.jar", artifact)));
        assertFalse(Files.exists(server.resolve("mods/next.jar")));
        assertNoCandidates(server);
    }

    private Path server() throws Exception {
        Path server = temporary.resolve("server");
        Files.createDirectories(server.resolve("mods"));
        return server;
    }

    private ManagedServerMods.Artifact artifact(String name, String content) throws Exception {
        Path path = temporary.resolve(name + ".jar");
        Files.writeString(path, content);
        return new ManagedServerMods.Artifact(path, "sha256", ManagedServerMods.hash(path, "sha256", 1024));
    }

    private void assertNoCandidates(Path server) throws Exception {
        try (var paths = Files.list(server)) {
            assertTrue(paths.noneMatch(path -> path.getFileName().toString().startsWith(".minosoft-mods-")));
        }
    }
}
