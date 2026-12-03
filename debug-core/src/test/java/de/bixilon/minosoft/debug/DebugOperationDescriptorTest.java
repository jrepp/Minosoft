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
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

package de.bixilon.minosoft.debug;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebugOperationDescriptorTest {
    @Test
    void descriptorCopiesSchemasAndPublishesStableMetadata() {
        ObjectNode request = objectSchema(false);
        request.withObject("properties").putObject("view")
            .put("type", "string")
            .put("maxLength", 128);
        DebugOperationDescriptor descriptor = DebugOperationDescriptor.builder("Sample one state view.")
            .role(DebugOperationDescriptor.Role.BOTH)
            .ownerThread(DebugOperationDescriptor.OwnerThread.IMMUTABLE_SNAPSHOT)
            .effect(DebugOperationDescriptor.Effect.READ_ONLY)
            .requestSchema(request)
            .responseSchema(objectSchema(true))
            .restoration(DebugOperationDescriptor.Restoration.none())
            .attachment(DebugOperationDescriptor.Attachment.none())
            .build();

        request.withObject("properties").remove("view");
        descriptor.requestSchema().withObject("properties").remove("view");

        assertTrue(descriptor.requestSchema().path("properties").has("view"));
        assertEquals("read_only", descriptor.toJson().path("effect").asText());
        assertEquals("both", descriptor.toJson().path("role").asText());
        assertEquals(1, descriptor.toJson().path("schemaVersion").asInt());
        assertEquals("none", descriptor.toJson().path("restoration").path("kind").asText());
    }

    @Test
    void rejectsExecutableUnboundedAndMalformedSchemaMetadata() {
        ObjectNode reference = objectSchema(false).put("$ref", "file:///tmp/schema");
        assertThrows(IllegalArgumentException.class, () -> descriptor(reference));

        ObjectNode tooManyFields = objectSchema(false);
        for (int index = 0; index <= DebugOperationDescriptor.MAX_SCHEMA_FIELDS; index++) {
            tooManyFields.withObject("properties").putObject("field" + index).put("type", "string");
        }
        assertThrows(IllegalArgumentException.class, () -> descriptor(tooManyFields));

        ObjectNode reversedBounds = objectSchema(false);
        reversedBounds.withObject("properties").putObject("items")
            .put("type", "array")
            .put("minItems", 4)
            .put("maxItems", 3)
            .set("items", DebugJson.MAPPER.createObjectNode().put("type", "string"));
        assertThrows(IllegalArgumentException.class, () -> descriptor(reversedBounds));

        ObjectNode unknownRequired = objectSchema(false);
        unknownRequired.withArray("required").add("missing");
        assertThrows(IllegalArgumentException.class, () -> descriptor(unknownRequired));

        ObjectNode deeplyNested = objectSchema(false);
        ObjectNode nested = deeplyNested.withObject("properties").putObject("nested").put("type", "array");
        for (int depth = 0; depth < DebugOperationDescriptor.MAX_SCHEMA_DEPTH; depth++) {
            nested = nested.putObject("items").put("type", "array");
        }
        assertThrows(IllegalArgumentException.class, () -> descriptor(deeplyNested));

        ObjectNode oversized = objectSchema(false);
        for (int index = 0; index < 32; index++) {
            oversized.withObject("properties").putObject("field" + index)
                .put("type", "string")
                .put("description", "x".repeat(1_000));
        }
        assertThrows(IllegalArgumentException.class, () -> descriptor(oversized));

        assertThrows(IllegalArgumentException.class, () -> new DebugOperationDescriptor.Attachment(
            DebugOperationDescriptor.AttachmentKind.REQUIRED,
            List.of("image/png"),
            DebugFrameCodec.DEFAULT_MAX_PAYLOAD + 1
        ));
        assertThrows(IllegalArgumentException.class, () -> DebugOperationDescriptor.Restoration.relatedOperation(null, null));
    }

    @Test
    void namespacedRegistrarPropagatesDescriptorAndCleansRegistrations() throws Exception {
        DebugOperationRegistry registry = new DebugOperationRegistry();
        List<AutoCloseable> owned = new ArrayList<>();
        ModDebugRegistrar registrar = ModDebugRegistrar.namespaced(registry, "mod:test@1", "mods.test.", owned::add);
        DebugOperationDescriptor descriptor = descriptor(DebugOperationDescriptor.emptyObjectSchema());

        AutoCloseable typed = registrar.operation("summary", descriptor, (context, body) ->
            CompletableFuture.completedFuture(DebugOperationResult.json(DebugJson.MAPPER.createObjectNode()))
        );
        assertEquals(descriptor, registry.find("mods.test.summary").descriptor().orElseThrow());
        typed.close();
        assertEquals(null, registry.find("mods.test.summary"));

        AutoCloseable legacy = registrar.operation("legacy", (context, body) ->
            CompletableFuture.completedFuture(DebugOperationResult.json(DebugJson.MAPPER.createObjectNode()))
        );
        assertTrue(registry.find("mods.test.legacy").descriptor().isEmpty());
        legacy.close();

        ModDebugRegistrar rejecting = ModDebugRegistrar.namespaced(
            registry,
            "mod:test@1",
            "mods.test.",
            registration -> { throw new IllegalStateException("ownership rejected"); }
        );
        assertThrows(IllegalStateException.class, () -> rejecting.operation("rejected", descriptor, (context, body) ->
            CompletableFuture.completedFuture(DebugOperationResult.json(DebugJson.MAPPER.createObjectNode()))
        ));
        assertEquals(null, registry.find("mods.test.rejected"));
        assertFalse(owned.isEmpty());
    }

    @Test
    void connectionCleanupIsBoundedRemovableAndRunsEveryRetainedCallback() throws Exception {
        DebugConnectionLifecycle lifecycle = new DebugConnectionLifecycle("fixture-connection");
        AtomicInteger calls = new AtomicInteger();
        List<AutoCloseable> registrations = new ArrayList<>();
        for (int index = 0; index < DebugConnectionLifecycle.MAX_CLOSE_CALLBACKS; index++) {
            registrations.add(lifecycle.onClose(calls::incrementAndGet));
        }
        DebugOperationException overflow = assertThrows(DebugOperationException.class,
            () -> lifecycle.onClose(calls::incrementAndGet));
        assertEquals("limit_exceeded", overflow.code());

        registrations.get(0).close();
        lifecycle.close();
        lifecycle.close();

        assertEquals(DebugConnectionLifecycle.MAX_CLOSE_CALLBACKS - 1, calls.get());
    }

    private static DebugOperationDescriptor descriptor(ObjectNode requestSchema) {
        return DebugOperationDescriptor.builder("Test operation.")
            .role(DebugOperationDescriptor.Role.CLIENT)
            .ownerThread(DebugOperationDescriptor.OwnerThread.TRANSPORT)
            .effect(DebugOperationDescriptor.Effect.READ_ONLY)
            .requestSchema(requestSchema)
            .responseSchema(objectSchema(true))
            .restoration(DebugOperationDescriptor.Restoration.none())
            .attachment(DebugOperationDescriptor.Attachment.none())
            .build();
    }

    private static ObjectNode objectSchema(boolean additionalProperties) {
        ObjectNode schema = DebugJson.MAPPER.createObjectNode().put("type", "object");
        schema.putObject("properties");
        schema.putArray("required");
        schema.put("additionalProperties", additionalProperties);
        return schema;
    }
}
