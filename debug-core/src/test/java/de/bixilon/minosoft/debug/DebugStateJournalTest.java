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

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebugStateJournalTest {
    @Test
    void staleStateRejectsBeforeMutation() {
        AtomicInteger state = new AtomicInteger(1);
        DebugStateJournal<Integer> journal = journal(state);
        state.set(2);
        AtomicInteger mutations = new AtomicInteger();

        DebugOperationException conflict = assertThrows(
            DebugOperationException.class,
            () -> journal.mutate(mutations::incrementAndGet)
        );

        assertEquals("state_conflict", conflict.code());
        assertEquals(0, mutations.get());
        assertEquals(2, state.get());
    }

    @Test
    void partialFailureCapturesActualStateForCleanup() {
        AtomicReference<Map<String, Integer>> state = new AtomicReference<>(Map.of("first", 1, "second", 2));
        DebugStateJournal<Map<String, Integer>> journal = new DebugStateJournal<>(
            state::get,
            state::set,
            value -> Map.copyOf(value)
        );

        assertThrows(IllegalArgumentException.class, () -> journal.mutate(() -> {
            state.set(Map.of("first", 10, "second", 2));
            throw new IllegalArgumentException("second setter failed");
        }));

        assertEquals(Map.of("first", 10, "second", 2), journal.expected());
        assertEquals(DebugStateJournal.RestoreStatus.RESTORED, journal.restore());
        assertEquals(Map.of("first", 1, "second", 2), state.get());
    }

    @Test
    void independentFieldsRestoreAroundOneUserConflict() {
        Map<String, Integer> state = new LinkedHashMap<>(Map.of("first", 1, "second", 2));
        DebugStateJournal<Integer> first = field(state, "first");
        DebugStateJournal<Integer> second = field(state, "second");
        first.mutate(() -> state.put("first", 10));
        second.mutate(() -> state.put("second", 20));
        state.put("first", 11);

        assertEquals(DebugStateJournal.RestoreStatus.CONFLICT, first.restore());
        assertEquals(DebugStateJournal.RestoreStatus.RESTORED, second.restore());
        assertEquals(Map.of("first", 11, "second", 2), state);
    }

    @Test
    void failedRestoreStillClosesJournal() {
        AtomicInteger state = new AtomicInteger(1);
        DebugStateJournal<Integer> journal = new DebugStateJournal<>(
            state::get,
            ignored -> { throw new IllegalStateException("restore failed"); },
            value -> value
        );
        journal.mutate(() -> state.set(2));

        assertThrows(IllegalStateException.class, journal::restore);
        assertTrue(journal.closed());
        assertThrows(IllegalStateException.class, journal::restore);
    }

    private static DebugStateJournal<Integer> journal(AtomicInteger state) {
        return new DebugStateJournal<>(state::get, state::set, value -> value);
    }

    private static DebugStateJournal<Integer> field(Map<String, Integer> state, String name) {
        return new DebugStateJournal<>(() -> state.get(name), value -> state.put(name, value), value -> value);
    }
}
