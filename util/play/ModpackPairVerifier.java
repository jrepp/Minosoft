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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Verifies that a client pack and a server pack can be used together (COURIER-4).
 *
 * <p>The server view of a pack is its {@code server} and {@code both} mods; the client view is its {@code client} and
 * {@code both} mods. A pair is compatible when every {@code both} mod of the server view is in the client view with
 * the same download hash, and the client view adds no {@code both} mod that the server view lacks. Artifacts are
 * paired by the key described in {@link PackwizManifest} (the {@code mods/<key>.pw.toml} file stem) and compared by
 * download hash, the strongest identity a manifest carries. Only {@code mods/} is compared: resource packs and shader
 * packs are client presentation and never part of the server view.</p>
 */
final class ModpackPairVerifier {
    static final String USAGE = "Usage: ./play.sh modpack verify-pair CLIENT_PACK SERVER_PACK [--json]";
    static final String REGISTRY_EXTRA_EXPLANATION =
        "A mod marked 'both' registers content (blocks, items, entities or payloads) that the server must also know; "
            + "a client that has it while the server does not disagrees with the server about registries. "
            + "Mark a purely cosmetic mod 'client', or add the mod to the server pack.";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ModpackPairVerifier() {}

    /** A failing artifact. {@code client} or {@code server} is null when that pack has no entry under the key. */
    record Finding(String key, String reason, PackwizManifest.Artifact client, PackwizManifest.Artifact server) {}

    record Result(
        PackwizManifest.Pack client,
        PackwizManifest.Pack server,
        List<String> packProblems,
        List<Finding> missing,
        List<Finding> mismatched,
        List<Finding> clientRegistryExtras,
        List<PackwizManifest.Artifact> clientOnly,
        List<PackwizManifest.Artifact> serverOnly,
        List<Finding> matched
    ) {
        boolean compatible() {
            return packProblems.isEmpty() && missing.isEmpty() && mismatched.isEmpty() && clientRegistryExtras.isEmpty();
        }
    }

    /**
     * Runs {@code modpack verify-pair}. Returns whether the pair is compatible; malformed arguments or pack
     * definitions raise {@link IllegalArgumentException}.
     */
    static boolean run(Path modpacksDirectory, List<String> arguments, PrintStream output) throws IOException {
        List<String> names = new ArrayList<>();
        boolean json = false;
        for (String argument : arguments) {
            if (argument.equals("--json")) json = true;
            else if (argument.startsWith("-")) throw new IllegalArgumentException("Unknown modpack verify-pair option: " + argument + ". " + USAGE);
            else names.add(argument);
        }
        if (names.size() != 2) throw new IllegalArgumentException(USAGE);
        Result result = verify(PackwizManifest.readPack(modpacksDirectory, names.get(0)), PackwizManifest.readPack(modpacksDirectory, names.get(1)));
        if (json) output.println(MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(json(result)));
        else output.print(human(result));
        return result.compatible();
    }

