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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ServeTest {
    @Test
    void boundedRequests(@TempDir Path root) throws Exception {
        var service = new Serve(root, root);
        assertFalse(service.reply("bad").path("ok").asBoolean());
        assertFalse(service.reply("{\"op\":\"capabilities\"}{}").path("ok").asBoolean());
        assertFalse(service.reply("{\"op\":\"render\",\"job\":\"../escape\",\"front\":0}").path("ok").asBoolean());
        var capabilities = service.reply("{\"op\":\"capabilities\"}");
        assertTrue(capabilities.path("ok").asBoolean());
        assertTrue(capabilities.path("keys").asBoolean());
        String render = "{\"op\":\"render\",\"job\":\"0123456789abcdef0123456789abcdef\",\"front\":180";
        assertEquals("Unknown job", service.reply(render + "}").path("error").asText());
        assertEquals("Unknown job", service.reply(render + ",\"keys\":true}").path("error").asText());
        assertEquals("Unknown job", service.reply(render + ",\"keys\":false}").path("error").asText());
        assertEquals("Invalid render request", service.reply(render + ",\"keys\":\"true\"}").path("error").asText());
        assertEquals("Invalid render request", service.reply(render + ",\"other\":true}").path("error").asText());
        var lines = new ByteArrayInputStream("hello\nworld".getBytes(StandardCharsets.UTF_8));
        assertEquals("hello", Serve.readLine(lines));
        assertEquals("world", Serve.readLine(lines));
        assertNull(Serve.readLine(lines));
        assertThrows(IOException.class, () -> Serve.readLine(new ByteArrayInputStream(new byte[1025])));
    }

    @Test
    void rejectsAliasAndStaleOutput(@TempDir Path root) throws Exception {
        var service = new Serve(root, root);
        String id = "0123456789abcdef0123456789abcdef";
        String message = "{\"op\":\"render\",\"job\":\""+id+"\",\"front\":180}";
        var job = Files.createDirectory(root.resolve(id));
        var candidate = Files.createDirectory(job.resolve("candidate"));
        Files.createDirectory(candidate.resolve("textures"));
        Files.writeString(candidate.resolve("manifest.json"), "{\"textures\":[{\"path\":\"textures/texture-01.png\"}]}");
        Files.createFile(candidate.resolve("source.bbmodel"));
        Files.createFile(candidate.resolve("fixture.geo.json"));
        Files.createFile(candidate.resolve("fixture.animation.json"));
        var file = candidate.resolve("textures/texture-01.png");
        Files.createSymbolicLink(file, candidate.resolve("fixture.geo.json"));
        assertThrows(IOException.class, () -> Serve.checkCandidate(candidate));
        Files.delete(file);
        Files.createFile(file);
        Files.createFile(job.resolve("render.log"));
        assertFalse(service.reply(message).path("ok").asBoolean());
    }
}
