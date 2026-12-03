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
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.bixilon.minosoft.debug.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One pinned runtime and persistent authenticated connection per endpoint role. */
final class AgentDebugRuntime implements DebugProbeRunner.Endpoint, AutoCloseable {
    private final DebugPaths paths;
    private final EnumMap<DebugEndpointRole, DebugEndpointDescriptor> endpoints = new EnumMap<>(DebugEndpointRole.class);
    private final EnumMap<DebugEndpointRole, DebugClient> clients = new EnumMap<>(DebugEndpointRole.class);
    private final Path artifacts;
    private final Map<String, String> savedArtifacts = new LinkedHashMap<>();
    private long artifactBytes;
    private int connections;
    private int requests;
    private boolean closed;
    private static final long MAX_ARTIFACT_BYTES = 64L * 1024 * 1024;

    AgentDebugRuntime(DebugPaths paths, String trajectory, Path artifacts) throws IOException {
        this.paths = paths;
        this.artifacts = artifacts.toAbsolutePath().normalize();
        if (trajectory == null || !trajectory.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")) {
            throw new IllegalArgumentException("trajectory must be an exact bounded name");
        }
        List<DebugEndpointDescriptor> discovered = new DebugDiscovery(paths).list(true).stream()
            .filter(e -> trajectory.equals(e.getTrajectory())).toList();
        for (DebugEndpointDescriptor endpoint : discovered) {
            if (endpoints.putIfAbsent(endpoint.getRole(), endpoint) != null) {
                throw new IllegalArgumentException("multiple " + endpoint.getRole() + " endpoints for trajectory; use an isolated trajectory");
            }
        }
        if (endpoints.isEmpty()) throw new IllegalArgumentException("no live endpoints for trajectory " + trajectory);
        Files.createDirectories(this.artifacts);
    }

    @Override public synchronized DebugResponse call(String role, String operation, JsonNode body, long deadlineMs) throws IOException {
        if (closed) throw new IOException("runtime closed");
        DebugEndpointRole key = switch (role) {
            case "client" -> DebugEndpointRole.CLIENT;
            case "server" -> DebugEndpointRole.SERVER;
            default -> throw new IllegalArgumentException("role must be client or server");
        };
        DebugEndpointDescriptor endpoint = endpoints.get(key);
        if (endpoint == null) throw new IOException("selected runtime has no " + role + " endpoint");
        if (!endpoint.isProcessAlive()) throw new IOException("generation_changed: pinned endpoint retired: " + endpoint.getId());
        DebugClient client = clients.get(key);
        if (client == null) {
            client = DebugClient.connect(paths, endpoint);
            clients.put(key, client);
            connections++;
        }
        requests++;
        // A dead connection is never reconnected to a replacement generation.
        return client.requestWithAttachment(operation, body, deadlineMs);
    }

    @Override public ObjectNode identity() {
        ObjectNode result = DebugJson.MAPPER.createObjectNode();
        endpoints.forEach((role, endpoint) -> result.set(role.name().toLowerCase(java.util.Locale.ROOT), endpointIdentity(endpoint)));
        return result;
    }

    static ObjectNode endpointIdentity(DebugEndpointDescriptor endpoint) {
        return DebugJson.MAPPER.createObjectNode().put("id", endpoint.getId()).put("role", endpoint.getRole().name().toLowerCase(java.util.Locale.ROOT))
            .put("pid", endpoint.getPid()).put("generation", endpoint.getGeneration()).put("processStart", endpoint.getProcessStart().toString())
            .put("trajectory", endpoint.getTrajectory());
    }

    @Override public synchronized ObjectNode save(String label, byte[] bytes, String mediaType) throws IOException {
        if (!label.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")) throw new IllegalArgumentException("invalid artifact label");
        long total = Math.addExact(artifactBytes, bytes.length);
        long limit = java.util.Set.of("report", "index", "evidence").contains(label) ? MAX_ARTIFACT_BYTES : MAX_ARTIFACT_BYTES - 16L * 1024 * 1024;
        if (total > limit) throw new IOException("probe artifact budget exceeded (48 MiB data, 16 MiB reserved for reports)");
        String extension = mediaType.equals("image/png") ? ".png" : mediaType.equals("application/json") ? ".json" : mediaType.equals("text/markdown") ? ".md" : ".bin";
        String name = label.substring(0, Math.min(80, label.length())) + "-" + UUID.randomUUID() + extension;
        Path path = artifacts.resolve(name);
        Files.write(path, bytes, StandardOpenOption.CREATE_NEW);
        artifactBytes = total;
        String digest = sha256(bytes);
        savedArtifacts.put(name, digest);
        return DebugJson.MAPPER.createObjectNode().put("name", name).put("path", path.toString()).put("mediaType", mediaType)
            .put("bytes", bytes.length).put("sha256", digest);
    }

    @Override public synchronized byte[] load(ObjectNode artifact, int maximumBytes) throws IOException {
        if (maximumBytes < 1 || maximumBytes > 16 * 1024 * 1024) throw new IllegalArgumentException("invalid artifact read limit");
        String name = artifact.path("name").asText();
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,255}")) throw new IllegalArgumentException("invalid artifact name");
        String expectedDigest = savedArtifacts.get(name);
        if (expectedDigest == null || !expectedDigest.equals(artifact.path("sha256").asText())) {
            throw new IOException("artifact was not created by this runtime");
        }
        Path path = artifacts.resolve(name).normalize();
        if (!path.startsWith(artifacts) || Files.isSymbolicLink(path)) throw new IOException("artifact escaped the runtime directory");
        Path real = path.toRealPath();
        if (!real.startsWith(artifacts.toRealPath())) throw new IOException("artifact escaped the runtime directory");
        long size = Files.size(real);
        if (size > maximumBytes || size != artifact.path("bytes").asLong(-1L)) throw new IOException("artifact size changed or exceeds the read limit");
        byte[] bytes;
        try (var input = Files.newInputStream(real)) { bytes = input.readNBytes(maximumBytes + 1); }
        if (bytes.length > maximumBytes || !expectedDigest.equals(sha256(bytes))) throw new IOException("artifact identity changed or exceeds the read limit");
        return bytes;
    }

    static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    @Override public synchronized ObjectNode counters() {
        return DebugJson.MAPPER.createObjectNode().put("connections", connections).put("requests", requests).put("artifactBytes", artifactBytes);
    }

    @Override public synchronized void close() throws IOException {
        if (closed) return;
        closed = true;
        IOException failure = null;
        for (DebugClient client : clients.values()) {
            try { client.close(); } catch (IOException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
        }
        clients.clear();
        if (failure != null) throw failure;
    }
}
