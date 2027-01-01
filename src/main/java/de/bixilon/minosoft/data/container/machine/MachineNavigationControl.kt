/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */

package de.bixilon.minosoft.data.container.machine

/** Some source menus change context by opening another authoritative menu. */
interface MachineNavigationControl {
    enum class Target { RESOURCE_GROUPS, MAIN }
    val targets:Set<Target>
    fun open(container:MachineContainer,target:Target):Boolean
}
