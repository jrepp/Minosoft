/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachineAccessMode
import de.bixilon.minosoft.data.container.machine.MachineScreenSnapshot

/** Source restriction ordering is translated here, before native presentation. */
internal object MekanismSecurityPolicy {
    fun normalize(snapshot: MachineScreenSnapshot, protection: Boolean?): MachineScreenSnapshot {
        val local = snapshot.security ?: return snapshot
        val policy = snapshot.access
        val overridden = protection == true && policy?.overridden == true && when(policy.mode) {
            MachineAccessMode.PUBLIC -> false
            MachineAccessMode.PRIVATE -> local.mode != MachineAccessMode.PRIVATE
            MachineAccessMode.TRUSTED -> local.mode == MachineAccessMode.PUBLIC
        }
        val effective = when(protection) {
            null -> null
            false -> MachineAccessMode.PUBLIC
            true -> if(overridden) requireNotNull(policy).mode else local.mode
        }
        return snapshot.copy(security = local.copy(effectiveMode = effective, policyOverridden = overridden, protectionEnabled = protection))
    }
}
