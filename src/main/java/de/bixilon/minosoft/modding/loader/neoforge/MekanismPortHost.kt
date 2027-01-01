/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.modding.loader.neoforge

import de.bixilon.minosoft.data.container.machine.MachinePortConfiguration

/** Source-edge presentation hosts share replicated resource policy without sharing renderer classes. */
interface MekanismPortHost {
    fun portConfiguration(): MachinePortConfiguration?
    fun portConfigurations(): List<MachinePortConfiguration> = listOfNotNull(portConfiguration())
}
