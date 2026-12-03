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
import de.bixilon.minosoft.debug.DebugJson;
import de.bixilon.minosoft.debug.DebugResponse;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded declarative experiments; results and compensations share the pinned endpoint session. */
final class DebugProbeRunner {
    private static final com.fasterxml.jackson.databind.ObjectMapper PLAN_JSON = DebugJson.MAPPER.copy();
    static {
        PLAN_JSON.getFactory().setStreamReadConstraints(com.fasterxml.jackson.core.StreamReadConstraints.builder()
            .maxNestingDepth(32).maxStringLength(262144).maxNumberLength(64).build());
        PLAN_JSON.enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }
    static JsonNode parse(byte[] bytes) throws IOException {
        if (bytes.length > 1024 * 1024) throw new IOException("agent JSON exceeds 1 MiB");
        return PLAN_JSON.readTree(bytes);
    }
    interface Endpoint {
        DebugResponse call(String role, String operation, JsonNode body, long deadlineMs) throws IOException;
        ObjectNode identity();
        ObjectNode save(String label, byte[] bytes, String mediaType) throws IOException;
        byte[] load(ObjectNode artifact, int maximumBytes) throws IOException;
        ObjectNode counters();
    }

    private final Endpoint endpoint;
    private final AtomicBoolean cancelled;
    private final ObjectNode values = DebugJson.MAPPER.createObjectNode();
    private final ArrayDeque<JsonNode> restores = new ArrayDeque<>();
    private long deadlineNanos;
    private boolean restoring;
    private long retainedBytes;
    private long restoreDeadlineNanos;

    DebugProbeRunner(Endpoint endpoint, AtomicBoolean cancelled) {
        this.endpoint = endpoint;
        this.cancelled = cancelled;
    }

    static void validate(JsonNode plan) throws IOException {
        if (!plan.isObject() || !plan.path("schema").isIntegralNumber() || plan.path("schema").asInt(-1) != 1) throw new IllegalArgumentException("probe schema must be 1");
        if (DebugJson.MAPPER.writeValueAsBytes(plan).length > 262144) throw new IllegalArgumentException("probe plan exceeds 256 KiB");
        boundedTree(plan, 0);
        fields(plan, Set.of("schema", "name", "maxDurationMs", "reference", "steps"));
        text(plan, "name");
        integer(plan, "maxDurationMs", 1, 300000, 120000);
        if (plan.has("reference") && !plan.path("reference").isObject()) throw new IllegalArgumentException("reference must be an object");
        JsonNode steps = plan.path("steps");
        if (!steps.isArray() || steps.isEmpty() || steps.size() > 64) throw new IllegalArgumentException("probe needs 1..64 steps");
        Set<String> names = new HashSet<>();
        Set<String> captures = new HashSet<>();
        for (JsonNode step : steps) {
            fields(step, Set.of(
                "name", "type", "role", "operation", "body", "restore", "assert", "durationMs", "deadlineMs",
                "until", "timeoutMs", "reference", "observed", "region", "pixelThreshold", "flatGradientThreshold"
            ));
            String name = text(step, "name");
            if (names.contains(name)) throw new IllegalArgumentException("duplicate step name: " + name);
            String type = text(step, "type");
            if (!Set.of("query", "request", "await", "capture", "sleep", "compare").contains(type)) throw new IllegalArgumentException("unsupported probe step: " + type);
            Set<String> accepted = new HashSet<>(Set.of("name", "type"));
            if (Set.of("query", "request", "await").contains(type)) accepted.addAll(Set.of("role", "operation", "body", "assert", "deadlineMs"));
            if (type.equals("request")) accepted.add("restore");
            if (type.equals("await")) accepted.addAll(Set.of("until", "timeoutMs"));
            if (type.equals("capture")) accepted.addAll(Set.of("body", "assert"));
            if (type.equals("sleep")) accepted.add("durationMs");
            if (type.equals("compare")) accepted.addAll(Set.of("reference", "observed", "region", "pixelThreshold", "flatGradientThreshold"));
            fields(step, accepted);
            if (Set.of("query", "request", "await").contains(type)) text(step, "operation");
            if (type.equals("request") && !step.path("restore").isObject()) throw new IllegalArgumentException("request steps require a restore operation");
            if (step.has("restore")) {
                JsonNode restore = step.path("restore");
                fields(restore, Set.of("role", "operation", "body", "guard"));
                text(restore, "operation");
            }
            validateRequestFields(step);
            validateOperationBody(step);
            if (step.has("assert")) validateConditions(step.path("assert"));
            if (type.equals("await")) validateConditions(step.path("until"));
            if (step.has("restore")) {
                JsonNode restore = step.path("restore");
                validateRequestFields(restore);
                if (restore.has("guard")) {
                    JsonNode guard = restore.path("guard");
                    fields(guard, Set.of("operation", "body", "match"));
                    text(guard, "operation");
                    validateRequestFields(guard);
                    validateConditions(guard.path("match"));
                }
            }
            if (type.equals("compare")) {
                String reference = text(step, "reference");
                String observed = text(step, "observed");
                if (!captures.contains(reference) || !captures.contains(observed)) {
                    throw new IllegalArgumentException("compare requires two earlier named capture steps");
                }
                validateRegion(step.path("region"));
                integer(step, "pixelThreshold", 0, 255, 8);
                integer(step, "flatGradientThreshold", 0, 255, 0);
            }
            integer(step, "deadlineMs", 1, 30000, 5000);
            integer(step, "timeoutMs", 1, 120000, 10000);
            integer(step, "durationMs", 0, 10000, 0);
            names.add(name);
            if (isCaptureArtifactStep(step, type)) captures.add(name);
        }
    }