    static Result verify(PackwizManifest.Pack client, PackwizManifest.Pack server) {
        requireConsistentKeys(client, server);
        List<String> packProblems = new ArrayList<>();
        if (!client.minecraft().equals(server.minecraft())) {
            packProblems.add("Minecraft versions differ: client pack targets " + client.minecraft() + ", server pack targets " + server.minecraft() + ".");
        }
        if ((client.requiresMatchingLoader() || server.requiresMatchingLoader())
            && (!client.loader().equals(server.loader()) || !client.loaderVersion().equals(server.loaderVersion()))) {
            packProblems.add("Loader contracts differ: client " + client.loader() + " " + client.loaderVersion()
                + ", server " + server.loader() + " " + server.loaderVersion() + ".");
        }
        List<Finding> missing = new ArrayList<>();
        List<Finding> mismatched = new ArrayList<>();
        List<Finding> extras = new ArrayList<>();
        List<Finding> matched = new ArrayList<>();
        List<PackwizManifest.Artifact> clientOnly = new ArrayList<>();
        List<PackwizManifest.Artifact> serverOnly = new ArrayList<>();

        for (PackwizManifest.Artifact serverMod : server.mods().values()) {
            if (!serverMod.inServerView()) continue;
            PackwizManifest.Artifact clientMod = client.mods().get(serverMod.key());
            if (clientMod == null || !clientMod.inClientView()) {
                if (!serverMod.side().equals("both")) serverOnly.add(serverMod);
                else missing.add(new Finding(serverMod.key(), clientMod == null ? "absent from the client pack" : "marked 'server' in the client pack", clientMod, serverMod));
                continue;
            }
            String difference = difference(clientMod, serverMod);
            (difference == null ? matched : mismatched).add(new Finding(serverMod.key(), difference == null ? "same download hash" : difference, clientMod, serverMod));
        }
        for (PackwizManifest.Artifact clientMod : client.mods().values()) {
            if (!clientMod.inClientView()) continue;
            PackwizManifest.Artifact serverMod = server.mods().get(clientMod.key());
            if (serverMod != null && serverMod.inServerView()) continue;
            if (!clientMod.side().equals("both")) clientOnly.add(clientMod);
            else extras.add(new Finding(clientMod.key(), serverMod == null ? "absent from the server pack" : "marked 'client' in the server pack", clientMod, serverMod));
        }
        return new Result(client, server, List.copyOf(packProblems), List.copyOf(missing), List.copyOf(mismatched), List.copyOf(extras),
            List.copyOf(clientOnly), List.copyOf(serverOnly), List.copyOf(matched));
    }

    /** Rejects a pair that files one upstream project under two different keys, because the keys could not pair it. */
    private static void requireConsistentKeys(PackwizManifest.Pack client, PackwizManifest.Pack server) {
        Map<String, String> serverKeys = new HashMap<>();
        for (PackwizManifest.Artifact mod : server.mods().values()) {
            if (!mod.project().isEmpty()) serverKeys.put(mod.project(), mod.key());
        }
        for (PackwizManifest.Artifact mod : client.mods().values()) {
            String serverKey = serverKeys.get(mod.project());
            if (serverKey != null && !serverKey.equals(mod.key())) {
                throw new IllegalArgumentException("Project " + mod.project() + " is mods/" + mod.key() + ".pw.toml in pack '" + client.id()
                    + "' but mods/" + serverKey + ".pw.toml in pack '" + server.id() + "'. Use the same file name in both packs.");
            }
        }
    }

    private static String difference(PackwizManifest.Artifact client, PackwizManifest.Artifact server) {
        if (!client.project().isEmpty() && !server.project().isEmpty() && !client.project().equals(server.project())) {
            return "different upstream projects (" + client.project() + " and " + server.project() + ")";
        }
        if (!client.hashFormat().equals(server.hashFormat())) {
            return "hash formats differ (" + client.hashFormat() + " and " + server.hashFormat() + "), so the manifests cannot prove the artifacts are the same";
        }
        if (client.hash().equals(server.hash())) return null;
        return client.filename().equals(server.filename()) ? "same filename but different download hash" : "different artifact";
    }

