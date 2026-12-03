/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.debug;

import java.time.Instant;

public final class DebugRequestContext {
    private final String requestId;
    private final String operation;
    private final Instant deadline;
    private final DebugEndpointDescriptor endpoint;
    private final DebugConnectionLifecycle connection;

    public DebugRequestContext(String requestId, String operation, Instant deadline, DebugEndpointDescriptor endpoint) {
        this(requestId, operation, deadline, endpoint, null);
    }

    DebugRequestContext(
        String requestId,
        String operation,
        Instant deadline,
        DebugEndpointDescriptor endpoint,
        DebugConnectionLifecycle connection
    ) {
        this.requestId = requestId;
        this.operation = operation;
        this.deadline = deadline;
        this.endpoint = endpoint;
        this.connection = connection;
    }

    public String requestId() { return requestId; }
    public String operation() { return operation; }
    public Instant deadline() { return deadline; }
    public DebugEndpointDescriptor endpoint() { return endpoint; }
    public String connectionId() { return connection == null ? "unowned" : connection.id(); }
    public AutoCloseable onConnectionClose(Runnable callback) {
        if (connection == null) throw new IllegalStateException("request context is not owned by a debug connection");
        return connection.onClose(callback);
    }
    public boolean isExpired() { return Instant.now().isAfter(deadline); }
}
