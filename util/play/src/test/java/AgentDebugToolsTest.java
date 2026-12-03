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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

final class AgentDebugToolsTest {
    @TempDir Path temporary;
    @Test void jobFailureWritesReportAndReleasesLeasesAfterRestoring() throws Exception {
        DebugPaths paths = new DebugPaths(temporary.resolve("state"), Path.of("/tmp", "probe-" + UUID.randomUUID().toString().substring(0, 8)));
        AtomicBoolean changed = new AtomicBoolean();
        try (DebugChannelServer server = new DebugChannelServer(paths, DebugEndpointRole.CLIENT, "probe-test", 1)) {
            server.operations().register("test", "test.change", (request, body) -> {
                changed.set(true);
                return CompletableFuture.completedFuture(DebugOperationResult.json(DebugProbeRunner.object("applied", "yes")));
            });
            server.operations().register("test", "test.restore", (request, body) -> {
                changed.set(false);
                return CompletableFuture.completedFuture(DebugOperationResult.json(DebugProbeRunner.object("restored", "yes")));
            });
            server.start();
            try (AgentDebugTools tools = new AgentDebugTools(temporary, paths)) {
                String runtime = tools.invoke("runtime_resolve", DebugProbeRunner.object("trajectory", "probe-test")).path("runtime").asText();
                ObjectNode input = DebugProbeRunner.object("runtime", runtime);
                input.set("plan", DebugJson.MAPPER.readTree("""
                    {"schema":1,"name":"forced-failure","steps":[
                      {"name":"change","type":"request","operation":"test.change","restore":{"operation":"test.restore"}},
                      {"name":"assertion","type":"query","operation":"core.ping","assert":{"/impossible":true}}
                    ]}
                    """));
                String job = tools.invoke("probe_run", input).path("job").asText();
                ObjectNode state = await(tools, job);
                assertEquals("failed", state.path("status").asText());
                assertFalse(changed.get());
                assertEquals(1, state.path("restoration").path("restored").asInt());
                assertTrue(Files.isRegularFile(Path.of(state.path("artifact").path("path").asText())));
                assertTrue(new TrajectoryLeaseStore(temporary.resolve(".run")).status().path("leases").isEmpty());
                ObjectNode artifactRequest = DebugProbeRunner.object("artifact", state.path("artifact").path("artifact").asText());
                assertTrue(tools.invoke("artifact_read", artifactRequest).path("text").asText().contains("forced-failure"));
                Files.writeString(Path.of(state.path("artifact").path("path").asText()), "changed");
                assertThrows(java.io.IOException.class, () -> tools.invoke("artifact_read", artifactRequest));
            }
        }
    }
    @Test void cancellationRemainsObservableAndWritesTerminalEvidence() throws Exception {
        DebugPaths paths = new DebugPaths(temporary.resolve("state"), Path.of("/tmp", "probe-" + UUID.randomUUID().toString().substring(0, 8)));
        try (DebugChannelServer server = new DebugChannelServer(paths, DebugEndpointRole.CLIENT, "probe-test", 1)) {
            server.start();
            try (AgentDebugTools tools = new AgentDebugTools(temporary, paths)) {
                String runtime = tools.invoke("runtime_resolve", DebugProbeRunner.object("trajectory", "probe-test")).path("runtime").asText();
                ObjectNode input = DebugProbeRunner.object("runtime", runtime);
                input.set("plan", DebugJson.MAPPER.readTree("""
                    {"schema":1,"name":"cancel","steps":[{"name":"wait","type":"sleep","durationMs":10000}]}
                    """));
                String job = tools.invoke("probe_run", input).path("job").asText();
                tools.invoke("probe_cancel", DebugProbeRunner.object("job", job));
                ObjectNode terminal = await(tools, job);
                assertEquals("cancelled", terminal.path("status").asText());
                assertTrue(terminal.has("artifact"));
            }
        }
    }
    private static ObjectNode await(AgentDebugTools tools, String job) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        ObjectNode state;
        do {
            state = tools.invoke("probe_status", DebugProbeRunner.object("job", job));
            if (!state.path("status").asText().equals("running")) return state;
            Thread.sleep(10);
        } while (System.nanoTime() < deadline);
        fail("probe did not reach terminal state");
        return state;
    }
}