    private static boolean isCaptureArtifactStep(JsonNode step, String type) {
        if (type.equals("capture")) return true;
        if (!Set.of("query", "request").contains(type)
            || !step.path("operation").asText().equals("render.capture.collect")) return false;
        JsonNode index = step.path("body").path("index");
        return index.isIntegralNumber() && index.canConvertToInt() && index.intValue() >= 0 && index.intValue() < 16;
    }

    private static void validateRequestFields(JsonNode node) {
        if (node.has("role") && !Set.of("client", "server").contains(node.path("role").asText())) throw new IllegalArgumentException("role must be client or server");
        if (node.has("body") && !node.path("body").isObject()) throw new IllegalArgumentException("body must be an object");
    }

    private static void validateOperationBody(JsonNode node) {
        if (!node.path("operation").asText().equals("input.schedule")) return;
        JsonNode events = node.path("body").path("events");
        if (!events.isArray() || events.isEmpty() || events.size() > 256) {
            throw new IllegalArgumentException("input.schedule requires 1..256 events");
        }
        for (JsonNode event : events) {
            if (!event.isObject()) throw new IllegalArgumentException("input.schedule event must be an object");
            JsonNode code = event.path("code");
            String normalized = code.isTextual() ? code.asText().toLowerCase(java.util.Locale.ROOT) : "";
            if (!(normalized.startsWith("key_") || normalized.startsWith("mouse_button_"))) {
                throw new IllegalArgumentException("input.schedule code must use the KeyCodes wire name");
            }
            String action = event.path("action").asText();
            if (!Set.of("press", "release").contains(action.toLowerCase(java.util.Locale.ROOT))) {
                throw new IllegalArgumentException("input.schedule action must be press or release");
            }
        }
    }

    private static void validateConditions(JsonNode node) {
        if (!node.isObject() || node.isEmpty()) throw new IllegalArgumentException("condition must map JSON pointers to exact values");
        for (var entry : node.properties()) {
            if (!entry.getKey().startsWith("/") || entry.getKey().length() > 1024) throw new IllegalArgumentException("condition needs a bounded JSON pointer");
            com.fasterxml.jackson.core.JsonPointer.compile(entry.getKey());
        }
    }

