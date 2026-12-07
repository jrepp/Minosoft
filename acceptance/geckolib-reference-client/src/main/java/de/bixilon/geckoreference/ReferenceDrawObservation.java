/* Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later */
package de.bixilon.geckoreference;

/** Render-thread-only state for the opt-in reference probe. */
public final class ReferenceDrawObservation {
    public static boolean fixtureLayer;
    public static boolean observed;
    public static boolean entityLightPending;
    public static boolean entityLightObserved;
    public static boolean blockLightPending;
    public static boolean blockLightObserved;
    private ReferenceDrawObservation() {}
}
