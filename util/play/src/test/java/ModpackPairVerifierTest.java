/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModpackPairVerifierTest {
    private static final String API = mod("Fabric API", "fabric-api-1.jar", "both", 'a', "P7dR8mSH");
    private static final String CONTENT = mod("Content", "content-1.jar", "both", 'b', null);
    private static final String SHADERS = mod("Shaders", "shaders-1.jar", "client", 'c', "YL57xq9U");
    private static final String WORLDGEN = mod("Worldgen", "worldgen-1.jar", "server", 'd', null);

    @TempDir
    Path packs;

    @Test
    void identicalPackIsCompatibleWithItself() throws Exception {
        pack("stack", "fabric-api", API, "content", CONTENT, "shaders", SHADERS, "worldgen", WORLDGEN);

        ModpackPairVerifier.Result result = verify("stack", "stack");

        assertTrue(result.compatible());
        assertEquals(List.of("content", "fabric-api"), keys(result.matched()));
        assertEquals(List.of("shaders"), result.clientOnly().stream().map(PackwizManifest.Artifact::key).toList());
        assertEquals(List.of("worldgen"), result.serverOnly().stream().map(PackwizManifest.Artifact::key).toList());
        assertTrue(ModpackPairVerifier.human(result).contains("Result: COMPATIBLE"));
    }

    @Test
    void serverBothArtifactAbsentFromTheClientIsMissing() throws Exception {
        pack("client", "fabric-api", API);
        pack("server", "fabric-api", API, "content", CONTENT);

        ModpackPairVerifier.Result result = verify("client", "server");

        assertFalse(result.compatible());
        assertEquals(List.of("content"), keys(result.missing()));
        assertEquals("absent from the client pack", result.missing().get(0).reason());
        assertTrue(ModpackPairVerifier.human(result).contains("content-1.jar"));
    }

    @Test
    void serverBothArtifactMarkedServerOnlyByTheClientIsMissing() throws Exception {
        pack("client", "fabric-api", API, "content", mod("Content", "content-1.jar", "server", 'b', null));
        pack("server", "fabric-api", API, "content", CONTENT);

        assertEquals(List.of("content"), keys(verify("client", "server").missing()));
    }

    @Test
    void differentDownloadHashIsMismatched() throws Exception {
        pack("client", "fabric-api", API, "content", mod("Content", "content-2.jar", "both", 'e', null));
        pack("server", "fabric-api", API, "content", CONTENT);

        ModpackPairVerifier.Result result = verify("client", "server");

        assertFalse(result.compatible());
        assertEquals(List.of("content"), keys(result.mismatched()));
        assertEquals("different artifact", result.mismatched().get(0).reason());
        String human = ModpackPairVerifier.human(result);
        assertTrue(human.contains("content-2.jar") && human.contains("content-1.jar"), human);
    }

    @Test
    void sameFilenameWithDifferentHashIsMismatched() throws Exception {
        pack("client", "content", mod("Content", "content-1.jar", "both", 'e', null));
        pack("server", "content", CONTENT);

        assertEquals("same filename but different download hash", verify("client", "server").mismatched().get(0).reason());
    }

    @Test
    void incomparableHashFormatsAreMismatched() throws Exception {
        String sha256 = CONTENT.replace("sha512", "sha256").replace("b".repeat(128), "b".repeat(64));
        pack("client", "content", sha256);
        pack("server", "content", CONTENT);

        ModpackPairVerifier.Result result = verify("client", "server");

        assertEquals(List.of("content"), keys(result.mismatched()));
        assertTrue(result.mismatched().get(0).reason().startsWith("hash formats differ"));
    }

    @Test
    void clientSideExtraIsAllowedAndListed() throws Exception {
        pack("client", "fabric-api", API, "shaders", SHADERS);
        pack("server", "fabric-api", API);

        ModpackPairVerifier.Result result = verify("client", "server");

        assertTrue(result.compatible());
        assertEquals(List.of("shaders"), result.clientOnly().stream().map(PackwizManifest.Artifact::key).toList());
        assertTrue(ModpackPairVerifier.human(result).contains("shaders-1.jar"));
    }

    @Test
    void clientBothExtraIsRejectedWithAnExplanation() throws Exception {
        pack("client", "fabric-api", API, "content", CONTENT);
        pack("server", "fabric-api", API);

        ModpackPairVerifier.Result result = verify("client", "server");

        assertFalse(result.compatible());
        assertEquals(List.of("content"), keys(result.clientRegistryExtras()));
        assertTrue(ModpackPairVerifier.human(result).contains(ModpackPairVerifier.REGISTRY_EXTRA_EXPLANATION));
    }

    @Test
    void clientBothModThatTheServerPackMarksClientOnlyIsRejected() throws Exception {
        pack("client", "content", CONTENT);
        pack("server", "fabric-api", API, "content", mod("Content", "content-1.jar", "client", 'b', null));

        ModpackPairVerifier.Result result = verify("client", "server");

        assertEquals(List.of("content"), keys(result.clientRegistryExtras()));
        assertEquals("marked 'client' in the server pack", result.clientRegistryExtras().get(0).reason());
    }

    @Test
    void serverOnlyArtifactIsAllowedAndListed() throws Exception {
        pack("client", "fabric-api", API);
        pack("server", "fabric-api", API, "worldgen", WORLDGEN);

        ModpackPairVerifier.Result result = verify("client", "server");

        assertTrue(result.compatible());
        assertEquals(List.of("worldgen"), result.serverOnly().stream().map(PackwizManifest.Artifact::key).toList());
    }

    @Test
    void differentMinecraftVersionsAreIncompatible() throws Exception {
        pack("client", "fabric-api", API);
        packFor("1.21.1", "server", "fabric-api", API);

        ModpackPairVerifier.Result result = verify("client", "server");

        assertFalse(result.compatible());
        assertEquals(1, result.packProblems().size());
    }

    @Test
    void oneProjectUnderTwoKeysIsRejected() throws Exception {
        pack("client", "fabric-api", API);
        pack("server", "fapi", API);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> verify("client", "server"));
        assertTrue(error.getMessage().contains("modrinth:P7dR8mSH"), error.getMessage());
    }

    @Test
    void malformedManifestsAreRejected() throws Exception {
        pack("good", "fabric-api", API);
        pack("side", "fabric-api", API.replace("side = \"both\"", "side = \"everywhere\""));
        pack("no-side", "fabric-api", API.replace("side = \"both\"\n", ""));
        pack("no-hash", "fabric-api", API.replace("hash = \"" + "a".repeat(128) + "\"\n", ""));
        pack("short-hash", "fabric-api", API.replace("a".repeat(128), "a".repeat(127)));
        pack("md5", "fabric-api", API.replace("sha512", "md5"));
        pack("array", "fabric-api", API + "tags = [\"a\"]\n");
        pack("multiline", "fabric-api", API.replace("name = \"Fabric API\"", "name = \"\"\"Fabric"));
        pack("duplicate", "fabric-api", API.replace("side = \"both\"", "side = \"both\"\nside = \"client\""));
        pack("unsafe", "fabric-api", API.replace("fabric-api-1.jar", "../fabric-api-1.jar"));
        pack("oversized", "fabric-api", API + "#" + "x".repeat(PackwizManifest.MAX_METADATA_BYTES) + "\n");
        pack("twice", "fabric-api", API, "other", API);

        assertRejected("side", "Invalid side 'everywhere'");
        assertRejected("no-side", "Missing 'side'");
        assertRejected("no-hash", "Missing 'download.hash'");
        assertRejected("short-hash", "Invalid sha512 hash");
        assertRejected("md5", "Unsupported pack hash format 'md5'");
        assertRejected("array", "Unsupported TOML value");
        assertRejected("multiline", "Unsupported TOML value");
        assertRejected("duplicate", "Duplicate key 'side'");
        assertRejected("unsafe", "Unsafe mod filename");
        assertRejected("oversized", "byte limit");
        assertRejected("twice", "declares project modrinth:P7dR8mSH twice");
        assertRejected("absent", "Unknown modpack 'absent'");
        assertRejected("../good", "Invalid modpack");
    }

    @Test
    void staleOrIncompleteIndexIsRejected() throws Exception {
        pack("stale", "fabric-api", API);
        Files.writeString(packs.resolve("stale/mods/fabric-api.pw.toml"), SHADERS);
        pack("unindexed", "fabric-api", API);
        Files.writeString(packs.resolve("unindexed/mods/extra.pw.toml"), CONTENT);
        pack("index", "fabric-api", API);
        Files.writeString(packs.resolve("index/index.toml"), Files.readString(packs.resolve("index/index.toml")) + "\n");
        pack("unsupported", "fabric-api", API);
        Path packFile = packs.resolve("unsupported/pack.toml");
        Files.writeString(packFile, Files.readString(packFile).replace("packwiz:1.1.0", "packwiz:2.0.0"));

        assertRejected("stale", "index hash does not match mods/fabric-api.pw.toml");
        assertRejected("unindexed", "index does not include mods/extra.pw.toml");
        assertRejected("index", "index hash does not match pack.toml");
        assertRejected("unsupported", "Unsupported pack format");
    }

    @Test
    void commandPrintsStableJsonAndReportsCompatibility() throws Exception {
        pack("client", "fabric-api", API, "shaders", SHADERS, "extra", mod("Extra", "extra-1.jar", "both", 'f', null));
        pack("server", "fabric-api", API, "content", CONTENT, "worldgen", WORLDGEN);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        boolean compatible = ModpackPairVerifier.run(packs, List.of("client", "--json", "server"), new PrintStream(bytes, true, StandardCharsets.UTF_8));

        assertFalse(compatible);
        JsonNode json = new ObjectMapper().readTree(bytes.toString(StandardCharsets.UTF_8));
        Set<String> fields = new TreeSet<>();
        json.fieldNames().forEachRemaining(fields::add);
        assertEquals(Set.of("schema", "compatible", "identityKey", "scope", "client", "server", "packProblems", "missing", "mismatched",
            "clientRegistryExtras", "clientOnly", "serverOnly", "matched"), fields);
        assertEquals(1, json.path("schema").asInt());
        assertFalse(json.path("compatible").asBoolean(true));
        assertEquals("mods-file-stem", json.path("identityKey").asText());
        assertEquals("client", json.path("client").path("pack").asText());
        assertEquals("1.20.4", json.path("server").path("minecraft").asText());
        assertEquals(64, json.path("server").path("indexHash").asText().length());
        assertEquals(3, json.path("client").path("mods").asInt());
        assertEquals("content", json.path("missing").path(0).path("key").asText());
        assertTrue(json.path("missing").path(0).path("client").isNull());
        assertEquals("content-1.jar", json.path("missing").path(0).path("server").path("filename").asText());
        assertEquals("b".repeat(128), json.path("missing").path(0).path("server").path("hash").asText());
        assertEquals("extra", json.path("clientRegistryExtras").path(0).path("key").asText());
        assertTrue(json.path("clientRegistryExtras").path(0).path("server").isNull());
        assertEquals("shaders", json.path("clientOnly").path(0).path("key").asText());
        assertEquals("modrinth:YL57xq9U", json.path("clientOnly").path(0).path("project").asText());
        assertEquals("worldgen", json.path("serverOnly").path(0).path("key").asText());
        assertTrue(json.path("serverOnly").path(0).path("project").isNull());
        assertEquals("fabric-api", json.path("matched").path(0).path("key").asText());
        assertEquals(0, json.path("mismatched").size());
    }

    @Test
    void commandRejectsUnsupportedArguments() throws Exception {
        pack("stack", "fabric-api", API);
        PrintStream sink = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);

        assertTrue(ModpackPairVerifier.run(packs, List.of("stack", "stack"), sink));
        assertThrows(IllegalArgumentException.class, () -> ModpackPairVerifier.run(packs, List.of("stack"), sink));
        assertThrows(IllegalArgumentException.class, () -> ModpackPairVerifier.run(packs, List.of("stack", "stack", "stack"), sink));
        assertThrows(IllegalArgumentException.class, () -> ModpackPairVerifier.run(packs, List.of("stack", "stack", "--trajectory"), sink));
    }

    @Test
    void loaderContractsAreRetainedAndExactWhenTheSourceRequiresThem() throws Exception {
        pack("client", "content", CONTENT);
        pack("server", "content", CONTENT);
        Path client = packs.resolve("client/pack.toml");
        Files.writeString(client, Files.readString(client).replace("fabric = \"0.15.11\"", "neoforge = \"20.4.253\""));
        assertFalse(verify("client", "server").compatible());
        Path server = packs.resolve("server/pack.toml");
        Files.writeString(server, Files.readString(server).replace("fabric = \"0.15.11\"", "neoforge = \"20.4.253\""));
        assertTrue(verify("client", "server").compatible());
        assertEquals("neoforge", PackwizManifest.readPack(packs, "client").loader());
        Files.writeString(server, Files.readString(server).replace("20.4.253", "20.4.254"));
        assertFalse(verify("client", "server").compatible());
        Files.writeString(server, Files.readString(server) + "fabric = \"0.15.11\"\n");
        assertThrows(IllegalArgumentException.class, () -> PackwizManifest.readPack(packs, "server"));
    }

    private ModpackPairVerifier.Result verify(String client, String server) throws Exception {
        return ModpackPairVerifier.verify(PackwizManifest.readPack(packs, client), PackwizManifest.readPack(packs, server));
    }

    private void assertRejected(String pack, String expected) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> PackwizManifest.readPack(packs, pack));
        assertTrue(error.getMessage().contains(expected), error.getMessage());
    }

    private static List<String> keys(List<ModpackPairVerifier.Finding> findings) {
        return findings.stream().map(ModpackPairVerifier.Finding::key).toList();
    }

    private void pack(String name, String... keysAndMetadata) throws Exception {
        packFor("1.20.4", name, keysAndMetadata);
    }

    /** Writes a pack whose index matches its files; {@code keysAndMetadata} alternates mod key and pw.toml text. */
    private void packFor(String minecraft, String name, String... keysAndMetadata) throws Exception {
        Path directory = packs.resolve(name);
        Files.createDirectories(directory.resolve("mods"));
        Files.writeString(directory.resolve("ladder.tsv"), "step\n");
        List<String> files = new ArrayList<>(List.of("ladder.tsv"));
        for (int index = 0; index < keysAndMetadata.length; index += 2) {
            String file = "mods/" + keysAndMetadata[index] + ".pw.toml";
            Files.writeString(directory.resolve(file), keysAndMetadata[index + 1]);
            files.add(file);
        }
        StringBuilder index = new StringBuilder("hash-format = \"sha256\"\n");
        for (String file : files) {
            index.append("\n[[files]]\nfile = \"").append(file).append("\"\nhash = \"").append(sha256(directory.resolve(file))).append("\"\n");
            if (file.startsWith("mods/")) index.append("metafile = true\n");
        }
        Files.writeString(directory.resolve("index.toml"), index.toString());
        Files.writeString(directory.resolve("pack.toml"), "# fixture\n\nname = \"Fixture " + name + "\"\nversion = \"1.0.0\"\npack-format = \"packwiz:1.1.0\"\n\n"
            + "[index]\nfile = \"index.toml\"\nhash-format = \"sha256\"\nhash = \"" + sha256(directory.resolve("index.toml")) + "\"\n\n"
            + "[versions]\nfabric = \"0.15.11\"\nminecraft = \"" + minecraft + "\"\n");
    }

    private static String mod(String name, String filename, String side, char hashDigit, String modrinthProject) {
        String text = "# fixture\n\nname = \"" + name + "\"\nfilename = \"" + filename + "\"\nside = \"" + side + "\"\n\n"
            + "[download]\nhash-format = \"sha512\"\nhash = \"" + String.valueOf(hashDigit).repeat(128) + "\"\nurl = \"https://example.invalid/" + filename + "\"\n";
        return modrinthProject == null ? text : text + "\n[update.modrinth]\nmod-id = \"" + modrinthProject + "\"\nversion = \"v1\"\n";
    }

    private static String sha256(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }
}