    ObjectNode run(JsonNode plan) throws IOException {
        validate(plan);
        long started = System.nanoTime();
        deadlineNanos = started + integer(plan, "maxDurationMs", 1, 300000, 120000) * 1_000_000L;
        ObjectNode report = DebugJson.MAPPER.createObjectNode().put("schema", 1).put("name", plan.path("name").asText())
            .put("startedAt", Instant.now().toString()).put("status", "running");
        report.set("endpoints", endpoint.identity());
        values.putObject("results");
        report.set("results", values.path("results"));
        ArrayNode restoration = report.putArray("restoration");
        try {
            if (plan.has("reference")) {
                JsonNode snapshot = call("client", "probe.presentation", object("action", "capture"), 5000).result();
                values.set("reference", snapshot);
                report.set("reference", snapshot.deepCopy());
                ObjectNode restore = object("operation", "probe.presentation");
                restore.set("body", object("action", "restore").put("token", snapshot.path("token").asText()));
                restores.addFirst(restore);
                ObjectNode apply = object("action", "apply").put("token", snapshot.path("token").asText());
                apply.set("values", plan.path("reference"));
                call("client", "probe.presentation", apply, 5000);
            }
            for (JsonNode step : plan.path("steps")) {
                checkActive();
                String name = step.path("name").asText();
                String type = step.path("type").asText();
                JsonNode result;
                if (type.equals("sleep")) {
                    pause(integer(step, "durationMs", 0, 10000, 0));
                    result = object("sleptMs", step.path("durationMs").asLong());
                } else if (type.equals("capture")) {
                    DebugResponse response = call("client", "visual.capture", resolve(step.path("body")), 10000);
                    result = retain(name, response);
                } else if (type.equals("compare")) {
                    result = compare(step);
                } else {
                    String role = step.path("role").asText("client");
                    String operation = step.path("operation").asText();
                    JsonNode body = resolve(step.path("body"));
                    if (type.equals("query") || type.equals("await")) requireRead(role, operation, body);
                    // Arm compensation before mutation: a deadline may expire after work was accepted.
                    if (step.has("restore")) {
                        ObjectNode compensation = step.path("restore").deepCopy();
                        if (!compensation.has("role")) compensation.put("role", role);
                        restores.addFirst(compensation);
                    }
                    long requestDeadline = integer(step, "deadlineMs", 1, 30000, 5000);
                    long until = type.equals("await")
                        ? System.nanoTime() + integer(step, "timeoutMs", 1, 120000, 10000) * 1_000_000L
                        : Long.MAX_VALUE;
                    while (true) {
                        long effectiveDeadline = requestDeadline;
                        if (type.equals("await")) {
                            long remainingNanos = until - System.nanoTime();
                            if (remainingNanos <= 0) throw new IOException("probe condition timed out: " + name);
                            long remainingMillis = Math.max(1L, (remainingNanos + 999_999L) / 1_000_000L);
                            effectiveDeadline = Math.min(effectiveDeadline, remainingMillis);
                        }
                        DebugResponse response = call(role, operation, body, effectiveDeadline);
                        if (type.equals("await") && response.hasAttachment()) throw new IllegalArgumentException("await requires an attachment-free status operation");
                        result = type.equals("await") ? response.result() : retain(name, response);
                        if (!type.equals("await")) break;
                        if (System.nanoTime() >= until) throw new IOException("probe condition timed out: " + name);
                        if (matches(result, step.path("until"))) break;
                        pause(50);
                    }
                }
                retainedBytes = Math.addExact(retainedBytes, DebugJson.MAPPER.writeValueAsBytes(result).length);
                if (retainedBytes > 4L * 1024 * 1024) throw new IOException("probe inline result budget exceeded (4 MiB); use bounded queries");
                ((ObjectNode) values.path("results")).set(name, result);
                if (step.has("assert") && !matches(result, step.path("assert"))) throw new IOException("probe assertion failed: " + name);
            }
            report.put("status", "passed");
        } catch (Exception failure) {
            report.put("status", failure instanceof CancellationException ? "cancelled" : "failed");
            report.put("error", boundedMessage(failure));
        } finally {
            restoring = true;
            restoreDeadlineNanos = System.nanoTime() + 60_000_000_000L;
            while (!restores.isEmpty()) {
                JsonNode restore = restores.removeFirst();
                ObjectNode item = restoration.addObject().put("operation", restore.path("operation").asText());
                try {
                    String role = restore.path("role").asText("client");
                    if (restore.has("guard")) {
                        JsonNode guard = restore.path("guard");
                        JsonNode current = call(role, text(guard, "operation"), resolve(guard.path("body")), 5000).result();
                        if (!matches(current, resolve(guard.path("match")))) throw new IOException("state_conflict: restore guard no longer matches");
                    }
                    JsonNode result = call(role, text(restore, "operation"), resolve(restore.path("body")), 30000).result();
                    byte[] encoded = DebugJson.MAPPER.writeValueAsBytes(result);
                    if (encoded.length <= 65536) item.set("result", result);
                    else item.put("resultOmitted", true).put("resultBytes", encoded.length).put("resultSha256", AgentDebugRuntime.sha256(encoded));
                    item.put("status", result.path("conflict").asBoolean(false) ? "conflict" : "restored");
                } catch (Exception failure) {
                    item.put("status", "failed").put("error", boundedMessage(failure));
                }
            }
            for (JsonNode item : restoration) if (!item.path("status").asText().equals("restored")) report.put("status", "restoration_failed");
            report.put("elapsedMs", (System.nanoTime() - started) / 1_000_000L);
            report.put("finishedAt", Instant.now().toString());
            report.set("counters", endpoint.counters());
        }
        return report;
    }

