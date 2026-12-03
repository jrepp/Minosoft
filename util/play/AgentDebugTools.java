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
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.bixilon.minosoft.debug.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Shared native-tool/CLI frontend. Game requests always use the canonical DebugClient. */
final class AgentDebugTools implements AutoCloseable {
    private record RuntimeEntry(AgentDebugRuntime runtime, String trajectory) { }
    private static final class Job {
        final String id = UUID.randomUUID().toString();
        final String runtimeId;
        final AtomicBoolean cancelled = new AtomicBoolean();
        volatile ObjectNode report;
        volatile ObjectNode artifact;
        volatile String status = "running";
        Job(String runtimeId) { this.runtimeId = runtimeId; }
    }
    private final Path project;
    private final Path root;
    private final DebugPaths paths;
    private final Map<String, RuntimeEntry> runtimes = new LinkedHashMap<>();
    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private final Map<String, ObjectNode> artifacts = new LinkedHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("debug-probe").factory());
    private boolean closed;
    private int toolCalls;

    AgentDebugTools(Path project, DebugPaths paths) throws IOException {
        this.project = project.toAbsolutePath().normalize();
        this.root = this.project.resolve(".run/probes");
        this.paths = paths;
        Files.createDirectories(root);
    }

    synchronized ObjectNode invoke(String tool, JsonNode arguments) throws Exception {
        if (closed) throw new IllegalStateException("agent tools closed");
        toolCalls++;
        return switch (tool) {
            case "runtime_resolve" -> resolve(arguments);
            case "runtime_close" -> closeRuntime(arguments);
            case "debug_describe" -> query(arguments, true);
            case "debug_query" -> query(arguments, false);
            case "probe_run" -> run(arguments);
            case "probe_status" -> status(arguments);
            case "probe_cancel" -> cancel(arguments);
            case "artifact_read" -> readArtifact(arguments);
            default -> throw new IllegalArgumentException("unknown tool: " + tool);
        };
    }

    private ObjectNode resolve(JsonNode body) throws IOException {
        DebugProbeRunner.fields(body, Set.of("trajectory"));
        if (runtimes.size() >= 4) throw new IllegalStateException("close an existing runtime before resolving another (limit 4)");
        String trajectory = DebugProbeRunner.text(body, "trajectory");
        String id = UUID.randomUUID().toString();
        AgentDebugRuntime runtime = new AgentDebugRuntime(paths, trajectory, root.resolve(id));
        runtimes.put(id, new RuntimeEntry(runtime, trajectory));
        ObjectNode result = DebugProbeRunner.object("runtime", id);
        result.set("endpoints", runtime.identity());
        return result;
    }

    private ObjectNode closeRuntime(JsonNode body) throws IOException {
        DebugProbeRunner.fields(body, Set.of("runtime"));
        String id = DebugProbeRunner.text(body, "runtime");
        for (Job job : jobs.values()) if (job.runtimeId.equals(id) && job.status.equals("running")) throw new IllegalStateException("cancel/wait for the active probe before closing runtime");
        RuntimeEntry entry = runtimes.remove(id);
        if (entry == null) throw new IllegalArgumentException("unknown runtime handle");
        entry.runtime.close();
        return DebugProbeRunner.object("closed", id);
    }

    private ObjectNode query(JsonNode body, boolean describe) throws IOException {
        DebugProbeRunner.fields(body, describe ? Set.of("runtime", "role", "operation") : Set.of("runtime", "role", "operation", "body", "inlineBytes"));
        RuntimeEntry entry = runtime(body);
        String operation = DebugProbeRunner.text(body, "operation");
        if (body.has("role") && (!body.path("role").isTextual() || !Set.of("client", "server").contains(body.path("role").asText()))) throw new IllegalArgumentException("role must be client or server");
        String role = body.path("role").asText("client");
        JsonNode arguments = body.path("body").isMissingNode() ? DebugJson.MAPPER.createObjectNode() : body.path("body");
        if (!arguments.isObject() || DebugJson.MAPPER.writeValueAsBytes(arguments).length > 65536) throw new IllegalArgumentException("query body must be an object of at most 64 KiB");
        if (describe) {
            return bounded(entry.runtime, entry.runtime.call(role, "core.describe", DebugProbeRunner.object("name", operation), 5000), 8192);
        }
        JsonNode descriptor = entry.runtime.call(role, "core.describe", DebugProbeRunner.object("name", operation), 5000).result().path("descriptor");
        if (!descriptor.path("available").asBoolean() || !descriptor.path("effect").asText().equalsIgnoreCase("read_only")) {
            throw new IllegalArgumentException("query requires read-only operation metadata; use a restoring probe for mutations");
        }
        int limit = (int) DebugProbeRunner.integer(body, "inlineBytes", 256, 8192, 8192);
        return bounded(entry.runtime, entry.runtime.call(role, operation, arguments, 5000), limit);
    }

    private ObjectNode bounded(AgentDebugRuntime runtime, DebugResponse response, int limit) throws IOException {
        ObjectNode output = DebugJson.MAPPER.createObjectNode();
        byte[] json = DebugJson.MAPPER.writeValueAsBytes(response.result());
        output.put("resultBytes", json.length);
        if (json.length <= limit) output.set("result", response.result());
        else {
            ObjectNode artifact = runtime.save("query", json, "application/json");
            output.set("artifact", registerArtifact(artifact));
            output.put("inlineOmitted", true);
        }
        if (response.hasAttachment()) output.set("attachment", registerArtifact(runtime.save("attachment", response.attachment(), response.attachmentType())));
        return output;
    }

    private ObjectNode run(JsonNode body) throws IOException {
        DebugProbeRunner.fields(body, Set.of("runtime", "plan"));
        RuntimeEntry entry = runtime(body);
        JsonNode plan = body.path("plan").deepCopy();
        DebugProbeRunner.validate(plan);
        if (jobs.values().stream().anyMatch(job -> job.status.equals("running"))) throw new IllegalStateException("one probe may run at a time");
        if (jobs.size() >= 16) jobs.remove(jobs.keySet().iterator().next());
        Job job = new Job(DebugProbeRunner.text(body, "runtime"));
        jobs.put(job.id, job);
        worker.submit(() -> execute(job, entry, plan));
        return DebugProbeRunner.object("job", job.id).put("status", "running");
    }

    private void execute(Job job, RuntimeEntry entry, JsonNode plan) {
        TrajectoryLeaseStore leases = new TrajectoryLeaseStore(project.resolve(".run"));
        String clientLease = null;
        String serverLease = null;
        ObjectNode report = null;
        try {
            clientLease = leases.acquire("client", entry.trajectory, Duration.ofMinutes(10), "agent-probe-" + job.id).path("token").asText();
            boolean serverMutation = false;
            for (JsonNode step : plan.path("steps")) if (step.path("type").asText().equals("request")
                && (step.path("role").asText().equals("server") || step.path("restore").path("role").asText().equals("server"))) serverMutation = true;
            if (serverMutation) serverLease = leases.acquire("server-world", entry.trajectory, Duration.ofMinutes(10), "agent-probe-" + job.id).path("token").asText();
            report = new DebugProbeRunner(entry.runtime, job.cancelled).run(plan);
        } catch (Exception failure) {
            report = DebugProbeRunner.object("status", "failed").put("error", DebugProbeRunner.boundedMessage(failure));
        } finally {
            if (report == null) report = DebugProbeRunner.object("status", "failed").put("error", "probe terminated before reporting");
            for (String token : new String[]{serverLease, clientLease}) if (token != null) {
                try { leases.release(token); }
                catch (IOException error) {
                    report.put("status", "restoration_failed");
                    report.put("leaseCleanupError", DebugProbeRunner.boundedMessage(error));
                }
            }
            ObjectNode artifact = null;
            try {
                synchronized (this) { report.put("frontendToolCallsAtCompletion", toolCalls).put("frontendProcesses", 1); }
                ObjectNode evidence = DebugProbeEvidence.write(entry.runtime, report);
                report.set("evidence", evidence);
                synchronized (this) { collectArtifacts(evidence); }
                artifact = entry.runtime.save("report", DebugJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(report), "application/json");
                synchronized (this) { registerArtifact(artifact); collectArtifacts(report); }
            } catch (Exception failure) {
                report.put("artifactError", DebugProbeRunner.boundedMessage(failure));
                report.put("status", "failed");
            }
            synchronized (this) {
                job.report = report;
                job.artifact = artifact;
                job.status = report.path("status").asText("failed");
            }
        }
    }

    private synchronized void collectArtifacts(JsonNode node) {
        if (node.isObject() && node.has("path") && node.has("sha256") && node.has("mediaType")) registerArtifact((ObjectNode) node);
        else if (node.isContainerNode()) node.forEach(this::collectArtifacts);
    }

    private ObjectNode registerArtifact(ObjectNode artifact) {
        if (artifacts.size() >= 512 && !artifacts.containsKey(artifact.path("name").asText())) throw new IllegalStateException("artifact handle limit exceeded");
        String id = artifact.path("name").asText();
        artifacts.put(id, artifact.deepCopy());
        ObjectNode result = artifact.deepCopy();
        result.put("artifact", id);
        return result;
    }

    private ObjectNode status(JsonNode body) {
        DebugProbeRunner.fields(body, Set.of("job"));
        Job job = job(body);
        ObjectNode result = DebugProbeRunner.object("job", job.id).put("status", job.status);
        if (job.artifact != null) result.set("artifact", registerArtifact(job.artifact));
        if (job.report != null) {
            for (String field : new String[]{"error", "elapsedMs", "counters", "evidence", "artifactError"}) if (job.report.has(field)) result.set(field, job.report.path(field));
            ObjectNode counts = result.putObject("restoration");
            for (JsonNode item : job.report.path("restoration")) {
                String outcome = item.path("status").asText("failed");
                counts.put(outcome, counts.path(outcome).asInt() + 1);
            }
        }
        return result;
    }

    private ObjectNode cancel(JsonNode body) {
        DebugProbeRunner.fields(body, Set.of("job"));
        Job job = job(body);
        job.cancelled.set(true);
        return DebugProbeRunner.object("job", job.id).put("cancellationRequested", true).put("status", job.status);
    }

    private ObjectNode readArtifact(JsonNode body) throws IOException {
        DebugProbeRunner.fields(body, Set.of("artifact", "offset", "length", "image"));
        String id = DebugProbeRunner.text(body, "artifact");
        JsonNode metadata = artifacts.get(id);
        if (metadata == null) throw new IllegalArgumentException("unknown artifact handle");
        Path path = Path.of(metadata.path("path").asText());
        if (Files.isSymbolicLink(path) || !path.toRealPath().startsWith(root.toRealPath())) throw new IOException("artifact no longer belongs to this session");
        if (Files.size(path) > 16L * 1024 * 1024) throw new IOException("artifact exceeds attachment limit");
        byte[] bytes;
        try (var input = Files.newInputStream(path)) { bytes = input.readNBytes(16 * 1024 * 1024 + 1); }
        if (bytes.length > 16 * 1024 * 1024 || !AgentDebugRuntime.sha256(bytes).equals(metadata.path("sha256").asText())) throw new IOException("artifact identity changed or exceeds attachment limit");
        if (body.has("image") && !body.path("image").isBoolean()) throw new IllegalArgumentException("image must be boolean");
        if (body.path("image").asBoolean(false)) {
            if (!metadata.path("mediaType").asText().equals("image/png")) throw new IllegalArgumentException("artifact is not an image");
            return DebugProbeRunner.object("imageData", java.util.Base64.getEncoder().encodeToString(bytes)).put("mediaType", "image/png");
        }
        int offset = (int) DebugProbeRunner.integer(body, "offset", 0, bytes.length, 0);
        int length = (int) DebugProbeRunner.integer(body, "length", 1, 8192, 8192);
        while (offset < bytes.length && (bytes[offset] & 0xC0) == 0x80) offset++;
        int count = Math.min(length, bytes.length - offset);
        while (count > 0 && offset + count < bytes.length && (bytes[offset + count] & 0xC0) == 0x80) count--;
        if (count == 0 && offset < bytes.length) throw new IllegalArgumentException("length must fit one UTF-8 code point");
        if (!Set.of("application/json", "text/markdown").contains(metadata.path("mediaType").asText())) throw new IllegalArgumentException("use image=true for PNG artifacts");
        return DebugProbeRunner.object("artifact", id).put("offset", offset).put("nextOffset", offset + count).put("complete", offset + count == bytes.length)
            .put("text", new String(bytes, offset, count, StandardCharsets.UTF_8));
    }

    private RuntimeEntry runtime(JsonNode body) {
        RuntimeEntry entry = runtimes.get(DebugProbeRunner.text(body, "runtime"));
        if (entry == null) throw new IllegalArgumentException("unknown runtime handle");
        return entry;
    }
    private Job job(JsonNode body) {
        Job job = jobs.get(DebugProbeRunner.text(body, "job"));
        if (job == null) throw new IllegalArgumentException("unknown job handle");
        return job;
    }

    static ArrayNode catalog() {
        ArrayNode result = DebugJson.MAPPER.createArrayNode();
        tool(result, "runtime_resolve", "Resolve and pin exact live endpoint generations for a trajectory.", "trajectory", true);
        tool(result, "runtime_close", "Close persistent connections after probes finish.", "runtime", false);
        tool(result, "debug_describe", "Describe one operation's typed arguments, effects and restoration contract.", "runtime,operation", true);
        tool(result, "debug_query", "Run one bounded read-only query; large data becomes an artifact.", "runtime,operation", true);
        tool(result, "probe_run", "Start one bounded declarative experiment with automatic compensations.", "runtime,plan", false);
        tool(result, "probe_status", "Inspect progress, terminal outcome and restoration evidence.", "job", true);
        tool(result, "probe_cancel", "Request cancellation; the job still performs its restoration phase.", "job", false);
        tool(result, "artifact_read", "Read a bounded artifact window, or explicitly retrieve a PNG for visual inspection.", "artifact", true);
        return result;
    }

    private static void tool(ArrayNode list, String name, String description, String required, boolean readOnly) {
        ObjectNode tool = list.addObject().put("name", name).put("description", description);
        ObjectNode schema = tool.putObject("inputSchema").put("type", "object").put("additionalProperties", false);
        ObjectNode properties = schema.putObject("properties");
        Set<String> fields = switch (name) {
            case "debug_describe" -> Set.of("runtime", "operation", "role");
            case "debug_query" -> Set.of("runtime", "operation", "role", "body", "inlineBytes");
            case "artifact_read" -> Set.of("artifact", "offset", "length", "image");
            default -> Set.of(required.split(","));
        };
        for (String field : fields.stream().sorted().toList()) {
            ObjectNode property = properties.putObject(field);
            if (Set.of("plan", "body").contains(field)) property.put("type", "object");
            else if (Set.of("offset", "length", "inlineBytes").contains(field)) property.put("type", "integer").put("minimum", field.equals("inlineBytes") ? 256 : field.equals("length") ? 1 : 0).put("maximum", field.equals("offset") ? 16777216 : 8192);
            else if (field.equals("image")) property.put("type", "boolean");
            else if (field.equals("role")) property.put("type", "string").putArray("enum").add("client").add("server");
            else property.put("type", "string").put("minLength", 1).put("maxLength", 128);
        }
        ArrayNode requiredFields = schema.putArray("required");
        for (String field : required.split(",")) requiredFields.add(field);
        tool.putObject("annotations").put("readOnlyHint", readOnly).put("destructiveHint", name.equals("probe_run")).put("openWorldHint", false);
    }

    Thread shutdownHook() {
        return new Thread(() -> {
            try { close(); } catch (IOException error) { System.err.println("Probe cleanup: " + error.getMessage()); }
        }, "probe-shutdown");
    }

    @Override public void close() throws IOException {
        synchronized (this) {
            if (closed) return;
            closed = true;
            jobs.values().forEach(job -> job.cancelled.set(true));
        }
        worker.shutdown();
        IOException failure = null;
        try {
            if (!worker.awaitTermination(60, TimeUnit.SECONDS)) {
                worker.shutdownNow();
                if (!worker.awaitTermination(10, TimeUnit.SECONDS)) failure = new IOException("probe cleanup did not finish");
            }
        } catch (InterruptedException interrupted) {
            worker.shutdownNow();
            Thread.currentThread().interrupt();
            failure = new IOException("Interrupted awaiting probe restoration", interrupted);
        }
        for (RuntimeEntry entry : runtimes.values()) try { entry.runtime.close(); }
        catch (IOException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
        runtimes.clear();
        if (failure != null) throw failure;
    }
}