    static ObjectNode json(Result result) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("schema", 1).put("compatible", result.compatible()).put("identityKey", "mods-file-stem").put("scope", "mods");
        root.set("client", packJson(result.client()));
        root.set("server", packJson(result.server()));
        ArrayNode problems = root.putArray("packProblems");
        result.packProblems().forEach(problems::add);
        root.set("missing", findingsJson(result.missing()));
        root.set("mismatched", findingsJson(result.mismatched()));
        root.set("clientRegistryExtras", findingsJson(result.clientRegistryExtras()));
        ArrayNode clientOnly = root.putArray("clientOnly");
        result.clientOnly().forEach(artifact -> clientOnly.add(artifactJson(artifact)));
        ArrayNode serverOnly = root.putArray("serverOnly");
        result.serverOnly().forEach(artifact -> serverOnly.add(artifactJson(artifact)));
        root.set("matched", findingsJson(result.matched()));
        return root;
    }

    private static ObjectNode packJson(PackwizManifest.Pack pack) {
        return MAPPER.createObjectNode().put("pack", pack.id()).put("name", pack.name()).put("version", pack.version())
            .put("minecraft", pack.minecraft()).put("fabric", pack.fabric()).put("neoforge", pack.neoforge())
            .put("loader", pack.loader()).put("loaderVersion", pack.loaderVersion())
            .put("indexHashFormat", pack.indexHashFormat()).put("indexHash", pack.indexHash()).put("mods", pack.mods().size());
    }

    private static ArrayNode findingsJson(List<Finding> findings) {
        ArrayNode array = MAPPER.createArrayNode();
        for (Finding finding : findings) {
            ObjectNode node = array.addObject().put("key", finding.key()).put("reason", finding.reason());
            node.set("client", finding.client() == null ? MAPPER.nullNode() : artifactJson(finding.client()));
            node.set("server", finding.server() == null ? MAPPER.nullNode() : artifactJson(finding.server()));
        }
        return array;
    }

    private static ObjectNode artifactJson(PackwizManifest.Artifact artifact) {
        ObjectNode node = MAPPER.createObjectNode().put("key", artifact.key()).put("name", artifact.name()).put("filename", artifact.filename())
            .put("side", artifact.side()).put("hashFormat", artifact.hashFormat()).put("hash", artifact.hash());
        if (artifact.project().isEmpty()) node.putNull("project");
        else node.put("project", artifact.project());
        return node;
    }

    static String human(Result result) {
        StringBuilder text = new StringBuilder();
        text.append("Client pack: ").append(describe(result.client())).append('\n');
        text.append("Server pack: ").append(describe(result.server())).append('\n');
        text.append("Mods are paired by mods/<key>.pw.toml file name and compared by download hash.\n");
        for (String problem : result.packProblems()) text.append("\nFAIL  ").append(problem).append('\n');
        findings(text, "FAIL", "missing from the client view (the server has these on both sides)", result.missing());
        findings(text, "FAIL", "present in both packs but not the same artifact", result.mismatched());
        findings(text, "FAIL", "client mods marked 'both' that the server lacks", result.clientRegistryExtras());
        if (!result.clientRegistryExtras().isEmpty()) text.append("      ").append(REGISTRY_EXTRA_EXPLANATION).append('\n');
        artifacts(text, "client-only mods (side 'client', allowed)", result.clientOnly());
        artifacts(text, "server-only mods (side 'server', allowed)", result.serverOnly());
        text.append("\nok    ").append(result.matched().size()).append(" matched: ")
            .append(String.join(", ", result.matched().stream().map(Finding::key).toList())).append('\n');
        text.append("\nResult: ").append(result.compatible() ? "COMPATIBLE" : "INCOMPATIBLE").append(" (")
            .append(result.missing().size()).append(" missing, ")
            .append(result.mismatched().size()).append(" mismatched, ")
            .append(result.clientRegistryExtras().size()).append(" registry-affecting client extras, ")
            .append(result.packProblems().size()).append(" pack problems)\n");
        return text.toString();
    }

    private static String describe(PackwizManifest.Pack pack) {
        return pack.id() + " " + pack.version() + " (Minecraft " + pack.minecraft() + ", index " + pack.indexHashFormat() + ":" + pack.indexHash() + ")";
    }

    private static void findings(StringBuilder text, String status, String title, List<Finding> findings) {
        if (findings.isEmpty()) return;
        text.append('\n').append(status).append("  ").append(findings.size()).append(' ').append(title).append(":\n");
        for (Finding finding : findings) {
            text.append("      ").append(finding.key()).append(": ").append(finding.reason()).append('\n');
            if (finding.client() != null) text.append("        client  ").append(line(finding.client())).append('\n');
            if (finding.server() != null) text.append("        server  ").append(line(finding.server())).append('\n');
        }
    }

    private static void artifacts(StringBuilder text, String title, List<PackwizManifest.Artifact> artifacts) {
        if (artifacts.isEmpty()) return;
        text.append("\nok    ").append(artifacts.size()).append(' ').append(title).append(":\n");
        for (PackwizManifest.Artifact artifact : artifacts) text.append("      ").append(artifact.key()).append("  ").append(artifact.filename()).append('\n');
    }

    private static String line(PackwizManifest.Artifact artifact) {
        return artifact.filename() + "  side " + artifact.side() + "  " + artifact.hashFormat() + ":" + artifact.hash().substring(0, 16) + "...";
    }
}
