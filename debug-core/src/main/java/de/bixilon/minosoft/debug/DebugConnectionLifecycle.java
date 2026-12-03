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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

final class DebugConnectionLifecycle {
    static final int MAX_CLOSE_CALLBACKS = 256;

    private final String id;
    private final LinkedHashMap<Long, Runnable> closeCallbacks = new LinkedHashMap<>();
    private long nextCallbackId;
    private boolean closed;

    DebugConnectionLifecycle(String id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    String id() { return id; }

    AutoCloseable onClose(Runnable callback) {
        Objects.requireNonNull(callback, "callback");
        long callbackId;
        synchronized (this) {
            if (closed) {
                callbackId = -1L;
            } else {
                if (closeCallbacks.size() >= MAX_CLOSE_CALLBACKS) {
                    throw new DebugOperationException("limit_exceeded", "connection close callback limit exceeded");
                }
                callbackId = nextCallbackId++;
                closeCallbacks.put(callbackId, callback);
            }
        }
        if (callbackId < 0L) {
            callback.run();
            return () -> { };
        }
        AtomicBoolean active = new AtomicBoolean(true);
        return () -> {
            if (!active.compareAndSet(true, false)) return;
            synchronized (DebugConnectionLifecycle.this) {
                closeCallbacks.remove(callbackId, callback);
            }
        };
    }

    void close() {
        List<Runnable> callbacks;
        synchronized (this) {
            if (closed) return;
            closed = true;
            callbacks = new ArrayList<>(closeCallbacks.values());
            closeCallbacks.clear();
        }
        Throwable failure = null;
        for (Runnable callback : callbacks) {
            try {
                callback.run();
            } catch (Throwable error) {
                if (failure == null) failure = error;
                else failure.addSuppressed(error);
            }
        }
        if (failure != null) {
            System.err.println("Debug connection close callback failed: " + id);
            failure.printStackTrace(System.err);
        }
    }
}
