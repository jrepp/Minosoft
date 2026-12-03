/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.debug;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class DebugOperationRegistry {
    private static final int MAX_OWNER_LENGTH = 256;
    private static final int MAX_OPERATION_NAME_LENGTH = 128;
    public static final int MAX_OPERATIONS = 512;

    public static final class Operation {
        private final String name;
        private final String owner;
        private final DebugOperationDescriptor descriptor;
        private final DebugOperationHandler handler;

        private Operation(String name, String owner, DebugOperationDescriptor descriptor, DebugOperationHandler handler) {
            this.name = name;
            this.owner = owner;
            this.descriptor = descriptor;
            this.handler = handler;
        }

        public String name() { return name; }
        public String owner() { return owner; }
        public Optional<DebugOperationDescriptor> descriptor() { return Optional.ofNullable(descriptor); }
        public DebugOperationHandler handler() { return handler; }
    }

    private final ConcurrentHashMap<String, Operation> operations = new ConcurrentHashMap<>();

    public AutoCloseable register(String owner, String name, DebugOperationHandler handler) {
        return registerInternal(owner, name, null, handler);
    }

    public AutoCloseable register(
        String owner,
        String name,
        DebugOperationDescriptor descriptor,
        DebugOperationHandler handler
    ) {
        return registerInternal(owner, name, Objects.requireNonNull(descriptor, "descriptor"), handler);
    }

    private AutoCloseable registerInternal(
        String owner,
        String name,
        DebugOperationDescriptor descriptor,
        DebugOperationHandler handler
    ) {
        if (owner == null || owner.isBlank() || owner.length() > MAX_OWNER_LENGTH) {
            throw new IllegalArgumentException("owner must contain 1 to " + MAX_OWNER_LENGTH + " characters");
        }
        if (name == null || name.length() > MAX_OPERATION_NAME_LENGTH || !name.matches("[a-z][a-z0-9_.-]*")) {
            throw new IllegalArgumentException("invalid operation name");
        }
        Operation operation = new Operation(name, owner, descriptor, Objects.requireNonNull(handler, "handler"));
        synchronized (operations) {
            if (operations.containsKey(name)) throw new IllegalStateException("operation already registered: " + name);
            if (operations.size() >= MAX_OPERATIONS) throw new IllegalStateException("debug operation limit exceeded");
            operations.put(name, operation);
        }
        return () -> operations.remove(name, operation);
    }

    public Operation find(String name) { return operations.get(name); }

    public List<Operation> snapshot() {
        List<Operation> result = new java.util.ArrayList<>(operations.values());
        result.sort(Comparator.comparing(Operation::name));
        return List.copyOf(result);
    }
}