    private DebugResponse call(String role, String operation, JsonNode body, long deadlineMs) throws IOException {
        checkActive();
        long remaining = ((restoring ? restoreDeadlineNanos : deadlineNanos) - System.nanoTime()) / 1_000_000L;
        if (remaining <= 0) throw new IOException(restoring ? "restoration deadline exceeded" : "execution deadline exceeded");
        deadlineMs = Math.max(1, Math.min(deadlineMs, remaining));
        return endpoint.call(role, operation, body, deadlineMs);
    }

    private void requireRead(String role, String operation, JsonNode body) throws IOException {
        // Older endpoints explicitly expose metadata-unavailable. Known observational v1 operations remain usable.
        if (Set.of("state.sample", "core.ping", "core.status", "core.capabilities", "core.describe", "metrics.snapshot",
            "render.query", "render.shader-source", "render.terrain.summary", "render.terrain.pages", "render.terrain.page",
            "render.terrain.coverage", "world.blocks.sample", "render.capture.collect", "input.schedule.inspect").contains(operation)) return;
        if (Set.of("mods.iris.presentation", "mods.distanthorizons.presentation").contains(operation) && body.isEmpty()) return;
        JsonNode description = call(role, "core.describe", object("name", operation), 5000).result();
        if (!description.path("descriptor").path("effect").asText().equals("read_only")) {
            throw new IllegalArgumentException("query requires read-only metadata: " + operation);
        }
    }

    private JsonNode retain(String name, DebugResponse response) throws IOException {
        JsonNode result = response.result() == null ? DebugJson.MAPPER.nullNode() : response.result().deepCopy();
        if (!response.hasAttachment()) return result;
        ObjectNode wrapped = DebugJson.MAPPER.createObjectNode();
        wrapped.set("result", result);
        wrapped.set("artifact", endpoint.save(name, response.attachment(), response.attachmentType()));
        return wrapped;
    }

