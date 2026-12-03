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

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Owner-thread compare-and-restore state journal.
 *
 * <p>The journal captures the actual state after every mutation, including a
 * partially failed mutation. Restore writes only while that captured state is
 * still current, and every restore attempt closes the journal.</p>
 */
public final class DebugStateJournal<T> {
    public enum RestoreStatus { UNCHANGED, RESTORED, CONFLICT }

    private final Supplier<T> read;
    private final Consumer<T> write;
    private final UnaryOperator<T> copy;
    private final T original;
    private T expected;
    private boolean changed;
    private boolean closed;

    public DebugStateJournal(Supplier<T> read, Consumer<T> write, UnaryOperator<T> copy) {
        this.read = Objects.requireNonNull(read, "read");
        this.write = Objects.requireNonNull(write, "write");
        this.copy = Objects.requireNonNull(copy, "copy");
        this.original = snapshot(read.get());
        this.expected = snapshot(original);
    }

    public synchronized T original() { return snapshot(original); }
    public synchronized T expected() { return snapshot(expected); }
    public synchronized T current() { return snapshot(read.get()); }
    public synchronized boolean changed() { return changed; }
    public synchronized boolean closed() { return closed; }

    /** Rejects a stale or terminal journal before any caller mutation runs. */
    public synchronized void requireOwned() {
        requireOpen();
        if (!Objects.equals(read.get(), expected)) {
            throw new DebugOperationException("state_conflict", "debug state changed since checkpoint");
        }
    }

    /** Applies a mutation and records its actual resulting state even when it fails partway. */
    public synchronized void mutate(Runnable mutation) {
        Objects.requireNonNull(mutation, "mutation");
        requireOwned();
        changed = true;
        RuntimeException mutationFailure = null;
        try {
            mutation.run();
        } catch (RuntimeException failure) {
            mutationFailure = failure;
        }
        try {
            expected = snapshot(read.get());
        } catch (RuntimeException captureFailure) {
            if (mutationFailure == null) throw captureFailure;
            mutationFailure.addSuppressed(captureFailure);
        }
        if (mutationFailure != null) throw mutationFailure;
    }

    /** Restores the original state when still owned and always makes this journal terminal. */
    public synchronized RestoreStatus restore() {
        requireOpen();
        try {
            if (!changed) return RestoreStatus.UNCHANGED;
            if (!Objects.equals(read.get(), expected)) return RestoreStatus.CONFLICT;
            write.accept(snapshot(original));
            return RestoreStatus.RESTORED;
        } finally {
            closed = true;
        }
    }

    private T snapshot(T value) {
        return copy.apply(value);
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("debug state journal is closed");
    }
}
