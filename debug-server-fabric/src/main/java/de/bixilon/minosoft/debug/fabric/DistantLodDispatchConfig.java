/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

package de.bixilon.minosoft.debug.fabric;

import java.util.Map;

/** Bounded server dispatch controls for explicitly configured client stress tests. */
record DistantLodDispatchConfig(int intervalTicks, int pagesPerPlayer, int inFlightPages, long budgetNanos) {
    static DistantLodDispatchConfig from(Map<String, String> environment) {
        return new DistantLodDispatchConfig(
            value(environment, "MINOSOFT_DH_INTERVAL_TICKS", 20, 1, 20),
            value(environment, "MINOSOFT_DH_PAGES_PER_INTERVAL", 1, 1, 32),
            value(environment, "MINOSOFT_DH_IN_FLIGHT_PAGES", 16, 1, 128),
            value(environment, "MINOSOFT_DH_DISPATCH_BUDGET_MS", 2, 1, 8) * 1_000_000L
        );
    }

    private static int value(Map<String, String> environment, String name, int fallback, int minimum, int maximum) {
        String text = environment.get(name);
        if (text == null || text.isBlank()) return fallback;
        int value;
        try {
            value = Integer.parseInt(text);
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(name + " must be an integer", error);
        }
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException(name + " must be between " + minimum + " and " + maximum);
        }
        return value;
    }
}
