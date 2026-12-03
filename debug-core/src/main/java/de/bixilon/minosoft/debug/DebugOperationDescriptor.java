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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Immutable, bounded discovery metadata for one debug operation. */
public final class DebugOperationDescriptor {
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_ENCODED_BYTES = 24 * 1024;
    public static final int MAX_SCHEMA_DEPTH = 8;
    public static final int MAX_SCHEMA_NODES = 512;
    public static final int MAX_SCHEMA_FIELDS = 128;

    private static final int MAX_SUMMARY_LENGTH = 512;
    private static final int MAX_DESCRIPTION_LENGTH = 1_024;
    private static final int MAX_ENUM_VALUES = 64;
    private static final int MAX_MEDIA_TYPES = 8;
    private static final Pattern FIELD_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]{0,63}");
    private static final Pattern OPERATION_NAME = Pattern.compile("[a-z][a-z0-9_.-]*");
    private static final Pattern MEDIA_TYPE = Pattern.compile("[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+");
    private static final Set<String> SCHEMA_KEYS = Set.of(
        "type", "description", "properties", "required", "items", "enum",
        "minimum", "maximum", "minLength", "maxLength", "minItems", "maxItems",
        "additionalProperties"
    );
    private static final Set<String> TYPES = Set.of(
        "any", "array", "boolean", "integer", "null", "number", "object", "string"
    );

    public enum Effect { READ_ONLY, MUTATION, UNKNOWN }
    public enum Role { CLIENT, SERVER, BOTH }
    public enum OwnerThread { TRANSPORT, IMMUTABLE_SNAPSHOT, CLIENT_RENDER, CLIENT_SESSION, SERVER_TICK, UNKNOWN }
    public enum RestorationKind { NONE, SAME_OPERATION, RELATED_OPERATION, UNKNOWN }
    public enum AttachmentKind { NONE, OPTIONAL, REQUIRED }

    public record Restoration(RestorationKind kind, String operation, String tokenField) {
        public Restoration {
            Objects.requireNonNull(kind, "kind");
            operation = optionalOperation(operation, "restoration operation");
            tokenField = optionalFieldName(tokenField, "restoration tokenField");
            if (kind == RestorationKind.NONE && (operation != null || tokenField != null)) {
                throw new IllegalArgumentException("NONE restoration must not declare operation or tokenField");
            }
            if (kind == RestorationKind.SAME_OPERATION && operation != null) {
                throw new IllegalArgumentException("SAME_OPERATION restoration must not declare another operation");
            }
            if (kind == RestorationKind.RELATED_OPERATION && operation == null) {
                throw new IllegalArgumentException("RELATED_OPERATION restoration requires an operation");
            }
        }

        public static Restoration none() { return new Restoration(RestorationKind.NONE, null, null); }
        public static Restoration sameOperation(String tokenField) {
            return new Restoration(RestorationKind.SAME_OPERATION, null, tokenField);
        }
        public static Restoration relatedOperation(String operation, String tokenField) {
            return new Restoration(RestorationKind.RELATED_OPERATION, operation, tokenField);
        }
        public static Restoration unknown() { return new Restoration(RestorationKind.UNKNOWN, null, null); }
    }

    public record Attachment(AttachmentKind kind, List<String> mediaTypes, int maxBytes) {
        public Attachment {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(mediaTypes, "mediaTypes");
            if (mediaTypes.size() > MAX_MEDIA_TYPES) throw new IllegalArgumentException("too many attachment media types");
            List<String> copy = new ArrayList<>(mediaTypes.size());
            for (String mediaType : mediaTypes) {
                if (mediaType == null || !MEDIA_TYPE.matcher(mediaType).matches()) {
                    throw new IllegalArgumentException("invalid attachment media type: " + mediaType);
                }
                if (copy.contains(mediaType)) throw new IllegalArgumentException("duplicate attachment media type: " + mediaType);
                copy.add(mediaType);
            }
            mediaTypes = List.copyOf(copy);
            if (maxBytes < 0 || maxBytes > DebugFrameCodec.DEFAULT_MAX_PAYLOAD) {
                throw new IllegalArgumentException("attachment maxBytes is outside the transport bound");
            }
            if (kind == AttachmentKind.NONE && (!mediaTypes.isEmpty() || maxBytes != 0)) {
                throw new IllegalArgumentException("NONE attachment must not declare media types or bytes");
            }
            if (kind != AttachmentKind.NONE && (mediaTypes.isEmpty() || maxBytes < 1)) {
                throw new IllegalArgumentException("attachment metadata requires a media type and positive maxBytes");
            }
        }

        public static Attachment none() { return new Attachment(AttachmentKind.NONE, List.of(), 0); }
        public static Attachment optional(String mediaType, int maxBytes) {
            return new Attachment(AttachmentKind.OPTIONAL, List.of(mediaType), maxBytes);
        }
        public static Attachment required(String mediaType, int maxBytes) {
            return new Attachment(AttachmentKind.REQUIRED, List.of(mediaType), maxBytes);
        }
    }

    private final String summary;
    private final Role role;
    private final OwnerThread ownerThread;
    private final Effect effect;
    private final ObjectNode requestSchema;
    private final ObjectNode responseSchema;
    private final Restoration restoration;
    private final Attachment attachment;

    private DebugOperationDescriptor(Builder builder) {
        this.summary = boundedText(builder.summary, "summary", MAX_SUMMARY_LENGTH);
        this.role = Objects.requireNonNull(builder.role, "role");
        this.ownerThread = Objects.requireNonNull(builder.ownerThread, "ownerThread");
        this.effect = Objects.requireNonNull(builder.effect, "effect");
        this.requestSchema = validatedSchema(builder.requestSchema, "requestSchema");
        this.responseSchema = validatedSchema(builder.responseSchema, "responseSchema");
        this.restoration = Objects.requireNonNull(builder.restoration, "restoration");
        this.attachment = Objects.requireNonNull(builder.attachment, "attachment");
        requireEncodedBound(toJson(), "descriptor");
    }

    public static Builder builder(String summary) { return new Builder(summary); }

    public String summary() { return summary; }
    public Role role() { return role; }
    public OwnerThread ownerThread() { return ownerThread; }
    public Effect effect() { return effect; }
    public ObjectNode requestSchema() { return requestSchema.deepCopy(); }
    public ObjectNode responseSchema() { return responseSchema.deepCopy(); }
    public Restoration restoration() { return restoration; }
    public Attachment attachment() { return attachment; }

    public ObjectNode toJson() {
        ObjectNode result = DebugJson.MAPPER.createObjectNode();
        result.put("available", true);
        result.put("schemaVersion", SCHEMA_VERSION);
        result.put("summary", summary);
        result.put("role", wireName(role));
        result.put("ownerThread", wireName(ownerThread));
        result.put("effect", wireName(effect));
        result.set("requestSchema", requestSchema.deepCopy());
        result.set("responseSchema", responseSchema.deepCopy());
        ObjectNode restorationNode = result.putObject("restoration");
        restorationNode.put("kind", wireName(restoration.kind()));
        if (restoration.operation() != null) restorationNode.put("operation", restoration.operation());
        if (restoration.tokenField() != null) restorationNode.put("tokenField", restoration.tokenField());
        ObjectNode attachmentNode = result.putObject("attachment");
        attachmentNode.put("kind", wireName(attachment.kind()));
        ArrayNode mediaTypes = attachmentNode.putArray("mediaTypes");
        attachment.mediaTypes().forEach(mediaTypes::add);
        attachmentNode.put("maxBytes", attachment.maxBytes());
        return result;
    }

    public static ObjectNode unavailableJson() {
        return DebugJson.MAPPER.createObjectNode()
            .put("available", false)
            .put("reason", "metadata unavailable");
    }

    public static ObjectNode emptyObjectSchema() {
        ObjectNode schema = DebugJson.MAPPER.createObjectNode().put("type", "object");
        schema.putObject("properties");
        schema.putArray("required");
        schema.put("additionalProperties", false);
        return schema;
    }

    private static ObjectNode openObjectSchema() {
        return DebugJson.MAPPER.createObjectNode().put("type", "object").put("additionalProperties", true);
    }

    private static ObjectNode validatedSchema(JsonNode schema, String label) {
        JsonNode selected = schema == null ? openObjectSchema() : schema;
        if (!selected.isObject()) throw new IllegalArgumentException(label + " must be an object schema");
        SchemaBudget budget = new SchemaBudget();
        validateSchema(selected, label, 1, budget);
        requireEncodedBound(selected, label);
        return ((ObjectNode) selected).deepCopy();
    }

    private static void validateSchema(JsonNode schema, String path, int depth, SchemaBudget budget) {
        if (depth > MAX_SCHEMA_DEPTH) throw new IllegalArgumentException(path + " exceeds schema depth limit");
        budget.node();
        schema.fieldNames().forEachRemaining(key -> {
            if (!SCHEMA_KEYS.contains(key)) throw new IllegalArgumentException(path + " uses unsupported schema keyword: " + key);
        });
        String type = requiredText(schema.path("type"), path + ".type", 16);
        if (!TYPES.contains(type)) throw new IllegalArgumentException(path + ".type is unsupported: " + type);
        JsonNode description = schema.get("description");
        if (description != null) boundedTextNode(description, path + ".description", MAX_DESCRIPTION_LENGTH);
        validateFiniteNumber(schema.get("minimum"), path + ".minimum");
        validateFiniteNumber(schema.get("maximum"), path + ".maximum");
        if (schema.has("minimum") && schema.has("maximum") && schema.path("minimum").asDouble() > schema.path("maximum").asDouble()) {
            throw new IllegalArgumentException(path + " minimum exceeds maximum");
        }
        validateNonNegativeInteger(schema.get("minLength"), path + ".minLength");
        validateNonNegativeInteger(schema.get("maxLength"), path + ".maxLength");
        validateNonNegativeInteger(schema.get("minItems"), path + ".minItems");
        validateNonNegativeInteger(schema.get("maxItems"), path + ".maxItems");
        requireOrderedBounds(schema, path, "minLength", "maxLength");
        requireOrderedBounds(schema, path, "minItems", "maxItems");

        JsonNode properties = schema.get("properties");
        if (properties != null) {
            if (!type.equals("object") || !properties.isObject()) {
                throw new IllegalArgumentException(path + ".properties requires an object schema and object value");
            }
            properties.properties().forEach(entry -> {
                requireFieldName(entry.getKey(), path + ".properties field");
                budget.field();
                if (!entry.getValue().isObject()) throw new IllegalArgumentException(path + ".properties." + entry.getKey() + " must be a schema object");
                validateSchema(entry.getValue(), path + ".properties." + entry.getKey(), depth + 1, budget);
            });
        }
        JsonNode required = schema.get("required");
        if (required != null) validateRequired(required, properties, path, budget);
        JsonNode items = schema.get("items");
        if (items != null) {
            if (!type.equals("array") || !items.isObject()) throw new IllegalArgumentException(path + ".items requires an array schema and schema object");
            validateSchema(items, path + ".items", depth + 1, budget);
        }
        JsonNode enumeration = schema.get("enum");
        if (enumeration != null) validateEnum(enumeration, path, budget);
        JsonNode additionalProperties = schema.get("additionalProperties");
        if (additionalProperties != null && (!type.equals("object") || !additionalProperties.isBoolean())) {
            throw new IllegalArgumentException(path + ".additionalProperties must be boolean on an object schema");
        }
    }

    private static void validateRequired(JsonNode required, JsonNode properties, String path, SchemaBudget budget) {
        if (!required.isArray()) throw new IllegalArgumentException(path + ".required must be an array");
        if (required.size() > MAX_SCHEMA_FIELDS) throw new IllegalArgumentException(path + ".required has too many fields");
        Set<String> seen = new HashSet<>();
        for (JsonNode item : required) {
            budget.node();
            String name = requiredText(item, path + ".required entry", 64);
            requireFieldName(name, path + ".required entry");
            if (!seen.add(name)) throw new IllegalArgumentException(path + ".required contains duplicate field: " + name);
            if (properties == null || !properties.has(name)) throw new IllegalArgumentException(path + ".required names unknown property: " + name);
        }
    }

    private static void validateEnum(JsonNode enumeration, String path, SchemaBudget budget) {
        if (!enumeration.isArray() || enumeration.isEmpty() || enumeration.size() > MAX_ENUM_VALUES) {
            throw new IllegalArgumentException(path + ".enum must contain one to " + MAX_ENUM_VALUES + " values");
        }
        Set<String> seen = new HashSet<>();
        for (JsonNode item : enumeration) {
            budget.node();
            if (!item.isValueNode() || item.isBinary()) throw new IllegalArgumentException(path + ".enum values must be scalar JSON values");
            if (item.isTextual()) boundedTextNode(item, path + ".enum value", MAX_DESCRIPTION_LENGTH);
            if (item.isFloatingPointNumber() && !Double.isFinite(item.asDouble())) {
                throw new IllegalArgumentException(path + ".enum contains a non-finite number");
            }
            if (!seen.add(item.toString())) throw new IllegalArgumentException(path + ".enum contains duplicate value");
        }
    }

    private static void validateFiniteNumber(JsonNode value, String label) {
        if (value == null) return;
        if (!value.isNumber() || !Double.isFinite(value.asDouble())) throw new IllegalArgumentException(label + " must be finite numeric metadata");
    }

    private static void validateNonNegativeInteger(JsonNode value, String label) {
        if (value == null) return;
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.asInt() < 0) {
            throw new IllegalArgumentException(label + " must be a non-negative integer");
        }
    }

    private static void requireOrderedBounds(JsonNode schema, String path, String minimum, String maximum) {
        if (schema.has(minimum) && schema.has(maximum) && schema.path(minimum).asInt() > schema.path(maximum).asInt()) {
            throw new IllegalArgumentException(path + " " + minimum + " exceeds " + maximum);
        }
    }

    private static String requiredText(JsonNode value, String label, int maximum) {
        if (!value.isTextual()) throw new IllegalArgumentException(label + " must be text");
        return boundedText(value.asText(), label, maximum);
    }

    private static void boundedTextNode(JsonNode value, String label, int maximum) {
        if (!value.isTextual()) throw new IllegalArgumentException(label + " must be text");
        boundedText(value.asText(), label, maximum);
    }

    private static String boundedText(String value, String label, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum) {
            throw new IllegalArgumentException(label + " must contain 1 to " + maximum + " characters");
        }
        return value;
    }

    private static String optionalOperation(String value, String label) {
        if (value == null) return null;
        if (!OPERATION_NAME.matcher(value).matches()) throw new IllegalArgumentException(label + " is invalid");
        return value;
    }

    private static String optionalFieldName(String value, String label) {
        if (value == null) return null;
        requireFieldName(value, label);
        return value;
    }

    private static void requireFieldName(String value, String label) {
        if (!FIELD_NAME.matcher(value).matches()) throw new IllegalArgumentException(label + " is invalid: " + value);
    }

    private static void requireEncodedBound(JsonNode value, String label) {
        try {
            if (DebugJson.MAPPER.writeValueAsBytes(value).length > MAX_ENCODED_BYTES) {
                throw new IllegalArgumentException(label + " exceeds " + MAX_ENCODED_BYTES + " encoded bytes");
            }
        } catch (JsonProcessingException error) {
            throw new IllegalArgumentException(label + " is not serializable", error);
        }
    }

    private static String wireName(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    private static final class SchemaBudget {
        private int nodes;
        private int fields;

        private void node() {
            if (++nodes > MAX_SCHEMA_NODES) throw new IllegalArgumentException("schema exceeds node limit");
        }

        private void field() {
            if (++fields > MAX_SCHEMA_FIELDS) throw new IllegalArgumentException("schema exceeds field limit");
        }
    }

    public static final class Builder {
        private final String summary;
        private Role role = Role.BOTH;
        private OwnerThread ownerThread = OwnerThread.UNKNOWN;
        private Effect effect = Effect.UNKNOWN;
        private JsonNode requestSchema = emptyObjectSchema();
        private JsonNode responseSchema = openObjectSchema();
        private Restoration restoration = Restoration.unknown();
        private Attachment attachment = Attachment.none();

        private Builder(String summary) { this.summary = summary; }

        public Builder role(Role value) { this.role = Objects.requireNonNull(value, "role"); return this; }
        public Builder ownerThread(OwnerThread value) { this.ownerThread = Objects.requireNonNull(value, "ownerThread"); return this; }
        public Builder effect(Effect value) { this.effect = Objects.requireNonNull(value, "effect"); return this; }
        public Builder requestSchema(JsonNode value) { this.requestSchema = Objects.requireNonNull(value, "requestSchema"); return this; }
        public Builder responseSchema(JsonNode value) { this.responseSchema = Objects.requireNonNull(value, "responseSchema"); return this; }
        public Builder restoration(Restoration value) { this.restoration = Objects.requireNonNull(value, "restoration"); return this; }
        public Builder attachment(Attachment value) { this.attachment = Objects.requireNonNull(value, "attachment"); return this; }
        public DebugOperationDescriptor build() { return new DebugOperationDescriptor(this); }
    }
}
