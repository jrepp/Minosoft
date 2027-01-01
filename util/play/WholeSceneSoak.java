/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.bixilon.minosoft.debug.DebugJson;
import de.bixilon.minosoft.debug.DebugPaths;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;

/** LANTERN-1/4: bounded steady-scene soak using the existing pinned debug session and journals. */
final class WholeSceneSoak {
    @FunctionalInterface
    private interface Restore { JsonNode run() throws Exception; }
    private final AgentDebugRuntime runtime;
    private final ArrayDeque<Map.Entry<String, Restore>> restores = new ArrayDeque<>();
    private final ObjectNode report = DebugJson.MAPPER.createObjectNode();
    private long restoreDeadline;

    private WholeSceneSoak(AgentDebugRuntime runtime) { this.runtime = runtime; }

    public static void main(String[] args) throws Exception {
        if (args.length != 4 || !args[0].matches("whole-scene-[A-Za-z0-9._-]{1,100}")) {
            throw new IllegalArgumentException("Usage: WholeSceneSoak whole-scene-TRAJECTORY PLAN SECONDS OUTPUT");
        }
        int seconds = Integer.parseInt(args[2]);
        if (seconds < 10 || seconds > 1800) throw new IllegalArgumentException("duration must be 10..1800 seconds");
        Path planFile = Path.of(args[1]).toAbsolutePath();
        if (Files.size(planFile) > 262144) throw new IllegalArgumentException("plan exceeds 256 KiB");
        JsonNode plan = DebugProbeRunner.parse(Files.readAllBytes(planFile));
        DebugProbeRunner.validate(plan);
        Path output = Path.of(args[3]).toAbsolutePath();
        if (Files.exists(output)) throw new IllegalArgumentException("output already exists");
        Files.createDirectories(output);
        Path project = Path.of(System.getProperty("minosoft.project", ".")).toAbsolutePath();
        TrajectoryLeaseStore leases = new TrajectoryLeaseStore(project.resolve(".run"));
        String lease = leases.acquire("client", args[0], Duration.ofSeconds(seconds + 300L), "whole-scene-soak").path("token").asText();
        try (AgentDebugRuntime runtime = new AgentDebugRuntime(DebugPaths.system(), args[0], output.resolve("artifacts"))) {
            WholeSceneSoak soak = new WholeSceneSoak(runtime);
            Thread owner = Thread.currentThread();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                owner.interrupt();
                try {
                    owner.join(65000L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }, "whole-scene-soak-restoration"));
            soak.report.put("schema", 1).put("workload", "whole-scene-stationary-particle-refresh-10s")
                .put("startedAt", Instant.now().toString()).put("requestedSeconds", seconds)
                .put("javaVersion", System.getProperty("java.version")).put("os", System.getProperty("os.name"))
                .put("osVersion", System.getProperty("os.version")).put("architecture", System.getProperty("os.arch"))
                .put("planSha256", AgentDebugRuntime.sha256(Files.readAllBytes(planFile)))
                .put("fullAcceptance", "INCOMPLETE").put("humanVisualAcceptance", "UNREVIEWED");
            soak.report.set("endpoints", runtime.identity());
            Exception failure = null;
            try {
                soak.run(plan, seconds);
                soak.report.put("execution", "PASS");
            } catch (Exception error) {
                failure = error;
                soak.report.put("execution", "FAIL").put("error", error.toString());
            } finally {
                boolean restored = soak.restoreAll();
                soak.report.put("restored", restored).put("finishedAt", Instant.now().toString());
                DebugJson.MAPPER.writerWithDefaultPrettyPrinter().writeValue(output.resolve("report.json").toFile(), soak.report);
                if (!restored && failure == null) failure = new IllegalStateException("soak restoration incomplete");
            }
            if (failure != null) throw failure;
        } finally {
            leases.release(lease);
        }
    }

    private JsonNode call(String operation, JsonNode body) throws Exception {
        long deadline = restoreDeadline == 0L ? 30000L : Math.min(30000L, (restoreDeadline - System.nanoTime()) / 1_000_000L);
        if (deadline <= 0L) throw new IllegalStateException("restoration deadline exceeded");
        return runtime.call("client", operation, body, deadline).result();
    }

    private static ObjectNode object() { return DebugJson.MAPPER.createObjectNode(); }

    private JsonNode body(JsonNode plan, String name) {
        for (JsonNode step : plan.path("steps")) if (step.path("name").asText().equals(name)) return step.path("body").deepCopy();
        throw new IllegalArgumentException("missing setup step: " + name);
    }

    private void checkpoint(String operation, JsonNode values) throws Exception {
        JsonNode captured = call(operation, object().put("action", "capture"));
        report.set(operation, captured.deepCopy());
        String token = captured.path("token").asText();
        restores.push(Map.entry(operation, () -> call(operation, object().put("action", "restore").put("token", token))));
        ObjectNode apply = object().put("action", "apply").put("token", token);
        apply.set("values", values);
        call(operation, apply);
    }

    private void run(JsonNode plan, int seconds) throws Exception {
        JsonNode initial = call("state.sample", object().put("view", "client.player"));
        report.set("initial", initial);
        if (!initial.path("player").path("gamemode").asText().equals("creative")) throw new IllegalStateException("creative local fixture required");
        JsonNode empty = call("world.blocks.sample", body(plan, "emptyStage"));
        if (empty.path("notLoaded").asInt(-1) != 0 || empty.path("palette").size() != 1
                || !empty.path("palette").get(0).asText().equals("minecraft:air")) throw new IllegalStateException("stage must be loaded and empty");
        checkpoint("probe.presentation", plan.path("reference"));
        checkpoint("mods.iris.probe", body(plan, "profile").path("values"));
        call("visual.prepare-reference", body(plan, "clearGui"));
        ObjectNode placement = (ObjectNode) body(plan, "stage");
        ObjectNode removal = placement.deepCopy();
        for (JsonNode block : removal.path("blocks")) ((ObjectNode) block).put("state", "minecraft:air");
        ObjectNode pose = object();
        for (String key : new String[]{"x", "y", "z", "yaw", "pitch"}) pose.set(key, initial.path("player").path(key));
        removal.set("camera", pose);
        JsonNode[] expectedStage = {null};
        restores.push(Map.entry("stage", () -> {
            JsonNode current = call("world.blocks.sample", body(plan, "emptyStage"));
            if (expectedStage[0] != null && (!current.path("palette").equals(expectedStage[0].path("palette"))
                    || !current.path("runs").equals(expectedStage[0].path("runs")))) {
                throw new IllegalStateException("stage changed under another owner; preserving it");
            }
            JsonNode currentPlayer = call("state.sample", object().put("view", "client.player")).path("player");
            boolean poseMatches = true;
            for (String key : new String[]{"x", "y", "z", "yaw", "pitch"}) {
                poseMatches &= Math.abs(currentPlayer.path(key).asDouble() - placement.path("camera").path(key).asDouble()) < 0.01;
            }
            if (!poseMatches) removal.remove("camera");
            JsonNode result = call("content.place-blocks", removal);
            ((ObjectNode) result).put("conflict", !poseMatches);
            return result;
        }));
        call("content.place-blocks", placement);
        expectedStage[0] = call("world.blocks.sample", body(plan, "emptyStage"));
        ObjectNode actor = (ObjectNode) body(plan, "actor");
        restores.push(Map.entry("actor", () -> {
            ObjectNode removeActor = actor.deepCopy().put("function", "minosoft_acceptance:naturalist_snake/remove");
            JsonNode current = call("state.sample", object().put("view", "client.player")).path("player");
            ObjectNode currentPose = object();
            for (String key : new String[]{"x", "y", "z", "yaw", "pitch"}) currentPose.set(key, current.path(key));
            removeActor.set("camera", currentPose);
            return call("content.execute-local", removeActor);
        }));
        call("content.execute-local", actor);
        restores.push(Map.entry("held", () -> call("render.prepare-translucent-held-item", object().put("enabled", false))));
        call("render.prepare-translucent-held-item", body(plan, "held"));
        call("render.terrain.flush-idle", object().put("condition", "ALL").put("timeoutMs", 29000));
        JsonNode warmBefore = call("render.substrate", object());
        Thread.sleep(10000);
        call("content.execute-local", body(plan, "particlePose"));
        restores.push(Map.entry("particle", () -> call("render.prepare-translucent-particle", object().put("enabled", false))));
        call("render.prepare-translucent-particle", object().put("enabled", true));
        call("content.execute-local", body(plan, "restoreScenePose"));
        Thread.sleep(1000);
        JsonNode before = call("render.substrate", object());
        report.set("before", before);
        var drawControls = report.putObject("producerWarmupDrawDeltas");
        for (String prefix : new String[]{"HAND/", "ENTITIES/ENTITY/gbuffers_entities/", "BLOCK_ENTITIES/", "PARTICLES_TRANSLUCENT/"}) {
            long delta = draws(before, prefix) - draws(warmBefore, prefix);
            drawControls.put(prefix, delta);
            if (delta <= 0) throw new IllegalStateException("required scene producer did not draw: " + prefix);
        }
        report.set("metricsBefore", call("metrics.snapshot", object()));
        long started = System.nanoTime();
        var samples = report.putArray("samples");
        for (int elapsed = 10; elapsed <= seconds; elapsed += 10) {
            long wait = started + Duration.ofSeconds(elapsed).toNanos() - System.nanoTime();
            if (wait > 0) Thread.sleep(Duration.ofNanos(wait));
            ObjectNode sample = samples.addObject().put("elapsedNanos", System.nanoTime() - started);
            sample.set("metrics", call("metrics.snapshot", object()));
            JsonNode state = call("state.sample", object().put("view", "client.entities"));
            sample.set("state", state);
            for (String key : new String[]{"x", "y", "z", "yaw", "pitch"}) {
                if (Math.abs(state.path("player").path(key).asDouble() - placement.path("camera").path(key).asDouble()) >= 0.01) {
                    throw new IllegalStateException("scene pose changed; aborting measured workload");
                }
            }
            // A fixed ten-second refresh keeps the bounded 400-tick particle present.
            if (elapsed < seconds) {
                call("render.prepare-translucent-particle", object().put("enabled", false));
                call("content.execute-local", body(plan, "particlePose"));
                call("render.prepare-translucent-particle", object().put("enabled", true));
                call("content.execute-local", body(plan, "restoreScenePose"));
            }
            if (elapsed % 60 == 0) System.out.println("whole-scene soak: " + elapsed + "/" + seconds + " seconds");
        }
        report.put("measuredNanos", System.nanoTime() - started);
        report.set("metricsAfter", call("metrics.snapshot", object()));
        report.set("after", call("render.substrate", object()));
    }

    private static long draws(JsonNode substrate, String prefix) {
        long count = 0;
        for (var entry : substrate.path("shaderPrograms").path("submittedSceneDraws").properties()) {
            if (entry.getKey().startsWith(prefix)) count = Math.addExact(count, entry.getValue().asLong());
        }
        return count;
    }

    private boolean restoreAll() {
        boolean restored = true;
        restoreDeadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        var results = report.putArray("restoration");
        while (!restores.isEmpty()) {
            var action = restores.pop();
            var row = results.addObject().put("name", action.getKey());
            try {
                JsonNode result = action.getValue().run();
                row.set("result", result);
                boolean conflict = result.path("conflict").asBoolean(false);
                row.put("status", conflict ? "CONFLICT" : "RESTORED");
                restored &= !conflict;
            } catch (Exception error) {
                restored = false;
                row.put("status", "FAIL").put("error", error.toString());
            }
        }
        return restored;
    }
}
