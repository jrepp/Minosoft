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
import de.bixilon.minosoft.debug.DebugResponse;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

final class DebugProbeRunnerTest {
    private static final class Endpoint implements DebugProbeRunner.Endpoint {
        final List<String> calls = new ArrayList<>();
        final List<Long> deadlines = new ArrayList<>();
        final Map<String, byte[]> artifacts = new LinkedHashMap<>();
        final AtomicBoolean cancel = new AtomicBoolean();
        boolean guardConflict;
        boolean failRestore;
        @Override public DebugResponse call(String role, String operation, JsonNode body, long deadline) throws IOException {
            calls.add(role + ":" + operation);
            deadlines.add(deadline);
            if (operation.equals("fail")) throw new IOException("forced failure");
            if (operation.equals("cancel")) cancel.set(true);
            if (operation.equals("restore") && failRestore) throw new IOException("generation_changed");
            if (operation.equals("restore")) assertEquals(42, body.path("token").asInt());
            ObjectNode result = DebugProbeRunner.object("token", 42).put("frame", 100).put("expected", !guardConflict);
            result.putObject("descriptor").put("effect", "read_only");
            if (operation.equals("visual.capture") || operation.equals("render.capture.collect") && body.has("index")) {
                return new DebugResponse(result, png(), "image/png", "capture.png");
            }
            return new DebugResponse(result, null, null, null);
        }
        @Override public ObjectNode identity() { return DebugProbeRunner.object("generation", 1); }
        @Override public ObjectNode counters() { return DebugProbeRunner.object("requests", calls.size()); }
        @Override public ObjectNode save(String name, byte[] bytes, String type) {
            artifacts.put(name, bytes.clone());
            return DebugProbeRunner.object("name", name).put("mediaType", type).put("bytes", bytes.length);
        }
        @Override public byte[] load(ObjectNode artifact, int maximumBytes) throws IOException {
            byte[] bytes = artifacts.get(artifact.path("name").asText());
            if (bytes == null || bytes.length > maximumBytes) throw new IOException("missing or oversized test artifact");
            return bytes.clone();
        }
        private static byte[] png() throws IOException {
            BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) image.setRGB(x, y, 0xFF204060);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            assertTrue(ImageIO.write(image, "png", output));
            return output.toByteArray();
        }
    }
    private static JsonNode plan(String steps) throws IOException {
        return DebugJson.MAPPER.readTree("{\"schema\":1,\"name\":\"test\",\"steps\":[" + steps + "]}");
    }
    private static final String MUTATION = """
        {"name":"change","type":"request","role":"server","operation":"change","restore":{
          "operation":"restore","body":{"token":{"$ref":"/results/change/token"}}}}
        """;
    @Test void failureRestoresSelfReferencedResultAndInheritsRole() throws IOException {
        Endpoint endpoint = new Endpoint();
        ObjectNode report = new DebugProbeRunner(endpoint, endpoint.cancel).run(plan(MUTATION + "," + """
            {"name":"failure","type":"query","operation":"fail"}
            """));
        assertEquals("failed", report.path("status").asText());
        assertEquals("server:restore", endpoint.calls.getLast());
        assertEquals("restored", report.path("restoration").get(0).path("status").asText());
    }
    @Test void cancellationStillRestoresEveryArmedChange() throws IOException {
        Endpoint endpoint = new Endpoint();
        ObjectNode report = new DebugProbeRunner(endpoint, endpoint.cancel).run(plan(MUTATION + "," + """
            {"name":"cancelled","type":"query","operation":"cancel"},
            {"name":"never","type":"query","operation":"never"}
            """));
        assertEquals("cancelled", report.path("status").asText());
        assertFalse(endpoint.calls.contains("client:never"));
        assertEquals("server:restore", endpoint.calls.getLast());
    }
    @Test void generationLossIsReportedAsRestorationFailure() throws IOException {
        Endpoint endpoint = new Endpoint(); endpoint.failRestore = true;
        ObjectNode report = new DebugProbeRunner(endpoint, endpoint.cancel).run(plan(MUTATION));
        assertEquals("restoration_failed", report.path("status").asText());
        assertTrue(report.path("restoration").get(0).path("error").asText().contains("generation_changed"));
    }
    @Test void conflictingGuardPreservesChangedState() throws IOException {
        Endpoint endpoint = new Endpoint(); endpoint.guardConflict = true;
        ObjectNode input = (ObjectNode) plan(MUTATION);
        ((ObjectNode) input.path("steps").get(0).path("restore")).set("guard", DebugJson.MAPPER.readTree("""
            {"operation":"state.sample","match":{"/expected":true}}
            """));
        ObjectNode report = new DebugProbeRunner(endpoint, endpoint.cancel).run(input);
        assertEquals("restoration_failed", report.path("status").asText());
        assertFalse(endpoint.calls.contains("server:restore"));
    }
    @Test void validatesWholePlanBeforeCallingEndpoint() throws IOException {
        Endpoint endpoint = new Endpoint();
        JsonNode input = plan(MUTATION + "," + """
            {"name":"bad","type":"await","operation":"state.sample","until":[]}
            """ );
        assertThrows(IllegalArgumentException.class, () -> new DebugProbeRunner(endpoint, endpoint.cancel).run(input));
        assertTrue(endpoint.calls.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> DebugProbeRunner.validate(plan("""
            {"name":"unsafe","type":"request","operation":"change"}
            """)));
    }
    @Test void namedFrameArithmeticCannotExecuteCode() throws IOException {
        Endpoint endpoint = new Endpoint();
        ObjectNode report = new DebugProbeRunner(endpoint, endpoint.cancel).run(plan("""
            {"name":"first","type":"query","operation":"state.sample"},
            {"name":"second","type":"query","operation":"state.sample","body":{"frame":{"$ref":"/results/first/frame","add":12}}}
            """));
        assertEquals("passed", report.path("status").asText());
    }
    @Test void scheduledInputRequiresKeyCodesWireNamesBeforeCallingEndpoint() throws IOException {
        Endpoint endpoint = new Endpoint();
        JsonNode input = plan("""
            {"name":"motion","type":"request","operation":"input.schedule","body":{"events":[
              {"frame":120,"code":"w","action":"press"},
              {"frame":140,"code":"w","action":"release"}
            ]},"restore":{"operation":"input.schedule.cancel","body":{"scheduleId":"pending"}}}
            """);
        assertThrows(IllegalArgumentException.class, () -> new DebugProbeRunner(endpoint, endpoint.cancel).run(input));
        assertTrue(endpoint.calls.isEmpty());

        assertDoesNotThrow(() -> DebugProbeRunner.validate(plan("""
            {"name":"motion","type":"request","operation":"input.schedule","body":{"events":[
              {"frame":120,"code":"key_w","action":"press"},
              {"frame":140,"code":"key_w","action":"release"}
            ]},"restore":{"operation":"input.schedule.cancel","body":{"scheduleId":"pending"}}}
            """)));
    }
    @Test void awaitRequestDeadlineIsClampedToConditionTimeout() throws IOException {
        Endpoint endpoint = new Endpoint();
        ObjectNode report = new DebugProbeRunner(endpoint, endpoint.cancel).run(plan("""
            {"name":"ready","type":"await","operation":"state.sample","deadlineMs":30000,
             "timeoutMs":100,"until":{"/expected":true}}
            """));
        assertEquals("passed", report.path("status").asText());
        assertTrue(endpoint.deadlines.getLast() <= 100L);
    }
    @Test void comparesEarlierScheduledCaptureArtifactsWithinTheImageBounds() throws IOException {
        Endpoint endpoint = new Endpoint();
        ObjectNode report = new DebugProbeRunner(endpoint, endpoint.cancel).run(plan("""
            {"name":"before","type":"query","operation":"render.capture.collect",
             "body":{"scheduleId":"scheduled","index":0}},
            {"name":"after","type":"query","operation":"render.capture.collect",
             "body":{"scheduleId":"scheduled","index":1}},
            {"name":"difference","type":"compare","reference":"before","observed":"after",
             "pixelThreshold":8,"flatGradientThreshold":0}
            """));
        JsonNode comparison = report.path("results").path("difference");
        assertEquals("passed", report.path("status").asText());
        assertEquals(16, comparison.path("pixels").asInt());
        assertEquals(0, comparison.path("changedPixels").asInt());
        assertEquals(4, comparison.path("region").path("width").asInt());
        assertEquals("descriptive_only", comparison.path("interpretation").asText());
        assertThrows(IllegalArgumentException.class, () -> DebugProbeRunner.validate(plan("""
            {"name":"sample","type":"query","operation":"state.sample"},
            {"name":"invalid","type":"compare","reference":"sample","observed":"sample"}
            """)));
    }
    @Test void shippedProbePlansPassStrictValidation() throws IOException {
        Path project = Path.of("").toAbsolutePath();
        while (project != null && !Files.isDirectory(project.resolve("acceptance/probes"))) project = project.getParent();
        assertNotNull(project, "could not locate acceptance/probes from the test working directory");
        List<Path> plans;
        try (var files = Files.list(project.resolve("acceptance/probes"))) {
            plans = files.filter(path -> path.getFileName().toString().endsWith(".json")).sorted().toList();
        }
        assertEquals(6, plans.size(), "update this test when the shipped probe catalog changes");
        for (Path shipped : plans) {
            assertDoesNotThrow(() -> DebugProbeRunner.validate(DebugProbeRunner.parse(Files.readAllBytes(shipped))), shipped.toString());
        }
    }
}
