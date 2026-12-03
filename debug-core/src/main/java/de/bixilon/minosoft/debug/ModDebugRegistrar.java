/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.debug;

import java.util.Objects;
import java.util.function.Consumer;

public interface ModDebugRegistrar {
    AutoCloseable operation(String localName, DebugOperationHandler handler);

    default AutoCloseable operation(
        String localName,
        DebugOperationDescriptor descriptor,
        DebugOperationHandler handler
    ) {
        Objects.requireNonNull(descriptor, "descriptor");
        return operation(localName, handler);
    }

    static ModDebugRegistrar namespaced(
        DebugOperationRegistry registry,
        String owner,
        String operationPrefix,
        Consumer<AutoCloseable> ownership
    ) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(operationPrefix, "operationPrefix");
        Objects.requireNonNull(ownership, "ownership");
        return new ModDebugRegistrar() {
            @Override
            public AutoCloseable operation(String localName, DebugOperationHandler handler) {
                return own(registry.register(owner, fullName(localName), handler));
            }

            @Override
            public AutoCloseable operation(
                String localName,
                DebugOperationDescriptor descriptor,
                DebugOperationHandler handler
            ) {
                return own(registry.register(owner, fullName(localName), descriptor, handler));
            }

            private String fullName(String localName) {
                if (localName == null || !localName.matches("[a-z][a-z0-9_.-]*")) {
                    throw new IllegalArgumentException("invalid local debug operation name");
                }
                return operationPrefix + localName;
            }

            private AutoCloseable own(AutoCloseable registration) {
                try {
                    ownership.accept(registration);
                    return registration;
                } catch (RuntimeException | Error failure) {
                    try {
                        registration.close();
                    } catch (Exception cleanup) {
                        failure.addSuppressed(cleanup);
                    }
                    throw failure;
                }
            }
        };
    }
}
