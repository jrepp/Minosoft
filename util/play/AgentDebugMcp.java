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
import de.bixilon.minosoft.debug.DebugJson;
import de.bixilon.minosoft.debug.DebugPaths;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;

/** Small stdio MCP frontend; local game control remains the authenticated debug protocol. */
final class AgentDebugMcp {
    private static final int MAX_LINE = 1024 * 1024;
    private AgentDebugMcp() { }

    static void serve(Path project, DebugPaths paths, InputStream input, OutputStream output) throws IOException {
        try (AgentDebugTools tools = new AgentDebugTools(project, paths)) {
            Thread shutdown = tools.shutdownHook();
            Runtime.getRuntime().addShutdownHook(shutdown);
            try {
            boolean initialized = false;
            byte[] line;
            while ((line = readLine(input)) != null) {
                if (line.length == 0) continue;
                JsonNode request;
                try { request = DebugProbeRunner.parse(line); }
                catch (IOException malformed) { write(output, error(null, -32700, "Invalid JSON")); continue; }
                if (request == null || request.isNull()) { write(output, error(null, -32600, "Invalid JSON-RPC request")); continue; }
                JsonNode id = request.get("id");
                if (!request.isObject() || !request.path("jsonrpc").asText().equals("2.0") || !request.path("method").isTextual()
                    || (id != null && !id.isTextual() && !id.isIntegralNumber() && !id.isNull())) {
                    write(output, error(null, -32600, "Invalid JSON-RPC request")); continue;
                }
                String method = request.path("method").asText();
                if (id == null) continue; // Notifications have no response, including initialized/cancelled.
                ObjectNode response = DebugJson.MAPPER.createObjectNode().put("jsonrpc", "2.0");
                response.set("id", id);
                try {
                    ObjectNode result;
                    if (method.equals("initialize")) {
                        if (initialized) throw new IllegalArgumentException("Already initialized");
                        result = DebugProbeRunner.object("protocolVersion", "2025-11-25");
                        result.putObject("capabilities").putObject("tools").put("listChanged", false);
                        result.putObject("serverInfo").put("name", "minosoft-debug").put("version", "1");
                        result.put("instructions", "Resolve an exact trajectory. Read operation descriptors before querying. Use bounded restoring probes for mutations; poll jobs and explicitly read image artifacts.");
                        initialized = true;
                    } else if (method.equals("ping")) result = DebugJson.MAPPER.createObjectNode();
                    else if (!initialized) throw new IllegalArgumentException("Initialize first");
                    else if (method.equals("tools/list")) {
                        result = DebugJson.MAPPER.createObjectNode();
                        result.set("tools", AgentDebugTools.catalog());
                    } else if (method.equals("tools/call")) {
                        JsonNode params = request.path("params");
                        if (!params.path("name").isTextual()) throw new IllegalArgumentException("Tool name required");
                        result = DebugJson.MAPPER.createObjectNode();
                        try {
                            ObjectNode value = tools.invoke(params.path("name").asText(), params.has("arguments") ? params.path("arguments") : DebugJson.MAPPER.createObjectNode());
                            if (value.has("imageData")) result.putArray("content").addObject().put("type", "image").put("data", value.path("imageData").asText()).put("mimeType", value.path("mediaType").asText());
                            else {
                                result.set("structuredContent", value);
                                result.putArray("content").addObject().put("type", "text").put("text", DebugJson.MAPPER.writeValueAsString(value));
                            }
                        } catch (Exception failure) {
                            result.put("isError", true).putArray("content").addObject().put("type", "text").put("text", DebugProbeRunner.boundedMessage(failure));
                        }
                    } else { write(output, error(id, -32601, "Method not found")); continue; }
                    response.set("result", result);
                } catch (IllegalArgumentException failure) { response = error(id, -32602, DebugProbeRunner.boundedMessage(failure)); }
                write(output, response);
            }
            } finally { Runtime.getRuntime().removeShutdownHook(shutdown); }
        }
    }

    static byte[] readLine(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int next;
        while ((next = input.read()) != -1 && next != '\n') {
            if (bytes.size() >= MAX_LINE) throw new IOException("MCP request line exceeds 1 MiB");
            bytes.write(next);
        }
        return next == -1 && bytes.size() == 0 ? null : bytes.toByteArray();
    }

    private static ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode result = DebugJson.MAPPER.createObjectNode().put("jsonrpc", "2.0");
        result.set("id", id == null ? DebugJson.MAPPER.getNodeFactory().nullNode() : id);
        result.putObject("error").put("code", code).put("message", message);
        return result;
    }
    private static void write(OutputStream output, ObjectNode message) throws IOException {
        output.write(DebugJson.MAPPER.writeValueAsBytes(message));
        output.write('\n');
        output.flush();
    }
}
