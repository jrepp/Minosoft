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

import com.fasterxml.jackson.databind.node.ObjectNode;
import de.bixilon.minosoft.debug.DebugJson;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** FORGE-12. One private spool and one isolated native render at a time per parent. */
public final class Serve {
    private final Path project;
    private final Path spool;

    Serve(Path project, Path spool) throws IOException {
        this.project = project;
        this.spool = spool.toRealPath();
        if (!Files.isDirectory(this.spool)) throw new IOException("Expected an existing spool directory");
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        if (args.length != 1) throw new IllegalArgumentException("Usage: ./play.sh serve SPOOL");
        var service = new Serve(Path.of(System.getProperty("minosoft.project")), Path.of(args[0]));
        var input = new BufferedInputStream(System.in);
        for (String line; (line = readLine(input)) != null;) {
            System.out.println(service.reply(line));
        }
    }

    static String readLine(InputStream input) throws IOException {
        var bytes = new ByteArrayOutputStream();
        while (true) {
            int next = input.read();
            if (next == -1 && bytes.size() == 0) return null;
            if (next == -1 || next == '\n') return bytes.toString(StandardCharsets.UTF_8);
            if (bytes.size() >= 1024) throw new IOException("Oversized request");
            bytes.write(next);
        }
    }

    ObjectNode reply(String line) throws InterruptedException {
        var result = DebugJson.MAPPER.createObjectNode().put("schema", 1);
        try {
            var request = DebugJson.MAPPER.reader().with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(line);
            if (request == null || !request.isObject()) throw new IOException("Expected a request");
            String op = request.path("op").asText();
            if (op.equals("capabilities") && request.size() == 1) {
                return result.put("ok", true).put("renderer", "gecko-native").put("views", 8).put("samples", 8).put("maxClips", 16)
                    .put("keys", true).put("maxKeysPerClip", 32).put("maxKeysPerActor", 512);
            }
            String id = request.path("job").asText();
            int front = request.path("front").asInt(-1);
            var keys = request.get("keys");
            if (!op.equals("render") || request.size() != (keys == null ? 3 : 4) ||
                    (keys != null && !keys.isBoolean()) || !id.matches("[a-f0-9]{32}") ||
                    !request.path("front").isInt() || (front != 0 && front != 180)) throw new IOException("Invalid render request");
            result.put("job", id);
            Path dir = spool.resolve(id);
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unknown job");
            checkCandidate(dir.resolve("candidate"));
            // Gradle regenerates the consumer JAR in place. CLI batches and workspace
            // requests sharing this spool must never read it mid-write.
            try (var channel = FileChannel.open(spool.resolve("renderer.lock"), StandardOpenOption.WRITE,
                    StandardOpenOption.CREATE, LinkOption.NOFOLLOW_LINKS);
                    var lock = channel.lock()) {
                if (!lock.isValid()) throw new IOException("Lost renderer lock");
                render(dir, front, keys != null && keys.booleanValue());
            }
            return result.put("ok", true);
        } catch (IOException | IllegalArgumentException e) {
            return result.put("ok", false).put("error", e.getMessage());
        }
    }

    static void checkCandidate(Path root) throws IOException {
        for (String name : List.of("manifest.json", "source.bbmodel", "fixture.geo.json", "fixture.animation.json", "textures/texture-01.png")) {
            Path file = root.resolve(name);
            if (!file.toRealPath().equals(file) || !Files.isRegularFile(file) || Files.size(file) > 8388608L) {
                throw new IOException("Invalid candidate file " + name);
            }
        }
        Path manifest = root.resolve("manifest.json");
        if (Files.size(manifest) > 65536L) throw new IOException("Oversized manifest");
        var textures = DebugJson.MAPPER.readTree(Files.readAllBytes(manifest)).path("textures");
        if (!textures.isArray() || textures.size() != 1 || !"textures/texture-01.png".equals(textures.path(0).path("path").asText())) {
            throw new IOException("Expected a single staged atlas");
        }
    }

    private void render(Path dir, int front, boolean keys) throws IOException, InterruptedException {
        Path output = dir.resolve("native");
        Path log = Files.createFile(dir.resolve("render.log"));
        var builder = new ProcessBuilder(project.resolve("gradlew").toString(), "--offline", ":geckoCandidateRenderTest",
            "-PgeckoCandidate=" + dir.resolve("candidate"), "-PgeckoCandidateRenderOutput=" + output,
            "-PgeckoSheetFront=" + front);
        if (keys) builder.command().add("-PgeckoSheetKeys=true");
        builder.environment().put("JAVA_HOME", System.getProperty("java.home"));
        Process task = builder.directory(project.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            if (!task.waitFor(10, TimeUnit.MINUTES)) throw new IOException("Native render timed out");
            if (task.exitValue() != 0 || !Files.isRegularFile(output.resolve("manifest.json"))) {
                throw new IOException("Native render failed or unsupported. See render.log");
            }
        } finally {
            if (task.isAlive()) task.destroyForcibly();
        }
    }
}
