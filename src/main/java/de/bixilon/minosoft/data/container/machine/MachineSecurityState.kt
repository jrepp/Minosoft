/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

import java.util.UUID

/** The machine's accepted local access mode, independent of any owner's policy override. */
data class MachineSecurityState(val owner: UUID?, val ownerName: String, val mode: MachineAccessMode,
    val effectiveMode: MachineAccessMode? = null,
    val policyOverridden: Boolean = false,
    val protectionEnabled: Boolean? = null,
) {
    init {
        require(ownerName.length <= 38)
        require(!policyOverridden || protectionEnabled == true && effectiveMode != null && effectiveMode != mode)
        require(protectionEnabled != false || effectiveMode == MachineAccessMode.PUBLIC)
        require(protectionEnabled != null || effectiveMode == null)
    }
    fun canConfigure(actor: UUID): Boolean = owner != null && owner == actor
}
