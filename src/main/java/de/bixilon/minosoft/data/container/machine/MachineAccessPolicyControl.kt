/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

/** Owner-wide access policy requests; only acknowledged snapshots update the displayed policy. */
interface MachineAccessPolicyControl {
    val maximumNameLength: Int
    fun acceptsName(name: String): Boolean
    fun selectMode(container: MachineContainer, mode: MachineAccessMode): Boolean
    fun toggleOverride(container: MachineContainer): Boolean
    fun addTrusted(container: MachineContainer, name: String): Boolean
    /** Retain the expected row value so a stale local selection cannot target a shifted row. */
    fun removeTrusted(container: MachineContainer, index: Int, expectedName: String): Boolean
}
