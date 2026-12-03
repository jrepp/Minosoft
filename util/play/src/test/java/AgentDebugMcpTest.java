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
import de.bixilon.minosoft.debug.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static org.junit.jupiter.api.Assertions.*;

final class AgentDebugMcpTest {
    @TempDir Path temporary;
    @Test void stdioNegotiatesAndAdvertisesToolsWithoutExtraOutput() throws IOException {
        String input = """
            {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"test","version":"1"}}}
            {"jsonrpc":"2.0","method":"notifications/initialized"}
            {"jsonrpc":"2.0","id":2,"method":"tools/list"}
            {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"debug_query","arguments":{"runtime":"unknown","operation":"state.sample"}}}
            {"jsonrpc":"2.0","id":4,"method":"missing"}
            """;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        AgentDebugMcp.serve(temporary, new DebugPaths(temporary.resolve("state"), temporary.resolve("socket")),
            new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), output);
        String[] lines = output.toString(StandardCharsets.UTF_8).split("\n");
        assertEquals(4, lines.length);
        assertEquals("2025-11-25", DebugJson.MAPPER.readTree(lines[0]).path("result").path("protocolVersion").asText());
        assertEquals(8, DebugJson.MAPPER.readTree(lines[1]).path("result").path("tools").size());
        assertTrue(DebugJson.MAPPER.readTree(lines[2]).path("result").path("isError").asBoolean());
        assertEquals(-32601, DebugJson.MAPPER.readTree(lines[3]).path("error").path("code").asInt());
    }
    @Test void boundsStdioBeforeParsing() {
        byte[] oversized = new byte[1024 * 1024 + 1];
        java.util.Arrays.fill(oversized, (byte)'x');
        assertThrows(IOException.class, () -> AgentDebugMcp.readLine(new ByteArrayInputStream(oversized)));
    }
    @Test void persistentRuntimeReusesConnectionAndCannotReopenAfterClose() throws Exception {
        DebugPaths paths = new DebugPaths(temporary.resolve("state"), Path.of("/tmp", "probe-" + UUID.randomUUID().toString().substring(0, 8)));
        try (DebugChannelServer server = new DebugChannelServer(paths, DebugEndpointRole.CLIENT, "probe-test", 1)) {
            server.start();
            AgentDebugRuntime runtime = new AgentDebugRuntime(paths, "probe-test", temporary.resolve("artifacts"));
            try (runtime) {
                runtime.call("client", "core.ping", DebugJson.MAPPER.createObjectNode(), 2000);
                runtime.call("client", "core.status", DebugJson.MAPPER.createObjectNode(), 2000);
                assertEquals(1, runtime.counters().path("connections").asInt());
            }
            assertThrows(IOException.class, () -> runtime.call("client", "core.ping", DebugJson.MAPPER.createObjectNode(), 100));
        }
    }
    @Test void pinnedRuntimeDoesNotRetargetReplacementGeneration() throws Exception {
        DebugPaths paths = new DebugPaths(temporary.resolve("state"), Path.of("/tmp", "probe-" + UUID.randomUUID().toString().substring(0, 8)));
        AgentDebugRuntime pinned;
        try (DebugChannelServer first = new DebugChannelServer(paths, DebugEndpointRole.CLIENT, "probe-test", 1)) {
            first.start();
            pinned = new AgentDebugRuntime(paths, "probe-test", temporary.resolve("first-artifacts"));
            pinned.call("client", "core.ping", DebugJson.MAPPER.createObjectNode(), 2000);
            assertEquals(1, pinned.counters().path("connections").asInt());
        }
        try (pinned; DebugChannelServer second = new DebugChannelServer(paths, DebugEndpointRole.CLIENT, "probe-test", 2)) {
            second.start();
            assertThrows(IOException.class, () -> pinned.call("client", "core.ping", DebugJson.MAPPER.createObjectNode(), 2000));
            assertEquals(1, pinned.counters().path("connections").asInt());
            try (AgentDebugRuntime replacement = new AgentDebugRuntime(paths, "probe-test", temporary.resolve("second-artifacts"))) {
                assertEquals(2, replacement.identity().path("client").path("generation").asInt());
                replacement.call("client", "core.ping", DebugJson.MAPPER.createObjectNode(), 2000);
            }
        }
    }
}