    private ObjectNode compare(JsonNode step) throws IOException {
        String referenceName = text(step, "reference");
        String observedName = text(step, "observed");
        ObjectNode referenceArtifact = capturedArtifact(referenceName);
        ObjectNode observedArtifact = capturedArtifact(observedName);
        BufferedImage reference = readPng(referenceArtifact);
        BufferedImage observed = readPng(observedArtifact);
        MotionNoiseAnalyzer.Region region = region(step.path("region"));
        int pixelThreshold = (int) integer(step, "pixelThreshold", 0, 255, 8);
        int flatGradientThreshold = (int) integer(step, "flatGradientThreshold", 0, 255, 0);
        MotionNoiseAnalyzer.Metrics metrics = MotionNoiseAnalyzer.compare(
            reference,
            observed,
            region,
            pixelThreshold,
            flatGradientThreshold
        );
        ObjectNode result = DebugJson.MAPPER.createObjectNode()
            .put("reference", referenceName)
            .put("observed", observedName)
            .put("pixelThreshold", pixelThreshold)
            .put("flatGradientThreshold", flatGradientThreshold)
            .put("pixels", metrics.pixels())
            .put("changedPixels", metrics.changedPixels())
            .put("changedRatio", metrics.changedRatio())
            .put("meanAbsoluteRgbError", metrics.meanAbsoluteRgbError())
            .put("meanAbsoluteLumaError", metrics.meanAbsoluteLumaError())
            .put("rootMeanSquareLumaError", metrics.rootMeanSquareLumaError())
            .put("p95LumaError", metrics.p95LumaError())
            .put("flatPixels", metrics.flatPixels())
            .put("flatChangedPixels", metrics.flatChangedPixels())
            .put("flatChangedRatio", metrics.flatChangedRatio())
            .put("flatMeanAbsoluteLumaError", metrics.flatMeanAbsoluteLumaError())
            .put("interpretation", "descriptive_only");
        MotionNoiseAnalyzer.Region measured = region == null
            ? new MotionNoiseAnalyzer.Region(0, 0, reference.getWidth(), reference.getHeight())
            : region;
        result.putObject("region").put("x", measured.x()).put("y", measured.y())
            .put("width", measured.width()).put("height", measured.height());
        return result;
    }

    private ObjectNode capturedArtifact(String name) {
        JsonNode artifact = values.path("results").path(name).path("artifact");
        if (!artifact.isObject() || !artifact.path("mediaType").asText().equals("image/png")) {
            throw new IllegalArgumentException("compare step is not a captured PNG artifact: " + name);
        }
        return (ObjectNode) artifact;
    }

