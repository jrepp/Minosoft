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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExternalPackPreparationTest {
    @TempDir Path temporary;

    @Test void publishesReusesAndRejectsContaminatedImmutableViews() throws Exception {
        Fixture fixture = fixture("good");
        ExternalPackPreparation.Prepared first = prepare(fixture, fixture::resolve);
        assertTrue(Files.isRegularFile(first.view().resolve("mods/test.jar")));
        assertTrue(Files.isRegularFile(first.view().resolve("metadata/registry-snapshot.json")));
        assertTrue(Files.isDirectory(first.instance().resolve("profiles")));
        assertFalse(Files.exists(first.view().resolve("metadata/fabric.mod.json")));
        assertEquals(first.view(), prepare(fixture, fixture::resolve).view());
        Files.writeString(first.view().resolve("metadata/external-modpack.json"), "contaminated");
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, fixture::resolve));
        assertEquals("contaminated", Files.readString(first.view().resolve("metadata/external-modpack.json")));
        assertNoCandidates(fixture);
    }

    @Test void rejectsRegistryTamperingBeforePublishingOrCreatingMutableState() throws Exception {
        Fixture fixture = fixture("catalog");
        Files.writeString(fixture.catalog(), "tampered");
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, fixture::resolve));
        assertFalse(Files.exists(fixture.store().resolve("packs")));
        assertFalse(Files.exists(fixture.store().resolve("trajectories")));
    }

    @Test void rejectsTraversalAndAmbiguousFormatsBeforeResolvingArtifacts() throws Exception {
        Fixture fixture = fixture("paths");
        Files.writeString(fixture.definition().resolve("index.toml"), Files.readString(fixture.definition().resolve("index.toml"))
            + "\n[[files]]\nfile = \"../escape\"\nhash = \"" + "a".repeat(64) + "\"\n");
        rewritePack(fixture.definition());
        AtomicInteger calls = new AtomicInteger();
        ExternalPackPreparation.Resolver resolver = (file, kind) -> { calls.incrementAndGet(); return fixture.resolve(file, kind); };
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, resolver));
        assertEquals(0, calls.get());
        Fixture ambiguous = fixture("ambiguous");
        Files.writeString(ambiguous.definition().resolve("fabric.mod.json"), "{}");
        assertThrows(IllegalArgumentException.class, () -> prepare(ambiguous, resolver));
        assertEquals(0, calls.get());
    }

    @Test void failedModVerificationAndMidPreparationEditsCleanOnlyTheirCandidate() throws Exception {
        Fixture fixture = fixture("mod");
        Path wrong = temporary.resolve("wrong.jar");
        Files.writeString(wrong, "wrong artifact");
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture,
            (file, kind) -> kind.equals("mod") ? wrong : fixture.resolve(file, kind)));
        assertEquals("wrong artifact", Files.readString(wrong));
        assertNoCandidates(fixture);
        assertFalse(Files.exists(fixture.store().resolve("trajectories")));
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, (file, kind) -> {
            if (kind.equals("mod")) Files.writeString(fixture.definition().resolve("ladder.tsv"), "changed during resolve");
            return fixture.resolve(file, kind);
        }));
        assertNoCandidates(fixture);
        assertFalse(Files.exists(fixture.store().resolve("trajectories")));
    }

    @Test void oversizedRegistryIsRejectedBeforeParsingOrPublication() throws Exception {
        Fixture fixture = fixture("oversized");
        try (var file = new java.io.RandomAccessFile(fixture.catalog().toFile(), "rw")) {
            file.setLength(32L * 1024 * 1024 + 1);
        }
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, fixture::resolve));
        assertFalse(Files.exists(fixture.store().resolve("packs")));
        assertFalse(Files.exists(fixture.store().resolve("trajectories")));
    }

    @Test void legacyPackDispatchDoesNotReadOrWriteStoreState() throws Exception {
        Path definition = temporary.resolve("legacy");
        Files.createDirectories(definition);
        ExternalPackPreparation.Prepared result = ExternalPackPreparation.prepare(definition, temporary.resolve("store"), "test", "1.20.4",
            () -> { throw new AssertionError("Legacy fingerprint dispatch"); },
            (path, kind) -> { throw new AssertionError("Legacy artifact dispatch"); });
        assertNull(result);
        assertFalse(Files.exists(temporary.resolve("store")));
    }

    @Test void loaderAssetsArePinnedStagedSeparatelyAndProtectedFromSourceTampering() throws Exception {
        Fixture fixture = fixture("loader-assets");
        Path loader = temporary.resolve("loader.jar");
        Files.writeString(loader, "exact pinned framework asset fixture");
        String loaderHash = sha256(loader);
        Path descriptor = fixture.definition().resolve("external-modpack.json");
        String oldDescriptorHash = sha256(descriptor);
        String json = Files.readString(descriptor).stripTrailing();
        Files.writeString(descriptor, json.substring(0, json.length() - 1) + ",\"loaderAssetsSha256\":\"" + loaderHash + "\"}");
        Files.writeString(fixture.definition().resolve("loader-assets.pw.toml"), artifact("neoforge-20.4.253-universal.jar", loaderHash));
        String index = Files.readString(fixture.definition().resolve("index.toml"));
        index = index.replace(oldDescriptorHash, sha256(descriptor));
        index += "\n[[files]]\nfile = \"loader-assets.pw.toml\"\nhash = \"" + sha256(fixture.definition().resolve("loader-assets.pw.toml")) + "\"\n";
        Files.writeString(fixture.definition().resolve("index.toml"), index);
        rewritePack(fixture.definition());
        ExternalPackPreparation.Resolver resolver = (pin, kind) -> kind.equals("loader assets") ? loader : fixture.resolve(pin, kind);
        ExternalPackPreparation.Prepared prepared = prepare(fixture, resolver);
        Path staged = prepared.view().resolve("loader/neoforge-20.4.253-universal.jar");
        assertEquals(loaderHash, sha256(staged));
        assertTrue(Files.exists(prepared.view().resolve("metadata/loader-assets.pw.toml")));
        assertFalse(Files.exists(prepared.view().resolve("mods/neoforge-20.4.253-universal.jar")));
        assertEquals(prepared.view(), prepare(fixture, resolver).view());
        Files.writeString(loader, "changed framework input");
        assertThrows(IllegalArgumentException.class, () -> prepare(fixture, resolver));
        assertEquals(loaderHash, sha256(staged));
        assertNoCandidates(fixture);
    }

    private ExternalPackPreparation.Prepared prepare(Fixture fixture, ExternalPackPreparation.Resolver resolver) throws Exception {
        return ExternalPackPreparation.prepare(fixture.definition(), fixture.store(), "test", "1.20.4",
            () -> PackDefinitionFingerprint.compute(fixture.definition(), ExternalPackPreparationTest::sha256), resolver);
    }

    private void assertNoCandidates(Fixture fixture) throws Exception {
        Path views = fixture.store().resolve("packs").resolve(fixture.definition().getFileName());
        if (!Files.exists(views)) return;
        try (var files = Files.list(views)) {
            assertTrue(files.noneMatch(path -> path.getFileName().toString().contains(".candidate-")));
        }
    }

    private record Fixture(Path definition, Path store, Path catalog, Path mod) {
        Path resolve(Path metadata, String kind) { return kind.equals("mod") ? mod : catalog; }
    }

    private Fixture fixture(String name) throws Exception {
        Path definition = temporary.resolve("definitions").resolve(name);
        Path artifacts = temporary.resolve("artifacts").resolve(name);
        Files.createDirectories(definition.resolve("mods"));
        Files.createDirectories(artifacts);
        Path catalog = artifacts.resolve("registry-snapshot.json");
        Path mod = artifacts.resolve("test.jar");
        Files.writeString(catalog, """ 
            {"schema":1,"minecraft":"1.20.4","loader":"neoforge","loaderVersion":"20.4.253"}
            """);
        Files.writeString(mod, "pinned artifact bytes; semantic JAR validation belongs to the source preflight");
        Files.writeString(definition.resolve("external-modpack.json"),
            "{\"schema\":1,\"format\":\"neoforge\",\"id\":\"test_pack\",\"registrySha256\":\"" + sha256(catalog) + "\"}");
        Files.writeString(definition.resolve("registry-snapshot.pw.toml"), artifact("registry-snapshot.json", sha256(catalog)));
        Files.writeString(definition.resolve("mods/test.pw.toml"), artifact("test.jar", sha256(mod)));
        Files.writeString(definition.resolve("ladder.tsv"), "surface\tstatus\n");
        StringBuilder index = new StringBuilder("hash-format = \"sha256\"\n");
        for (String file : List.of("external-modpack.json", "registry-snapshot.pw.toml", "ladder.tsv", "mods/test.pw.toml")) {
            index.append("\n[[files]]\nfile = \"").append(file).append("\"\nhash = \"").append(sha256(definition.resolve(file))).append("\"\n");
        }
        Files.writeString(definition.resolve("index.toml"), index.toString());
        rewritePack(definition);
        return new Fixture(definition, temporary.resolve("store").resolve(name), catalog, mod);
    }

    private static void rewritePack(Path definition) throws Exception {
        Files.writeString(definition.resolve("pack.toml"), """
            name = "Test"
            version = "1"
            pack-format = "packwiz:1.1.0"
            [index]
            file = "index.toml"
            hash-format = "sha256"
            hash = "%s"
            [versions]
            minecraft = "1.20.4"
            neoforge = "20.4.253"
            """.formatted(sha256(definition.resolve("index.toml"))));
    }

    private static String artifact(String filename, String hash) {
        return """
            name = "Test artifact"
            filename = "%s"
            side = "both"
            [download]
            hash-format = "sha256"
            hash = "%s"
            url = "minosoft-cache:test"
            """.formatted(filename, hash);
    }

    private static String sha256(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }
}