    private BufferedImage readPng(ObjectNode artifact) throws IOException {
        byte[] bytes = endpoint.load(artifact, 16 * 1024 * 1024);
        try (var stream = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
            if (stream == null) throw new IOException("could not inspect captured image");
            var readers = javax.imageio.ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("captured artifact is not a supported image");
            javax.imageio.ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                if (!reader.getFormatName().equalsIgnoreCase("png")) throw new IOException("captured artifact is not PNG data");
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > 4_000_000L) {
                    throw new IOException("captured image exceeds the 4 megapixel comparison limit");
                }
                BufferedImage image = reader.read(0);
                if (image == null || image.getWidth() != width || image.getHeight() != height) {
                    throw new IOException("captured image dimensions changed during decode");
                }
                return image;
            } finally {
                reader.dispose();
            }
        }
    }

    private static MotionNoiseAnalyzer.Region region(JsonNode node) {
        if (node.isMissingNode()) return null;
        return new MotionNoiseAnalyzer.Region(
            (int) integer(node, "x", 0, 65535, 0),
            (int) integer(node, "y", 0, 65535, 0),
            (int) integer(node, "width", 1, 65535, 1),
            (int) integer(node, "height", 1, 65535, 1)
        );
    }

    private static void validateRegion(JsonNode node) {
        if (node.isMissingNode()) return;
        fields(node, Set.of("x", "y", "width", "height"));
        for (String field : Set.of("x", "y", "width", "height")) {
            if (!node.has(field)) throw new IllegalArgumentException("compare region requires " + field);
        }
        MotionNoiseAnalyzer.Region region = region(node);
        if ((long) region.width() * region.height() > 4_000_000L) {
            throw new IllegalArgumentException("compare region exceeds 4 megapixels");
        }
    }

    JsonNode resolve(JsonNode node) {
        if (node.isMissingNode()) return DebugJson.MAPPER.createObjectNode();
        if (node.isObject() && node.has("$ref")) {
            fields(node, Set.of("$ref", "add"));
            String pointer = node.path("$ref").asText();
            if (!pointer.startsWith("/") || pointer.length() > 1024) throw new IllegalArgumentException("reference must be a bounded JSON pointer");
            JsonNode found = values.at(pointer);
            if (found.isMissingNode()) throw new IllegalArgumentException("unresolved probe reference: " + pointer);
            if (node.has("add")) {
                if (!found.isIntegralNumber() || !node.path("add").isIntegralNumber()) throw new IllegalArgumentException("add requires integer frame values");
                return DebugJson.MAPPER.getNodeFactory().numberNode(Math.addExact(found.longValue(), node.path("add").longValue()));
            }
            return found.deepCopy();
        }
        if (node.isObject()) {
            ObjectNode result = DebugJson.MAPPER.createObjectNode();
            node.properties().forEach(entry -> result.set(entry.getKey(), resolve(entry.getValue())));
            return result;
        }
        if (node.isArray()) {
            ArrayNode result = DebugJson.MAPPER.createArrayNode();
            node.forEach(value -> result.add(resolve(value)));
            return result;
        }
        return node.deepCopy();
    }

    static boolean matches(JsonNode result, JsonNode conditions) {
        if (!conditions.isObject() || conditions.isEmpty()) throw new IllegalArgumentException("condition must map JSON pointers to exact values");
        for (var entry : conditions.properties()) {
            if (!entry.getKey().startsWith("/") || !result.at(entry.getKey()).equals(entry.getValue())) return false;
        }
        return true;
    }

    private void checkActive() {
        if (restoring) return;
        if (cancelled.get() || Thread.currentThread().isInterrupted()) throw new CancellationException("probe cancelled");
        if (System.nanoTime() >= deadlineNanos) throw new CancellationException("probe execution deadline exceeded");
    }

    private void pause(long millis) {
        long end = System.nanoTime() + millis * 1_000_000L;
        while (System.nanoTime() < end) {
            checkActive();
            try { Thread.sleep(Math.min(25, Math.max(1, (end - System.nanoTime()) / 1_000_000L))); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new CancellationException("probe interrupted"); }
        }
    }

    static long integer(JsonNode node, String key, long min, long max, long fallback) {
        if (!node.has(key)) return fallback;
        JsonNode value = node.path(key);
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < min || value.longValue() > max) throw new IllegalArgumentException(key + " outside " + min + ".." + max);
        return value.longValue();
    }

    static String text(JsonNode node, String key) {
        JsonNode value = node.path(key);
        if (!value.isTextual() || !value.textValue().matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")) throw new IllegalArgumentException(key + " must be a bounded identifier");
        return value.textValue();
    }

    static void fields(JsonNode node, Set<String> allowed) {
        if (!node.isObject()) throw new IllegalArgumentException("expected an object");
        for (var entry : node.properties()) if (!allowed.contains(entry.getKey())) throw new IllegalArgumentException("unsupported field: " + entry.getKey());
    }

    private static void boundedTree(JsonNode node, int depth) {
        if (depth > 16 || node.size() > 256 || (node.isTextual() && node.textValue().length() > 4096)) throw new IllegalArgumentException("probe JSON exceeds nesting/collection/string limit");
        if (node.isContainerNode()) node.forEach(child -> boundedTree(child, depth + 1));
    }

    static String boundedMessage(Exception error) {
        String value = error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
        return value.length() > 1024 ? value.substring(0, 1024) : value;
    }

    static ObjectNode object(String key, String value) { return DebugJson.MAPPER.createObjectNode().put(key, value); }
    static ObjectNode object(String key, long value) { return DebugJson.MAPPER.createObjectNode().put(key, value); }
}
